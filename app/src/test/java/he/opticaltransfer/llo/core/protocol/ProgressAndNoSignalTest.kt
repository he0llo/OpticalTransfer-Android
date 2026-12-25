package he.opticaltransfer.llo.core.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressAndNoSignalTest {

    @Test
    fun noSignalTimerFollowsShortThenLongDelayAndStopsAfterFrame() {
        val timer = NoSignalHintTimer(firstDelayMs = 8_000L, dismissedDelayMs = 15_000L)
        timer.cameraStarted(0L)
        assertFalse(timer.tick(8_000L))
        assertTrue(timer.tick(8_001L))
        assertFalse(timer.tick(9_000L))
        timer.dismiss(9_000L)
        assertFalse(timer.tick(24_000L))
        assertTrue(timer.tick(24_001L))
        assertTrue(timer.frameDecoded())
        assertFalse(timer.tick(100_000L))
    }

    @Test
    fun progressBoundsAndSolvedLeadCap() {
        val start = Progress.estimateTransferProgress(100, 0, 0.0, 0)
        assertEquals(0.0, start.fraction, 1e-6)
        assertEquals(TransferPhase.COLLECTING, start.phase)

        val capped = Progress.estimateTransferProgress(100, 99, 5.0, solvedBlocks = 20)
        assertTrue("Expected capped progress <= 0.30, got ${capped.fraction}", capped.fraction <= 0.30)

        val over = Progress.estimateTransferProgress(100, 150, 10.0, solvedBlocks = 90)
        assertTrue(over.fraction <= 0.99)
        assertEquals(TransferPhase.DECODING, over.phase)
    }

    @Test
    fun frameCapacityChecksMatchU16Limit() {
        val thirtyMb = 30 * 1024 * 1024
        assertTrue(FrameCapacity.fitsInOneStream(thirtyMb, 1465))
        assertFalse(FrameCapacity.fitsInOneStream(32 * 1024 * 1024, 500))
        val suggested = FrameCapacity.smallestSufficientFrameSize(
            Container.MAX_FILE_BYTES,
            SendSettings.FRAME_BYTES_OPTIONS,
        )
        assertEquals(1465, suggested)
    }
}
