package he.opticaltransfer.llo.core.export

import he.opticaltransfer.llo.core.protocol.Fountain
import he.opticaltransfer.llo.core.protocol.FrameCapacity
import he.opticaltransfer.llo.core.protocol.FrameHeader
import he.opticaltransfer.llo.core.protocol.LTEncoder
import he.opticaltransfer.llo.core.protocol.Protocol
import he.opticaltransfer.llo.core.qr.EccLevel
import he.opticaltransfer.llo.core.qr.QrFrameEncoder
import he.opticaltransfer.llo.core.qr.QrRaster
import he.opticaltransfer.llo.core.qr.QrRasterizer
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import kotlin.math.ceil

enum class ExportFormat(val extension: String, val mimeType: String) {
    APNG("png", "image/png"),
    ZIP("zip", "application/zip"),
}

data class ExportPlan(
    val k: Int,
    val animationFrames: Int,
    val seqCount: Int,
)

data class ExportRequest(
    val payload: ByteArray,
    val frameBytes: Int,
    val ecc: EccLevel,
    val gridCodes: Int,
    val format: ExportFormat,
    val fps: Int,
    val scale: Int,
    val cycles: Int,
    val sessionId: Int,
)

object AnimationExporter {
    const val ZIP_MAX_FRAMES = 0xFFFF - 1
    private const val APNG_FRAME_OVERHEAD = 54L
    private const val ZIP_FRAME_OVERHEAD = 175L

    fun planExport(payloadBytes: Int, frameBytes: Int, gridCodes: Int, cycles: Int): ExportPlan {
        val k = FrameCapacity.sourceBlockCount(payloadBytes, frameBytes)
        val animationFrames = ceil((cycles * Fountain.cycleLength(k)).toDouble() / gridCodes.toDouble()).toInt()
        return ExportPlan(k = k, animationFrames = animationFrames, seqCount = animationFrames * gridCodes)
    }

    private fun frameSource(req: ExportRequest): () -> QrRaster {
        val blockLen = FrameCapacity.blockLength(req.frameBytes)
        val encoder = LTEncoder(req.payload, blockLen, req.sessionId)
        val payloadFnv = Protocol.fnv1a(req.payload)
        var lockedVersion: Int? = null
        var nextSeq = 0L
        return {
            val matrices = ArrayList<BooleanArray>(req.gridCodes)
            var moduleCount = 0
            for (cell in 0 until req.gridCodes) {
                val seq = nextSeq++
                val header = FrameHeader(
                    sessionId = req.sessionId,
                    seq = seq,
                    k = encoder.k,
                    blockLen = blockLen,
                    totalLen = req.payload.size.toLong(),
                    payloadFnv = payloadFnv,
                    flags = 0,
                )
                val wire = Protocol.packFrame(header, encoder.encode(seq))
                val qr = QrFrameEncoder.encodeFrame(wire, req.ecc, lockedVersion)
                if (lockedVersion == null) lockedVersion = qr.version
                moduleCount = qr.moduleCount
                matrices.add(qr.modules)
            }
            QrRasterizer.rasterizeQrGrid(moduleCount, matrices, QrFrameEncoder.QUIET_ZONE_MODULES)
        }
    }

    fun estimateExportBytes(req: ExportRequest): Long {
        val plan = planExport(req.payload.size, req.frameBytes, req.gridCodes, req.cycles)
        val next = frameSource(req)
        val sample = next()
        val deflated = BilevelPng.deflate(
            BilevelPng.packBilevelScanlines(sample.width, sample.height, sample.pixels, req.scale),
        ).size.toLong()
        val perFrame = deflated + if (req.format == ExportFormat.APNG) APNG_FRAME_OVERHEAD else ZIP_FRAME_OVERHEAD
        val containerOverhead = if (req.format == ExportFormat.APNG) 70L else 120L
        return containerOverhead + perFrame * plan.animationFrames
    }

    /**
     * Streams the animation directly into [out] without holding the whole file in memory.
     * Returns false if cancelled before completion.
     */
    fun exportToStream(
        req: ExportRequest,
        out: OutputStream,
        isCancelled: () -> Boolean,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Boolean {
        val plan = planExport(req.payload.size, req.frameBytes, req.gridCodes, req.cycles)
        if (req.format == ExportFormat.ZIP && plan.animationFrames > ZIP_MAX_FRAMES) {
            throw IllegalStateException("ZIP frame limit exceeded: ${plan.animationFrames}")
        }
        val next = frameSource(req)
        if (req.format == ExportFormat.APNG) {
            var encoder: ApngEncoder? = null
            for (frame in 0 until plan.animationFrames) {
                if (isCancelled()) return false
                val raster = next()
                if (encoder == null) {
                    encoder = ApngEncoder(out, raster.width, raster.height, req.scale, req.fps, plan.animationFrames)
                }
                encoder.addFrame(raster.pixels)
                onProgress(frame + 1, plan.animationFrames)
            }
            encoder?.finish()
            return true
        } else {
            val zip = ZipStoreWriter(out)
            val digits = plan.animationFrames.toString().length.coerceAtLeast(4)
            for (frame in 0 until plan.animationFrames) {
                if (isCancelled()) return false
                val raster = next()
                val png = BilevelPng.encodeBilevelPng(raster.width, raster.height, raster.pixels, req.scale)
                val name = "frame-${(frame + 1).toString().padStart(digits, '0')}.png"
                zip.addEntry(name, png)
                onProgress(frame + 1, plan.animationFrames)
            }
            zip.addEntry("frames-per-second.txt", "${req.fps}\n".toByteArray(StandardCharsets.UTF_8))
            zip.finish()
            return true
        }
    }
}
