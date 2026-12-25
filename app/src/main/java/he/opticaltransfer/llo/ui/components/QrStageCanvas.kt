package he.opticaltransfer.llo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import he.opticaltransfer.llo.R
import he.opticaltransfer.llo.ui.theme.MonoTelemetryStyle
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-contrast pure black/white QR display stage.
 * Optical invariant: never apply theme tinting or overlays over QR modules or quiet zone.
 */
@Composable
fun QrStageCanvas(
    bitmap: ImageBitmap?,
    qrAspectRatio: Float,
    displaySizeFraction: Float,
    isFullscreen: Boolean,
    frameCounterLabel: String?,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isFullscreen) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.White)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleFullscreen,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                FittedQrBitmap(
                    bitmap = bitmap,
                    aspectRatio = qrAspectRatio,
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(4.dp),
                )
            }
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .systemBarsPadding()
                    .padding(top = 8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC11161D),
                    contentColor = Color.White,
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloseFullscreen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.send_exit_fullscreen),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        if (frameCounterLabel != null) {
                            Text(
                                text = frameCounterLabel,
                                style = MonoTelemetryStyle.copy(color = Color(0xFFF6BD52)),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val stageCorner: Dp = 20.dp
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(stageCorner))
            .clickable(onClick = onToggleFullscreen),
        shape = RoundedCornerShape(stageCorner),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            val fraction = displaySizeFraction.coerceIn(0.45f, 1.0f)
            if (bitmap != null) {
                FittedQrBitmap(
                    bitmap = bitmap,
                    aspectRatio = qrAspectRatio,
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .aspectRatio(qrAspectRatio.coerceAtLeast(0.2f)),
                )
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp),
                shape = CircleShape,
                color = Color(0xCC11161D),
                contentColor = Color.White,
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = stringResource(R.string.send_fullscreen_hint),
                    modifier = Modifier
                        .padding(6.dp)
                        .size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun FittedQrBitmap(
    bitmap: ImageBitmap,
    aspectRatio: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        if (bw <= 0f || bh <= 0f) return@Canvas
        val scale = min(size.width / bw, size.height / bh)
        val dw = (bw * scale).roundToInt()
        val dh = (bh * scale).roundToInt()
        val ox = ((size.width - dw) / 2f).roundToInt()
        val oy = ((size.height - dh) / 2f).roundToInt()
        // Low filter quality avoids jagged nearest-neighbor module width jitter at non-integer ratios
        drawImage(
            image = bitmap,
            dstOffset = IntOffset(ox, oy),
            dstSize = IntSize(dw, dh),
            filterQuality = FilterQuality.Low,
        )
    }
}
