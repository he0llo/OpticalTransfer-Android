package he.opticaltransfer.llo.core.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

class FountainTest {

    @Test
    fun dlogMatchesGoldenSpotValuesAndDigest() {
        val spots = listOf(
            1.0 to 0.0,
            1.5 to 0.4054651081081644,
            2.0 to 0.6931471805599453,
            2.718281828459045 to 1.0,
            10.0 to 2.3025850929940455,
            20.0 to 2.995732273553991,
            200.0 to 5.298317366548036,
            2000.0 to 7.600902459542082,
            2986.0 to 8.001689978099137,
            44000.0 to 10.691944912900398,
            131070.0 to 11.78348681061359,
        )
        for ((x, expected) in spots) {
            assertEquals("dlog($x)", expected, Fountain.dlog(x), 0.0)
        }

        val count = 65535 + (64 * 4096 - 64)
        val buf = ByteBuffer.allocate(count * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (k in 1..65535) buf.putDouble(Fountain.dlog(2.0 * k))
        for (i in 64 until 64 * 4096) buf.putDouble(Fountain.dlog(i / 64.0))
        val digest = Protocol.fnv1a(buf.array())
        assertEquals("0x27b0f3cc", "0x%08x".format(digest.toInt()))
    }

    @Test
    fun dlogCloseToMathLogWithinTwoUlps() {
        var worstUlp = 0.0
        for (k in 2..20000) {
            for (x in doubleArrayOf(k.toDouble(), k / 0.5)) {
                val ours = Fountain.dlog(x)
                val native = ln(x)
                val ulp = abs(ours - native) / (abs(native) * 2.0.pow(-52))
                if (ulp > worstUlp) worstUlp = ulp
            }
        }
        assertTrue("worstUlp=$worstUlp", worstUlp <= 2.0)
    }

    @Test
    fun solitonCdfMatchesGoldenFingerprints() {
        val golden = listOf(
            1 to "0x8c6a9878",
            2 to "0x2417b297",
            17 to "0x2ba41e3c",
            179 to "0xe8b6340a",
            716 to "0x28d31438",
            5000 to "0x357a4c9a",
            22000 to "0xfc512a92",
        )
        for ((k, expected) in golden) {
            val cdf = Fountain.solitonCdf(k)
            val buf = ByteBuffer.allocate(k * 8).order(ByteOrder.LITTLE_ENDIAN)
            for (v in cdf) buf.putDouble(v)
            val digest = Protocol.fnv1a(buf.array())
            assertEquals("k=$k", expected, "0x%08x".format(digest.toInt()))
        }
    }

    @Test
    fun frameIndicesMatchesGoldenSubsets() {
        val golden = mapOf(
            1 to listOf(intArrayOf(0), intArrayOf(0), intArrayOf(0), intArrayOf(0), intArrayOf(0)),
            2 to listOf(intArrayOf(1), intArrayOf(1), intArrayOf(1), intArrayOf(0), intArrayOf(1)),
            17 to listOf(
                intArrayOf(3, 14), intArrayOf(12, 0), intArrayOf(6, 8),
                intArrayOf(15, 16, 13), intArrayOf(11, 2, 16),
            ),
            179 to listOf(
                intArrayOf(27, 39), intArrayOf(30, 55), intArrayOf(155, 125),
                intArrayOf(28, 132, 88), intArrayOf(39, 75, 24),
            ),
            716 to listOf(
                intArrayOf(27, 397), intArrayOf(567, 592), intArrayOf(155, 304),
                intArrayOf(386, 311, 625), intArrayOf(39, 433, 382),
            ),
        )
        val seqs = longArrayOf(0, 1, 2, 41, 1000)
        for ((k, expectedList) in golden) {
            val cdf = Fountain.solitonCdf(k)
            seqs.forEachIndexed { i, seq ->
                assertArrayEquals("k=$k seq=$seq", expectedList[i], Fountain.frameIndices(k, cdf, 4242, seq))
            }
        }
    }

    private fun testPayload(byteLength: Int): ByteArray = ByteArray(byteLength) { i ->
        ((i * 37) + ((i ushr 8) * 11)).toByte()
    }

    @Test
    fun encodedCarouselStreamMatchesGoldenFingerprints() {
        val golden = listOf(
            Triple(1, 64, 1) to "k=1 fnv=0xf6a115c5",
            Triple(23, 64, 7) to "k=23 fnv=0x4a5d3eaa",
            Triple(179, 2933, 4242) to "k=179 fnv=0x54f78d05",
            Triple(716, 1445, 65535) to "k=716 fnv=0x75b73b85",
        )
        for ((params, expected) in golden) {
            val (k, blockLen, sessionId) = params
            val encoder = LTEncoder(testPayload(k * blockLen - 7), blockLen, sessionId)
            val stream = ByteArray(64 * blockLen)
            for (seq in 0 until 64) {
                val block = encoder.encode(seq.toLong())
                System.arraycopy(block, 0, stream, seq * blockLen, blockLen)
            }
            val actual = "k=${encoder.k} fnv=0x%08x".format(Protocol.fnv1a(stream).toInt())
            assertEquals(expected, actual)
        }
    }

    @Test
    fun redundantResweepTrackingAndLossyRecovery() {
        val blockLen = 64
        val payload = testPayload(23 * blockLen - 7)
        val encoder = LTEncoder(payload, blockLen, 77)
        val decoder = LTDecoder(encoder.k, blockLen, 77, payload.size)

        decoder.addFrame(0, encoder.encode(0))
        assertEquals(1, decoder.solvedCount)
        assertEquals(0, decoder.framesRedundant)

        val nextCycle = Fountain.cycleLength(encoder.k).toLong()
        decoder.addFrame(nextCycle, encoder.encode(nextCycle))
        assertEquals(2, decoder.framesNew)
        assertEquals(0, decoder.framesDup)
        assertEquals(1, decoder.framesRedundant)

        // Full 30% drop test on 512 KB
        val bigPayload = testPayload(512 * 1024)
        val bigEnc = LTEncoder(bigPayload, 2933, 23)
        val bigDec = LTDecoder(bigEnc.k, 2933, 23, bigPayload.size)
        val rnd = Protocol.splitmix32(23)
        val twoPowNeg32 = 2.0.pow(-32)
        var seq = 0L
        while (!bigDec.isComplete && seq < bigEnc.k * 80L + 5000L) {
            if (rnd().toDouble() * twoPowNeg32 >= 0.30) {
                bigDec.addFrame(seq, bigEnc.encode(seq))
            }
            seq++
        }
        assertTrue(bigDec.isComplete)
        assertArrayEquals(bigPayload, bigDec.assemble())
        assertTrue(seq.toDouble() / bigEnc.k < 2.8)
    }

    @Test
    fun cleanSweepZeroOverheadAndMidJoinAndIncomplete() {
        val payload = testPayload(200_000)
        val enc = LTEncoder(payload, 1445, 55)
        val dec = LTDecoder(enc.k, 1445, 55, payload.size)
        for (seq in 0 until enc.k) dec.addFrame(seq.toLong(), enc.encode(seq.toLong()))
        assertTrue(dec.isComplete)
        assertEquals(enc.k, dec.framesNew)
        assertArrayEquals(payload, dec.assemble())

        val partial = LTDecoder(enc.k, 1445, 55, payload.size)
        partial.addFrame(0, enc.encode(0))
        assertFalse(partial.isComplete)
        assertNull(partial.assemble())

        val big = testPayload(512 * 1024)
        val mEnc = LTEncoder(big, 2933, 91)
        val mDec = LTDecoder(mEnc.k, 2933, 91, big.size)
        val start = (mEnc.k / 3).toLong()
        var s = start
        while (!mDec.isComplete && s < start + mEnc.k * 4L) {
            mDec.addFrame(s, mEnc.encode(s))
            s++
        }
        assertTrue(mDec.isComplete)
        assertNotNull(mDec.assemble())
        assertArrayEquals(big, mDec.assemble())
        assertTrue((s - start).toDouble() / mEnc.k < 1.7)
    }
}
