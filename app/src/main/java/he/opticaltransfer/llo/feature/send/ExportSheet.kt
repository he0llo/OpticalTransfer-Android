package he.opticaltransfer.llo.feature.send

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.core.export.AnimationExporter
import he.opticaltransfer.llo.core.export.ExportFormat
import he.opticaltransfer.llo.core.protocol.Progress
import he.opticaltransfer.llo.ui.theme.LocalOpticalColors
import he.opticaltransfer.llo.ui.theme.TabularNumStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportSheet(
    state: ExportUiState,
    onUpdateOptions: (ExportFormat, Int, Int, Int) -> Unit,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.export_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = stringResource(R.string.export_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(R.string.export_format), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.format == ExportFormat.APNG,
                    enabled = !state.isExporting,
                    onClick = { onUpdateOptions(ExportFormat.APNG, state.fps, state.scale, state.cycles) },
                    label = { Text(stringResource(R.string.export_format_apng)) },
                )
                FilterChip(
                    selected = state.format == ExportFormat.ZIP,
                    enabled = !state.isExporting,
                    onClick = { onUpdateOptions(ExportFormat.ZIP, state.fps, state.scale, state.cycles) },
                    label = { Text(stringResource(R.string.export_format_zip)) },
                )
            }

            Text(stringResource(R.string.export_fps), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30, 60).forEach { fps ->
                    FilterChip(
                        selected = state.fps == fps,
                        enabled = !state.isExporting,
                        onClick = { onUpdateOptions(state.format, fps, state.scale, state.cycles) },
                        label = { Text("$fps fps", style = TabularNumStyle) },
                    )
                }
            }

            Text(stringResource(R.string.export_scale), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 4, 8).forEach { scale ->
                    FilterChip(
                        selected = state.scale == scale,
                        enabled = !state.isExporting,
                        onClick = { onUpdateOptions(state.format, state.fps, scale, state.cycles) },
                        label = { Text("${scale}×") },
                    )
                }
            }

            Text(stringResource(R.string.export_cycles), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3, 4, 5).forEach { cycles ->
                    FilterChip(
                        selected = state.cycles == cycles,
                        enabled = !state.isExporting,
                        onClick = { onUpdateOptions(state.format, state.fps, state.scale, cycles) },
                        label = { Text("$cycles") },
                    )
                }
            }

            if (state.overZipLimit) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        text = stringResource(
                            R.string.export_zip_limit,
                            state.plannedFrames.toString(),
                            AnimationExporter.ZIP_MAX_FRAMES.toString(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else if (state.isExporting) {
                val frac = if (state.progressTotal > 0) state.progressDone.toFloat() / state.progressTotal else 0f
                Text(
                    text = stringResource(
                        R.string.export_progress,
                        (frac * 100).toInt(),
                        state.progressDone,
                        state.progressTotal,
                    ),
                    style = MaterialTheme.typography.bodyMedium.merge(TabularNumStyle),
                )
                LinearProgressIndicator(
                    progress = { frac },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                val durationStr = Progress.formatDuration(state.plannedFrames.toDouble() / state.fps.toDouble())
                Text(
                    text = stringResource(
                        R.string.export_estimate,
                        state.plannedFrames.toString(),
                        Progress.formatBytes(state.estimatedBytes),
                        durationStr,
                    ),
                    style = MaterialTheme.typography.bodyMedium.merge(TabularNumStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state.completed) {
                Text(
                    text = stringResource(R.string.export_done),
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalOpticalColors.current.verified,
                )
            }
            if (state.errorMessage != null) {
                Text(
                    text = stringResource(R.string.export_failed, state.errorMessage),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (state.isExporting) {
                OutlinedButton(onClick = onCancelExport, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_cancel))
                }
            } else {
                Button(
                    onClick = onStartExport,
                    enabled = !state.overZipLimit && state.plannedFrames > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.export_start))
                }
            }
        }
    }
}
