package he.opticaltransfer.llo.core.protocol

import kotlin.math.ceil

object FrameCapacity {
    const val MAX_SOURCE_BLOCKS = 0xFFFF

    fun blockLength(frameBytes: Int): Int = frameBytes - Protocol.HEADER_LEN

    fun sourceBlockCount(payloadBytes: Int, frameBytes: Int): Int {
        val bLen = blockLength(frameBytes)
        return (payloadBytes + bLen - 1) / bLen
    }

    fun fitsInOneStream(payloadBytes: Int, frameBytes: Int): Boolean =
        sourceBlockCount(payloadBytes, frameBytes) <= MAX_SOURCE_BLOCKS

    fun minimumFrameBytes(payloadBytes: Int): Int =
        ceil(payloadBytes.toDouble() / MAX_SOURCE_BLOCKS.toDouble()).toInt() + Protocol.HEADER_LEN

    fun smallestSufficientFrameSize(payloadBytes: Int, options: List<Int>): Int? {
        val minimum = minimumFrameBytes(payloadBytes)
        return options.filter { it >= minimum }.minOrNull()
    }
}
