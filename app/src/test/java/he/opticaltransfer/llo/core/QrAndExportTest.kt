package he.opticaltransfer.llo.core

import he.opticaltransfer.llo.core.export.AnimationExporter
import he.opticaltransfer.llo.core.export.ApngEncoder
import he.opticaltransfer.llo.core.export.BilevelPng
import he.opticaltransfer.llo.core.export.ExportFormat
import he.opticaltransfer.llo.core.export.ExportRequest
import he.opticaltransfer.llo.core.export.ZipStoreWriter
import he.opticaltransfer.llo.core.qr.CoordinateTransform
import he.opticaltransfer.llo.core.qr.EccLevel
import he.opticaltransfer.llo.core.qr.IntRect
import he.opticaltransfer.llo.core.qr.QrFrameEncoder
import he.opticaltransfer.llo.core.qr.QrRasterizer
import he.opticaltransfer.llo.core.qr.RegionTracker
import he.opticaltransfer.llo.core.qr.ScanPlan
import he.opticaltransfer.llo.core.qr.SymbolBox
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class QrAndExportTest {

    @Test
    fun nayukiEncodesMaxV40BinaryFrameAndLocksVersion() {
        val data = ByteArray(2953) { (it * 31).toByte() }
        val qr = QrFrameEncoder.encodeFrame(data, EccLevel.L, lockedVersion = null)
        assertEquals(40, qr.version)
        assertEquals(177, qr.moduleCount)
        val qr2 = QrFrameEncoder.encodeFrame(data.copyOf().also { it[0] = 0x55 }, EccLevel.L, lockedVersion = qr.version)
        assertEquals(40, qr2.version)
        assertEquals(177, qr2.moduleCount)
    }

    @Test
    fun gridDimsAndRasterizerKeepQuietZones() {
        assertEquals(1 to 1, QrRasterizer.gridDims(1).let { it.cols to it.rows })
        assertEquals(1 to 2, QrRasterizer.gridDims(2).let { it.cols to it.rows })
        assertEquals(2 to 2, QrRasterizer.gridDims(4).let { it.cols to it.rows })
        assertEquals(2 to 3, QrRasterizer.gridDims(6).let { it.cols to it.rows })

        val qr = QrFrameEncoder.encodeFrame(byteArrayOf(1, 2, 3, 4), EccLevel.L, null)
        val raster = QrRasterizer.rasterizeQr(qr.moduleCount, qr.modules, margin = 4)
        assertEquals(qr.moduleCount + 8, raster.width)
        assertEquals(raster.width, raster.height)
        // Top-left and bottom-right quiet zone pixels must be pure white
        assertEquals(QrRasterizer.WHITE_ARGB, raster.pixels[0])
        assertEquals(QrRasterizer.WHITE_ARGB, raster.pixels[raster.pixels.lastIndex])
    }

    @Test
    fun bilevelPngAndApngChunkOrderAreValid() {
        val w = 4
        val h = 4
        val pixels = IntArray(w * h) { if ((it % 2) == 0) QrRasterizer.BLACK_ARGB else QrRasterizer.WHITE_ARGB }
        val png = BilevelPng.encodeBilevelPng(w, h, pixels, scale = 2)
        assertArrayEquals(BilevelPng.PNG_SIGNATURE, png.copyOfRange(0, 8))
        assertEquals("IHDR", String(png, 12, 4))
        assertEquals(1, png[24].toInt()) // bit depth 1
        assertEquals(3, png[25].toInt()) // palette color type

        val apngOut = ByteArrayOutputStream()
        val enc = ApngEncoder(apngOut, w, h, scale = 2, fps = 10, frameCount = 2)
        enc.addFrame(pixels)
        enc.addFrame(pixels)
        enc.finish()
        val bytes = apngOut.toByteArray()
        val chunkTypes = readChunkTypes(bytes)
        assertEquals(listOf("IHDR", "PLTE", "acTL", "fcTL", "IDAT", "fcTL", "fdAT", "IEND"), chunkTypes)
    }

    private fun readChunkTypes(bytes: ByteArray): List<String> {
        val out = mutableListOf<String>()
        var off = 8
        while (off + 8 <= bytes.size) {
            val len = ((bytes[off].toInt() and 0xFF) shl 24) or
                ((bytes[off + 1].toInt() and 0xFF) shl 16) or
                ((bytes[off + 2].toInt() and 0xFF) shl 8) or
                (bytes[off + 3].toInt() and 0xFF)
            out.add(String(bytes, off + 4, 4))
            off += 12 + len
        }
        return out
    }

    @Test
    fun zipStoreWriterAndAnimationExporterProduceReadableArchive() {
        val out = ByteArrayOutputStream()
        val writer = ZipStoreWriter(out)
        writer.addEntry("a.txt", "hello".toByteArray())
        writer.addEntry("b.bin", byteArrayOf(1, 2, 3, 4))
        writer.finish()

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                entries[e.name] = zis.readBytes()
            }
        }
        assertEquals("hello", String(entries["a.txt"]!!))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), entries["b.bin"])

        val req = ExportRequest(
            payload = ByteArray(1000) { it.toByte() },
            frameBytes = 1465,
            ecc = EccLevel.L,
            gridCodes = 1,
            format = ExportFormat.ZIP,
            fps = 10,
            scale = 2,
            cycles = 1,
            sessionId = 42,
        )
        val expOut = ByteArrayOutputStream()
        val ok = AnimationExporter.exportToStream(req, expOut, { false }, { _, _ -> })
        assertTrue(ok)
        val est = AnimationExporter.estimateExportBytes(req)
        assertTrue("Expected positive estimate", est > 100L)
    }

    @Test
    fun uprightRectToSensorRectHandlesAllRotations() {
        val sw = 400
        val sh = 300
        val r0 = IntRect(10, 20, 110, 120)
        assertEquals(r0, CoordinateTransform.uprightRectToSensorRect(r0, sw, sh, 0))

        // 90° CW: upright is 300x400; (l=10,t=20,r=110,b=120) -> sensor (left=20, top=190, right=120, bottom=290)
        assertEquals(
            IntRect(20, 190, 120, 290),
            CoordinateTransform.uprightRectToSensorRect(r0, sw, sh, 90),
        )
        // 180°
        assertEquals(
            IntRect(290, 180, 390, 280),
            CoordinateTransform.uprightRectToSensorRect(r0, sw, sh, 180),
        )
        // 270° CW
        assertEquals(
            IntRect(280, 10, 380, 110),
            CoordinateTransform.uprightRectToSensorRect(r0, sw, sh, 270),
        )
    }

    @Test
    fun regionTrackerSchedulesFullThenCropsAndOrdersOverlays() {
        val tracker = RegionTracker()
        assertEquals(ScanPlan.FullFrame, tracker.pruneAndPlanJobs(100L, 1280, 720, 2))
        tracker.noteRegion(SymbolBox(600f, 100f, 200f, 200f), 110L, decoded = true)
        tracker.noteRegion(SymbolBox(100f, 100f, 200f, 200f), 110L, decoded = true)

        val plan = tracker.pruneAndPlanJobs(200L, 1280, 720, 2)
        assertTrue(plan is ScanPlan.Crops && plan.rects.size == 2)

        val overlays = tracker.visibleOverlays(200L)
        assertEquals(2, overlays.size)
        // Reading order: left code comes before right code
        assertTrue(overlays[0].box.x < overlays[1].box.x)
        // After 700ms fade window, overlays disappear
        assertTrue(tracker.visibleOverlays(900L).isEmpty())
    }
}
