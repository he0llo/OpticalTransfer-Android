package he.opticaltransfer.llo.feature.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import he.opticaltransfer.llo.BuildConfig
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.core.protocol.Progress
import he.opticaltransfer.llo.core.protocol.SendPreset
import he.opticaltransfer.llo.ui.theme.TabularNumStyle
import he.opticaltransfer.llo.ui.theme.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.prefs

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.displaySmall,
        )

        // Appearance
        SectionCard(title = stringResource(R.string.settings_section_appearance)) {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    ThemeMode.SYSTEM to R.string.settings_theme_system,
                    ThemeMode.DARK to R.string.settings_theme_dark,
                    ThemeMode.LIGHT to R.string.settings_theme_light,
                )
                modes.forEachIndexed { i, (mode, labelRes) ->
                    SegmentedButton(
                        selected = prefs.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = modes.size),
                    ) {
                        Text(stringResource(labelRes), maxLines = 1)
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    subtitle = stringResource(R.string.settings_dynamic_color_sub),
                    checked = prefs.dynamicColor,
                    onCheckedChange = viewModel::setDynamicColor,
                )
            }
        }

        // Optical behavior
        SectionCard(title = stringResource(R.string.settings_section_optical)) {
            Text(stringResource(R.string.settings_default_preset), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = prefs.defaultSendPreset == SendPreset.ROBUST,
                    onClick = { viewModel.setDefaultSendPreset(SendPreset.ROBUST) },
                    label = { Text(stringResource(R.string.send_preset_robust)) },
                )
                FilterChip(
                    selected = prefs.defaultSendPreset == SendPreset.BALANCED,
                    onClick = { viewModel.setDefaultSendPreset(SendPreset.BALANCED) },
                    label = { Text(stringResource(R.string.send_preset_balanced)) },
                )
                FilterChip(
                    selected = prefs.defaultSendPreset == SendPreset.MAX_SPEED,
                    onClick = { viewModel.setDefaultSendPreset(SendPreset.MAX_SPEED) },
                    label = { Text(stringResource(R.string.send_preset_max_speed)) },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow(
                title = stringResource(R.string.settings_auto_brightness),
                subtitle = stringResource(R.string.settings_auto_brightness_sub),
                checked = prefs.autoMaxBrightness,
                onCheckedChange = viewModel::setAutoMaxBrightness,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow(
                title = stringResource(R.string.settings_haptics),
                subtitle = stringResource(R.string.settings_haptics_sub),
                checked = prefs.hapticsEnabled,
                onCheckedChange = viewModel::setHapticsEnabled,
            )
        }

        // Privacy & Storage
        SectionCard(title = stringResource(R.string.settings_section_privacy)) {
            SwitchRow(
                title = stringResource(R.string.receive_auto_show),
                subtitle = stringResource(R.string.receive_auto_show_sub),
                checked = prefs.autoShowReceived,
                onCheckedChange = viewModel::setAutoShowReceived,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_media_cache), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (state.cacheSizeBytes == 0L) {
                            stringResource(R.string.settings_media_cache_empty)
                        } else {
                            Progress.formatBytes(state.cacheSizeBytes)
                        },
                        style = MaterialTheme.typography.bodySmall.merge(TabularNumStyle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.cacheSizeBytes > 0L) {
                    TextButton(onClick = viewModel::clearCache) {
                        Icon(Icons.Rounded.DeleteSweep, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.action_clear))
                    }
                }
            }
        }

        // About entry card
        Surface(
            onClick = onOpenAbout,
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AppIconBadge(modifier = Modifier.size(44.dp), cornerRadiusDp = 12)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_about),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "OpticalTransfer v${BuildConfig.VERSION_NAME} · ${stringResource(R.string.settings_about_sub)}",
                        style = MaterialTheme.typography.bodySmall.merge(TabularNumStyle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(92.dp))
    }
}

@Composable
fun AppIconBadge(
    modifier: Modifier = Modifier,
    cornerRadiusDp: Int = 22,
) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(cornerRadiusDp.dp)),
        shape = RoundedCornerShape(cornerRadiusDp.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_background),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.42f
                        scaleY = 1.42f
                    },
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
