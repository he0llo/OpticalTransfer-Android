package he.opticaltransfer.llo.feature.send

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.core.protocol.SendSettings
import he.opticaltransfer.llo.core.qr.EccLevel
import he.opticaltransfer.llo.ui.theme.TabularNumStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SendSettingsSheet(
    currentFps: Int,
    currentFrameBytes: Int,
    currentEcc: EccLevel,
    currentGridCodes: Int,
    currentDisplayFraction: Float,
    onApply: (fps: Int, frameBytes: Int, ecc: EccLevel, gridCodes: Int, displayFraction: Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var fps by remember { mutableIntStateOf(currentFps) }
    var frameBytes by remember { mutableIntStateOf(currentFrameBytes) }
    var ecc by remember { mutableStateOf(currentEcc) }
    var gridCodes by remember { mutableIntStateOf(currentGridCodes) }
    var displayFraction by remember { mutableFloatStateOf(currentDisplayFraction) }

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
                text = stringResource(R.string.send_settings_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            SettingGroupLabel(stringResource(R.string.send_setting_fps))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SendSettings.TX_FPS_OPTIONS.forEach { option ->
                    FilterChip(
                        selected = fps == option,
                        onClick = { fps = option },
                        label = { Text("$option fps", style = TabularNumStyle) },
                    )
                }
            }
            if (fps == 60) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                ) {
                    Text(
                        text = stringResource(R.string.send_fps_note_60hz),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            SettingGroupLabel(stringResource(R.string.send_setting_bytes))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SendSettings.FRAME_BYTES_OPTIONS.forEach { option ->
                    FilterChip(
                        selected = frameBytes == option,
                        onClick = { frameBytes = option },
                        label = { Text("$option B", style = TabularNumStyle) },
                    )
                }
            }

            SettingGroupLabel(stringResource(R.string.send_setting_ecc))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EccLevel.entries.forEach { level ->
                    FilterChip(
                        selected = ecc == level,
                        onClick = { ecc = level },
                        label = { Text(level.label) },
                    )
                }
            }

            SettingGroupLabel(stringResource(R.string.send_setting_layout))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SendSettings.GRID_CODE_OPTIONS.forEach { count ->
                    val label = when (count) {
                        2 -> stringResource(R.string.send_layout_2)
                        4 -> stringResource(R.string.send_layout_4)
                        6 -> stringResource(R.string.send_layout_6)
                        else -> stringResource(R.string.send_layout_1)
                    }
                    FilterChip(
                        selected = gridCodes == count,
                        onClick = { gridCodes = count },
                        label = { Text(label) },
                    )
                }
            }

            SettingGroupLabel("${stringResource(R.string.send_setting_scale)}: ${(displayFraction * 100).toInt()}%")
            Slider(
                value = displayFraction,
                onValueChange = { displayFraction = it },
                valueRange = 0.55f..1.0f,
            )

            FilledTonalButton(
                onClick = {
                    onApply(fps, frameBytes, ecc, gridCodes, displayFraction)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}

@Composable
private fun SettingGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
