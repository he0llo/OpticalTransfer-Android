package he.opticaltransfer.llo.core.qr

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class SymbolBox(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
)

data class SymbolQuad(
    val tlX: Float, val tlY: Float,
    val trX: Float, val trY: Float,
    val brX: Float, val brY: Float,
    val blX: Float, val blY: Float,
)

data class IntRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

data class OverlayBracket(
    val box: SymbolBox,
    val quad: SymbolQuad?,
    val alpha: Float,
    val colorSlot: Int,
)

sealed interface ScanPlan {
    data object FullFrame : ScanPlan
    data class Crops(val rects: List<IntRect>) : ScanPlan
    data object Skip : ScanPlan
}

/**
 * Pure-Kotlin coordinate transform matching ZXingCpp.cpp's order:
 * `.cropped(left, top, width, height).rotated(rotation)`.
 */
object CoordinateTransform {
    fun uprightRectToSensorRect(
        upright: IntRect,
        sensorWidth: Int,
        sensorHeight: Int,
        rotationDegrees: Int,
    ): IntRect {
        val norm = ((rotationDegrees % 360) + 360) % 360
        return when (norm) {
            90 -> IntRect(
                left = upright.top.coerceIn(0, sensorWidth),
                top = (sensorHeight - upright.right).coerceIn(0, sensorHeight),
                right = upright.bottom.coerceIn(0, sensorWidth),
                bottom = (sensorHeight - upright.left).coerceIn(0, sensorHeight),
            )
            180 -> IntRect(
                left = (sensorWidth - upright.right).coerceIn(0, sensorWidth),
                top = (sensorHeight - upright.bottom).coerceIn(0, sensorHeight),
                right = (sensorWidth - upright.left).coerceIn(0, sensorWidth),
                bottom = (sensorHeight - upright.top).coerceIn(0, sensorHeight),
            )
            270 -> IntRect(
                left = (sensorWidth - upright.bottom).coerceIn(0, sensorWidth),
                top = upright.left.coerceIn(0, sensorHeight),
                right = (sensorWidth - upright.top).coerceIn(0, sensorWidth),
                bottom = upright.right.coerceIn(0, sensorHeight),
            )
            else -> IntRect(
                left = upright.left.coerceIn(0, sensorWidth),
                top = upright.top.coerceIn(0, sensorHeight),
                right = upright.right.coerceIn(0, sensorWidth),
                bottom = upright.bottom.coerceIn(0, sensorHeight),
            )
        }
    }
}

class RegionTracker {
    private class Region(
        var x: Float,
        var y: Float,
        var w: Float,
        var h: Float,
        var seenMs: Long,
        var decoded: Boolean,
        var drift: Float = 0f,
        var quad: SymbolQuad? = null,
    ) {
        fun toBox(): SymbolBox = SymbolBox(x, y, w, h)
    }

    private val regions = ArrayList<Region>(MAX_REGIONS)
    private var lastFullScanMs = 0L
    private var cropRotate = 0
    private var expectedRegions = 0
    private var expectedRegionsAtMs = 0L
    var peakRegions: Int = 0
        private set

    @Synchronized
    fun reset() {
        regions.clear()
        lastFullScanMs = 0L
        cropRotate = 0
        expectedRegions = 0
        expectedRegionsAtMs = 0L
        peakRegions = 0
    }

    @Synchronized
    fun decodedCount(): Int = regions.count { it.decoded }

    @Synchronized
    fun noteRegion(box: SymbolBox, nowMs: Long, decoded: Boolean, quad: SymbolQuad? = null) {
        for (r in regions) {
            val dx = abs(box.x + box.w / 2f - (r.x + r.w / 2f))
            val dy = abs(box.y + box.h / 2f - (r.y + r.h / 2f))
            if (dx < max(box.w, r.w) / 2f && dy < max(box.h, r.h) / 2f) {
                if (!decoded) {
                    r.seenMs = nowMs
                    return
                }
                r.drift = 0.5f * r.drift + 0.5f * hypot(dx, dy)
                r.x = box.x
                r.y = box.y
                r.w = box.w
                r.h = box.h
                r.seenMs = nowMs
                r.decoded = true
                if (quad != null) r.quad = quad
                return
            }
        }
        if (!decoded) {
            val reference = regions.firstOrNull { it.decoded } ?: return
            val ratio = max(box.w, box.h) / max(1f, max(reference.w, reference.h))
            if (ratio < 0.5f || ratio > 2.0f) return
        }
        regions.add(Region(box.x, box.y, box.w, box.h, nowMs, decoded, quad = quad))
        if (regions.size > MAX_REGIONS) {
            regions.sortWith(compareByDescending<Region> { it.decoded }.thenByDescending { it.seenMs })
            while (regions.size > MAX_REGIONS) {
                regions.removeAt(regions.lastIndex)
            }
        }
    }

