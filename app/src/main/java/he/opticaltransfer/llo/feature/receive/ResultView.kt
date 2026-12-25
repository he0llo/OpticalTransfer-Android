package he.opticaltransfer.llo.feature.receive

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.core.protocol.CompressionMode
import he.opticaltransfer.llo.core.protocol.Progress
import he.opticaltransfer.llo.ui.components.TelemetryGrid
import he.opticaltransfer.llo.ui.components.TelemetryMetric
import he.opticaltransfer.llo.ui.theme.LocalOpticalColors
import he.opticaltransfer.llo.ui.theme.MonoTelemetryStyle
import he.opticaltransfer.llo.ui.theme.TabularNumStyle

@Composable
fun ResultView(
    result: ReceivedResult,
    diagnostics: DiagnosticsSnapshot,
    hasMediaCache: Boolean,
    savedNotice: Boolean,
    onReveal: () -> Unit,
    onCopy: (String) -> Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onClearCache: () -> Unit,
    onReceiveAnother: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val optical = LocalOpticalColors.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    var showSummary by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Verified header badge
        Surface(
            shape = CircleShape,
            color = optical.verifiedContainer,
            contentColor = optical.onVerifiedContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.result_sha_verified), style = MaterialTheme.typography.labelLarge)
            }
        }

        Text(
            text = stringResource(if (result.isSnippet) R.string.result_text_received else R.string.result_complete),
            style = MaterialTheme.typography.headlineSmall,
        )

        val statsText = buildString {
            append(
                stringResource(
                    R.string.result_stats,
                    Progress.formatBytes(result.file.bytes.size.toLong()),
                    String.format(java.util.Locale.US, "%.1fs", result.elapsedSeconds),
                    String.format(java.util.Locale.US, "%.1f KB/s", result.goodputKbs),
                ),
            )
            if (result.file.compression == CompressionMode.GZIP) {
                append(" · ")
                append(stringResource(R.string.result_gzip_decompressed))
            }
        }
        Text(
            text = statsText,
            style = MaterialTheme.typography.bodyMedium.merge(TabularNumStyle),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Content card (privacy shielded if auto-show off and not yet revealed)
        val mime = result.file.type
        val isPreviewable = result.isSnippet || mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/")

        if (isPreviewable && !result.revealed) {
            val noun = when {
                result.isSnippet -> stringResource(R.string.result_media_text)
                mime.startsWith("image/") -> stringResource(R.string.result_media_image)
                mime.startsWith("video/") -> stringResource(R.string.result_media_video)
                else -> stringResource(R.string.result_media_audio)
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(stringResource(R.string.result_privacy_masked), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.result_privacy_hint, noun),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onReveal) {
                        Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.action_show))
                    }
                }
            }
        } else if (result.isSnippet && result.textContent != null) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionContainer {
                    Text(
                        text = result.textContent,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else if (mime.startsWith("image/")) {
            ZoomableImageCard(result.file.bytes)
        } else if ((mime.startsWith("video/") || mime.startsWith("audio/")) && result.mediaStageUri != null) {
            MediaPreviewCard(result.mediaStageUri, isVideo = mime.startsWith("video/"))
        } else {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = if (result.isSnippet) Icons.Rounded.Description else Icons.AutoMirrored.Rounded.InsertDriveFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = result.file.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${result.file.type} · ${Progress.formatBytes(result.file.bytes.size.toLong())}",
                            style = MaterialTheme.typography.bodySmall.merge(TabularNumStyle),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // SHA-256 fingerprint pill
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "SHA-256  ${result.sha256Hex.take(16)}…${result.sha256Hex.takeLast(12)}",
                style = MonoTelemetryStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        // Primary action row
        if (result.isSnippet && result.textContent != null) {
            Button(
                onClick = {
                    val ok = onCopy(result.textContent)
                    copiedLabel = if (ok) "copied" else "failed"
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    when (copiedLabel) {
                        "copied" -> stringResource(R.string.action_copied)
                        "failed" -> stringResource(R.string.action_copy_failed)
                        else -> stringResource(R.string.action_copy)
                    },
                )
            }
        } else {
            Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.SaveAlt, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.result_save_file, result.file.name))
            }
        }

        if (savedNotice) {
            Text(
                text = stringResource(R.string.result_saved),
                style = MaterialTheme.typography.labelLarge,
                color = optical.verified,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.action_share))
            }
            OutlinedButton(onClick = onReceiveAnother, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.result_receive_another))
            }
        }

        if (hasMediaCache) {
            TextButton(onClick = onClearCache, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Icon(Icons.Rounded.DeleteSweep, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.result_clear_cache))
            }
        }

        // Collapsible transfer summary
        TextButton(
            onClick = { showSummary = !showSummary },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.receive_summary_title))
            Spacer(Modifier.weight(1f))
            Icon(if (showSummary) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        AnimatedVisibility(visible = showSummary) {
            TelemetryGrid(
                metrics = listOf(
                    TelemetryMetric(stringResource(R.string.receive_metric_goodput), String.format(java.util.Locale.US, "%.1f KB/s", diagnostics.goodputKbs), highlightAmber = true),
                    TelemetryMetric(stringResource(R.string.receive_metric_elapsed), String.format(java.util.Locale.US, "%.1f s", diagnostics.elapsedSeconds)),
                    TelemetryMetric(stringResource(R.string.receive_metric_frames), "${diagnostics.framesNew} / ${diagnostics.framesDup}"),
                    TelemetryMetric(stringResource(R.string.receive_metric_blocks), "${diagnostics.blocksK}"),
                    TelemetryMetric(stringResource(R.string.receive_metric_block_len), "${diagnostics.blockLen} B"),
                    TelemetryMetric(stringResource(R.string.receive_metric_payload), Progress.formatBytes(diagnostics.payloadBytes.toLong())),
                ),
            )
        }
        Spacer(Modifier.height(92.dp))
    }
}

@Composable
private fun ZoomableImageCard(bytes: ByteArray) {
    val bmp = remember(bytes) {
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
    } ?: return
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
            .clip(MaterialTheme.shapes.large),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 4f)
                        scale = next
                        if (next == 1f) {
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            offsetX += pan.x
                            offsetY += pan.y
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY,
                    ),
            )
        }
    }
}

@Composable
private fun MediaPreviewCard(uri: android.net.Uri, isVideo: Boolean) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = false
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isVideo) 240.dp else 96.dp)
            .clip(MaterialTheme.shapes.large),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
