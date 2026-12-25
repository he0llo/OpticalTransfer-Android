package he.opticaltransfer.llo.feature.send

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.core.protocol.CompressionMode
import he.opticaltransfer.llo.core.protocol.Container
import he.opticaltransfer.llo.core.protocol.Progress
import he.opticaltransfer.llo.core.protocol.SendPreset
import he.opticaltransfer.llo.core.protocol.Snippet
import he.opticaltransfer.llo.ui.components.QrStageCanvas
import he.opticaltransfer.llo.ui.components.TelemetryGrid
import he.opticaltransfer.llo.ui.components.TelemetryMetric
import he.opticaltransfer.llo.ui.theme.TabularNumStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendScreen(
    viewModel: SendViewModel,
    onFullscreenChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.selectFileUri(uri)
    }

    val exportSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(state.exportState.format.mimeType),
    ) { uri ->
        if (uri != null) viewModel.exportToUri(uri)
    }

    // Keep screen on while streaming & boost brightness in fullscreen when enabled
    DisposableEffect(state.isStreaming, state.isFullscreen, state.autoMaxBrightness) {
        val window = activity?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (state.isStreaming) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (state.isFullscreen && state.autoMaxBrightness && window != null) {
            val lp = window.attributes
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            window.attributes = lp
        }
        onFullscreenChanged(state.isFullscreen)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null && state.isFullscreen && state.autoMaxBrightness) {
                val lp = window.attributes
                lp.screenBrightness = prevBrightness
                window.attributes = lp
            }
            onFullscreenChanged(false)
        }
    }

    if (state.isFullscreen) {
        BackHandler { viewModel.toggleFullscreen(false) }
        QrStageCanvas(
            bitmap = state.qrBitmap,
            qrAspectRatio = state.qrAspectRatio,
            displaySizeFraction = 1f,
            isFullscreen = true,
            frameCounterLabel = "#${state.frameSeq}",
            onToggleFullscreen = { viewModel.toggleFullscreen(false) },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header title
        Text(
            text = stringResource(R.string.send_title),
            style = MaterialTheme.typography.displaySmall,
        )

        // Mode segmented button
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = state.mode == SendMode.FILE,
                onClick = { viewModel.setMode(SendMode.FILE) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = {
                    SegmentedButtonDefaults.Icon(active = state.mode == SendMode.FILE) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(16.dp))
                    }
                },
            ) {
                Text(stringResource(R.string.send_mode_file))
            }
            SegmentedButton(
                selected = state.mode == SendMode.SNIPPET,
                onClick = { viewModel.setMode(SendMode.SNIPPET) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = {
                    SegmentedButtonDefaults.Icon(active = state.mode == SendMode.SNIPPET) {
                        Icon(Icons.Rounded.Description, null, modifier = Modifier.size(16.dp))
                    }
                },
            ) {
                Text(stringResource(R.string.send_mode_snippet))
            }
        }

        // Input card (File or Text)
        if (state.mode == SendMode.FILE) {
            FilePickerCard(
                armed = state.armed,
                isPreparing = state.isPreparing,
                onPickFile = { filePicker.launch(arrayOf("*/*")) },
                onStop = viewModel::stopStream,
            )
        } else {
            SnippetComposerCard(
                text = state.snippetText,
                isStreaming = state.isStreaming,
                isPreparing = state.isPreparing,
                onTextChange = viewModel::updateSnippetText,
                onPaste = viewModel::pasteFromClipboard,
                onClear = viewModel::clearSnippet,
                onStart = viewModel::startSnippetStream,
                onStop = viewModel::stopStream,
            )
        }

        // Error / capacity warning banner
        if (state.error != null || state.capacitySuggestionBytes != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null)
                    val msg = state.error ?: stringResource(
                        R.string.send_capacity_error,
                        Progress.formatBytes(state.armed?.container?.size?.toLong() ?: 0L),
                        (state.capacityNeededBlocks ?: 0).toString(),
                        state.frameBytes,
                        "65535",
                        state.capacitySuggestionBytes ?: 1465,
                    )
                    Text(msg, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Switchable speed presets + tune button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PresetChip(
                title = stringResource(R.string.send_preset_robust),
                selected = state.activePreset == SendPreset.ROBUST,
                onClick = { viewModel.applyPreset(SendPreset.ROBUST) },
            )
            PresetChip(
                title = stringResource(R.string.send_preset_balanced),
                selected = state.activePreset == SendPreset.BALANCED,
                onClick = { viewModel.applyPreset(SendPreset.BALANCED) },
            )
            PresetChip(
                title = stringResource(R.string.send_preset_max_speed),
                selected = state.activePreset == SendPreset.MAX_SPEED,
                onClick = { viewModel.applyPreset(SendPreset.MAX_SPEED) },
            )
            IconButton(onClick = { showSettingsSheet = true }) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.send_tune),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Live QR stage
        AnimatedVisibility(visible = state.isStreaming && state.qrBitmap != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.stallSeconds != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.send_stall_warning,
                                String.format(java.util.Locale.US, "%.1f", state.stallSeconds),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                QrStageCanvas(
                    bitmap = state.qrBitmap,
                    qrAspectRatio = state.qrAspectRatio,
                    displaySizeFraction = state.displaySizeFraction,
                    isFullscreen = false,
                    frameCounterLabel = "#${state.frameSeq}",
                    onToggleFullscreen = { viewModel.toggleFullscreen(true) },
                )

                Text(
                    text = "${stringResource(R.string.send_fullscreen_hint)} · ${stringResource(R.string.send_brightness_hint)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val specs = state.specs
                if (specs != null) {
                    val compText = if (specs.compression == CompressionMode.GZIP) {
                        stringResource(R.string.send_compression_gzip, Progress.formatBytes(specs.transmittedSize.toLong()))
                    } else {
                        stringResource(R.string.send_compression_none)
                    }
                    val qrLabel = "V${specs.qrVersion}${if (specs.gridCodes > 1) " ×${specs.gridCodes}" else ""} · ${specs.ecc.label}"
                    TelemetryGrid(
                        metrics = listOf(
                            TelemetryMetric(stringResource(R.string.send_spec_tx_rate), "${specs.txFps} fps" + if (specs.gridCodes > 1) " ×${specs.gridCodes}" else "", highlightAmber = true),
                            TelemetryMetric(stringResource(R.string.send_spec_frame_bytes), "${specs.frameBytes} B"),
                            TelemetryMetric(stringResource(R.string.send_spec_qr), qrLabel),
                            TelemetryMetric(stringResource(R.string.send_spec_blocks), "K = ${specs.k}"),
                            TelemetryMetric(stringResource(R.string.send_spec_compression), compText),
                            TelemetryMetric(stringResource(R.string.send_spec_payload), Progress.formatBytes(specs.originalSize.toLong())),
                        ),
                        columns = 2,
                    )
                }

                OutlinedButton(
                    onClick = {
                        viewModel.refreshExportEstimate()
                        showExportSheet = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.MovieCreation, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.export_action))
                }
            }
        }

        Spacer(Modifier.height(92.dp))
    }

    if (showSettingsSheet) {
        SendSettingsSheet(
            currentFps = state.txFps,
            currentFrameBytes = state.frameBytes,
            currentEcc = state.ecc,
            currentGridCodes = state.gridCodes,
            currentDisplayFraction = state.displaySizeFraction,
            onApply = viewModel::updateSettings,
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showExportSheet) {
        ExportSheet(
            state = state.exportState,
            onUpdateOptions = viewModel::updateExportOptions,
            onStartExport = { exportSaver.launch(viewModel.suggestedExportFileName()) },
            onCancelExport = viewModel::cancelExport,
            onDismiss = { showExportSheet = false },
        )
    }
}

