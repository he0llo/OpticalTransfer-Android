package he.opticaltransfer.llo.core.export

import he.opticaltransfer.llo.core.protocol.Protocol
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Calendar

class ZipStoreWriter(
    private val out: OutputStream,
    modifiedMillis: Long = System.currentTimeMillis(),
) {
    private val centralRecords = ArrayList<ByteArray>()
    private var offset = 0L
    private val dosTime: Int
    private val dosDate: Int

    init {
        val cal = Calendar.getInstance().apply { timeInMillis = modifiedMillis }
        val year = cal.get(Calendar.YEAR).coerceAtLeast(1980)
        dosTime = (cal.get(Calendar.HOUR_OF_DAY) shl 11) or
            (cal.get(Calendar.MINUTE) shl 5) or
            (cal.get(Calendar.SECOND) ushr 1)
        dosDate = ((year - 1980) shl 9) or
            ((cal.get(Calendar.MONTH) + 1) shl 5) or
            cal.get(Calendar.DAY_OF_MONTH)
    }

    fun addEntry(name: String, data: ByteArray) {
        check(centralRecords.size < 0xFFFF) { "ZIP entry count exceeds 65535" }
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        require(nameBytes.size <= 0xFFFF) { "entry name too long: $name" }
        val crc = BilevelPng.crc32(data).toLong() and 0xFFFFFFFFL

        val local = ByteArray(30 + nameBytes.size)
        Protocol.writeU32LE(local, 0, 0x04034B50L)
        Protocol.writeU16LE(local, 4, VERSION_NEEDED)
        Protocol.writeU16LE(local, 6, FLAG_UTF8_NAMES)
        Protocol.writeU16LE(local, 8, METHOD_STORE)
        Protocol.writeU16LE(local, 10, dosTime)
        Protocol.writeU16LE(local, 12, dosDate)
        Protocol.writeU32LE(local, 14, crc)
        Protocol.writeU32LE(local, 18, data.size.toLong())
        Protocol.writeU32LE(local, 22, data.size.toLong())
        Protocol.writeU16LE(local, 26, nameBytes.size)
        System.arraycopy(nameBytes, 0, local, 30, nameBytes.size)
        out.write(local)
        out.write(data)

        val record = ByteArray(46 + nameBytes.size)
        Protocol.writeU32LE(record, 0, 0x02014B50L)
        Protocol.writeU16LE(record, 4, VERSION_NEEDED)
        Protocol.writeU16LE(record, 6, VERSION_NEEDED)
        Protocol.writeU16LE(record, 8, FLAG_UTF8_NAMES)
        Protocol.writeU16LE(record, 10, METHOD_STORE)
        Protocol.writeU16LE(record, 12, dosTime)
        Protocol.writeU16LE(record, 14, dosDate)
        Protocol.writeU32LE(record, 16, crc)
        Protocol.writeU32LE(record, 20, data.size.toLong())
        Protocol.writeU32LE(record, 24, data.size.toLong())
        Protocol.writeU16LE(record, 26, nameBytes.size)
        Protocol.writeU32LE(record, 42, offset)
        System.arraycopy(nameBytes, 0, record, 46, nameBytes.size)
        centralRecords.add(record)

        offset += local.size + data.size
        check(offset <= 0xFFFFFFFFL) { "ZIP offsets exceed 4 GB" }
    }

    fun finish() {
        var centralSize = 0L
        for (record in centralRecords) {
            out.write(record)
            centralSize += record.size
        }
        check(offset + centralSize <= 0xFFFFFFFFL) { "ZIP offsets exceed 4 GB" }
        val eocd = ByteArray(22)
        Protocol.writeU32LE(eocd, 0, 0x06054B50L)
        Protocol.writeU16LE(eocd, 8, centralRecords.size)
        Protocol.writeU16LE(eocd, 10, centralRecords.size)
        Protocol.writeU32LE(eocd, 12, centralSize)
        Protocol.writeU32LE(eocd, 16, offset)
        out.write(eocd)
        out.flush()
    }

    companion object {
        private const val FLAG_UTF8_NAMES = 0x0800
        private const val METHOD_STORE = 0
        private const val VERSION_NEEDED = 20
    }
}
