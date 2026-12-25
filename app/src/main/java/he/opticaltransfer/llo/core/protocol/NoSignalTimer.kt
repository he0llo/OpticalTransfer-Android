package he.opticaltransfer.llo.core.protocol

class NoSignalHintTimer(
    private val firstDelayMs: Long = 8_000L,
    private val dismissedDelayMs: Long = 15_000L,
) {
    private var armed = false
    private var armedAt = 0L
    private var delayMs = firstDelayMs
    private var sawFrame = false

    var isVisible: Boolean = false
        private set

    fun cameraStarted(nowMs: Long) {
        if (sawFrame) return
        armed = true
        armedAt = nowMs
        delayMs = firstDelayMs
        isVisible = false
    }

    fun tick(nowMs: Long): Boolean {
        if (!armed || isVisible || sawFrame) return false
        if (nowMs - armedAt <= delayMs) return false
        isVisible = true
        return true
    }

    fun dismiss(nowMs: Long) {
        isVisible = false
        armedAt = nowMs
        delayMs = dismissedDelayMs
    }

    fun frameDecoded(): Boolean {
        val wasVisible = isVisible
        sawFrame = true
        armed = false
        isVisible = false
        return wasVisible
    }

    fun reset() {
        armed = false
        armedAt = 0L
        delayMs = firstDelayMs
        isVisible = false
        sawFrame = false
    }
}
