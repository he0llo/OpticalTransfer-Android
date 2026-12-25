package he.opticaltransfer.llo.feature.send

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import he.opticaltransfer.llo.core.export.AnimationExporter
import he.opticaltransfer.llo.core.export.ExportFormat
import he.opticaltransfer.llo.core.export.ExportRequest
import he.opticaltransfer.llo.core.protocol.CompressionMode
import he.opticaltransfer.llo.core.protocol.FrameCapacity
import he.opticaltransfer.llo.core.protocol.FrameHeader
import he.opticaltransfer.llo.core.protocol.LTEncoder
import he.opticaltransfer.llo.core.protocol.OpticalError
import he.opticaltransfer.llo.core.protocol.PackedOpticalFile
import he.opticaltransfer.llo.core.protocol.Protocol
import he.opticaltransfer.llo.core.protocol.SendPreset
import he.opticaltransfer.llo.core.protocol.SendSettings
import he.opticaltransfer.llo.core.protocol.Snippet
import he.opticaltransfer.llo.core.qr.EccLevel
import he.opticaltransfer.llo.core.qr.QrFrameEncoder
import he.opticaltransfer.llo.core.qr.QrMatrix
import he.opticaltransfer.llo.core.qr.QrRasterizer
import he.opticaltransfer.llo.core.storage.FileTransferStore
import he.opticaltransfer.llo.core.storage.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import kotlin.math.max
import kotlin.math.min

enum class SendMode { FILE, SNIPPET }

data class ArmedPayload(
    val name: String,
    val originalSize: Int,
    val container: ByteArray,
    val compression: CompressionMode,
    val transmittedSize: Int,
)

data class StreamSpecs(
    val txFps: Int,
    val frameBytes: Int,
    val gridCodes: Int,
    val qrVersion: Int,
    val ecc: EccLevel,
    val k: Int,
    val compression: CompressionMode,
    val originalSize: Int,
    val transmittedSize: Int,
    val name: String,
)

data class ExportUiState(
    val format: ExportFormat = ExportFormat.APNG,
    val fps: Int = 10,
    val scale: Int = 4,
    val cycles: Int = 2,
    val plannedFrames: Int = 0,
    val estimatedBytes: Long = 0L,
    val overZipLimit: Boolean = false,
    val isExporting: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val completed: Boolean = false,
)

data class SendUiState(
    val mode: SendMode = SendMode.FILE,
    val snippetText: String = "",
    val armed: ArmedPayload? = null,
    val txFps: Int = SendSettings.DEFAULT_TX_FPS,
    val frameBytes: Int = SendSettings.DEFAULT_FRAME_BYTES,
    val ecc: EccLevel = EccLevel.L,
    val gridCodes: Int = SendSettings.DEFAULT_GRID_CODES,
    val displaySizeFraction: Float = 0.92f,
    val activePreset: SendPreset? = SendPreset.BALANCED,
    val isPreparing: Boolean = false,
    val isStreaming: Boolean = false,
    val isFullscreen: Boolean = false,
    val qrBitmap: ImageBitmap? = null,
    val qrAspectRatio: Float = 1f,
    val frameSeq: Long = 0L,
    val specs: StreamSpecs? = null,
    val error: String? = null,
    val capacitySuggestionBytes: Int? = null,
    val capacityNeededBlocks: Int? = null,
    val stallSeconds: Double? = null,
    val autoMaxBrightness: Boolean = true,
    val exportState: ExportUiState = ExportUiState(),
)

class SendViewModel(app: Application) : AndroidViewModel(app) {
    private val store = FileTransferStore(app)
    private val prefsRepo = PreferencesRepository(app)
    private val random = SecureRandom()

    private val _uiState = MutableStateFlow(SendUiState())
    val uiState: StateFlow<SendUiState> = _uiState.asStateFlow()

    private var streamJob: Job? = null
    private var exportJob: Job? = null
    private var estimateJob: Job? = null
    @Volatile
    private var exportCancelled = false
    private var activeSessionId = 0

    init {
        viewModelScope.launch {
            val prefs = prefsRepo.preferences.first()
            _uiState.update {
                it.copy(
                    txFps = prefs.defaultSendPreset.txFps,
                    frameBytes = prefs.defaultSendPreset.frameBytes,
                    gridCodes = prefs.defaultSendPreset.gridCodes,
                    activePreset = prefs.defaultSendPreset,
                    autoMaxBrightness = prefs.autoMaxBrightness,
                )
            }
            prefsRepo.preferences.collect { updated ->
                _uiState.update { it.copy(autoMaxBrightness = updated.autoMaxBrightness) }
            }
        }
    }