    @Synchronized
    fun pruneAndPlanJobs(
        nowMs: Long,
        uprightWidth: Int,
        uprightHeight: Int,
        freeSlots: Int,
    ): ScanPlan {
        if (freeSlots <= 0) return ScanPlan.Skip
        regions.removeAll { nowMs - it.seenMs > REGION_TTL_MS }
        val live = decodedCount()
        peakRegions = max(peakRegions, live)
        if (live >= expectedRegions || nowMs - expectedRegionsAtMs > EXPECTED_REGIONS_DECAY_MS) {
            expectedRegions = live
            expectedRegionsAtMs = nowMs
        }
        val scanInterval = when {
            live == 0 -> ACQUISITION_SCAN_MS
            live < expectedRegions -> FULL_SCAN_DEGRADED_MS
            else -> FULL_SCAN_INTERVAL_MS
        }
        if (lastFullScanMs == 0L || nowMs - lastFullScanMs > scanInterval) {
            lastFullScanMs = nowMs
            return ScanPlan.FullFrame
        }
        if (regions.isEmpty()) return ScanPlan.Skip

        val rects = ArrayList<IntRect>(min(regions.size, freeSlots))
        for (i in 0 until regions.size) {
            if (rects.size >= freeSlots) break
            val r = regions[(i + cropRotate) % regions.size]
            val size = max(r.w, r.h)
            val pad = (size * REGION_PAD + min(size, 2f * r.drift)).roundToInt()
            val x = max(0, floor(r.x - pad).toInt())
            val y = max(0, floor(r.y - pad).toInt())
            val w = min(uprightWidth - x, ceil(r.w + 2 * pad).toInt())
            val h = min(uprightHeight - y, ceil(r.h + 2 * pad).toInt())
            if (w >= 32 && h >= 32) {
                rects.add(IntRect(x, y, x + w, y + h))
            }
        }
        cropRotate++
        return if (rects.isEmpty()) ScanPlan.Skip else ScanPlan.Crops(rects)
    }

    @Synchronized
    fun visibleOverlays(nowMs: Long): List<OverlayBracket> {
        val decoded = regions.filter { it.decoded }
        if (decoded.isEmpty()) return emptyList()
        val ordered = decoded.sortedWith { a, b ->
            val dy = (a.y + a.h / 2f) - (b.y + b.h / 2f)
            if (abs(dy) > max(a.h, b.h) / 2f) dy.compareTo(0f)
            else ((a.x + a.w / 2f) - (b.x + b.w / 2f)).compareTo(0f)
        }
        return ordered.mapIndexedNotNull { slot, r ->
            val age = nowMs - r.seenMs
            if (age > INDICATOR_FADE_MS) null
            else OverlayBracket(
                box = r.toBox(),
                quad = r.quad,
                alpha = (1f - age.toFloat() / INDICATOR_FADE_MS.toFloat()).coerceIn(0f, 1f),
                colorSlot = slot,
            )
        }
    }

    companion object {
        const val REGION_TTL_MS = 1500L
        const val FULL_SCAN_INTERVAL_MS = 1500L
        const val FULL_SCAN_DEGRADED_MS = 250L
        const val ACQUISITION_SCAN_MS = 100L
        const val EXPECTED_REGIONS_DECAY_MS = 10_000L
        const val REGION_PAD = 0.35f
        const val MAX_REGIONS = 9
        const val INDICATOR_FADE_MS = 700L
    }
}
