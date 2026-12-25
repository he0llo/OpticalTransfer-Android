package he.opticaltransfer.llo.core.protocol

object Protocol {
    const val HEADER_LEN = 22
    const val MAGIC0 = 0xD1
    const val MAGIC1 = 0xC3
    const val WIRE_VERSION = 3
    const val CRITICAL_FLAGS = 0x0F
    const val FLAG_ENCRYPTED = 0x01
    const val SUPPORTED_FLAGS = 0x00

    private val LEGACY_MAGIC1 = mapOf(
        0x0C to 1,
        0x0D to 2,
    )

    fun packFrame(h: FrameHeader, block: ByteArray): ByteArray {
        val out = ByteArray(HEADER_LEN + block.size)
        out[0] = MAGIC0.toByte()
        out[1] = MAGIC1.toByte()
        out[2] = WIRE_VERSION.toByte()
        out[3] = (h.flags and 0xFF).toByte()
        writeU16LE(out, 4, h.sessionId)
        writeU32LE(out, 6, h.seq)
        writeU16LE(out, 10, h.k)
        writeU16LE(out, 12, h.blockLen)
        writeU32LE(out, 14, h.totalLen)
        writeU32LE(out, 18, h.payloadFnv.toLong() and 0xFFFFFFFFL)
        System.arraycopy(block, 0, out, HEADER_LEN, block.size)
        return out
    }

    fun classifyFrame(bytes: ByteArray): FrameVerdict {
        if (bytes.size < 4 || (bytes[0].toInt() and 0xFF) != MAGIC0) {
            return FrameVerdict.Foreign
        }
        val magic1 = bytes[1].toInt() and 0xFF
        if (magic1 != MAGIC1) {
            val legacy = LEGACY_MAGIC1[magic1]
            return if (legacy != null) FrameVerdict.OlderSender(legacy) else FrameVerdict.Foreign
        }

        val version = bytes[2].toInt() and 0xFF
        if (version == 0) return FrameVerdict.Malformed
        if (version != WIRE_VERSION) {
            return if (version > WIRE_VERSION) {
                FrameVerdict.NewerSender(version)
            } else {
                FrameVerdict.OlderSender(version)
            }
        }

        val flags = bytes[3].toInt() and 0xFF
        val unknownCritical = flags and CRITICAL_FLAGS and SUPPORTED_FLAGS.inv()
        if (unknownCritical != 0) {
            return FrameVerdict.UnsupportedFlags(unknownCritical)
        }

        if (bytes.size <= HEADER_LEN) return FrameVerdict.Malformed
        val k = readU16LE(bytes, 10)
        val blockLen = readU16LE(bytes, 12)
        val totalLen = readU32LE(bytes, 14)
        if (k == 0 || blockLen == 0 || totalLen == 0L) return FrameVerdict.Malformed
        if (bytes.size != HEADER_LEN + blockLen) return FrameVerdict.Malformed
        return FrameVerdict.Ok
    }

    fun frameVerdictMessage(verdict: FrameVerdict): String? = when (verdict) {
        is FrameVerdict.OlderSender ->
            "That screen is sending an older Decimen format (v${verdict.version}). Update the sending device."
        is FrameVerdict.NewerSender ->
            "That screen is sending a newer Decimen format (v${verdict.version}). Update this app to receive it."
        is FrameVerdict.UnsupportedFlags ->
            "That stream uses a Decimen feature this version cannot read. Update this app to receive it."
        else -> null
    }

    fun parseFrame(bytes: ByteArray): ParsedFrame? {
        if (classifyFrame(bytes) != FrameVerdict.Ok) return null
        val header = FrameHeader(
            sessionId = readU16LE(bytes, 4),
            seq = readU32LE(bytes, 6),
            k = readU16LE(bytes, 10),
            blockLen = readU16LE(bytes, 12),
            totalLen = readU32LE(bytes, 14),
            payloadFnv = readU32LE(bytes, 18).toUInt(),
            flags = bytes[3].toInt() and 0xFF,
        )
        return ParsedFrame(header, bytes.copyOfRange(HEADER_LEN, bytes.size))
    }

    fun streamIdentity(h: FrameHeader): String {
        val critical = h.flags and CRITICAL_FLAGS
        return "${h.sessionId}:${h.k}:${h.blockLen}:${h.totalLen}:${h.payloadFnv}:$critical"
    }

    fun fnv1a(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): UInt {
        var h = 0x811c9dc5u
        val end = offset + length
        for (i in offset until end) {
            h = h xor (bytes[i].toInt() and 0xFF).toUInt()
            h *= 0x01000193u
        }
        return h
    }

    /** Deterministic splitmix32 PRNG — exact integer ops matching upstream JS. */
    fun splitmix32(seed: Int): () -> UInt {
        var s = seed
        return {
            s += 0x9e3779b9.toInt()
            var t = s xor (s ushr 16)
            t *= 0x21f0aaad.toInt()
            t = t xor (t ushr 15)
            t *= 0x735a2d97.toInt()
            t = t xor (t ushr 15)
            t.toUInt()
        }
    }

    internal fun readU16LE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

    internal fun writeU16LE(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value and 0xFF).toByte()
        out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    internal fun readU32LE(bytes: ByteArray, offset: Int): Long {
        return (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
    }

    internal fun writeU32LE(out: ByteArray, offset: Int, value: Long) {
        out[offset] = (value and 0xFFL).toByte()
        out[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
        out[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
        out[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
    }
}

data class FrameHeader(
    val sessionId: Int,
    val seq: Long,
    val k: Int,
    val blockLen: Int,
    val totalLen: Long,
    val payloadFnv: UInt,
    val flags: Int,
)

sealed interface FrameVerdict {
    data object Ok : FrameVerdict
    data object Foreign : FrameVerdict
    data class OlderSender(val version: Int) : FrameVerdict
    data class NewerSender(val version: Int) : FrameVerdict
    data class UnsupportedFlags(val flags: Int) : FrameVerdict
    data object Malformed : FrameVerdict
}

data class ParsedFrame(
    val header: FrameHeader,
    val block: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedFrame) return false
        return header == other.header && block.contentEquals(other.block)
    }

    override fun hashCode(): Int = 31 * header.hashCode() + block.contentHashCode()
}