    fun setMode(mode: SendMode) {
        if (_uiState.value.mode == mode) return
        stopStream()
        _uiState.update { it.copy(mode = mode, error = null, capacitySuggestionBytes = null) }
    }

    fun updateSnippetText(text: String) {
        _uiState.update { it.copy(snippetText = text, error = null) }
    }

    fun pasteFromClipboard() {
        val clip = store.readClipboardText() ?: return
        _uiState.update { it.copy(snippetText = clip, error = null) }
    }

    fun clearSnippet() {
        stopStream()
        _uiState.update { it.copy(snippetText = "", error = null) }
    }

    fun applyPreset(preset: SendPreset) {
        _uiState.update {
            it.copy(
                txFps = preset.txFps,
                frameBytes = preset.frameBytes,
                gridCodes = preset.gridCodes,
                activePreset = preset,
                error = null,
                capacitySuggestionBytes = null,
            )
        }
        if (_uiState.value.armed != null) restartStream()
    }

    fun updateSettings(txFps: Int, frameBytes: Int, ecc: EccLevel, gridCodes: Int, displaySizeFraction: Float) {
        val matchedPreset = SendPreset.entries.firstOrNull {
            it.txFps == txFps && it.frameBytes == frameBytes && it.gridCodes == gridCodes && ecc == EccLevel.L
        }
        _uiState.update {
            it.copy(
                txFps = txFps,
                frameBytes = frameBytes,
                ecc = ecc,
                gridCodes = gridCodes,
                displaySizeFraction = displaySizeFraction,
                activePreset = matchedPreset,
                error = null,
                capacitySuggestionBytes = null,
            )
        }
        if (_uiState.value.armed != null) restartStream()
    }

    fun toggleFullscreen(on: Boolean) {
        _uiState.update { it.copy(isFullscreen = on) }
    }

