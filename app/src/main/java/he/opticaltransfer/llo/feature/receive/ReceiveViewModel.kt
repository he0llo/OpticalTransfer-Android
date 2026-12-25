package he.opticaltransfer.llo.feature.receive

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import he.opticaltransfer.llo.core.camera.ActiveCameraInfo
import he.opticaltransfer.llo.core.camera.LensInfo
import he.opticaltransfer.llo.core.protocol.Container
import he.opticaltransfer.llo.core.protocol.FrameVerdict
import he.opticaltransfer.llo.core.protocol.LTDecoder
import he.opticaltransfer.llo.core.protocol.NoSignalHintTimer
import he.opticaltransfer.llo.core.protocol.OpticalError
import he.opticaltransfer.llo.core.protocol.OpticalErrorCode
import he.opticaltransfer.llo.core.protocol.OpticalFile
import he.opticaltransfer.llo.core.protocol.Progress
import he.opticaltransfer.llo.core.protocol.Protocol
import he.opticaltransfer.llo.core.protocol.SendSettings
import he.opticaltransfer.llo.core.protocol.Snippet
import he.opticaltransfer.llo.core.protocol.TransferPhase
import he.opticaltransfer.llo.core.qr.OverlayBracket
import he.opticaltransfer.llo.core.qr.RegionTracker
import he.opticaltransfer.llo.core.qr.ScanPlan
import he.opticaltransfer.llo.core.qr.ZxingDecodePool
import he.opticaltransfer.llo.core.storage.FileTransferStore
import he.opticaltransfer.llo.core.storage.PreferencesRepository
import he.opticaltransfer.llo.core.storage.TempMediaCache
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
import java.util.ArrayDeque

enum class ReceiveStage {
    IDLE,
    SCANNING,
    COMPLETE,
    FAILED,
}

data class DiagnosticsSnapshot(
    val captureFps: Double = 0.0,
    val decodeFps: Double = 0.0,
    val goodputKbs: Double = 0.0,
    val elapsedSeconds: Double = 0.0,
    val framesNew: Int = 0,
    val framesDup: Int = 0,
    val blocksK: Int = 0,
    val blockLen: Int = 0,
    val payloadBytes: Int = 0,
)

data class ReceivedResult(
    val file: OpticalFile,
    val isSnippet: Boolean,
    val textContent: String?,
    val elapsedSeconds: Double,
    val goodputKbs: Double,
    val sha256Hex: String,
    val mediaStageUri: Uri?,
    val revealed: Boolean,
)

data class ReceiveUiState(
    val stage: ReceiveStage = ReceiveStage.IDLE,
    val isCameraActive: Boolean = false,
    val availableLenses: List<LensInfo> = emptyList(),
    val selectedCameraId: String? = null,
    val captureWidth: Int = 1280,
    val captureFps: Int = 60,
    val workerCount: Int = ZxingDecodePool.defaultWorkerCount(),
    val autoShowReceived: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val activeCameraInfo: ActiveCameraInfo? = null,
    val cameraStatusNotice: String? = null,
    val overlayBrackets: List<OverlayBracket> = emptyList(),
    val lockedCodes: Int = 0,
    val hasActiveTransfer: Boolean = false,
    val progressFraction: Float = 0f,
    val percentText: String = "0",
    val solvedBlocks: Int = 0,
    val totalBlocks: Int = 0,
    val etaSeconds: Double? = null,
    val framesNew: Int = 0,
    val phase: TransferPhase = TransferPhase.COLLECTING,
    val goodputKbs: Double? = null,
    val showNoSignalToast: Boolean = false,
    val versionVerdict: FrameVerdict? = null,
    val showDiagnostics: Boolean = false,
    val diagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot(),
    val result: ReceivedResult? = null,
    val failureError: String? = null,
    val hasMediaCache: Boolean = false,
    val lockHapticNonce: Int = 0,
    val completeHapticNonce: Int = 0,
    val savedNotice: Boolean = false,
)

