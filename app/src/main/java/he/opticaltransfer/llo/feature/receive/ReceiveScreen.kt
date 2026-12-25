package he.opticaltransfer.llo.feature.receive

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.core.camera.CameraController
import he.opticaltransfer.llo.core.protocol.FrameVerdict
import he.opticaltransfer.llo.core.protocol.Progress
import he.opticaltransfer.llo.core.protocol.TransferPhase
import he.opticaltransfer.llo.ui.components.NoSignalAssistSheet
import he.opticaltransfer.llo.ui.components.OpticalProgressHud
import he.opticaltransfer.llo.ui.components.TelemetryGrid
import he.opticaltransfer.llo.ui.components.TelemetryMetric
import he.opticaltransfer.llo.ui.components.ViewfinderOverlay

@Composable
fun ReceiveScreen(
    viewModel: ReceiveViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showNoSignalSheet by remember { mutableStateOf(false) }

    val cameraController = remember { CameraController(context) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (granted) {
            viewModel.setAvailableLenses(cameraController.enumerateLenses())
            viewModel.startScanning()
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(state.result?.file?.type ?: "application/octet-stream"),
    ) { uri ->
        if (uri != null) viewModel.saveResultToUri(uri)
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            viewModel.setAvailableLenses(cameraController.enumerateLenses())
        }
    }

    // Trigger subtle haptics on lock-on and transfer completion
    LaunchedEffect(state.lockHapticNonce) {
        if (state.lockHapticNonce > 0 && state.hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    LaunchedEffect(state.completeHapticNonce) {
        if (state.completeHapticNonce > 0 && state.hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Bind / rebind camera when scanning or lens/capture settings change
    DisposableEffect(
        state.isCameraActive,
        hasPermission,
        state.selectedCameraId,
        state.captureWidth,
        state.captureFps,
    ) {
        if (state.isCameraActive && hasPermission) {
            cameraController.start(
                lifecycleOwner = lifecycleOwner,
                previewView = previewView,
                cameraId = state.selectedCameraId,
                captureWidth = state.captureWidth,
                targetFps = state.captureFps,
                onFrame = viewModel::analyzeFrame,
                onStarted = viewModel::onCameraStarted,
                onError = { viewModel.onCameraSwitchFailed() },
            )
        } else {
            cameraController.stop()
        }
        onDispose {
            cameraController.stop()
        }
    }

    DisposableEffect(Unit) {
        onDispose { cameraController.shutdown() }
    }

    when (state.stage) {
        ReceiveStage.COMPLETE -> {
            val result = state.result
            if (result != null) {
                ResultView(
                    result = result,
                    diagnostics = state.diagnostics,
                    hasMediaCache = state.hasMediaCache,
                    savedNotice = state.savedNotice,
                    onReveal = viewModel::revealResult,
                    onCopy = viewModel::copySnippet,
                    onSave = { saveLauncher.launch(result.file.name) },
                    onShare = {
                        viewModel.buildShareIntent()?.let { intent ->
                            context.startActivity(Intent.createChooser(intent, null))
                        }
                    },
                    onClearCache = viewModel::clearMediaCache,
                    onReceiveAnother = viewModel::receiveAnother,
                    modifier = modifier,
                )
            }
        }

        ReceiveStage.FAILED -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(Modifier.size(16.dp))
                Text(stringResource(R.string.result_failed_title), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.size(8.dp))
                Text(
                    text = state.failureError ?: stringResource(R.string.result_failed_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(20.dp))
                Button(onClick = viewModel::receiveAnother) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }

        ReceiveStage.IDLE -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.receive_title),
                    style = MaterialTheme.typography.displaySmall,
                )

                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(64.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (hasPermission) Icons.Rounded.QrCodeScanner else Icons.Rounded.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }

                        if (!hasPermission) {
                            Text(
                                text = stringResource(R.string.receive_permission_title),
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.receive_permission_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.receive_grant_camera))
                            }
                            TextButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                        },
                                    )
                                },
                            ) {
                                Text(stringResource(R.string.receive_open_settings))
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.receive_searching),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = viewModel::startScanning,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.receive_start_camera))
                            }
                            OutlinedButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.receive_settings_title))
                            }
                        }
                    }
                }
                Spacer(Modifier.size(12.dp))
            }
        }

        ReceiveStage.SCANNING -> {
            val camInfo = state.activeCameraInfo
            val uprightW = if (camInfo != null) {
                if (camInfo.rotationDegrees % 180 == 0) camInfo.sensorWidth else camInfo.sensorHeight
            } else 3
            val uprightH = if (camInfo != null) {
                if (camInfo.rotationDegrees % 180 == 0) camInfo.sensorHeight else camInfo.sensorWidth
            } else 4
            val viewAspect = (uprightW.toFloat() / uprightH.toFloat()).coerceIn(0.45f, 2.2f)

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 86.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Top floating controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(onClick = viewModel::stopScanning) {
                        Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.receive_stop_camera))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (state.availableLenses.size > 1) {
                            IconButton(
                                onClick = {
                                    val idx = state.availableLenses.indexOfFirst { it.cameraId == state.selectedCameraId }
                                    val next = state.availableLenses[(idx + 1) % state.availableLenses.size]
                                    viewModel.selectLens(next.cameraId)
                                },
                            ) {
                                Icon(Icons.Rounded.Cameraswitch, stringResource(R.string.receive_setting_camera))
                            }
                        }
                        IconButton(onClick = viewModel::toggleDiagnostics) {
                            Icon(
                                Icons.Rounded.Analytics,
                                contentDescription = stringResource(R.string.receive_diagnostics_title),
                                tint = if (state.showDiagnostics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(Icons.Rounded.Tune, stringResource(R.string.receive_settings_title))
                        }
                    }
                }

                // Wire v3 version verdict banner
                val verdict = state.versionVerdict
                if (verdict != null) {
                    val message = when (verdict) {
                        is FrameVerdict.OlderSender -> stringResource(R.string.verdict_older_sender, verdict.version)
                        is FrameVerdict.NewerSender -> stringResource(R.string.verdict_newer_sender, verdict.version)
                        is FrameVerdict.UnsupportedFlags -> stringResource(R.string.verdict_unsupported_flags)
                        else -> null
                    }
                    if (message != null) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.WarningAmber, null, modifier = Modifier.size(18.dp))
                                Text(message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                // No-signal toast pill
                AnimatedVisibility(visible = state.showNoSignalToast) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Lightbulb, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = stringResource(R.string.receive_no_signal),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { showNoSignalSheet = true }) {
                                Text(stringResource(R.string.action_help))
                            }
                            TextButton(onClick = viewModel::dismissNoSignal) {
                                Text(stringResource(R.string.action_dismiss))
                            }
                        }
                    }
                }

                // Viewfinder container matched to true aspect ratio
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(viewAspect)
                            .clip(MaterialTheme.shapes.large)
                            .background(Color.Black)
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    cameraController.focusAt(previewView, offset.x, offset.y)
                                }
                            },
                    ) {
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize(),
                        )
                        ViewfinderOverlay(
                            brackets = state.overlayBrackets,
                            sourceWidth = uprightW,
                            sourceHeight = uprightH,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (state.hasActiveTransfer) {
                            val etaLabel = when {
                                state.etaSeconds != null -> stringResource(
                                    R.string.receive_eta_frames,
                                    Progress.formatDuration(state.etaSeconds!!),
                                    state.framesNew.toString(),
                                )
                                state.phase == TransferPhase.DECODING -> stringResource(
                                    R.string.receive_decoding_frames,
                                    state.framesNew.toString(),
                                )
                                else -> stringResource(R.string.receive_estimating_time)
                            }
                            OpticalProgressHud(
                                progressFraction = state.progressFraction,
                                percentText = state.percentText,
                                solvedBlocks = state.solvedBlocks,
                                totalBlocks = state.totalBlocks,
                                etaLabel = etaLabel,
                                goodputKbs = state.goodputKbs,
                                lockedCodes = state.lockedCodes,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(12.dp),
                            )
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xB30E1319),
                                contentColor = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(14.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.receive_searching),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

                // Expandable live diagnostics drawer
                AnimatedVisibility(visible = state.showDiagnostics) {
                    val d = state.diagnostics
                    TelemetryGrid(
                        metrics = listOf(
                            TelemetryMetric(stringResource(R.string.receive_metric_cap), String.format(java.util.Locale.US, "%.0f", d.captureFps)),
                            TelemetryMetric(stringResource(R.string.receive_metric_dec), String.format(java.util.Locale.US, "%.1f", d.decodeFps), highlightAmber = true),
                            TelemetryMetric(stringResource(R.string.receive_metric_goodput), String.format(java.util.Locale.US, "%.1f KB/s", d.goodputKbs), highlightAmber = true),
                            TelemetryMetric(stringResource(R.string.receive_metric_frames), "${d.framesNew} / ${d.framesDup}"),
                            TelemetryMetric(stringResource(R.string.receive_metric_blocks), if (d.blocksK > 0) "${d.blocksK}" else "—"),
                            TelemetryMetric(stringResource(R.string.receive_metric_block_len), if (d.blockLen > 0) "${d.blockLen} B" else "—"),
                        ),
                        columns = 3,
                    )
                }
            }
        }
    }

    if (showSettingsSheet) {
        ReceiveSettingsSheet(
            lenses = state.availableLenses,
            selectedCameraId = state.selectedCameraId,
            captureWidth = state.captureWidth,
            captureFps = state.captureFps,
            workerCount = state.workerCount,
            autoShowReceived = state.autoShowReceived,
            activeCameraInfo = state.activeCameraInfo,
            onApply = viewModel::updateReceiveSettings,
            onToggleAutoShow = viewModel::setAutoShowReceived,
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showNoSignalSheet) {
        NoSignalAssistSheet(
            onDismiss = {
                showNoSignalSheet = false
                viewModel.dismissNoSignal()
            },
        )
    }
}
