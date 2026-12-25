package he.opticaltransfer.llo.core.protocol

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

object Fountain {
    private const val LN2 = 0.6931471805599453
    private const val SOLITON_C = 0.1
    private const val SOLITON_DELTA = 0.5
    private const val REPAIR_DEGREE_MIN = 4
    private const val REPAIR_DEGREE_MAX = 24
    private val TWO_POW_NEG_32 = 2.0.pow(-32)

    /**
     * Exact IEEE-754 natural log pinned by upstream golden vectors.
     * Kept bit-identical to shared/fountain.ts.
     */
    fun dlog(x: Double): Double {
        var e = 0
        var m = x
        while (m >= 1.5) {
            m /= 2.0
            e++
        }
        while (m < 0.75) {
            m *= 2.0
            e--
        }
        val z = (m - 1.0) / (m + 1.0)
        val z2 = z * z
        var term = z
        var sum = 0.0
        var n = 1
        while (n <= 21) {
            sum += term / n.toDouble()
            term *= z2
            n += 2
        }
        return e.toDouble() * LN2 + 2.0 * sum
    }

    fun solitonCdf(k: Int): DoubleArray {
        val cdf = DoubleArray(k)
        if (k == 1) {
            cdf[0] = 1.0
            return cdf
        }
        val r = max(1.0, SOLITON_C * dlog(k.toDouble() / SOLITON_DELTA) * sqrt(k.toDouble()))
        val spike = min(k, ceil(k.toDouble() / r).toInt())
        var total = 0.0
        for (d in 1..k) {
            val rho = if (d == 1) 1.0 / k.toDouble() else 1.0 / (d.toDouble() * (d - 1).toDouble())
            val tau = when {
                d < spike -> r / (d.toDouble() * k.toDouble())
                d == spike -> (r * max(0.0, dlog(r / SOLITON_DELTA))) / k.toDouble()
                else -> 0.0
            }
            total += rho + tau
            cdf[d - 1] = total
        }
        for (i in 0 until k) {
            cdf[i] = cdf[i] / total
        }
        cdf[k - 1] = 1.0
        return cdf
    }

    fun frameSeed(sessionId: Int, seq: Long): Int {
        var h = ((sessionId + 1) * 0x9e3779b1.toInt()) xor (seq.toInt() + 0x85ebca6b.toInt())
        h = (h xor (h ushr 13)) * 0xc2b2ae35.toInt()
        return h xor (h ushr 16)
    }

    /** v1 robust-soliton frame subset (pinned by golden vectors). */
    fun frameIndices(k: Int, cdf: DoubleArray, sessionId: Int, seq: Long): IntArray {
        val rnd = Protocol.splitmix32(frameSeed(sessionId, seq))
        val u = rnd().toDouble() * TWO_POW_NEG_32
        var lo = 0
        var hi = k - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (cdf[mid] >= u) hi = mid else lo = mid + 1
        }
        val d = min(k, lo + 1)
        val ku = k.toUInt()
        if (d > (k ushr 3)) {
            val scratch = IntArray(k) { it }
            val out = IntArray(d)
            for (i in 0 until d) {
                val j = i + (rnd() % (k - i).toUInt()).toInt()
                val t = scratch[i]
                scratch[i] = scratch[j]
                scratch[j] = t
                out[i] = scratch[i]
            }
            return out
        }
        val set = LinkedHashSet<Int>(d * 2)
        while (set.size < d) {
            set.add((rnd() % ku).toInt())
        }
        return set.toIntArray()
    }

    fun cycleLength(k: Int): Int = 2 * k

    private fun repairIndices(k: Int, sessionId: Int, seq: Long): IntArray {
        val rnd = Protocol.splitmix32(frameSeed(sessionId, seq))
        val span = (REPAIR_DEGREE_MAX - REPAIR_DEGREE_MIN + 1).toUInt()
        val d = min(k, REPAIR_DEGREE_MIN + (rnd() % span).toInt())
        val ku = k.toUInt()
        val set = LinkedHashSet<Int>(d * 2)
        while (set.size < d) {
            set.add((rnd() % ku).toInt())
        }
        return set.toIntArray()
    }

    /** Systematic sweep for pos < k, mid-degree uniform repair for pos >= k. */
    fun frameComposition(k: Int, sessionId: Int, seq: Long): IntArray {
        val pos = (seq % cycleLength(k).toLong()).toInt()
        return if (pos < k) intArrayOf(pos) else repairIndices(k, sessionId, seq)
    }

    internal fun xorInto(dst: IntArray, src: IntArray) {
        for (i in dst.indices) {
            dst[i] = dst[i] xor src[i]
        }
    }

    internal fun packBytesToWordsLE(src: ByteArray, srcOffset: Int, len: Int, dst: IntArray, dstWordOffset: Int) {
        var i = 0
        var w = dstWordOffset
        while (i + 4 <= len) {
            dst[w++] = (src[srcOffset + i].toInt() and 0xFF) or
                ((src[srcOffset + i + 1].toInt() and 0xFF) shl 8) or
                ((src[srcOffset + i + 2].toInt() and 0xFF) shl 16) or
                ((src[srcOffset + i + 3].toInt() and 0xFF) shl 24)
            i += 4
        }
        if (i < len) {
            var word = 0
            var shift = 0
            while (i < len) {
                word = word or ((src[srcOffset + i].toInt() and 0xFF) shl shift)
                shift += 8
                i++
            }
            dst[w] = word
        }
    }

    internal fun unpackWordsToBytesLE(src: IntArray, dst: ByteArray, dstOffset: Int, len: Int) {
        var i = 0
        var w = 0
        while (i + 4 <= len) {
            val word = src[w++]
            dst[dstOffset + i] = (word and 0xFF).toByte()
            dst[dstOffset + i + 1] = ((word ushr 8) and 0xFF).toByte()
            dst[dstOffset + i + 2] = ((word ushr 16) and 0xFF).toByte()
            dst[dstOffset + i + 3] = ((word ushr 24) and 0xFF).toByte()
            i += 4
        }
        if (i < len) {
            val word = src[w]
            var shift = 0
            while (i < len) {
                dst[dstOffset + i] = ((word ushr shift) and 0xFF).toByte()
                shift += 8
                i++
            }
        }
    }
}

