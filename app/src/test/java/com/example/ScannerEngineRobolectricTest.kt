package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.DocumentRepository
import com.example.data.LocalFileStorage
import com.example.data.PdfExporter
import com.example.vision.AdaptiveColorEngine
import com.example.vision.CleanupStroke
import com.example.vision.ColorFilterMode
import com.example.vision.DocumentQuad
import com.example.vision.EraserBrushMode
import com.example.vision.NormalizedPoint
import com.example.vision.PageAdjustments
import com.example.vision.PageSizePreset
import com.example.vision.PaperProfile
import com.example.vision.PdfExportQuality
import com.example.vision.PdfPageLayout
import com.example.vision.PerspectiveWarper
import com.example.vision.QuadEdgeDetector
import com.example.vision.QuadTemporalSmoother
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScannerEngineRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var fileStorage: LocalFileStorage
    private lateinit var repository: DocumentRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fileStorage = LocalFileStorage(context)
        val pdfExporter = PdfExporter(context, fileStorage)
        repository = DocumentRepository(db.scannerDao(), fileStorage, pdfExporter)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `detectFromBitmap accurately locks onto tilted perspective document quadrilateral`() {
        val w = 480
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Dark matte desk background
        canvas.drawColor(Color.rgb(28, 32, 38))

        // Tilted perspective trapezoid simulating an A4 sheet photographed at an angle
        val expected = DocumentQuad(
            topLeft = NormalizedPoint(0.20f, 0.14f),
            topRight = NormalizedPoint(0.84f, 0.18f),
            bottomRight = NormalizedPoint(0.78f, 0.86f),
            bottomLeft = NormalizedPoint(0.14f, 0.80f)
        )
        val path = Path().apply {
            moveTo(expected.topLeft.x * w, expected.topLeft.y * h)
            lineTo(expected.topRight.x * w, expected.topRight.y * h)
            lineTo(expected.bottomRight.x * w, expected.bottomRight.y * h)
            lineTo(expected.bottomLeft.x * w, expected.bottomLeft.y * h)
            close()
        }
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 245, 242) }
        canvas.drawPath(path, paperPaint)

        // Add inner text lines so detector must ignore interior text edges
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 30, 35)
            strokeWidth = 6f
        }
        for (line in 0 until 8) {
            val y = h * (0.28f + line * 0.06f)
            canvas.drawLine(w * 0.28f, y, w * 0.68f, y + 8f, inkPaint)
        }

        val result = QuadEdgeDetector.detectFromBitmap(bmp)
        assertTrue("Expected document to be detected", result.foundDocument)
        assertTrue("Expected high confidence (>0.65), got ${result.confidence}", result.confidence > 0.65f)
        val maxErr = result.quad.maxCornerDelta(expected)
        assertTrue("Corner accuracy error too large: $maxErr", maxErr < 0.06f)
    }

    @Test
    fun `detectFromYPlane tracks document in real-time rotated CameraX buffer and smoother locks`() {
        val frameW = 320
        val frameH = 240
        val yBytes = ByteArray(frameW * frameH) { 30.toByte() }
        // Draw bright document rectangle inside landscape sensor frame
        for (y in 35 until 205) {
            for (x in 55 until 265) {
                yBytes[y * frameW + x] = 235.toByte()
            }
        }

        val result = QuadEdgeDetector.detectFromYPlane(
            yBytes = yBytes,
            rowStride = frameW,
            pixelStride = 1,
            frameWidth = frameW,
            frameHeight = frameH,
            rotationDegrees = 90
        )
        assertTrue("Y-plane detector should locate document", result.foundDocument)
        assertTrue("Confidence should be strong", result.confidence > 0.6f)

        val smoother = QuadTemporalSmoother(framesToLock = 4)
        var locked = false
        repeat(6) {
            val st = smoother.update(result)
            if (st.isReadyForAutoCapture) locked = true
        }
        assertTrue("Temporal smoother should reach auto-capture lock on steady frames", locked)
    }

    @Test
    fun `perspective warp rectifies tilted sheet cleanly and removes dark desk background`() {
        val w = 400
        val h = 520
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(15, 18, 22))

        val quad = DocumentQuad(
            topLeft = NormalizedPoint(0.22f, 0.16f),
            topRight = NormalizedPoint(0.82f, 0.20f),
            bottomRight = NormalizedPoint(0.76f, 0.84f),
            bottomLeft = NormalizedPoint(0.16f, 0.80f)
        )
        val path = Path().apply {
            moveTo(quad.topLeft.x * w, quad.topLeft.y * h)
            lineTo(quad.topRight.x * w, quad.topRight.y * h)
            lineTo(quad.bottomRight.x * w, quad.bottomRight.y * h)
            lineTo(quad.bottomLeft.x * w, quad.bottomLeft.y * h)
            close()
        }
        canvas.drawPath(path, Paint().apply { color = Color.WHITE })

        val warped = PerspectiveWarper.warpDocument(bmp, quad, PageSizePreset.A4, maxEdgePx = 600)
        assertTrue(warped.width > 200 && warped.height > 200)
        val aspect = warped.width.toFloat() / warped.height.toFloat()
        assertEquals(210f / 297f, aspect, 0.03f)

        // Check warped interior corners are white paper, not black desk
        val centerLuma = Color.red(warped.getPixel(warped.width / 2, warped.height / 2))
        val cornerLuma = Color.red(warped.getPixel(12, 12))
        assertTrue("Center should be bright white paper ($centerLuma)", centerLuma > 230)
        assertTrue("Rectified corner should be bright white paper ($cornerLuma)", cornerLuma > 220)
    }

    @Test
    fun `adaptive color engine classifies white, rough copy, and colored pages accurately and removes shadows`() {
        // 1. White paper with a strong dark shadow band on the left + crisp dark text
        val whiteSheet = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val wc = Canvas(whiteSheet)
        wc.drawColor(Color.rgb(238, 240, 242))
        wc.drawRect(0f, 0f, 90f, 320f, Paint().apply { color = Color.rgb(168, 170, 174) }) // shadow
        wc.drawRect(110f, 140f, 200f, 152f, Paint().apply { color = Color.rgb(25, 25, 28) }) // text bar
        val whiteOut = AdaptiveColorEngine.enhancePage(whiteSheet, ColorFilterMode.AUTO_COLOR)
        assertEquals(PaperProfile.WHITE_PAPER, whiteOut.detectedProfile)
        val shadowFixedPixel = whiteOut.bitmap.getPixel(35, 160)
        val inkPixel = whiteOut.bitmap.getPixel(150, 146)
        assertTrue("Shadowed white area should be cleaned (>235), got ${Color.red(shadowFixedPixel)}", Color.red(shadowFixedPixel) > 235)
        assertTrue("Ink text must remain crisp dark (<75), got ${Color.red(inkPixel)}", Color.red(inkPixel) < 75)

        // 2. Rough notebook paper (warm yellowish-gray recycled tone)
        val roughSheet = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val rc = Canvas(roughSheet)
        rc.drawColor(Color.rgb(198, 189, 165))
        rc.drawRect(60f, 120f, 180f, 130f, Paint().apply { color = Color.rgb(35, 55, 120) }) // blue pen
        val roughOut = AdaptiveColorEngine.enhancePage(roughSheet, ColorFilterMode.AUTO_COLOR)
        assertEquals(PaperProfile.ROUGH_NOTEBOOK, roughOut.detectedProfile)
        val roughBg = roughOut.bitmap.getPixel(20, 20)
        assertTrue("Rough paper background should be neutralized bright (>230)", Color.blue(roughBg) > 230)

        // 3. Colored / tinted form (pastel sky-blue paper)
        val blueSheet = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val bc = Canvas(blueSheet)
        bc.drawColor(Color.rgb(175, 215, 245))
        bc.drawRect(60f, 150f, 180f, 160f, Paint().apply { color = Color.rgb(20, 25, 35) })
        val blueOut = AdaptiveColorEngine.enhancePage(blueSheet, ColorFilterMode.AUTO_COLOR)
        assertEquals(PaperProfile.COLORED_PAGE, blueOut.detectedProfile)
        val outBlueBg = blueOut.bitmap.getPixel(25, 25)
        assertTrue(
            "Colored page must preserve blue dominance (B > R + 30): R=${Color.red(outBlueBg)} B=${Color.blue(outBlueBg)}",
            Color.blue(outBlueBg) > Color.red(outBlueBg) + 30
        )
    }

    @Test
    fun `book spread splitter splits into two pages and lifts center spine shadow`() {
        val spread = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(spread)
        canvas.drawColor(Color.rgb(230, 230, 230))
        // Darkened spine crease down the center
        canvas.drawRect(185f, 0f, 215f, 300f, Paint().apply { color = Color.rgb(165, 165, 165) })

        val (left, right) = PerspectiveWarper.splitBookSpread(spread, splitRatio = 0.5f, liftGutterShadow = true)
        assertEquals(200, left.width)
        assertEquals(200, right.width)
        assertEquals(300, left.height)

        val liftedCreaseLuma = Color.red(left.getPixel(left.width - 2, 150))
        assertTrue("Book spine shadow should be brightened above 185, got $liftedCreaseLuma", liftedCreaseLuma > 185)
    }

    @Test
    fun `id card composer creates printable A4 sheet containing front and back cards`() {
        val front = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(40, 120, 200)) }
        val back = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 120, 40)) }
        val sheet = PerspectiveWarper.composeIdCardA4Sheet(front, back, pageWidthPx = 827, pageHeightPx = 1169)

        assertEquals(827, sheet.width)
        assertEquals(1169, sheet.height)
        // Top margin is pure white
        assertEquals(Color.WHITE, sheet.getPixel(413, 30))
        // Upper card center should reflect front card blue hue
        val upperCardPx = sheet.getPixel(413, 380)
        assertTrue("Front card region should contain front image", Color.blue(upperCardPx) > Color.red(upperCardPx) + 50)
        // Lower card center should reflect back card amber hue
        val lowerCardPx = sheet.getPixel(413, 790)
        assertTrue("Back card region should contain back image", Color.red(lowerCardPx) > Color.blue(lowerCardPx) + 50)
    }

    @Test
    fun `smart paper match smudge eraser removes stain cleanly matching background color`() {
        val page = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val c = Canvas(page)
        // Warm yellow notepad background
        c.drawColor(Color.rgb(245, 232, 175))
        // Coffee/thumb stain in center
        c.drawCircle(100f, 100f, 14f, Paint().apply { color = Color.rgb(65, 45, 30) })

        val stroke = CleanupStroke(
            points = listOf(NormalizedPoint(0.5f, 0.5f)),
            radiusNorm = 0.09f,
            mode = EraserBrushMode.SMART_PAPER_MATCH
        )
        AdaptiveColorEngine.applyCleanupStrokes(page, listOf(stroke))

        val cleanedCenter = page.getPixel(100, 100)
        assertTrue("Stain center should match surrounding yellow paper R (>220)", Color.red(cleanedCenter) > 220)
        assertTrue("Stain center should match surrounding yellow paper G (>210)", Color.green(cleanedCenter) > 210)
        assertTrue("Smart match should preserve warm tone (R > B + 30)", Color.red(cleanedCenter) > Color.blue(cleanedCenter) + 30)
    }

    @Test
    fun `end to end offline repository ingest, non-destructive edit, and multi-page PDF export`() = runBlocking {
        val rawBmp = Bitmap.createBitmap(320, 440, Bitmap.Config.ARGB_8888)
        Canvas(rawBmp).apply {
            drawColor(Color.rgb(20, 20, 24))
            drawRect(40f, 40f, 280f, 400f, Paint().apply { color = Color.WHITE })
            drawRect(80f, 120f, 240f, 134f, Paint().apply { color = Color.BLACK })
        }
        val rawFile = fileStorage.createRawImageFile("test_scan")
        fileStorage.saveBitmapAsJpeg(rawBmp, rawFile, 95)

        val (docId, pageId) = repository.ingestRawPhotoAsPage(documentId = null, rawFile = rawFile)
        val docAfterIngest = repository.getDocument(docId)
        assertNotNull(docAfterIngest)
        assertEquals(1, docAfterIngest!!.pages.size)

        // Non-destructive reprocess to Crisp B&W + 90deg rotation
        val updatedPage = repository.reprocessPage(
            pageId = pageId,
            filterMode = ColorFilterMode.CRISP_BW,
            rotationDegrees = 90,
            adjustments = PageAdjustments(shadowCleanup = 0.85f)
        )
        assertNotNull(updatedPage)
        assertEquals(ColorFilterMode.CRISP_BW.name, updatedPage!!.filterMode)
        assertEquals(90, updatedPage.rotationDegrees)

        // Duplicate to create a 2-page document and export PDF
        repository.duplicatePage(pageId)
        val export = repository.exportDocumentPdf(docId, PdfPageLayout.A4, PdfExportQuality.BALANCED)
        assertEquals(2, export.pageCount)
        assertTrue("Exported PDF must exist", export.file.exists())
        assertTrue("Exported PDF must be non-empty", export.sizeBytes > 1000L)

        // Verify valid PDF binary header (%PDF-)
        val header = export.file.inputStream().use { inp ->
            val buf = ByteArray(5)
            inp.read(buf)
            String(buf)
        }
        assertEquals("%PDF-", header)

        // Verify delete cascades cleanly
        repository.deleteDocument(docId)
        assertEquals(null, repository.getDocument(docId))
        assertTrue("Exported PDF should be cleaned up on delete", !File(export.file.absolutePath).exists())
    }
}
