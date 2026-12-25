package he.opticaltransfer.llo.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.util.Range
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class ActiveCameraInfo(
    val resolution: String,
    val fps: Int,
    val sensorWidth: Int,
    val sensorHeight: Int,
    val rotationDegrees: Int,
)

class CameraController(private val context: Context) {
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private val analysisExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "optical-cam-analysis").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY - 1
        }
    }

    fun enumerateLenses(): List<LensInfo> {
        val mgr = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val lenses = ArrayList<LensInfo>()
        runCatching {
            var rearIndex = 0
            for (id in mgr.cameraIdList) {
                val chars = mgr.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT
                val label = if (isFront) {
                    "Front"
                } else {
                    rearIndex++
                    if (focal != null) {
                        String.format(java.util.Locale.US, "Rear %.1fmm (#%d)", focal, rearIndex)
                    } else {
                        "Rear #$rearIndex"
                    }
                }
                lenses.add(LensInfo(cameraId = id, label = label, isFront = isFront, focalLengthMm = focal))
            }
        }
        return lenses
    }

    @SuppressLint("RestrictedApi")
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    fun start(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        cameraId: String?,
        captureWidth: Int,
        targetFps: Int,
        onFrame: (ImageProxy) -> Unit,
        onStarted: (ActiveCameraInfo) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                cameraProvider.unbindAll()

                val selector = if (cameraId != null) {
                    CameraSelector.Builder()
                        .addCameraFilter { cameraInfos ->
                            val matched = cameraInfos.filter { Camera2CameraInfo.from(it).cameraId == cameraId }
                            matched.ifEmpty { cameraInfos }
                        }
                        .build()
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val targetHeight = (captureWidth * 3) / 4
                val resSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(captureWidth, targetHeight),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build()

                val previewBuilder = Preview.Builder()
                    .setResolutionSelector(resSelector)
                val analysisBuilder = ImageAnalysis.Builder()
                    .setResolutionSelector(resSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)

                // Continuous autofocus + best available FPS range
                val chosenFpsRange = chooseFpsRange(cameraId, targetFps)
                Camera2Interop.Extender(previewBuilder).apply {
                    setCaptureRequestOption(
                        CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                    )
                    if (chosenFpsRange != null) {
                        setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosenFpsRange)
                    }
                }
                Camera2Interop.Extender(analysisBuilder).apply {
                    setCaptureRequestOption(
                        CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                    )
                    if (chosenFpsRange != null) {
                        setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosenFpsRange)
                    }
                }

                val preview = previewBuilder.build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = analysisBuilder.build().also { useCase ->
                    useCase.setAnalyzer(analysisExecutor) { image ->
                        onFrame(image)
                    }
                }

                camera = cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                // Torch is deliberately never enabled: emissive screen + flash adds glare
                val resInfo = analysis.resolutionInfo
                val rot = resInfo?.rotationDegrees ?: 0
                val sw = resInfo?.resolution?.width ?: captureWidth
                val sh = resInfo?.resolution?.height ?: targetHeight
                val uprightW = if (rot % 180 == 0) sw else sh
                val uprightH = if (rot % 180 == 0) sh else sw
                onStarted(
                    ActiveCameraInfo(
                        resolution = "${uprightW}×${uprightH}",
                        fps = chosenFpsRange?.upper ?: targetFps,
                        sensorWidth = sw,
                        sensorHeight = sh,
                        rotationDegrees = rot,
                    ),
                )
            } catch (t: Throwable) {
                onError(t)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun focusAt(previewView: PreviewView, x: Float, y: Float) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        runCatching { cam.cameraControl.startFocusAndMetering(action) }
    }

    fun stop() {
        runCatching { provider?.unbindAll() }
        camera = null
    }

    fun shutdown() {
        stop()
        analysisExecutor.shutdownNow()
    }

    private fun chooseFpsRange(cameraId: String?, targetFps: Int): Range<Int>? {
        val mgr = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return runCatching {
            val id = cameraId ?: mgr.cameraIdList.firstOrNull { cid ->
                mgr.getCameraCharacteristics(cid).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: return null
            val ranges = mgr.getCameraCharacteristics(id)
                .get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: return null
            ranges.firstOrNull { it.lower == targetFps && it.upper == targetFps }
                ?: ranges.filter { it.upper >= targetFps }.minByOrNull { it.upper - it.lower }
                ?: ranges.maxByOrNull { it.upper }
        }.getOrNull()
    }
}
