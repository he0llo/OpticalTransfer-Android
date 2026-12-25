package he.opticaltransfer.llo.core.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.charset.StandardCharsets

class ProtocolTest {

    @Test
    fun canonicalFrameHeaderMatchesGoldenVector() {
        val frame = Protocol.packFrame(
            FrameHeader(
                sessionId = 0xBEEF,
                seq = 0x01020304L,
                k = 0x0111,
                blockLen = 6,
                totalLen = 0x00FEDCBAL,
                payloadFnv = 0x89ABCDEFu,
                flags = 0,
            ),
            byteArrayOf(1, 2, 3, 4, 5, 6),
        )
        val hex = frame.joinToString(" ") { "%02x".format(it.toInt() and 0xFF) }
        assertEquals(
            "d1 c3 03 00 ef be 04 03 02 01 11 01 06 00 ba dc fe 00 ef cd ab 89 01 02 03 04 05 06",
            hex,
        )
        assertEquals(Protocol.HEADER_LEN + 6, frame.size)

        val parsed = Protocol.parseFrame(frame)
        assertNotNull(parsed)
        assertEquals(0xBEEF, parsed!!.header.sessionId)
        assertEquals(0x01020304L, parsed.header.seq)
        assertEquals(0x0111, parsed.header.k)
        assertEquals(6, parsed.header.blockLen)
        assertEquals(0x00FEDCBAL, parsed.header.totalLen)
        assertEquals(0x89ABCDEFu, parsed.header.payloadFnv)
        assertEquals(0, parsed.header.flags)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), parsed.block)
    }

    private fun goodFrame(): ByteArray = Protocol.packFrame(
        FrameHeader(sessionId = 1, seq = 2, k = 3, blockLen = 4, totalLen = 10, payloadFnv = 0u, flags = 0),
        byteArrayOf(9, 9, 9, 9),
    )

    private fun withByte(offset: Int, value: Int): ByteArray = goodFrame().also { it[offset] = value.toByte() }

    @Test
    fun legacyMagicNamesOlderSender() {
        assertEquals(FrameVerdict.OlderSender(1), Protocol.classifyFrame(withByte(1, 0x0C)))
        assertEquals(FrameVerdict.OlderSender(2), Protocol.classifyFrame(withByte(1, 0x0D)))
        assertTrue(Protocol.frameVerdictMessage(FrameVerdict.OlderSender(2))!!.contains("older Decimen format"))
    }

    @Test
    fun newerAndOlderVersionedSendersSpeak() {
        val newer = Protocol.classifyFrame(withByte(2, Protocol.WIRE_VERSION + 1))
        assertEquals(FrameVerdict.NewerSender(4), newer)
        assertNull(Protocol.parseFrame(withByte(2, Protocol.WIRE_VERSION + 1)))

        val older = Protocol.classifyFrame(withByte(2, Protocol.WIRE_VERSION - 1))
        assertEquals(FrameVerdict.OlderSender(2), older)
        assertTrue(Protocol.frameVerdictMessage(older)!!.contains("Update the sending device"))
    }

    @Test
    fun versionZeroIsMalformedAndSilent() {
        val frame = withByte(2, 0)
        assertEquals(FrameVerdict.Malformed, Protocol.classifyFrame(frame))
        assertNull(Protocol.parseFrame(frame))
        assertNull(Protocol.frameVerdictMessage(FrameVerdict.Malformed))
    }

    @Test
    fun criticalFlagsRejectedWhileIgnorableFlagsPassThrough() {
        val enc = withByte(3, Protocol.FLAG_ENCRYPTED)
        assertEquals(FrameVerdict.UnsupportedFlags(Protocol.FLAG_ENCRYPTED), Protocol.classifyFrame(enc))
        assertNull(Protocol.parseFrame(enc))

        var bit = 1
        while (bit <= 0xFF) {
            if ((bit and Protocol.CRITICAL_FLAGS) == 0) {
                val frame = withByte(3, bit)
                assertEquals(FrameVerdict.Ok, Protocol.classifyFrame(frame))
                assertEquals(bit, Protocol.parseFrame(frame)!!.header.flags)
            }
            bit = bit shl 1
        }

        // Mixed flags byte reports only critical offending bits
        assertEquals(
            FrameVerdict.UnsupportedFlags(Protocol.FLAG_ENCRYPTED),
            Protocol.classifyFrame(withByte(3, 0x10 or Protocol.FLAG_ENCRYPTED)),
        )
    }

    @Test
    fun loneMagic0DoesNotTriggerVersionAdvice() {
        val legacy = setOf(0x0C, 0x0D)
        val magic1 = goodFrame()[1].toInt() and 0xFF
        for (b1 in 0..0xFF) {
            if (b1 == magic1 || b1 in legacy) continue
            val verdict = Protocol.classifyFrame(withByte(1, b1))
            assertEquals("byte1=0x${b1.toString(16)}", FrameVerdict.Foreign, verdict)
            assertNull(Protocol.frameVerdictMessage(verdict))
        }
        assertEquals(FrameVerdict.Foreign, Protocol.classifyFrame(withByte(0, 0xD2)))
        assertEquals(FrameVerdict.Foreign, Protocol.classifyFrame(byteArrayOf(0xD1.toByte(), 0xC3.toByte())))
    }

    @Test
    fun streamIdentityTracksCriticalFieldsOnlyAndAvoidsCollisions() {
        val base = FrameHeader(7, 0, 100, 2933, 293_300, 0xDEADBEEFu, 0)
        val id = Protocol.streamIdentity(base)
        assertEquals(id, Protocol.streamIdentity(base.copy(seq = 9999)))
        assertEquals(id, Protocol.streamIdentity(base.copy(flags = 0x10)))
        assertEquals(id, Protocol.streamIdentity(base.copy(flags = 0xF0)))
        assertNotEquals(id, Protocol.streamIdentity(base.copy(sessionId = 8)))
        assertNotEquals(id, Protocol.streamIdentity(base.copy(k = 101)))
        assertNotEquals(id, Protocol.streamIdentity(base.copy(blockLen = 2934)))
        assertNotEquals(id, Protocol.streamIdentity(base.copy(totalLen = 293_301)))
        assertNotEquals(id, Protocol.streamIdentity(base.copy(payloadFnv = 0xDEADBEE0u)))
        assertNotEquals(id, Protocol.streamIdentity(base.copy(flags = 0x01)))

        val a = FrameHeader(1, 0, 1, 23, 4, 5u, 0)
        val b = FrameHeader(1, 0, 12, 3, 4, 5u, 0)
        assertNotEquals(Protocol.streamIdentity(a), Protocol.streamIdentity(b))
    }

    @Test
    fun containerRoundTripsWithAndWithoutGzipAndVerifiesSha256() {
        val tiny = byteArrayOf(0, 1, 2, 127, 128.toByte(), 254.toByte(), 255.toByte())
        val packedTiny = Container.packFile("résumé.bin", "application/octet-stream", tiny)
        assertEquals(CompressionMode.NONE, packedTiny.compression)
        val recoveredTiny = Container.unpackFile(packedTiny.container)
        assertEquals("résumé.bin", recoveredTiny.name)
        assertArrayEquals(tiny, recoveredTiny.bytes)
        assertTrue(Container.verifyFile(recoveredTiny))

        recoveredTiny.bytes[0] = (recoveredTiny.bytes[0].toInt() xor 0xFF).toByte()
        assertFalse(Container.verifyFile(recoveredTiny))

        val text = "decimen optical transfer\n".repeat(4_000).toByteArray(StandardCharsets.UTF_8)
        val packedText = Container.packFile("notes.txt", "text/plain", text)
        assertEquals(CompressionMode.GZIP, packedText.compression)
        assertTrue(packedText.transmittedSize < text.size / 10)
        val recoveredText = Container.unpackFile(packedText.container)
        assertEquals(CompressionMode.GZIP, recoveredText.compression)
        assertArrayEquals(text, recoveredText.bytes)
        assertTrue(Container.verifyFile(recoveredText))
    }

    @Test
    fun containerRejectsGzipLengthMismatchAndSanitizesNames() {
        val text = "bounded output\n".repeat(1_000).toByteArray(StandardCharsets.UTF_8)
        val packed = Container.packFile("bounded.txt", "text/plain", text)
        val tampered = packed.container.copyOf()
        Protocol.writeU32LE(tampered, 9, (text.size + 1).toLong())
        try {
            Container.unpackFile(tampered)
            fail("Expected gzip length mismatch")
        } catch (e: OpticalError) {
            assertEquals(OpticalErrorCode.GZIP_LENGTH_MISMATCH, e.code)
        }

        val cases = listOf(
            "../../etc/passwd" to "passwd",
            "C:\\Windows\\System32\\drivers\\etc\\hosts" to "hosts",
            "évidence.pdf" to "évidence.pdf",
            ".." to "transfer.bin",
            "." to "transfer.bin",
            "/" to "transfer.bin",
            "   " to "transfer.bin",
            "\u0000\u0007" to "transfer.bin",
        )
        for ((sent, expected) in cases) {
            val p = Container.packFile(sent, "application/octet-stream", byteArrayOf(1, 2, 3))
            assertEquals(expected, Container.unpackFile(p.container).name)
        }
    }

    @Test
    fun precompressedTypeDetectionMatchesUpstream() {
        val skip = listOf(
            "image/jpeg", "image/png", "image/webp", "image/avif", "image/heic",
            "video/mp4", "video/quicktime", "audio/mpeg", "audio/flac",
            "application/zip", "application/gzip", "application/x-7z-compressed",
            "application/epub+zip",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.oasis.opendocument.spreadsheet",
            "IMAGE/JPEG", "image/jpeg; charset=binary",
        )
        skip.forEach { assertTrue("$it should skip gzip", Container.isPrecompressedType(it)) }

        val compress = listOf(
            "text/plain", "text/csv", "application/json", "application/pdf",
            "application/wasm", "application/octet-stream", Snippet.SNIPPET_MEDIA_TYPE,
            "image/svg+xml", "image/bmp", "image/tiff", "image/x-icon",
            "audio/wav", "audio/x-aiff", "",
        )
        compress.forEach { assertFalse("$it should try gzip", Container.isPrecompressedType(it)) }
    }

    @Test
    fun snippetRoundTripAndValidation() {
        val packed = Snippet.packSnippet("Hello 光传 🚀")
        val file = Container.unpackFile(packed.container)
        assertTrue(Snippet.isSnippet(file))
        assertTrue(Container.verifyFile(file))
        assertEquals("Hello 光传 🚀", Snippet.snippetText(file))
    }
}