@Composable
private fun PresetChip(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(title, maxLines = 1) },
    )
}

@Composable
private fun FilePickerCard(
    armed: ArmedPayload?,
    isPreparing: Boolean,
    onPickFile: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isPreparing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.send_preparing), style = MaterialTheme.typography.bodyMedium)
                }
            } else if (armed == null) {
                Text(
                    text = stringResource(R.string.send_any_file_limit, Container.MAX_FILE_LABEL),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onPickFile,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.send_select_file))
                }
            } else {
                Text(
                    text = stringResource(R.string.send_streaming, armed.name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(Progress.formatBytes(armed.originalSize.toLong()))
                        if (armed.compression == CompressionMode.GZIP) {
                            append(" → ")
                            append(Progress.formatBytes(armed.transmittedSize.toLong()))
                            append(" (gzip)")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall.merge(TabularNumStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(onClick = onPickFile, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.send_change_file))
                    }
                    OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.send_stop_transfer))
                    }
                }
            }
        }
    }
}

@Composable
private fun SnippetComposerCard(
    text: String,
    isStreaming: Boolean,
    isPreparing: Boolean,
    onTextChange: (String) -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val utf8Bytes = remember(text) { text.toByteArray(Charsets.UTF_8).size }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.send_snippet_label, Snippet.MAX_SNIPPET_LABEL),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.send_bytes_counter,
                        Progress.formatBytes(utf8Bytes.toLong()),
                        Snippet.MAX_SNIPPET_LABEL,
                    ),
                    style = MaterialTheme.typography.labelSmall.merge(TabularNumStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = { Text(stringResource(R.string.send_snippet_placeholder)) },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onPaste) {
                    Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.action_paste))
                }
                if (text.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.action_clear))
                    }
                }
                Spacer(Modifier.weight(1f))
                if (isStreaming) {
                    FilledTonalButton(onClick = onStop) {
                        Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.action_stop))
                    }
                } else {
                    Button(
                        onClick = onStart,
                        enabled = !isPreparing && text.isNotBlank(),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.send_start_text_stream))
                    }
                }
            }
        }
    }
}
