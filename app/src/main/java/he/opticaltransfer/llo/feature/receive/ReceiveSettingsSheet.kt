package he.opticaltransfer.llo.feature.receive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.core.camera.ActiveCameraInfo
import he.opticaltransfer.llo.core.camera.LensInfo
import he.opticaltransfer.llo.core.qr.ZxingDecodePool
import he.opticaltransfer.llo.ui.theme.TabularNumStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReceiveSettingsSheet(
    lenses: List<LensInfo>,
    selectedCameraId: String?,
    captureWidth: Int,
    captureFps: Int,
    workerCount: Int,
    autoShowReceived: Boolean,
    activeCameraInfo: ActiveCameraInfo?,
    onApply: (cameraId: String?, width: Int, fps: Int, workers: Int) -> Unit,
    onToggleAutoShow: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var lensId by remember { mutableStateOf(selectedCameraId) }
    var width by remember { mutableIntStateOf(captureWidth) }
    var fps by remember { mutableIntStateOf(captureFps) }
    var workers by remember { mutableIntStateOf(workerCount) }
    val maxWorkers = remember { Runtime.getRuntime().availableProcessors().coerceIn(1, ZxingDecodePool.MAX_WORKERS) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.receive_settings_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            if (activeCameraInfo != null) {
                Text(
                    text = stringResource(
                        R.string.receive_camera_actual,
                        activeCameraInfo.resolution,
                        activeCameraInfo.fps,
                        workers,
                    ),
                    style = MaterialTheme.typography.bodySmall.merge(TabularNumStyle),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (lenses.size > 1) {
                Text(stringResource(R.string.receive_setting_camera), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = lensId == null,
                        onClick = { lensId = null },
                        label = { Text(stringResource(R.string.receive_camera_auto)) },
                    )
                    lenses.forEach { lens ->
                        FilterChip(
                            selected = lensId == lens.cameraId,
                            onClick = { lensId = lens.cameraId },
                            label = { Text(lens.label) },
                        )
                    }
                }
            }

            Text(stringResource(R.string.receive_setting_width), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReceiveViewModel.DEFAULT_WIDTH_OPTIONS.forEach { w ->
                    FilterChip(
                        selected = width == w,
                        onClick = { width = w },
                        label = { Text("${w}px", style = TabularNumStyle) },
                    )
                }
            }

            Text(stringResource(R.string.receive_setting_fps), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReceiveViewModel.DEFAULT_FPS_OPTIONS.forEach { f ->
                    FilterChip(
                        selected = fps == f,
                        onClick = { fps = f },
                        label = { Text("$f fps", style = TabularNumStyle) },
                    )
                }
            }

            Text(stringResource(R.string.receive_setting_workers), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..maxWorkers).forEach { count ->
                    FilterChip(
                        selected = workers == count,
                        onClick = { workers = count },
                        label = { Text("$count", style = TabularNumStyle) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.receive_auto_show),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.receive_auto_show_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoShowReceived,
                    onCheckedChange = onToggleAutoShow,
                )
            }

            FilledTonalButton(
                onClick = {
                    onApply(lensId, width, fps, workers)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}
