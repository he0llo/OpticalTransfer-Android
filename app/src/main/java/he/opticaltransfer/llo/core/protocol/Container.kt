package he.opticaltransfer.llo.core.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

enum class CompressionMode {
    NONE,
    GZIP,
}

data class PackedOpticalFile(
    val container: ByteArray,
    val compression: CompressionMode,
    val originalSize: Int,
    val transmittedSize: Int,
)

data class OpticalFile(
    val name: String,
    val type: String,
    val bytes: ByteArray,
    val sha256: ByteArray,
    val compression: CompressionMode,
    val transmittedSize: Int,
)

object Container {
    const val MAX_FILE_BYTES = 64 * 1024 * 1024
    const val MAX_FILE_LABEL = "64 MB"
    const val FILE_HEADER_LEN = 49
    private val FILE_MAGIC = byteArrayOf(0x44, 0x43, 0x46, 0x32) // DCF2

    private val PRECOMPRESSED_TYPES = setOf(
        "application/gzip",
        "application/java-archive",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/x-brotli",
        "application/x-bzip",
        "application/x-bzip2",
        "application/x-gzip",
        "application/x-lzma",
        "application/x-rar-compressed",
        "application/x-xz",
        "application/x-zip-compressed",
        "application/zip",
        "application/zstd",
    )

    private val COMPRESSIBLE_IMAGES =
        Regex("^image/(bmp|x-ms-bmp|svg\\+xml|tiff|x-icon|vnd\\.microsoft\\.icon)$")
    private val COMPRESSIBLE_AUDIO =
        Regex("^audio/(wav|x-wav|wave|vnd\\.wave|aiff|x-aiff|basic|l16)$")
    private val PATH_SPLIT = Regex("[\\\\/]")
    private val CONTROL_CHARS = Regex("[\\u0000-\\u001f\\u007f]")

    fun safeFileName(name: String): String {
        val base = name.split(PATH_SPLIT).lastOrNull() ?: ""
        val cleaned = base.replace(CONTROL_CHARS, "").trim()
        return if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") "transfer.bin" else cleaned
    }

    fun isPrecompressedType(type: String): Boolean {
        val media = type.substringBefore(';').trim().lowercase()
        if (media.startsWith("video/")) return true
        if (media.startsWith("image/")) return !COMPRESSIBLE_IMAGES.matches(media)
        if (media.startsWith("audio/")) return !COMPRESSIBLE_AUDIO.matches(media)
        if (media.startsWith("application/vnd.openxmlformats-officedocument.")) return true
        if (media.startsWith("application/vnd.oasis.opendocument.")) return true
        if (media.endsWith("+zip")) return true
        return media in PRECOMPRESSED_TYPES
    }

    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun sha256Hex(hash: ByteArray): String = buildString(hash.size * 2) {
        for (b in hash) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream(minOf(bytes.size, 64 * 1024))
        GZIPOutputStream(bos).use { it.write(bytes) }
        return bos.toByteArray()
    }

    private fun gunzipBounded(bytes: ByteArray, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        val buf = ByteArray(16 * 1024)
        var total = 0
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gis ->
            while (true) {
                val read = gis.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw OpticalError(OpticalErrorCode.INFLATE_OVERFLOW)
                }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }

    fun packFile(name: String, type: String, bytes: ByteArray): PackedOpticalFile {
        if (bytes.isEmpty()) throw OpticalError(OpticalErrorCode.FILE_EMPTY)
        if (bytes.size > MAX_FILE_BYTES) {
            throw OpticalError(OpticalErrorCode.FILE_OVER_LIMIT, MAX_FILE_LABEL)
        }

        val nameBytes = safeFileName(name).toByteArray(StandardCharsets.UTF_8)
        val typeBytes = (type.ifEmpty { "application/octet-stream" }).toByteArray(StandardCharsets.UTF_8)
        if (nameBytes.size > 0xFFFF || typeBytes.size > 0xFFFF) {
            throw OpticalError(OpticalErrorCode.FILE_NAME_TOO_LONG)
        }

        val digest = sha256(bytes)
        val tryGzip = bytes.size >= 768 && !isPrecompressedType(type)
        val compressed = if (tryGzip) gzip(bytes) else null
        val useGzip = compressed != null && compressed.size + 64 < bytes.size
        val transmitted = if (useGzip) compressed else bytes
        val compression = if (useGzip) CompressionMode.GZIP else CompressionMode.NONE

        val out = ByteArray(FILE_HEADER_LEN + nameBytes.size + typeBytes.size + transmitted.size)
        System.arraycopy(FILE_MAGIC, 0, out, 0, 4)
        out[4] = if (useGzip) 1 else 0
        Protocol.writeU16LE(out, 5, nameBytes.size)
        Protocol.writeU16LE(out, 7, typeBytes.size)
        Protocol.writeU32LE(out, 9, bytes.size.toLong())
        Protocol.writeU32LE(out, 13, transmitted.size.toLong())
        System.arraycopy(digest, 0, out, 17, 32)
        System.arraycopy(nameBytes, 0, out, FILE_HEADER_LEN, nameBytes.size)
        System.arraycopy(typeBytes, 0, out, FILE_HEADER_LEN + nameBytes.size, typeBytes.size)
        System.arraycopy(
            transmitted,
            0,
            out,
            FILE_HEADER_LEN + nameBytes.size + typeBytes.size,
            transmitted.size,
        )
        return PackedOpticalFile(
            container = out,
            compression = compression,
            originalSize = bytes.size,
            transmittedSize = transmitted.size,
        )
    }

    fun unpackFile(container: ByteArray): OpticalFile {
        if (container.size < FILE_HEADER_LEN) {
            throw OpticalError(OpticalErrorCode.CONTAINER_TRUNCATED)
        }
        for (i in FILE_MAGIC.indices) {
            if (container[i] != FILE_MAGIC[i]) {
                throw OpticalError(OpticalErrorCode.CONTAINER_BAD_MAGIC)
            }
        }
        val compressionByte = container[4].toInt() and 0xFF
        if (compressionByte > 1) {
            throw OpticalError(OpticalErrorCode.CONTAINER_BAD_COMPRESSION)
        }
        val compression = if (compressionByte == 1) CompressionMode.GZIP else CompressionMode.NONE
        val nameLength = Protocol.readU16LE(container, 5)
        val typeLength = Protocol.readU16LE(container, 7)
        val fileLength = Protocol.readU32LE(container, 9)
        val transmittedLength = Protocol.readU32LE(container, 13)
        val dataOffset = FILE_HEADER_LEN + nameLength + typeLength
        if (
            fileLength <= 0L ||
            fileLength > MAX_FILE_BYTES.toLong() ||
            transmittedLength <= 0L ||
            transmittedLength > MAX_FILE_BYTES.toLong() ||
            dataOffset.toLong() + transmittedLength != container.size.toLong()
        ) {
            throw OpticalError(OpticalErrorCode.CONTAINER_LENGTH_MISMATCH)
        }

        val transmitted = container.copyOfRange(dataOffset, container.size)
        if (compression == CompressionMode.GZIP) {
            if (transmitted.size < 18) {
                throw OpticalError(OpticalErrorCode.GZIP_INCOMPLETE)
            }
            val trailerSize = Protocol.readU32LE(transmitted, transmitted.size - 4)
            if (trailerSize != fileLength) {
                throw OpticalError(OpticalErrorCode.GZIP_LENGTH_MISMATCH)
            }
        }

        val bytes = if (compression == CompressionMode.GZIP) {
            gunzipBounded(transmitted, fileLength.toInt())
        } else {
            transmitted
        }
        if (bytes.size.toLong() != fileLength) {
            throw OpticalError(OpticalErrorCode.DECOMPRESSED_LENGTH_MISMATCH)
        }

        val rawName = String(container, FILE_HEADER_LEN, nameLength, StandardCharsets.UTF_8)
        val rawType = String(container, FILE_HEADER_LEN + nameLength, typeLength, StandardCharsets.UTF_8)
        return OpticalFile(
            name = safeFileName(rawName),
            type = rawType.ifEmpty { "application/octet-stream" },
            bytes = bytes,
            sha256 = container.copyOfRange(17, 49),
            compression = compression,
            transmittedSize = transmittedLength.toInt(),
        )
    }

    fun verifyFile(file: OpticalFile): Boolean {
        val actual = sha256(file.bytes)
        return MessageDigest.isEqual(actual, file.sha256)
    }
}
