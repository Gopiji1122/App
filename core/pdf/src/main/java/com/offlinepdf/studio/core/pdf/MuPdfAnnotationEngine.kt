package com.offlinepdf.studio.core.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.offlinepdf.studio.core.common.GoogleFontsPackManager
import com.offlinepdf.studio.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 100% VECTOR (zero full-page rasterization!) PDF annotation & image-stamp writer powered by MuPDF 1.28.5.
 * Preserves original selectable text, hyperlinks, vector graphics, bookmarks, and forms intact.
 * Never overwrites the user's original source PDF.
 */
@Singleton
class MuPdfAnnotationEngine @Inject constructor(
    private val fontPackManager: GoogleFontsPackManager,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun saveAnnotatedCopy(
        sourcePdfPath: String,
        outputPdfPath: String,
        annotations: List<PdfEditAnnotation>,
        password: String? = null,
        flattenAnnotations: Boolean = false
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePdfPath)
            val pdfDoc = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Selected file is not a writable PDF document.")
            }
            val tempRotatedImages = mutableListOf<File>()
            try {
                if (pdfDoc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdfDoc.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required to save this PDF.")
                }

                val byPage = annotations.groupBy { it.pageIndex }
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
                            writeAnnotationToPage(pdfPage, item, x0, y0, w, h, tempRotatedImages)
                            writtenCount++
                        }
                    } finally {
                        page.destroy()
                    }
                }

                if (flattenAnnotations) {
                    pdfDoc.bake(true, false)
                }

                val outFile = File(outputPdfPath)
                outFile.parentFile?.mkdirs()
                val tmpOut = File(outFile.parentFile, "${outFile.name}.tmp")
                pdfDoc.save(tmpOut.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmpOut.renameTo(outFile)) {
                    tmpOut.copyTo(outFile, overwrite = true)
                    tmpOut.delete()
                }
                writtenCount
            } finally {
                tempRotatedImages.forEach { runCatching { it.delete() } }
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
        h: Float,
        tempFiles: MutableList<File>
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
                    annot.setAuthor("Aura PDF Editz")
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
                    annot.setOpacity(item.opacity.coerceIn(0.1f, 1.0f))
                    annot.setBorder(item.strokeWidthPt.coerceIn(0.8f, 12f))
                    annot.setInkList(inkArray)
                    annot.setAuthor("Aura PDF Editz")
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
                    annot.setAuthor("Aura PDF Editz")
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
                val boxW = max(r - l, 48f)
                val lineCount = max(1, item.text.count { it == '\n' } + 1)
                val boxH = max(b - t, item.fontSizePt * 1.45f * lineCount)
                val needsCustomGlyphRender = GoogleFontsPackManager.isCustomOrNonBase14Font(item.fontFamily) ||
                    item.text.any { it.code > 127 } || item.isUnderline || abs(item.rotationDeg) > 1.5f

                val renderedResult = if (needsCustomGlyphRender) {
                    renderHighDpiFreeTextPng(item, boxW, boxH)?.also { tempFiles.add(it.first) }
                } else null

                if (renderedResult != null && renderedResult.first.exists()) {
                    val (renderedPng, finalBoxW, finalBoxH) = renderedResult
                    val annot = page.createAnnotation(PDFAnnotation.TYPE_STAMP)
                    val fitzImg = Image(renderedPng.absolutePath)
                    try {
                        val stampRect = if (abs(item.rotationDeg) > 1.5f) {
                            val cx = l + boxW * 0.5f
                            val cy = t + boxH * 0.5f
                            Rect(cx - finalBoxW * 0.5f, cy - finalBoxH * 0.5f, cx + finalBoxW * 0.5f, cy + finalBoxH * 0.5f)
                        } else {
                            Rect(l, t, l + finalBoxW, t + finalBoxH)
                        }
                        annot.setRect(stampRect)
                        annot.setStampImage(fitzImg)
                        annot.setOpacity(item.opacity.coerceIn(0.1f, 1.0f))
                        annot.setAuthor("Aura PDF Editz")
                        annot.update()
                    } finally {
                        fitzImg.destroy()
                        annot.destroy()
                    }
                } else {
                    val fontName = MuPdfExistingTextEngine.resolvePdfBase14Font(item.fontFamily, item.isBold, item.isItalic)
                    val annot = page.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                    try {
                        annot.setRect(Rect(l, t, l + boxW, t + boxH))
                        annot.setDefaultAppearance(fontName, item.fontSizePt.coerceIn(6f, 72f), rgb)
                        if (item.bgColorArgb != 0) {
                            annot.setColor(PdfAnnotationCoordinateMath.argbToRgbFloats(item.bgColorArgb))
                        }
                        annot.setOpacity(item.opacity.coerceIn(0.1f, 1.0f))
                        runCatching { annot.javaClass.getMethod("setQuadding", Int::class.javaPrimitiveType).invoke(annot, item.alignment.coerceIn(0, 2)) }
                        annot.setContents(item.text)
                        annot.setAuthor("Aura PDF Editz")
                        annot.update()
                    } finally {
                        annot.destroy()
                    }
                }
            }

            is PdfEditAnnotation.ImageStamp -> {
                val srcFile = File(item.imagePath)
                if (!srcFile.exists()) return
                val effectiveFile = if (item.rotationDeg % 360f != 0f) {
                    createRotatedImageTemp(srcFile, item.rotationDeg)?.also { tempFiles.add(it) } ?: srcFile
                } else {
                    srcFile
                }
                val l = PdfAnnotationCoordinateMath.toPdfX(min(item.leftNorm, item.rightNorm), x0, w)
                val r = PdfAnnotationCoordinateMath.toPdfX(max(item.leftNorm, item.rightNorm), x0, w)
                val t = PdfAnnotationCoordinateMath.toPdfY(min(item.topNorm, item.bottomNorm), y0, h)
                val b = PdfAnnotationCoordinateMath.toPdfY(max(item.topNorm, item.bottomNorm), y0, h)
                val annot = page.createAnnotation(PDFAnnotation.TYPE_STAMP)
                val fitzImg = Image(effectiveFile.absolutePath)
                try {
                    annot.setRect(Rect(l, t, max(r, l + 24f), max(b, t + 24f)))
                    annot.setStampImage(fitzImg)
                    annot.setOpacity(item.opacity.coerceIn(0.1f, 1.0f))
                    annot.setAuthor("Aura PDF Editz")
                    annot.update()
                } finally {
                    fitzImg.destroy()
                    annot.destroy()
                }
            }

            is PdfEditAnnotation.Hyperlink -> {
                val x0 = PdfAnnotationCoordinateMath.toPdfX(min(item.leftNorm, item.rightNorm), b.x0, w)
                val x1 = PdfAnnotationCoordinateMath.toPdfX(max(item.leftNorm, item.rightNorm), b.x0, w)
                val y0 = PdfAnnotationCoordinateMath.toPdfY(min(item.topNorm, item.bottomNorm), b.y0, h)
                val y1 = PdfAnnotationCoordinateMath.toPdfY(max(item.topNorm, item.bottomNorm), b.y0, h)
                val rect = FitzRect(x0, y0, max(x0 + 24f, x1), max(y0 + 16f, y1))

                if (item.displayText.isNotBlank()) {
                    val labelAnnot = page.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                    try {
                        labelAnnot.setRect(rect)
                        labelAnnot.setDefaultAppearance("Helv", 12f, rgb)
                        labelAnnot.setContents(item.displayText.trim())
                        labelAnnot.setAuthor("Aura PDF Editz Link")
                        labelAnnot.update()
                    } finally {
                        labelAnnot.destroy()
                    }
                }

                val targetUri = if (item.targetPageIndex >= 0) {
                    "#page=${item.targetPageIndex + 1}"
                } else {
                    val raw = item.url.trim()
                    if (raw.startsWith("http://") || raw.startsWith("https://") || raw.startsWith("mailto:") || raw.startsWith("tel:")) raw
                    else "https://$raw"
                }
                val createdViaPage = runCatching {
                    page.javaClass.getMethod("createLink", FitzRect::class.java, String::class.java)
                        .invoke(page, rect, targetUri)
                    true
                }.getOrDefault(false)
                if (!createdViaPage) {
                    runCatching {
                        val linkType = PDFAnnotation::class.java.getField("TYPE_LINK").getInt(null)
                        val la = page.createAnnotation(linkType)
                        try {
                            la.setRect(rect)
                            runCatching { la.javaClass.getMethod("setURI", String::class.java).invoke(la, targetUri) }
                            la.update()
                        } finally {
                            la.destroy()
                        }
                    }
                }
            }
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
                    annot.setBorder(item.strokeWidthPt.coerceIn(1f, 10f))
                    if (item.kind == PdfShapeKind.LINE || item.kind == PdfShapeKind.ARROW) {
                        annot.setLine(Point(sx, sy), Point(ex, ey))
                        if (item.kind == PdfShapeKind.ARROW) {
                            annot.setLineEndingStyles(PDFAnnotation.LINE_ENDING_NONE, PDFAnnotation.LINE_ENDING_OPEN_ARROW)
                        }
                    } else {
                        annot.setRect(Rect(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey)))
                    }
                    annot.setAuthor("Aura PDF Editz")
                    annot.update()
                } finally {
                    annot.destroy()
                }
            }
        }
    }


    private fun renderHighDpiFreeTextPng(
        item: PdfEditAnnotation.FreeText,
        boxWPt: Float,
        boxHPt: Float
    ): Triple<File, Float, Float>? = runCatching {
        val dpiScale = 3.5f // ~252 DPI crisp glyph rendering
        val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = item.colorArgb
            textSize = item.fontSizePt.coerceIn(6f, 72f) * dpiScale
            typeface = fontPackManager.resolveTypeface(item.fontFamily, item.isBold, item.isItalic)
            isUnderlineText = item.isUnderline
        }
        val layoutAlign = when (item.alignment) {
            1 -> android.text.Layout.Alignment.ALIGN_CENTER
            2 -> android.text.Layout.Alignment.ALIGN_OPPOSITE
            else -> android.text.Layout.Alignment.ALIGN_NORMAL
        }
        val padPx = (2f * dpiScale).toInt()
        val bmpW = (boxWPt * dpiScale).toInt().coerceIn(48, 3200)
        val layoutW = (bmpW - padPx * 2).coerceAtLeast(24)
        val staticLayout = android.text.StaticLayout.Builder
            .obtain(item.text, 0, item.text.length, textPaint, layoutW)
            .setAlignment(layoutAlign)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()
        val bmpH = max((boxHPt * dpiScale).toInt(), staticLayout.height + padPx * 2).coerceIn(24, 2400)

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            if (item.bgColorArgb != 0) {
                canvas.drawColor(item.bgColorArgb)
            }
            canvas.save()
            canvas.translate(padPx.toFloat(), padPx.toFloat())
            staticLayout.draw(canvas)
            canvas.restore()

            val finalBmp = if (abs(item.rotationDeg) > 1.5f) {
                val m = AndroidMatrix().apply { postRotate(item.rotationDeg) }
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            } else bmp
            try {
                val out = File.createTempFile("freetext_hd_", ".png")
                FileOutputStream(out).use { finalBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val finalWPt = finalBmp.width.toFloat() / dpiScale
                val finalHPt = finalBmp.height.toFloat() / dpiScale
                Triple(out, finalWPt, finalHPt)
            } finally {
                if (finalBmp !== bmp) finalBmp.recycle()
            }
        } finally {
            bmp.recycle()
        }
    }.getOrNull()

    private fun createRotatedImageTemp(src: File, deg: Float): File? = runCatching {
        val bmp = BitmapFactory.decodeFile(src.absolutePath) ?: return null
        try {
            val m = AndroidMatrix().apply { postRotate(deg) }
            val rot = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            try {
                val baseName = src.nameWithoutExtension
                val out = File(src.parentFile, "rot_${System.currentTimeMillis()}_${baseName}.png")
                FileOutputStream(out).use { rot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                out
            } finally {
                if (rot != bmp) rot.recycle()
            }
        } finally {
            bmp.recycle()
        }
    }.getOrNull()
}