class ReceiveViewModel(app: Application) : AndroidViewModel(app) {
    private val prefsRepo = PreferencesRepository(app)
    private val store = FileTransferStore(app)
    private val mediaCache = TempMediaCache(app)

    private val _uiState = MutableStateFlow(
        ReceiveUiState(hasMediaCache = mediaCache.hasCachedMedia()),
    )
    val uiState: StateFlow<ReceiveUiState> = _uiState.asStateFlow()

    private val tracker = RegionTracker()
    private val noSignal = NoSignalHintTimer(8_000L, 15_000L)
    private val decoderLock = Any()

    private var pool: ZxingDecodePool? = null
    private var decoder: LTDecoder? = null
    private var streamKey: String = ""
    private var transferStartMs: Long = 0L
    private var finalized = false
    private var firstLockEmitted = false

    private val captureTimes = ArrayDeque<Long>()
    private val decodeTimes = ArrayDeque<Long>()
    private val timesLock = Any()
    private var statsJob: Job? = null

    init {
        viewModelScope.launch {
            val prefs = prefsRepo.preferences.first()
            _uiState.update {
                it.copy(
                    autoShowReceived = prefs.autoShowReceived,
                    hapticsEnabled = prefs.hapticsEnabled,
                )
            }
            prefsRepo.preferences.collect { updated ->
                _uiState.update {
                    it.copy(
                        autoShowReceived = updated.autoShowReceived,
                        hapticsEnabled = updated.hapticsEnabled,
                    )
                }
            }
        }
    }

    fun setAvailableLenses(lenses: List<LensInfo>) {
        _uiState.update { it.copy(availableLenses = lenses) }
    }

    fun onCameraStarted(info: ActiveCameraInfo) {
        _uiState.update { it.copy(activeCameraInfo = info, cameraStatusNotice = null) }
    }

    fun onCameraSwitchFailed() {
        _uiState.update { it.copy(cameraStatusNotice = "switch_failed") }
    }

