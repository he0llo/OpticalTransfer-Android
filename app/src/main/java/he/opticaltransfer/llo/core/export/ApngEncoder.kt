package he.opticaltransfer.llo.core.export

import java.io.OutputStream

class ApngEncoder(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
    private val scale: Int,
    private val fps: Int,
    private val frameCount: Int,
) {
    private var sequence = 0
    private var framesAdded = 0
    private var finished = false

    init {
        require(fps in 1..0xFFFF) { "fps must be in 1..65535, got $fps" }
        require(frameCount >= 1) { "frameCount must be >= 1, got $frameCount" }
        val actl = ByteArray(8)
        BilevelPng.writeU32BE(actl, 0, frameCount)
        // num_plays = 0 loops forever
        out.write(BilevelPng.PNG_SIGNATURE)
        out.write(BilevelPng.pngChunk("IHDR", BilevelPng.bilevelIhdr(width * scale, height * scale)))
        out.write(BilevelPng.pngChunk("PLTE", BilevelPng.PLTE_BILEVEL))
        out.write(BilevelPng.pngChunk("acTL", actl))
    }

    private fun fctlChunk(): ByteArray {
        val data = ByteArray(26)
        BilevelPng.writeU32BE(data, 0, sequence++)
        BilevelPng.writeU32BE(data, 4, width * scale)
        BilevelPng.writeU32BE(data, 8, height * scale)
        BilevelPng.writeU16BE(data, 20, 1)
        BilevelPng.writeU16BE(data, 22, fps)
        return BilevelPng.pngChunk("fcTL", data)
    }

    fun addFrame(pixels: IntArray) {
        check(!finished) { "addFrame after finish()" }
        check(framesAdded < frameCount) { "more frames than declared in acTL ($frameCount)" }
        val compressed = BilevelPng.deflate(BilevelPng.packBilevelScanlines(width, height, pixels, scale))
        out.write(fctlChunk())
        if (framesAdded == 0) {
            out.write(BilevelPng.pngChunk("IDAT", compressed))
        } else {
            val data = ByteArray(4 + compressed.size)
            BilevelPng.writeU32BE(data, 0, sequence++)
            System.arraycopy(compressed, 0, data, 4, compressed.size)
            out.write(BilevelPng.pngChunk("fdAT", data))
        }
        framesAdded++
    }

    fun finish() {
        check(!finished) { "finish() called twice" }
        check(framesAdded == frameCount) { "acTL declared $frameCount frames, got $framesAdded" }
        finished = true
        out.write(BilevelPng.pngChunk("IEND", ByteArray(0)))
        out.flush()
    }
}