class LTEncoder(
    payload: ByteArray,
    val blockLen: Int,
    val sessionId: Int,
) {
    val k: Int = max(1, (payload.size + blockLen - 1) / blockLen)
    private val words: Int = (blockLen + 3) / 4
    private val blocks: IntArray = IntArray(k * words)

    init {
        for (b in 0 until k) {
            val start = b * blockLen
            if (start >= payload.size) break
            val len = min(blockLen, payload.size - start)
            Fountain.packBytesToWordsLE(payload, start, len, blocks, b * words)
        }
    }

    fun encode(seq: Long): ByteArray {
        val idx = Fountain.frameComposition(k, sessionId, seq)
        val outWords = IntArray(words)
        for (b in idx) {
            val off = b * words
            for (w in 0 until words) {
                outWords[w] = outWords[w] xor blocks[off + w]
            }
        }
        val out = ByteArray(blockLen)
        Fountain.unpackWordsToBytesLE(outWords, out, 0, blockLen)
        return out
    }
}

class LTDecoder(
    val k: Int,
    val blockLen: Int,
    val sessionId: Int,
    val totalLen: Int,
) {
    private class PendingFrame(
        val idx: HashSet<Int>,
        val words: IntArray,
    )

    private val words: Int = (blockLen + 3) / 4
    private val solved: Array<IntArray?> = arrayOfNulls(k)
    private val byBlock: HashMap<Int, HashSet<PendingFrame>> = HashMap()
    private val seen: HashSet<Long> = HashSet()

    var solvedCount: Int = 0
        private set
    var framesNew: Int = 0
        private set
    var framesDup: Int = 0
        private set
    var framesRedundant: Int = 0
        private set

    val isComplete: Boolean
        get() = solvedCount >= k

    fun addFrame(seq: Long, block: ByteArray) {
        if (!seen.add(seq)) {
            framesDup++
            return
        }
        framesNew++
        if (isComplete) return

        val composition = Fountain.frameComposition(k, sessionId, seq)
        val idx = HashSet<Int>(composition.size * 2)
        val frameWords = IntArray(words)
        Fountain.packBytesToWordsLE(block, 0, min(blockLen, block.size), frameWords, 0)

        for (b in composition) {
            val s = solved[b]
            if (s != null) {
                Fountain.xorInto(frameWords, s)
            } else {
                idx.add(b)
            }
        }

        if (idx.isEmpty()) {
            framesRedundant++
            return
        }
        if (idx.size == 1) {
            resolve(idx.first(), frameWords)
            return
        }

        val pf = PendingFrame(idx, frameWords)
        for (b in idx) {
            byBlock.getOrPut(b) { HashSet() }.add(pf)
        }
    }

    private fun resolve(initialBlock: Int, initialWords: IntArray) {
        val queue = ArrayDeque<Pair<Int, IntArray>>()
        queue.addLast(initialBlock to initialWords)
        while (queue.isNotEmpty()) {
            val (b, w) = queue.removeLast()
            if (solved[b] != null) continue
            solved[b] = w
            solvedCount++
            val waiting = byBlock.remove(b) ?: continue
            for (pf in waiting) {
                Fountain.xorInto(pf.words, w)
                pf.idx.remove(b)
                if (pf.idx.size == 1) {
                    val remaining = pf.idx.first()
                    byBlock[remaining]?.remove(pf)
                    if (solved[remaining] == null) {
                        queue.addLast(remaining to pf.words)
                    }
                }
            }
        }
    }

    fun assemble(): ByteArray? {
        if (!isComplete) return null
        val out = ByteArray(totalLen)
        for (b in 0 until k) {
            val start = b * blockLen
            val len = min(blockLen, totalLen - start)
            if (len > 0) {
                Fountain.unpackWordsToBytesLE(solved[b]!!, out, start, len)
            }
        }
        return out
    }
}
