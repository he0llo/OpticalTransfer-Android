package he.opticaltransfer.llo.core.protocol

enum class SendPreset(
    val frameBytes: Int,
    val txFps: Int,
    val gridCodes: Int,
) {
    ROBUST(frameBytes = 1465, txFps = 24, gridCodes = 1),
    BALANCED(frameBytes = 1465, txFps = 30, gridCodes = 1),
    MAX_SPEED(frameBytes = 2953, txFps = 60, gridCodes = 1),
}

object SendSettings {
    const val NO_SIGNAL_HINT_FRAME_BYTES = 1465
    const val NO_SIGNAL_HINT_TX_FPS = 24

    const val DEFAULT_TX_FPS = 30
    const val DEFAULT_FRAME_BYTES = 1465
    const val DEFAULT_GRID_CODES = 1

    val TX_FPS_OPTIONS: List<Int> = listOf(10, 15, 20, NO_SIGNAL_HINT_TX_FPS, 30, 55, 60)
    val FRAME_BYTES_OPTIONS: List<Int> = listOf(500, 1000, NO_SIGNAL_HINT_FRAME_BYTES, 1850, 2331, 2953)
    val GRID_CODE_OPTIONS: List<Int> = listOf(1, 2, 4, 6)
    val CAPTURE_WIDTH_OPTIONS: List<Int> = listOf(960, 1280, 1920, 2560, 3840)
    val CAPTURE_FPS_OPTIONS: List<Int> = listOf(30, 60)
}
