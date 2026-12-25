package he.opticaltransfer.llo.core.qr

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

data class GridDims(val cols: Int, val rows: Int)

data class QrRaster(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
)

object QrRasterizer {
    const val WHITE_ARGB: Int = 0xFFFFFFFF.toInt()
    const val BLACK_ARGB: Int = 0xFF000000.toInt()

    fun gridDims(count: Int): GridDims {
        val cols = floor(sqrt(count.toDouble())).toInt()
        val rows = ceil(count.toDouble() / max(1, cols).toDouble()).toInt()
        require(count >= 1 && cols * rows == count) {
            "grid needs a count that fills its rows (1, 2, 4, 6, 9…), got $count"
        }
        return GridDims(cols = cols, rows = rows)
    }

    fun rasterizeQr(
        moduleCount: Int,
        modules: BooleanArray,
        margin: Int = QrFrameEncoder.QUIET_ZONE_MODULES,
    ): QrRaster {
        val size = moduleCount + 2 * margin
        val pixels = IntArray(size * size) { WHITE_ARGB }
        for (y in 0 until moduleCount) {
            val row = (y + margin) * size + margin
            val src = y * moduleCount
            for (x in 0 until moduleCount) {
                if (modules[src + x]) {
                    pixels[row + x] = BLACK_ARGB
                }
            }
        }
        return QrRaster(size, size, pixels)
    }

    fun rasterizeQrGrid(
        moduleCount: Int,
        matrices: List<BooleanArray>,
        margin: Int = QrFrameEncoder.QUIET_ZONE_MODULES,
    ): QrRaster {
        val dims = gridDims(matrices.size)
        val cell = moduleCount + 2 * margin
        val width = dims.cols * cell
        val height = dims.rows * cell
        val pixels = IntArray(width * height) { WHITE_ARGB }
        matrices.forEachIndexed { i, modules ->
            val ox = (i % dims.cols) * cell + margin
            val oy = (i / dims.cols) * cell + margin
            for (y in 0 until moduleCount) {
                val row = (y + oy) * width + ox
                val src = y * moduleCount
                for (x in 0 until moduleCount) {
                    if (modules[src + x]) {
                        pixels[row + x] = BLACK_ARGB
                    }
                }
            }
        }
        return QrRaster(width, height, pixels)
    }

    /** Fill a single scaled cell into a pre-allocated ARGB_8888 pixel array. */
    fun paintCellScaled(
        dst: IntArray,
        dstWidth: Int,
        moduleCount: Int,
        modules: BooleanArray,
        margin: Int,
        cellCol: Int,
        cellRow: Int,
        scale: Int,
    ) {
        val cellModules = moduleCount + 2 * margin
        val cellPx = cellModules * scale
        val originX = cellCol * cellPx
        val originY = cellRow * cellPx
        for (y in 0 until cellModules) {
            val my = y - margin
            val baseRow = (originY + y * scale) * dstWidth + originX
            if (my < 0 || my >= moduleCount) {
                for (dy in 0 until scale) {
                    dst.fill(WHITE_ARGB, baseRow + dy * dstWidth, baseRow + dy * dstWidth + cellPx)
                }
                continue
            }
            val srcRow = my * moduleCount
            var px = 0
            for (x in 0 until cellModules) {
                val mx = x - margin
                val color = if (mx in 0 until moduleCount && modules[srcRow + mx]) BLACK_ARGB else WHITE_ARGB
                dst.fill(color, baseRow + px, baseRow + px + scale)
                px += scale
            }
            for (dy in 1 until scale) {
                System.arraycopy(dst, baseRow, dst, baseRow + dy * dstWidth, cellPx)
            }
        }
    }
}
