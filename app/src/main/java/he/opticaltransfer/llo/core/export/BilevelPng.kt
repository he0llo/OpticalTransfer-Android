package he.opticaltransfer.llo.core.export

import he.opticaltransfer.llo.core.qr.QrRasterizer
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

object BilevelPng {
    val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val PLTE_BILEVEL = byteArrayOf(0, 0, 0, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())

    private val CRC_TABLE: IntArray = IntArray(256) { n ->
        var c = n
        repeat(8) {
            c = if ((c and 1) != 0) 0xEDB88320.toInt() xor (c ushr 1) else c ushr 1
        }
        c
    }

    fun crc32(vararg parts: ByteArray): UInt {
        var c = 0xFFFFFFFF.toInt()
        for (bytes in parts) {
            for (b in bytes) {
                c = CRC_TABLE[(c xor (b.toInt() and 0xFF)) and 0xFF] xor (c ushr 8)
            }
        }
        return (c xor 0xFFFFFFFF.toInt()).toUInt()
    }

    fun pngChunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArray(12 + data.size)
        writeU32BE(out, 0, data.size)
        for (i in 0 until 4) out[4 + i] = type[i].code.toByte()
        System.arraycopy(data, 0, out, 8, data.size)
        val crc = crc32(out.copyOfRange(4, 8 + data.size))
        writeU32BE(out, 8 + data.size, crc.toInt())
        return out
    }

    /** 1-bit palette PNG IHDR (color type 3) for FFmpeg APNG compatibility. */
    fun bilevelIhdr(width: Int, height: Int): ByteArray {
        val data = ByteArray(13)
        writeU32BE(data, 0, width)
        writeU32BE(data, 4, height)
        data[8] = 1 // bit depth
        data[9] = 3 // color type: palette
        return data
    }

    fun packBilevelScanlines(width: Int, height: Int, pixels: IntArray, scale: Int): ByteArray {
        require(scale >= 1) { "scale must be >= 1" }
        val rowBytes = 1 + (width * scale + 7) / 8
        val out = ByteArray(rowBytes * height * scale)
        val padBits = (width * scale) % 8
        val lastByteMask = if (padBits == 0) 0xFF else (0xFF shl (8 - padBits)) and 0xFF
        for (y in 0 until height) {
            val rowStart = y * scale * rowBytes
            out.fill(0xFF.toByte(), rowStart + 1, rowStart + rowBytes)
            val src = y * width
            for (x in 0 until width) {
                if (pixels[src + x] == QrRasterizer.WHITE_ARGB) continue
                val startBit = x * scale
                val endBit = startBit + scale
                for (bit in startBit until endBit) {
                    val byteIdx = rowStart + 1 + (bit ushr 3)
                    val mask = (0x80 ushr (bit and 7))
                    out[byteIdx] = (out[byteIdx].toInt() and mask.inv()).toByte()
                }
            }
            if (padBits != 0) {
                val lastIdx = rowStart + rowBytes - 1
                out[lastIdx] = (out[lastIdx].toInt() and lastByteMask).toByte()
            }
            for (dy in 1 until scale) {
                System.arraycopy(out, rowStart, out, rowStart + dy * rowBytes, rowBytes)
            }
        }
        return out
    }

    fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        val bos = ByteArrayOutputStream(data.size / 2 + 64)
        val buf = ByteArray(8192)
        try {
            deflater.setInput(data)
            deflater.finish()
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                bos.write(buf, 0, count)
            }
        } finally {
            deflater.end()
        }
        return bos.toByteArray()
    }

    fun encodeBilevelPng(width: Int, height: Int, pixels: IntArray, scale: Int): ByteArray {
        val compressed = deflate(packBilevelScanlines(width, height, pixels, scale))
        val ihdr = pngChunk("IHDR", bilevelIhdr(width * scale, height * scale))
        val plte = pngChunk("PLTE", PLTE_BILEVEL)
        val idat = pngChunk("IDAT", compressed)
        val iend = pngChunk("IEND", ByteArray(0))
        val bos = ByteArrayOutputStream(PNG_SIGNATURE.size + ihdr.size + plte.size + idat.size + iend.size)
        bos.write(PNG_SIGNATURE)
        bos.write(ihdr)
        bos.write(plte)
        bos.write(idat)
        bos.write(iend)
        return bos.toByteArray()
    }

    internal fun writeU32BE(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value ushr 24).toByte()
        out[offset + 1] = (value ushr 16).toByte()
        out[offset + 2] = (value ushr 8).toByte()
        out[offset + 3] = value.toByte()
    }

    internal fun writeU16BE(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value ushr 8).toByte()
        out[offset + 1] = value.toByte()
    }
}
