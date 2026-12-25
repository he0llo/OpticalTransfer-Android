package he.opticaltransfer.llo.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.ui.theme.LocalOpticalColors
import he.opticaltransfer.llo.ui.theme.MonoTelemetryStyle
import he.opticaltransfer.llo.ui.theme.OpticalSprings
import he.opticaltransfer.llo.ui.theme.TabularNumStyle

@Composable
fun OpticalProgressHud(
    progressFraction: Float,
    percentText: String,
    solvedBlocks: Int,
    totalBlocks: Int,
    etaLabel: String,
    goodputKbs: Double?,
    lockedCodes: Int,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0f, 1f),
        animationSpec = OpticalSprings.standard(),
        label = "opticalProgress",
    )
    val amber = LocalOpticalColors.current.telemetryAmber

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Color(0xD610161E),
        border = BorderStroke(1.dp, Color(0x33FFFFFF)),
        contentColor = Color(0xFFF0F4F8),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.receive_progress_blocks,
                        percentText,
                        solvedBlocks.toString(),
                        totalBlocks.toString(),
                    ),
                    style = MaterialTheme.typography.titleSmall.merge(TabularNumStyle).copy(
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    ),
                )
                if (lockedCodes > 0) {
                    Surface(
                        shape = CircleShape,
                        color = amber.copy(alpha = 0.22f),
                        contentColor = amber,
                    ) {
                        Text(
                            text = stringResource(R.string.receive_codes_locked, lockedCodes),
                            style = MaterialTheme.typography.labelSmall.merge(TabularNumStyle),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color(0x33FFFFFF),
                strokeCap = StrokeCap.Round,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = etaLabel,
                    style = MaterialTheme.typography.bodySmall.merge(TabularNumStyle).copy(
                        color = Color(0xFFC5D0DC),
                    ),
                )
                if (goodputKbs != null) {
                    Text(
                        text = String.format(java.util.Locale.US, "%.1f KB/s", goodputKbs),
                        style = MonoTelemetryStyle.copy(
                            color = amber,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }
    }
}
