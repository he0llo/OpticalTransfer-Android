package he.opticaltransfer.llo.core.camera

data class LensInfo(
    val cameraId: String,
    val label: String,
    val isFront: Boolean,
    val focalLengthMm: Float?,
)