    fun selectFileUri(uri: Uri) {
        stopStream()
        _uiState.update { it.copy(mode = SendMode.FILE, isPreparing = true, error = null) }
        viewModelScope.launch {
            try {
                val packedResult = withContext(Dispatchers.IO) {
                    val src = store.readSourceFile(uri)
                    val packed = he.opticaltransfer.llo.core.protocol.Container.packFile(
                        src.name,
                        src.mimeType,
                        src.bytes,
                    )
                    Triple(src.name, src.bytes.size, packed)
                }
                val (name, origSize, packed) = packedResult
                armAndStart(name, origSize, packed)
            } catch (e: OpticalError) {
                _uiState.update { it.copy(isPreparing = false, error = localizeError(e)) }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isPreparing = false, error = t.message ?: "Failed to read file") }
            }
        }
    }

    fun startSharedText(text: String) {
        _uiState.update { it.copy(mode = SendMode.SNIPPET, snippetText = text, error = null) }
        startSnippetStream()
    }

    fun startSnippetStream() {
        val text = _uiState.value.snippetText
        stopStream()
        _uiState.update { it.copy(mode = SendMode.SNIPPET, isPreparing = true, error = null) }
        viewModelScope.launch {
            try {
                val packed = withContext(Dispatchers.Default) { Snippet.packSnippet(text) }
                armAndStart("snippet.txt", packed.originalSize, packed)
            } catch (e: OpticalError) {
                _uiState.update { it.copy(isPreparing = false, error = localizeError(e)) }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isPreparing = false, error = t.message ?: "Failed to pack text") }
            }
        }
    }

    private fun armAndStart(name: String, originalSize: Int, packed: PackedOpticalFile) {
        _uiState.update {
            it.copy(
                isPreparing = false,
                armed = ArmedPayload(
                    name = name,
                    originalSize = originalSize,
                    container = packed.container,
                    compression = packed.compression,
                    transmittedSize = packed.transmittedSize,
                ),
            )
        }
        restartStream()
        refreshExportEstimate()
    }

    fun stopStream() {
        streamJob?.cancel()
        streamJob = null
        exportCancelled = true
        _uiState.update {
            it.copy(
                isStreaming = false,
                isFullscreen = false,
                armed = null,
                qrBitmap = null,
                specs = null,
                frameSeq = 0L,
                stallSeconds = null,
            )
        }
    }

    private fun restartStream() {
        streamJob?.cancel()
        val state = _uiState.value
        val armed = state.armed ?: return
        val frameBytes = state.frameBytes
        val txFps = state.txFps
        val ecc = state.ecc
        val gridCodes = state.gridCodes

        if (!FrameCapacity.fitsInOneStream(armed.container.size, frameBytes)) {
            val needed = FrameCapacity.sourceBlockCount(armed.container.size, frameBytes)
            val suggestion = FrameCapacity.smallestSufficientFrameSize(
                armed.container.size,
                SendSettings.FRAME_BYTES_OPTIONS,
            ) ?: FrameCapacity.minimumFrameBytes(armed.container.size)
            _uiState.update {
                it.copy(
                    isStreaming = false,
                    qrBitmap = null,
                    specs = null,
                    capacityNeededBlocks = needed,
                    capacitySuggestionBytes = suggestion,
                )
            }
            return
        }

        val sessionId = (random.nextInt(0xFFFF) + 1) and 0xFFFF
        activeSessionId = sessionId
        val blockLen = FrameCapacity.blockLength(frameBytes)
        val payloadFnv = Protocol.fnv1a(armed.container)
        val dims = QrRasterizer.gridDims(gridCodes)

        _uiState.update {
            it.copy(
                error = null,
                capacityNeededBlocks = null,
                capacitySuggestionBytes = null,
                stallSeconds = null,
                isStreaming = true,
            )
        }

        streamJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val encoder = LTEncoder(armed.container, blockLen, sessionId)
                var lockedVersion: Int? = null
                var nextSeq = 0L
                val queue = ArrayDeque<QrMatrix>()
                val lookahead = 3 * gridCodes

                fun nextMatrix(): QrMatrix {
                    val seq = nextSeq++
                    val header = FrameHeader(
                        sessionId = sessionId,
                        seq = seq,
                        k = encoder.k,
                        blockLen = blockLen,
                        totalLen = armed.container.size.toLong(),
                        payloadFnv = payloadFnv,
                        flags = 0,
                    )
                    val wire = Protocol.packFrame(header, encoder.encode(seq))
                    val qr = QrFrameEncoder.encodeFrame(wire, ecc, lockedVersion)
                    if (lockedVersion == null) lockedVersion = qr.version
                    return qr
                }

                repeat(lookahead) { queue.addLast(nextMatrix()) }
                val first = queue.first()
                val moduleCount = first.moduleCount
                val margin = QrFrameEncoder.QUIET_ZONE_MODULES
                val cellModules = moduleCount + 2 * margin
                val totalModulesW = cellModules * dims.cols
                val totalModulesH = cellModules * dims.rows
                // Pick an integer module scale targeting crisp ~720-1080px raster without wasting RAM
                val scale = max(1, min(6, 900 / max(totalModulesW, totalModulesH)))
                val bmpW = totalModulesW * scale
                val bmpH = totalModulesH * scale
                val pixelBuffer = IntArray(bmpW * bmpH) { QrRasterizer.WHITE_ARGB }
                val renderBitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val aspectRatio = totalModulesW.toFloat() / totalModulesH.toFloat()

                val specs = StreamSpecs(
                    txFps = txFps,
                    frameBytes = frameBytes,
                    gridCodes = gridCodes,
                    qrVersion = first.version,
                    ecc = ecc,
                    k = encoder.k,
                    compression = armed.compression,
                    originalSize = armed.originalSize,
                    transmittedSize = armed.transmittedSize,
                    name = armed.name,
                )

                // Paint initial cells immediately
                var cellCursor = 0
                for (i in 0 until gridCodes) {
                    val qr = queue.removeFirst()
                    queue.addLast(nextMatrix())
                    QrRasterizer.paintCellScaled(
                        pixelBuffer,
                        bmpW,
                        moduleCount,
                        qr.modules,
                        margin,
                        i % dims.cols,
                        i / dims.cols,
                        scale,
                    )
                }
                renderBitmap.setPixels(pixelBuffer, 0, bmpW, 0, 0, bmpW, bmpH)
                _uiState.update {
                    it.copy(
                        specs = specs,
                        qrAspectRatio = aspectRatio,
                        qrBitmap = renderBitmap.copy(Bitmap.Config.ARGB_8888, false).asImageBitmap(),
                        frameSeq = nextSeq - lookahead,
                    )
                }

                // Staggered cell flipping loop
                val intervalNs = 1_000_000_000L / txFps
                val subIntervalNs = intervalNs / gridCodes
                var nextAtNs = SystemClock.elapsedRealtimeNanos() + subIntervalNs
                var lastTickNs = SystemClock.elapsedRealtimeNanos()

                while (isActive) {
                    val nowNs = SystemClock.elapsedRealtimeNanos()
                    val sleepMs = (nextAtNs - nowNs) / 1_000_000L
                    if (sleepMs > 0) delay(sleepMs)

                    val tickNs = SystemClock.elapsedRealtimeNanos()
                    val sinceLastSec = (tickNs - lastTickNs) / 1_000_000_000.0
                    lastTickNs = tickNs
                    val stall = if (sinceLastSec > 1.0) sinceLastSec else null

                    if (tickNs - nextAtNs > intervalNs) {
                        nextAtNs = tickNs
                    }

                    var flips = 0
                    while (tickNs >= nextAtNs && flips < gridCodes) {
                        val qr = if (queue.isNotEmpty()) queue.removeFirst() else nextMatrix()
                        if (queue.size < lookahead) queue.addLast(nextMatrix())
                        QrRasterizer.paintCellScaled(
                            pixelBuffer,
                            bmpW,
                            moduleCount,
                            qr.modules,
                            margin,
                            cellCursor % dims.cols,
                            cellCursor / dims.cols,
                            scale,
                        )
                        cellCursor = (cellCursor + 1) % gridCodes
                        nextAtNs += subIntervalNs
                        flips++
                    }

                    if (flips > 0) {
                        renderBitmap.setPixels(pixelBuffer, 0, bmpW, 0, 0, bmpW, bmpH)
                        val snap = renderBitmap.copy(Bitmap.Config.ARGB_8888, false).asImageBitmap()
                        val displaySeq = nextSeq - queue.size
                        _uiState.update {
                            it.copy(qrBitmap = snap, frameSeq = displaySeq, stallSeconds = stall)
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Normal restart/stop
            } catch (t: Throwable) {
                _uiState.update { it.copy(isStreaming = false, error = t.message ?: "QR encoding failed") }
            }
        }
        refreshExportEstimate()
    }

    fun updateExportOptions(format: ExportFormat, fps: Int, scale: Int, cycles: Int) {
        _uiState.update {
            it.copy(
                exportState = it.exportState.copy(
                    format = format,
                    fps = fps,
                    scale = scale,
                    cycles = cycles,
                    errorMessage = null,
                    completed = false,
                ),
            )
        }
        refreshExportEstimate()
    }

    fun refreshExportEstimate() {
        estimateJob?.cancel()
        val state = _uiState.value
        val armed = state.armed ?: return
        val exp = state.exportState
        if (exp.isExporting) return

        val plan = AnimationExporter.planExport(armed.container.size, state.frameBytes, state.gridCodes, exp.cycles)
        val overZip = exp.format == ExportFormat.ZIP && plan.animationFrames > AnimationExporter.ZIP_MAX_FRAMES
        _uiState.update {
            it.copy(
                exportState = it.exportState.copy(
                    plannedFrames = plan.animationFrames,
                    overZipLimit = overZip,
                ),
            )
        }
        if (overZip) return

        estimateJob = viewModelScope.launch(Dispatchers.Default) {
            val req = ExportRequest(
                payload = armed.container,
                frameBytes = state.frameBytes,
                ecc = state.ecc,
                gridCodes = state.gridCodes,
                format = exp.format,
                fps = exp.fps,
                scale = exp.scale,
                cycles = exp.cycles,
                sessionId = if (activeSessionId != 0) activeSessionId else 1,
            )
            val est = runCatching { AnimationExporter.estimateExportBytes(req) }.getOrDefault(0L)
            _uiState.update {
                it.copy(exportState = it.exportState.copy(estimatedBytes = est))
            }
        }
    }

    fun exportToUri(uri: Uri) {
        val state = _uiState.value
        val armed = state.armed ?: return
        val exp = state.exportState
        if (exp.isExporting) return

        exportCancelled = false
        val sessionId = (random.nextInt(0xFFFF) + 1) and 0xFFFF
        val req = ExportRequest(
            payload = armed.container,
            frameBytes = state.frameBytes,
            ecc = state.ecc,
            gridCodes = state.gridCodes,
            format = exp.format,
            fps = exp.fps,
            scale = exp.scale,
            cycles = exp.cycles,
            sessionId = sessionId,
        )
        val plan = AnimationExporter.planExport(armed.container.size, state.frameBytes, state.gridCodes, exp.cycles)
        _uiState.update {
            it.copy(
                exportState = it.exportState.copy(
                    isExporting = true,
                    progressDone = 0,
                    progressTotal = plan.animationFrames,
                    errorMessage = null,
                    completed = false,
                ),
            )
        }
        exportJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val finished = getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    AnimationExporter.exportToStream(
                        req = req,
                        out = out,
                        isCancelled = { exportCancelled },
                        onProgress = { done, total ->
                            _uiState.update {
                                it.copy(
                                    exportState = it.exportState.copy(
                                        progressDone = done,
                                        progressTotal = total,
                                    ),
                                )
                            }
                        },
                    )
                } ?: false
                _uiState.update {
                    it.copy(
                        exportState = it.exportState.copy(
                            isExporting = false,
                            completed = finished,
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        exportState = it.exportState.copy(
                            isExporting = false,
                            errorMessage = t.message ?: "Export error",
                        ),
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportCancelled = true
        exportJob?.cancel()
        _uiState.update { it.copy(exportState = it.exportState.copy(isExporting = false)) }
    }

    fun suggestedExportFileName(): String {
        val base = _uiState.value.armed?.name ?: "transfer"
        val ext = _uiState.value.exportState.format.extension
        return "$base.decimen.$ext"
    }

    private fun localizeError(error: OpticalError): String {
        val app = getApplication<Application>()
        return when (error.code) {
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.FILE_EMPTY -> app.getString(he.opticaltransfer.llo.R.string.err_file_empty)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.FILE_OVER_LIMIT -> app.getString(he.opticaltransfer.llo.R.string.err_file_over_limit, error.limitLabel ?: "64 MB")
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.FILE_NAME_TOO_LONG -> app.getString(he.opticaltransfer.llo.R.string.err_file_name_too_long)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.INFLATE_OVERFLOW -> app.getString(he.opticaltransfer.llo.R.string.err_inflate_overflow)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.CONTAINER_TRUNCATED -> app.getString(he.opticaltransfer.llo.R.string.err_container_truncated)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.CONTAINER_BAD_MAGIC -> app.getString(he.opticaltransfer.llo.R.string.err_container_bad_magic)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.CONTAINER_BAD_COMPRESSION -> app.getString(he.opticaltransfer.llo.R.string.err_container_bad_compression)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.CONTAINER_LENGTH_MISMATCH -> app.getString(he.opticaltransfer.llo.R.string.err_container_length_mismatch)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.GZIP_INCOMPLETE -> app.getString(he.opticaltransfer.llo.R.string.err_gzip_incomplete)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.GZIP_LENGTH_MISMATCH -> app.getString(he.opticaltransfer.llo.R.string.err_gzip_length_mismatch)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.DECOMPRESSED_LENGTH_MISMATCH -> app.getString(he.opticaltransfer.llo.R.string.err_decompressed_length_mismatch)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.STREAM_CHECKSUM_MISMATCH -> app.getString(he.opticaltransfer.llo.R.string.err_stream_checksum_mismatch)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.SHA256_FAILED -> app.getString(he.opticaltransfer.llo.R.string.err_sha256_failed)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.SNIPPET_EMPTY -> app.getString(he.opticaltransfer.llo.R.string.err_snippet_empty)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.SNIPPET_OVER_LIMIT -> app.getString(he.opticaltransfer.llo.R.string.err_snippet_over_limit, error.limitLabel ?: "4 MB")
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.SNIPPET_NOT_TEXT -> app.getString(he.opticaltransfer.llo.R.string.err_snippet_not_text)
            he.opticaltransfer.llo.core.protocol.OpticalErrorCode.SNIPPET_BAD_UTF8 -> app.getString(he.opticaltransfer.llo.R.string.err_snippet_bad_utf8)
        }
    }

    override fun onCleared() {
        streamJob?.cancel()
        exportJob?.cancel()
    }
}
