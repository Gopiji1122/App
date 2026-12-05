package com.offlinepdf.studio.core.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import java.io.FileOutputStream
import kotlin.math.roundToInt
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.offlinepdf.studio.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Writes real, standards-compliant PDF annotations into a new PDF copy using MuPDF 1.28.5
 * (PDFPage.createAnnotation + PDFAnnotation.update + PDFDocument.save).
 * Never overwrites the user's original source PDF.
 */
@Singleton
class MuPdfAnnotationEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun saveAnnotatedCopy(
        sourcePdfPath: String,
        outputPdfPath: String,
        annotations: List<PdfEditAnnotation>,
        password: String? = null
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePdfPath)
            val pdfDoc = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Selected file is not a writable PDF document.")
            }
            try {
                if (pdfDoc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdfDoc.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required to save this PDF.")
                }

                fun needsVisualOverlay(item: PdfEditAnnotation): Boolean = when (item) {
                    is PdfEditAnnotation.ImageStamp -> true
                    is PdfEditAnnotation.FreeText -> item.isBold || item.isItalic || item.bgColorArgb != 0 || item.rotationDeg != 0f || item.opacity < 0.99f
                    else -> false
                }

                val vectorAnnots = annotations.filterNot(::needsVisualOverlay)
                val overlayAnnots = annotations.filter(::needsVisualOverlay)
                val byPage = vectorAnnots.groupBy { it.pageIndex }
                var writtenCount = 0

                for ((pageIndex, pageAnnotations) in byPage) {
                    if (pageIndex < 0 || pageIndex >= pdfDoc.countPages()) continue
                    val page = pdfDoc.loadPage(pageIndex)
                    val pdfPage = page as? PDFPage
                    try {
                        if (pdfPage == null) continue
                        val bounds = pdfPage.bounds
                        val x0 = bounds.x0
                        val y0 = bounds.y0
                        val w = max(1f, bounds.x1 - bounds.x0)
                        val h = max(1f, bounds.y1 - bounds.y0)

                        for (item in pageAnnotations) {
                            writeAnnotationToPage(pdfPage, item, x0, y0, w, h)
                            writtenCount++
                        }
                    } finally {
                        page.destroy()
                    }
                }

                val outFile = File(outputPdfPath)
                outFile.parentFile?.mkdirs()

                if (overlayAnnots.isEmpty()) {
                    pdfDoc.save(outFile.absolutePath, "garbage,compress")
                } else {
                    // Render WYSIWYG ImageStamps and Styled FreeText onto pages cleanly
                    val overlayByPage = overlayAnnots.groupBy { it.pageIndex }
                    val outDoc = PdfDocument()
                    try {
                        val totalPages = pdfDoc.countPages()
                        val renderScale = 175f / 72f
                        for (pIdx in 0 until totalPages) {
                            val page = pdfDoc.loadPage(pIdx)
                            try {
                                val b = page.bounds
                                val wPt = max(1, (b.x1 - b.x0).roundToInt())
                                val hPt = max(1, (b.y1 - b.y0).roundToInt())
                                val wPx = max(1, ((b.x1 - b.x0) * renderScale).roundToInt()).coerceAtMost(2400)
                                val hPx = max(1, ((b.y1 - b.y0) * renderScale).roundToInt()).coerceAtMost(3200)
                                val effScale = min(wPx / max(1f, b.x1 - b.x0), hPx / max(1f, b.y1 - b.y0))

                                val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                val dev = AndroidDrawDevice(bmp, 0, 0, 0, 0, wPx, hPx)
                                try {
                                    page.run(dev, Matrix(effScale, effScale), null)
                                } finally {
                                    dev.close()
                                    dev.destroy()
                                }

                                val pageInfo = PdfDocument.PageInfo.Builder(wPt, hPt, pIdx + 1).create()
                                val outPage = outDoc.startPage(pageInfo)
                                val canvas = outPage.canvas
                                canvas.drawBitmap(bmp, null, RectF(0f, 0f, wPt.toFloat(), hPt.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                                bmp.recycle()

                                overlayByPage[pIdx].orEmpty().forEach { item ->
                                    drawOverlayItem(canvas, item, wPt.toFloat(), hPt.toFloat())
                                    writtenCount++
                                }
                                outDoc.finishPage(outPage)
                            } finally {
                                page.destroy()
                            }
                        }
                        FileOutputStream(outFile).use { outDoc.writeTo(it) }
                    } finally {
                        outDoc.close()
                    }
                }
                writtenCount
            } finally {
                pdfDoc.destroy()
            }
        }
    }

    private fun writeAnnotationToPage(
        page: PDFPage,
        item: PdfEditAnnotation,
        x0: Float,
        y0: Float,
        w: Float,
        h: Float
    ) {
        val rgb = PdfAnnotationCoordinateMath.argbToRgbFloats(item.colorArgb)
        when (item) {
            is PdfEditAnnotation.Markup -> {
                val type = when (item.kind) {
                    PdfMarkupKind.HIGHLIGHT -> PDFAnnotation.TYPE_HIGHLIGHT
                    PdfMarkupKind.UNDERLINE -> PDFAnnotation.TYPE_UNDERLINE
                    PdfMarkupKind.STRIKETHROUGH -> PDFAnnotation.TYPE_STRIKE_OUT
                }
                val l = PdfAnnotationCoordinateMath.toPdfX(min(item.leftNorm, item.rightNorm), x0, w)
                val r = PdfAnnotationCoordinateMath.toPdfX(max(item.leftNorm, item.rightNorm), x0, w)
                val t = PdfAnnotationCoordinateMath.toPdfY(min(item.topNorm, item.bottomNorm), y0, h)
                val b = PdfAnnotationCoordinateMath.toPdfY(max(item.topNorm, item.bottomNorm), y0, h)
                val annot = page.createAnnotation(type)
                try {
                    annot.setColor(rgb)
                    annot.setOpacity(if (item.kind == PdfMarkupKind.HIGHLIGHT) 0.42f else 0.95f)
                    annot.setQuadPoints(arrayOf(Quad(l, t, r, t, l, b, r, b)))
                    annot.setAuthor("Offline PDF Studio")
                    annot.update()
                } finally {
                    annot.destroy()
                }
            }

            is PdfEditAnnotation.Ink -> {
                val validStrokes = item.strokes.filter { it.size >= 2 }
                if (validStrokes.isEmpty()) return
                val inkArray = validStrokes.map { stroke ->
                    stroke.map { pt ->
                        Point(
                            PdfAnnotationCoordinateMath.toPdfX(pt.x, x0, w),
                            PdfAnnotationCoordinateMath.toPdfY(pt.y, y0, h)
                        )
                    }.toTypedArray()
                }.toTypedArray()

                val annot = page.createAnnotation(PDFAnnotation.TYPE_INK)
                try {
                    annot.setColor(rgb)
                    annot.setOpacity(item.opacity.coerceIn(0.1f, 1f))
                    annot.setBorderWidth(item.strokeWidthPt.coerceIn(0.8f, 18f))
                    annot.setInkList(inkArray)
                    annot.setAuthor("Offline PDF Studio")
                    annot.update()
                } finally {
                    annot.destroy()
                }
            }

            is PdfEditAnnotation.StickyNote -> {
                val px = PdfAnnotationCoordinateMath.toPdfX(item.xNorm, x0, w)
                val py = PdfAnnotationCoordinateMath.toPdfY(item.yNorm, y0, h)
                val annot = page.createAnnotation(PDFAnnotation.TYPE_TEXT)
                try {
                    annot.setRect(Rect(px - 10f, py - 10f, px + 14f, py + 14f))
                    annot.setColor(rgb)
                    annot.setIcon("Comment")
                    annot.setContents(item.text)
                    annot.setAuthor("Offline PDF Studio")
                    annot.update()
                } finally {
                    annot.destroy()
                }
            }

            is PdfEditAnnotation.FreeText -> {
                val l = PdfAnnotationCoordinateMath.toPdfX(item.xNorm, x0, w)
                val t = PdfAnnotationCoordinateMath.toPdfY(item.yNorm, y0, h)
                val r = PdfAnnotationCoordinateMath.toPdfX((item.xNorm + item.widthNorm).coerceAtMost(0.98f), x0, w)
                val b = PdfAnnotationCoordinateMath.toPdfY((item.yNorm + item.heightNorm).coerceAtMost(0.98f), y0, h)
                val annot = page.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                try {
                    annot.setRect(Rect(l, t, max(r, l + 40f), max(b, t + 20f)))
                    annot.setDefaultAppearance("Helv", item.fontSizePt.coerceIn(8f, 36f), rgb)
                    annot.setContents(item.text)
                    annot.setAuthor("Offline PDF Studio")
                    annot.update()
                } finally {
                    annot.destroy()
                }
            }

            is PdfEditAnnotation.ImageStamp -> Unit

            is PdfEditAnnotation.Shape -> {
                val sx = PdfAnnotationCoordinateMath.toPdfX(item.startXNorm, x0, w)
                val sy = PdfAnnotationCoordinateMath.toPdfY(item.startYNorm, y0, h)
                val ex = PdfAnnotationCoordinateMath.toPdfX(item.endXNorm, x0, w)
                val ey = PdfAnnotationCoordinateMath.toPdfY(item.endYNorm, y0, h)
                val type = when (item.kind) {
                    PdfShapeKind.RECTANGLE -> PDFAnnotation.TYPE_SQUARE
                    PdfShapeKind.CIRCLE -> PDFAnnotation.TYPE_CIRCLE
                    PdfShapeKind.LINE, PdfShapeKind.ARROW -> PDFAnnotation.TYPE_LINE
                }
                val annot = page.createAnnotation(type)
                try {
                    annot.setColor(rgb)
                    annot.setBorderWidth(item.strokeWidthPt.coerceIn(1f, 12f))
                    if (item.kind == PdfShapeKind.LINE || item.kind == PdfShapeKind.ARROW) {
                        annot.setLine(Point(sx, sy), Point(ex, ey))
                        if (item.kind == PdfShapeKind.ARROW) {
                            annot.setLineEndingStyles(
                                PDFAnnotation.LINE_ENDING_NONE,
                                PDFAnnotation.LINE_ENDING_CLOSED_ARROW
                            )
                        }
                    } else {
                        annot.setRect(Rect(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey)))
                    }
                    annot.setAuthor("Offline PDF Studio")
                    annot.update()
                } finally {
                    annot.destroy()
                }
            }
        }
    }

    private fun drawOverlayItem(canvas: android.graphics.Canvas, item: PdfEditAnnotation, wPt: Float, hPt: Float) {
        when (item) {
            is PdfEditAnnotation.ImageStamp -> {
                val bmp = BitmapFactory.decodeFile(item.imagePath) ?: return
                try {
                    val l = min(item.leftNorm, item.rightNorm) * wPt
                    val r = max(item.leftNorm, item.rightNorm) * wPt
                    val t = min(item.topNorm, item.bottomNorm) * hPt
                    val b = max(item.topNorm, item.bottomNorm) * hPt
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = (item.opacity.coerceIn(0.1f, 1f) * 255f).roundToInt()
                    }
                    canvas.save()
                    if (item.rotationDeg != 0f) {
                        canvas.rotate(item.rotationDeg, (l + r) / 2f, (t + b) / 2f)
                    }
                    canvas.drawBitmap(bmp, null, RectF(l, t, r, b), paint)
                    canvas.restore()
                } finally {
                    bmp.recycle()
                }
            }
            is PdfEditAnnotation.FreeText -> {
                val l = item.xNorm * wPt
                val t = item.yNorm * hPt
                val bw = item.widthNorm * wPt
                val bh = max(item.heightNorm * hPt, item.fontSizePt * 1.4f)
                val alphaByte = (item.opacity.coerceIn(0.1f, 1f) * 255f).roundToInt()
                val style = when {
                    item.isBold && item.isItalic -> Typeface.BOLD_ITALIC
                    item.isBold -> Typeface.BOLD
                    item.isItalic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = item.colorArgb
                    alpha = alphaByte
                    textSize = item.fontSizePt
                    typeface = Typeface.create(Typeface.DEFAULT, style)
                }
                canvas.save()
                if (item.rotationDeg != 0f) {
                    canvas.rotate(item.rotationDeg, l + bw / 2f, t + bh / 2f)
                }
                if (item.bgColorArgb != 0) {
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.bgColorArgb
                        alpha = alphaByte
                    }
                    canvas.drawRoundRect(RectF(l - 4f, t - 2f, l + bw + 4f, t + bh + 2f), 4f, 4f, bgPaint)
                }
                val lines = item.text.split("\n")
                var y = t + item.fontSizePt
                for (line in lines) {
                    canvas.drawText(line, l, y, textPaint)
                    y += item.fontSizePt * 1.25f
                }
                canvas.restore()
            }
            else -> Unit
        }
    }
}
