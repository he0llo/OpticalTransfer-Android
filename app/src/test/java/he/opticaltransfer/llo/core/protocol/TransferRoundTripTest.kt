package he.opticaltransfer.llo.core.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferRoundTripTest {

    private fun noise(length: Int, seed: Int): ByteArray {
        val rnd = Protocol.splitmix32(seed)
        return ByteArray(length) { (rnd() and 0xFFu).toByte() }
    }

    @Test
    fun full300KbFileSurvivesContainerFountainWireUnder15PercentLoss() {
        val frameBytes = 2953
        val blockLen = FrameCapacity.blockLength(frameBytes)
        val source = noise(300_000, 0x5EED)
        val packed = Container.packFile("payload.bin", "application/octet-stream", source)
        val encoder = LTEncoder(packed.container, blockLen, 0xBEEF)
        val payloadFnv = Protocol.fnv1a(packed.container)
        assertTrue("Expected multi-block payload", encoder.k > 100)

        fun dropped(seq: Long): Boolean {
            val h = ((seq.toUInt()) * 2654435761u) % 100u
            return h < 15u
        }

        var decoder: LTDecoder? = null
        var fed = 0
        var seq = 0L
        while (decoder == null || !decoder.isComplete) {
            assertTrue("Decoder did not complete", seq < 10_000L)
            val frame = Protocol.packFrame(
                FrameHeader(
                    sessionId = 0xBEEF,
                    seq = seq,
                    k = encoder.k,
                    blockLen = blockLen,
                    totalLen = packed.container.size.toLong(),
                    payloadFnv = payloadFnv,
                    flags = 0,
                ),
                encoder.encode(seq),
            )
            assertEquals(frameBytes, frame.size)
            if (!dropped(seq)) {
                val parsed = Protocol.parseFrame(frame)
                assertNotNull("Sender emitted rejected frame at seq $seq", parsed)
                val h = parsed!!.header
                if (decoder == null) {
                    decoder = LTDecoder(h.k, h.blockLen, h.sessionId, h.totalLen.toInt())
                }
                decoder.addFrame(h.seq, parsed.block)
                fed++
            }
            seq++
        }

        val container = decoder.assemble()
        assertNotNull(container)
        assertEquals(payloadFnv, Protocol.fnv1a(container!!))
        val file = Container.unpackFile(container)
        assertTrue(Container.verifyFile(file))
        assertEquals("payload.bin", file.name)
        assertArrayEquals(source, file.bytes)
        assertTrue("Overhead too high: ${fed.toDouble() / encoder.k}", fed.toDouble() / encoder.k < 1.3)
    }
}
