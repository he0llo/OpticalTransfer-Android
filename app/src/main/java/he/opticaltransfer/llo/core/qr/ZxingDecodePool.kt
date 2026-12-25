package he.opticaltransfer.llo.core.qr

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.camera.core.ImageProxy
import zxingcpp.BarcodeReader
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class DecodedSymbol(
    val bytes: ByteArray,
    val box: SymbolBox,
    val quad: SymbolQuad,
)

class ZxingDecodePool(
    initialWorkers: Int,
    private val onDecoded: (DecodedSymbol, Long) -> Unit,
    private val onSighting: (SymbolBox, Long) -> Unit,
    private val onFrameAttempted: () -> Unit,
) {
    @Volatile
    var workerCount: Int = initialWorkers.coerceIn(1, MAX_WORKERS)
        private set

    private var executor: ExecutorService = newExecutor(workerCount)
    private val activeJobs = AtomicInteger(0)
    private val fullReaderLocal = ThreadLocal.withInitial {
        BarcodeReader(
            BarcodeReader.Options(
                formats = setOf(BarcodeReader.Format.QR_CODE),
                tryHarder = true,
                tryRotate = false,
                tryInvert = false,
                binarizer = BarcodeReader.Binarizer.LOCAL_AVERAGE,
                maxNumberOfSymbols = 12,
                returnErrors = true,
            ),
        )
    }
    private val cropReaderLocal = ThreadLocal.withInitial {
        BarcodeReader(
            BarcodeReader.Options(
                formats = setOf(BarcodeReader.Format.QR_CODE),
                tryHarder = true,
                tryRotate = false,
                tryInvert = false,
                binarizer = BarcodeReader.Binarizer.LOCAL_AVERAGE,
                maxNumberOfSymbols = 2,
                returnErrors = false,
            ),
        )
    }

    private var reusableYBytes: ByteArray? = null

    val busyCount: Int get() = activeJobs.get()

    val freeSlots: Int get() = (workerCount - activeJobs.get()).coerceAtLeast(0)

    @Synchronized
    fun resize(workers: Int) {
        val clamped = workers.coerceIn(1, MAX_WORKERS)
        if (clamped == workerCount) return
        workerCount = clamped
        val old = executor
        executor = newExecutor(clamped)
        old.shutdown()
    }

    /**
     * Copies Y-plane from CameraX ImageProxy into a compact 1 byte/pixel array
     * so ImageProxy closes immediately without stalling the 60fps camera pipeline.
     */
    fun captureYFrame(image: ImageProxy): YFrame? {
        val width = image.width
        val height = image.height
        val plane = image.planes[0]
        val rowStride = plane.rowStride
        val srcBuf = plane.buffer
        val total = width * height
        val yBytes = if (reusableYBytes?.size == total) reusableYBytes!! else ByteArray(total)
        reusableYBytes = yBytes

        val savedPos = srcBuf.position()
        srcBuf.rewind()
        if (rowStride == width && srcBuf.remaining() >= total) {
            srcBuf.get(yBytes, 0, total)
        } else {
            val rowBuf = ByteArray(rowStride)
            for (y in 0 until height) {
                val readLen = minOf(rowStride, srcBuf.remaining())
                srcBuf.get(rowBuf, 0, readLen)
                System.arraycopy(rowBuf, 0, yBytes, y * width, minOf(width, readLen))
            }
        }
        srcBuf.position(savedPos)

        return YFrame(
            bytes = yBytes.copyOf(), // snapshot safe for concurrent workers
            width = width,
            height = height,
            rotationDegrees = image.imageInfo.rotationDegrees,
        )
    }

    fun submitFullScan(frame: YFrame, nowMs: Long): Boolean {
        if (activeJobs.get() >= workerCount) return false
        activeJobs.incrementAndGet()
        onFrameAttempted()
        val exec = executor
        if (exec.isShutdown) {
            activeJobs.decrementAndGet()
            return false
        }
        exec.execute {
            try {
                val bitmap = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ALPHA_8)
                try {
                    bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(frame.bytes))
                    val results = fullReaderLocal.get()!!.read(
                        bitmap,
                        Rect(0, 0, frame.width, frame.height),
                        frame.rotationDegrees,
                    )
                    for (r in results) {
                        val pos = r.position
                        val xs = intArrayOf(pos.topLeft.x, pos.topRight.x, pos.bottomRight.x, pos.bottomLeft.x)
                        val ys = intArrayOf(pos.topLeft.y, pos.topRight.y, pos.bottomRight.y, pos.bottomLeft.y)
                        val minX = xs.min()
                        val minY = ys.min()
                        val box = SymbolBox(
                            x = minX.toFloat(),
                            y = minY.toFloat(),
                            w = (xs.max() - minX).toFloat(),
                            h = (ys.max() - minY).toFloat(),
                        )
                        val bytes = r.bytes
                        if (r.error == null && bytes != null && bytes.isNotEmpty()) {
                            onDecoded(
                                DecodedSymbol(
                                    bytes = bytes,
                                    box = box,
                                    quad = SymbolQuad(
                                        pos.topLeft.x.toFloat(), pos.topLeft.y.toFloat(),
                                        pos.topRight.x.toFloat(), pos.topRight.y.toFloat(),
                                        pos.bottomRight.x.toFloat(), pos.bottomRight.y.toFloat(),
                                        pos.bottomLeft.x.toFloat(), pos.bottomLeft.y.toFloat(),
                                    ),
                                ),
                                nowMs,
                            )
                        } else if (box.w > 0f && box.h > 0f) {
                            onSighting(box, nowMs)
                        }
                    }
                } finally {
                    bitmap.recycle()
                }
            } catch (_: Throwable) {
                // Keep scanning; fountain codes absorb any dropped frame.
            } finally {
                activeJobs.decrementAndGet()
            }
        }
        return true
    }

    fun submitCropScan(frame: YFrame, uprightCrop: IntRect, nowMs: Long): Boolean {
        if (activeJobs.get() >= workerCount) return false
        val sensorRect = CoordinateTransform.uprightRectToSensorRect(
            uprightCrop,
            frame.width,
            frame.height,
            frame.rotationDegrees,
        )
        if (sensorRect.width < 16 || sensorRect.height < 16) return false
        activeJobs.incrementAndGet()
        onFrameAttempted()
        val exec = executor
        if (exec.isShutdown) {
            activeJobs.decrementAndGet()
            return false
        }
        exec.execute {
            try {
                // Copy just the crop rectangle into a tiny ALPHA_8 bitmap to avoid allocating full frames
                val cw = sensorRect.width
                val ch = sensorRect.height
                val cropBytes = ByteArray(cw * ch)
                for (row in 0 until ch) {
                    val srcOff = (sensorRect.top + row) * frame.width + sensorRect.left
                    System.arraycopy(frame.bytes, srcOff, cropBytes, row * cw, cw)
                }
                val bitmap = Bitmap.createBitmap(cw, ch, Bitmap.Config.ALPHA_8)
                try {
                    bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(cropBytes))
                    val results = cropReaderLocal.get()!!.read(
                        bitmap,
                        Rect(0, 0, cw, ch),
                        frame.rotationDegrees,
                    )
                    val ox = uprightCrop.left.toFloat()
                    val oy = uprightCrop.top.toFloat()
                    for (r in results) {
                        val bytes = r.bytes ?: continue
                        if (r.error != null || bytes.isEmpty()) continue
                        val pos = r.position
                        val xs = intArrayOf(pos.topLeft.x, pos.topRight.x, pos.bottomRight.x, pos.bottomLeft.x)
                        val ys = intArrayOf(pos.topLeft.y, pos.topRight.y, pos.bottomRight.y, pos.bottomLeft.y)
                        val minX = xs.min()
                        val minY = ys.min()
                        onDecoded(
                            DecodedSymbol(
                                bytes = bytes,
                                box = SymbolBox(
                                    x = ox + minX,
                                    y = oy + minY,
                                    w = (xs.max() - minX).toFloat(),
                                    h = (ys.max() - minY).toFloat(),
                                ),
                                quad = SymbolQuad(
                                    ox + pos.topLeft.x, oy + pos.topLeft.y,
                                    ox + pos.topRight.x, oy + pos.topRight.y,
                                    ox + pos.bottomRight.x, oy + pos.bottomRight.y,
                                    ox + pos.bottomLeft.x, oy + pos.bottomLeft.y,
                                ),
                            ),
                            nowMs,
                        )
                    }
                } finally {
                    bitmap.recycle()
                }
            } catch (_: Throwable) {
                // Ignored cleanly
            } finally {
                activeJobs.decrementAndGet()
            }
        }
        return true
    }

    @Synchronized
    fun shutdown() {
        executor.shutdownNow()
        reusableYBytes = null
    }

    private fun newExecutor(workers: Int): ExecutorService =
        Executors.newFixedThreadPool(workers) { runnable ->
            Thread(runnable, "optical-zxing-worker").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY + 1
            }
        }

    data class YFrame(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
        val rotationDegrees: Int,
    ) {
        val uprightWidth: Int
            get() = if (rotationDegrees % 180 == 0) width else height
        val uprightHeight: Int
            get() = if (rotationDegrees % 180 == 0) height else width
    }

    companion object {
        const val MAX_WORKERS = 6
        fun defaultWorkerCount(): Int =
            Runtime.getRuntime().availableProcessors().coerceIn(2, MAX_WORKERS)
    }
}
