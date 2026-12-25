package he.opticaltransfer.llo.core.qr

import io.nayuki.qrcodegen.QrCode
import io.nayuki.qrcodegen.QrSegment

enum class EccLevel(val label: String, val nayuki: QrCode.Ecc) {
    L("L", QrCode.Ecc.LOW),
    M("M", QrCode.Ecc.MEDIUM),
    Q("Q", QrCode.Ecc.QUARTILE),
    H("H", QrCode.Ecc.HIGH),
}

data class QrMatrix(
    val version: Int,
    val moduleCount: Int,
    val modules: BooleanArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QrMatrix) return false
        return version == other.version && moduleCount == other.moduleCount && modules.contentEquals(other.modules)
    }

    override fun hashCode(): Int =
        31 * (31 * version + moduleCount) + modules.contentHashCode()
}

object QrFrameEncoder {
    const val QUIET_ZONE_MODULES = 4
    const val PINNED_MASK_PATTERN = 4

    /**
     * Encode raw binary frame bytes as a QR matrix using pure byte mode (no ECI).
     * Never convert frame bytes to a String.
     */
    fun encodeFrame(
        bytes: ByteArray,
        ecc: EccLevel = EccLevel.L,
        lockedVersion: Int? = null,
    ): QrMatrix {
        val seg = QrSegment.makeBytes(bytes)
        val minVersion = lockedVersion ?: QrCode.MIN_VERSION
        val maxVersion = lockedVersion ?: QrCode.MAX_VERSION
        val qr = QrCode.encodeSegments(
            listOf(seg),
            ecc.nayuki,
            minVersion,
            maxVersion,
            PINNED_MASK_PATTERN,
            false,
        )
        val size = qr.size
        val modules = BooleanArray(size * size)
        var idx = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                modules[idx++] = qr.getModule(x, y)
            }
        }
        return QrMatrix(version = qr.version, moduleCount = size, modules = modules)
    }
}