    fun setAutoShowReceived(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoShowReceived(enabled) }
    }

    fun updateReceiveSettings(cameraId: String?, width: Int, fps: Int, workers: Int) {
        val clampedWorkers = workers.coerceIn(1, ZxingDecodePool.MAX_WORKERS)
        pool?.resize(clampedWorkers)
        _uiState.update {
            it.copy(
                selectedCameraId = cameraId,
                captureWidth = width,
                captureFps = fps,
                workerCount = clampedWorkers,
            )
        }
    }

    fun selectLens(cameraId: String?) {
        _uiState.update { it.copy(selectedCameraId = cameraId) }
    }

    fun toggleDiagnostics() {
        _uiState.update { it.copy(showDiagnostics = !it.showDiagnostics) }
    }

    fun dismissNoSignal() {
        noSignal.dismiss(SystemClock.elapsedRealtime())
        _uiState.update { it.copy(showNoSignalToast = false) }
    }

    fun startScanning() {
        if (_uiState.value.isCameraActive) return
        resetTransferState()
        val workers = _uiState.value.workerCount
        pool = ZxingDecodePool(
            initialWorkers = workers,
            onDecoded = { sym, ts -> handleDecoded(sym.bytes, sym.box, sym.quad, ts) },
            onSighting = { box, ts -> tracker.noteRegion(box, ts, decoded = false) },
            onFrameAttempted = {},
        )
        noSignal.cameraStarted(SystemClock.elapsedRealtime())
        _uiState.update {
            it.copy(
                stage = ReceiveStage.SCANNING,
                isCameraActive = true,
                result = null,
                failureError = null,
                savedNotice = false,
                showNoSignalToast = false,
                versionVerdict = null,
                hasMediaCache = mediaCache.hasCachedMedia(),
            )
        }
        statsJob?.cancel()
        statsJob = viewModelScope.launch {
            while (isActive) {
                delay(120L)
                tickStats()
            }
        }
    }

    fun stopScanning() {
        statsJob?.cancel()
        statsJob = null
        pool?.shutdown()
        pool = null
        _uiState.update {
            it.copy(
                isCameraActive = false,
                stage = if (it.stage == ReceiveStage.SCANNING) ReceiveStage.IDLE else it.stage,
                overlayBrackets = emptyList(),
            )
        }
    }

    fun receiveAnother() {
        stopScanning()
        resetTransferState()
        _uiState.update {
            it.copy(
                stage = ReceiveStage.IDLE,
                result = null,
                failureError = null,
                savedNotice = false,
                hasActiveTransfer = false,
                hasMediaCache = mediaCache.hasCachedMedia(),
            )
        }
        startScanning()
    }

    private fun resetTransferState() {
        synchronized(decoderLock) {
            decoder = null
            streamKey = ""
            transferStartMs = 0L
            finalized = false
            firstLockEmitted = false
        }
        synchronized(timesLock) {
            captureTimes.clear()
            decodeTimes.clear()
        }
        tracker.reset()
        noSignal.reset()
    }

    fun analyzeFrame(image: ImageProxy) {
        val activePool = pool
        if (activePool == null || finalized || _uiState.value.stage != ReceiveStage.SCANNING) {
            image.close()
            return
        }
        val now = SystemClock.elapsedRealtime()
        synchronized(timesLock) {
            captureTimes.addLast(now)
        }
        if (activePool.freeSlots <= 0) {
            image.close()
            return
        }

        val yFrame = try {
            activePool.captureYFrame(image)
        } finally {
            image.close()
        } ?: return

        val plan = tracker.pruneAndPlanJobs(
            nowMs = now,
            uprightWidth = yFrame.uprightWidth,
            uprightHeight = yFrame.uprightHeight,
            freeSlots = activePool.freeSlots,
        )
        when (plan) {
            ScanPlan.FullFrame -> activePool.submitFullScan(yFrame, now)
            is ScanPlan.Crops -> {
                for (rect in plan.rects) {
                    if (!activePool.submitCropScan(yFrame, rect, now)) break
                }
            }
            ScanPlan.Skip -> Unit
        }
    }

    private fun handleDecoded(
        bytes: ByteArray,
        box: he.opticaltransfer.llo.core.qr.SymbolBox,
        quad: he.opticaltransfer.llo.core.qr.SymbolQuad,
        tsMs: Long,
    ) {
        val now = SystemClock.elapsedRealtime()
        synchronized(timesLock) {
            decodeTimes.addLast(now)
        }
        tracker.noteRegion(box, tsMs, decoded = true, quad = quad)

        val parsed = Protocol.parseFrame(bytes)
        if (parsed == null) {
            val verdict = Protocol.classifyFrame(bytes)
            val speaks = verdict is FrameVerdict.OlderSender ||
                verdict is FrameVerdict.NewerSender ||
                verdict is FrameVerdict.UnsupportedFlags
            if (speaks) {
                noSignal.frameDecoded()
                _uiState.update {
                    if (it.versionVerdict == verdict) it
                    else it.copy(versionVerdict = verdict, showNoSignalToast = false)
                }
            }
            return
        }

        val h = parsed.header
        noSignal.frameDecoded()

        val completedPayload: Triple<ByteArray, UInt, Double>?
        val lockHaptic: Boolean
        synchronized(decoderLock) {
            if (finalized) return
            val identity = Protocol.streamIdentity(h)
            if (decoder == null || streamKey != identity) {
                decoder = LTDecoder(h.k, h.blockLen, h.sessionId, h.totalLen.toInt())
                streamKey = identity
                transferStartMs = now
            }
            val dec = decoder!!
            dec.addFrame(h.seq, parsed.block)
            lockHaptic = !firstLockEmitted
            if (lockHaptic) firstLockEmitted = true

            if (dec.isComplete) {
                finalized = true
                val assembled = dec.assemble()!!
                val elapsed = ((now - transferStartMs).coerceAtLeast(10L)) / 1000.0
                completedPayload = Triple(assembled, h.payloadFnv, elapsed)
            } else {
                completedPayload = null
            }
        }

        if (lockHaptic || _uiState.value.versionVerdict != null || _uiState.value.showNoSignalToast) {
            _uiState.update {
                it.copy(
                    versionVerdict = null,
                    showNoSignalToast = false,
                    lockHapticNonce = if (lockHaptic) it.lockHapticNonce + 1 else it.lockHapticNonce,
                )
            }
        }

        if (completedPayload != null) {
            val (container, expectedFnv, elapsed) = completedPayload
            finishTransfer(container, expectedFnv, elapsed)
        }
    }

    private fun finishTransfer(container: ByteArray, expectedFnv: UInt, elapsedSeconds: Double) {
        statsJob?.cancel()
        statsJob = null
        pool?.shutdown()
        pool = null

        viewModelScope.launch {
            try {
                val (file, textContent, stageUri) = withContext(Dispatchers.Default) {
                    val actualFnv = Protocol.fnv1a(container)
                    if (actualFnv != expectedFnv) {
                        throw OpticalError(OpticalErrorCode.STREAM_CHECKSUM_MISMATCH)
                    }
                    val unpacked = Container.unpackFile(container)
                    if (!Container.verifyFile(unpacked)) {
                        throw OpticalError(OpticalErrorCode.SHA256_FAILED)
                    }
                    val isSnip = Snippet.isSnippet(unpacked)
                    val txt = if (isSnip) Snippet.snippetText(unpacked) else null
                    val autoShow = _uiState.value.autoShowReceived
                    val staged = if (autoShow && (unpacked.type.startsWith("video/") || unpacked.type.startsWith("audio/"))) {
                        mediaCache.stageMedia(unpacked.name, unpacked.bytes)
                    } else null
                    Triple(unpacked, txt, staged)
                }

                val goodput = container.size / 1024.0 / elapsedSeconds.coerceAtLeast(0.01)
                val finalDiag = synchronized(decoderLock) {
                    val dec = decoder
                    DiagnosticsSnapshot(
                        captureFps = _uiState.value.diagnostics.captureFps,
                        decodeFps = _uiState.value.diagnostics.decodeFps,
                        goodputKbs = goodput,
                        elapsedSeconds = elapsedSeconds,
                        framesNew = dec?.framesNew ?: 0,
                        framesDup = dec?.framesDup ?: 0,
                        blocksK = dec?.k ?: 0,
                        blockLen = dec?.blockLen ?: 0,
                        payloadBytes = container.size,
                    )
                }

                _uiState.update {
                    it.copy(
                        stage = ReceiveStage.COMPLETE,
                        isCameraActive = false,
                        overlayBrackets = emptyList(),
                        progressFraction = 1f,
                        percentText = "100",
                        goodputKbs = goodput,
                        diagnostics = finalDiag,
                        hasMediaCache = mediaCache.hasCachedMedia(),
                        completeHapticNonce = it.completeHapticNonce + 1,
                        result = ReceivedResult(
                            file = file,
                            isSnippet = textContent != null,
                            textContent = textContent,
                            elapsedSeconds = elapsedSeconds,
                            goodputKbs = goodput,
                            sha256Hex = Container.sha256Hex(file.sha256),
                            mediaStageUri = stageUri,
                            revealed = it.autoShowReceived,
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        stage = ReceiveStage.FAILED,
                        isCameraActive = false,
                        overlayBrackets = emptyList(),
                        failureError = t.message ?: "Verification failed",
                    )
                }
            }
        }
    }

    fun revealResult() {
        val current = _uiState.value.result ?: return
        if (current.revealed) return
        viewModelScope.launch {
            val staged = if (current.file.type.startsWith("video/") || current.file.type.startsWith("audio/")) {
                withContext(Dispatchers.IO) { mediaCache.stageMedia(current.file.name, current.file.bytes) }
            } else {
                current.mediaStageUri
            }
            _uiState.update {
                it.copy(
                    result = current.copy(revealed = true, mediaStageUri = staged),
                    hasMediaCache = mediaCache.hasCachedMedia(),
                )
            }
        }
    }

    fun saveResultToUri(uri: Uri) {
        val file = _uiState.value.result?.file ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { store.writeBytesToUri(uri, file.bytes) }
                .onSuccess { _uiState.update { it.copy(savedNotice = true) } }
        }
    }

    fun clearMediaCache() {
        mediaCache.clearCache()
        _uiState.update { it.copy(hasMediaCache = false) }
    }

    fun buildShareIntent() = _uiState.value.result?.let { res ->
        if (res.isSnippet && res.textContent != null) store.shareText(res.textContent)
        else store.shareFile(res.file)
    }

    fun copySnippet(text: String): Boolean = store.copyToClipboard("OpticalTransfer", text)

    private fun tickStats() {
        if (finalized) return
        val now = SystemClock.elapsedRealtime()
        val windowMs = 2000L
        val (capFps, decFps) = synchronized(timesLock) {
            while (captureTimes.isNotEmpty() && captureTimes.first < now - windowMs) captureTimes.removeFirst()
            while (decodeTimes.isNotEmpty() && decodeTimes.first < now - windowMs) decodeTimes.removeFirst()
            (captureTimes.size / 2.0) to (decodeTimes.size / 2.0)
        }
        val showHint = noSignal.tick(now)
        val overlays = tracker.visibleOverlays(now)
        val locked = tracker.decodedCount()

        val diag = synchronized(decoderLock) {
            val dec = decoder
            if (dec == null) null
            else {
                val elapsed = ((now - transferStartMs).coerceAtLeast(1L)) / 1000.0
                val usefulFrames = (dec.framesNew - dec.framesRedundant).coerceAtLeast(0)
                val est = Progress.estimateTransferProgress(dec.k, usefulFrames, elapsed, dec.solvedCount)
                val goodput = if (dec.framesNew >= 4) {
                    (usefulFrames * dec.blockLen) /
                        Progress.expectedFountainOverhead(dec.k) /
                        1024.0 /
                        elapsed.coerceAtLeast(0.1)
                } else null
                Triple(dec, est, goodput to elapsed)
            }
        }

        _uiState.update { prev ->
            if (diag == null) {
                prev.copy(
                    overlayBrackets = overlays,
                    lockedCodes = locked,
                    showNoSignalToast = if (showHint) true else prev.showNoSignalToast,
                    diagnostics = prev.diagnostics.copy(captureFps = capFps, decodeFps = decFps),
                )
            } else {
                val (dec, est, rateElapsed) = diag
                val (goodput, elapsed) = rateElapsed
                val pct = est.fraction * 100.0
                val pctText = if (pct < 10.0) {
                    String.format(java.util.Locale.US, "%.1f", pct)
                } else {
                    String.format(java.util.Locale.US, "%.0f", pct)
                }
                prev.copy(
                    hasActiveTransfer = true,
                    overlayBrackets = overlays,
                    lockedCodes = locked,
                    progressFraction = est.fraction.toFloat(),
                    percentText = pctText,
                    solvedBlocks = dec.solvedCount,
                    totalBlocks = dec.k,
                    etaSeconds = est.etaSeconds,
                    framesNew = dec.framesNew,
                    phase = est.phase,
                    goodputKbs = goodput,
                    showNoSignalToast = if (showHint) true else prev.showNoSignalToast,
                    diagnostics = DiagnosticsSnapshot(
                        captureFps = capFps,
                        decodeFps = decFps,
                        goodputKbs = goodput ?: 0.0,
                        elapsedSeconds = elapsed,
                        framesNew = dec.framesNew,
                        framesDup = dec.framesDup,
                        blocksK = dec.k,
                        blockLen = dec.blockLen,
                        payloadBytes = dec.totalLen,
                    ),
                )
            }
        }
    }

    override fun onCleared() {
        statsJob?.cancel()
        pool?.shutdown()
    }

    companion object {
        val DEFAULT_WIDTH_OPTIONS = SendSettings.CAPTURE_WIDTH_OPTIONS
        val DEFAULT_FPS_OPTIONS = SendSettings.CAPTURE_FPS_OPTIONS
    }
}
