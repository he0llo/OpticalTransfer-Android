package he.opticaltransfer.llo.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import he.opticaltransfer.llo.core.qr.OverlayBracket
import he.opticaltransfer.llo.ui.theme.LocalOpticalColors
import kotlin.math.max
import kotlin.math.min

/**
 * Renders color-coded AR viewfinder corner brackets around each decoded QR region.
 * Coordinates are mapped using FIT_CENTER matching PreviewView.ScaleType.FIT_CENTER.
 */
@Composable
fun ViewfinderOverlay(
    brackets: List<OverlayBracket>,
    sourceWidth: Int,
    sourceHeight: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOpticalColors.current.bracketPalette
    Canvas(modifier = modifier) {
        if (sourceWidth <= 0 || sourceHeight <= 0 || brackets.isEmpty()) return@Canvas
        val vw = sourceWidth.toFloat()
        val vh = sourceHeight.toFloat()
        val scale = min(size.width / vw, size.height / vh)
        val offX = (size.width - vw * scale) / 2f
        val offY = (size.height - vh * scale) / 2f
        val strokePx = 2.6.dp.toPx()

        for (b in brackets) {
            val baseColor = palette[b.colorSlot % palette.size]
            val color = baseColor.copy(alpha = b.alpha)
            val pad = 0.06f * max(b.box.w, b.box.h) * scale
            val x = offX + b.box.x * scale - pad
            val y = offY + b.box.y * scale - pad
            val w = b.box.w * scale + 2f * pad
            val h = b.box.h * scale + 2f * pad
            val len = 0.24f * min(w, h)

            // Subtle dark halo for readability over bright screens
            val haloColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = b.alpha * 0.45f)
            val drawCorners = { stroke: androidx.compose.ui.graphics.Color, width: Float ->
                val corners = listOf(
                    Triple(Offset(x, y + len), Offset(x, y), Offset(x + len, y)),
                    Triple(Offset(x + w - len, y), Offset(x + w, y), Offset(x + w, y + len)),
                    Triple(Offset(x + w, y + h - len), Offset(x + w, y + h), Offset(x + w - len, y + h)),
                    Triple(Offset(x + len, y + h), Offset(x, y + h), Offset(x, y + h - len)),
                )
                for ((p1, p2, p3) in corners) {
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(p1.x, p1.y)
                        lineTo(p2.x, p2.y)
                        lineTo(p3.x, p3.y)
                    }
                    drawPath(
                        path = path,
                        color = stroke,
                        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            drawCorners(haloColor, strokePx + 2.dp.toPx())
            drawCorners(color, strokePx)
        }
    }
}
