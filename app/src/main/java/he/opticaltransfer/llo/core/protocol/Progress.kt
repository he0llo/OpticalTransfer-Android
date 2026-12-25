package he.opticaltransfer.llo.core.protocol

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class TransferPhase {
    COLLECTING,
    DECODING,
}

data class TransferProgressEstimate(
    val fraction: Double,
    val expectedFrames: Int,
    val etaSeconds: Double?,
    val phase: TransferPhase,
)

object Progress {
    fun expectedFountainOverhead(sourceBlocks: Int): Double =
        if (sourceBlocks <= 1) 1.0 else 1.02

    fun estimateTransferProgress(
        sourceBlocks: Int,
        uniqueFrames: Int,
        elapsedSeconds: Double,
        solvedBlocks: Int = 0,
    ): TransferProgressEstimate {
        val minimumFrames = max(1, sourceBlocks)
        val expectedFrames = max(
            minimumFrames + 1,
            ceil(minimumFrames * expectedFountainOverhead(minimumFrames)).toInt(),
        )
        val expectedRedundancy = expectedFrames - minimumFrames

        var frameFraction: Double = when {
            uniqueFrames < minimumFrames ->
                0.86 * (uniqueFrames.toDouble() / minimumFrames.toDouble())
            uniqueFrames <= expectedFrames ->
                0.86 + 0.10 * ((uniqueFrames - minimumFrames).toDouble() / expectedRedundancy.toDouble())
            else -> {
                val extra = (uniqueFrames - expectedFrames).toDouble() / expectedRedundancy.toDouble()
                0.96 + 0.03 * (1.0 - exp(-extra))
            }
        }

        if (solvedBlocks > 0) {
            val lead = 0.12 * minimumFrames
            frameFraction = min(
                frameFraction,
                0.86 * min(1.0, (solvedBlocks + lead) / minimumFrames.toDouble()),
            )
        }
        val decodedFraction = 0.99 * min(1.0, solvedBlocks.toDouble() / minimumFrames.toDouble())
        val fraction = min(0.99, max(frameFraction, decodedFraction))
        val phase = if (uniqueFrames < minimumFrames) TransferPhase.COLLECTING else TransferPhase.DECODING
        val rate = if (elapsedSeconds > 0.0) uniqueFrames.toDouble() / elapsedSeconds else 0.0

        val overshoot = uniqueFrames - expectedFrames
        val step = max(expectedRedundancy, ceil(minimumFrames / 10.0).toInt())
        val target = if (overshoot < 0) {
            expectedFrames
        } else {
            expectedFrames + step * (floor(overshoot.toDouble() / step.toDouble()).toInt() + 1)
        }
        val etaSeconds = if (uniqueFrames >= 3 && elapsedSeconds >= 1.0 && rate > 0.0) {
            (target - uniqueFrames).toDouble() / rate
        } else {
            null
        }
        return TransferProgressEstimate(fraction, expectedFrames, etaSeconds, phase)
    }

    fun formatDuration(seconds: Double): String {
        val rounded = max(1, ceil(seconds).toInt())
        if (rounded < 60) return "${rounded}s"
        val minutes = rounded / 60
        val remainder = rounded % 60
        if (minutes < 60) return if (remainder == 0) "${minutes}m" else "${minutes}m ${remainder}s"
        val hours = minutes / 60
        val remainingMinutes = minutes % 60
        return if (remainingMinutes == 0) "${hours}h" else "${hours}h ${remainingMinutes}m"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.2f MB", mb)
    }
}
