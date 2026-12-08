package com.offlinepdf.studio.core.pdf

import android.graphics.Bitmap
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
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

data class ExistingPdfTextBlock(
    val id: String,
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val text: String,
    val estimatedFontPt: Float
)

data class ExistingPdfImageBlock(
    val id: String,
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

/**
 * 100% offline MuPDF existing-text & embedded-image detector + clean replacement engine.
 * - Splits horizontal gaps (> 2.2x char height) so table cells & side-by-side labels get separate boxes.
 * - Detects embedded raster images (StructuredText image blocks) without falsely boxing vector shapes.
 * - Uses TYPE_REDACT without setInteriorColor (avoiding MuPDF 1.28.5 "no IC property" error) and
 *   applyRedactions(false, 2) so old text/images are stripped cleanly with zero black box.
 */
@Singleton
class MuPdfExistingTextEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private data class LineSpan(
        val x0: Float,
        val y0: Float,
        val x1: Float,
        val y1: Float,
        val text: String,
        val fontPt: Float
    )

    suspend fun extractTextBlocks(
        pdfPath: String,
        pageIndex: Int,
        password: String? = null
    ): Result<List<ExistingPdfTextBlock>> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(pdfPath)
            try {
                if (doc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && doc.authenticatePassword(password)
                    if (!ok) return@runCatching emptyList()
                }
                if (pageIndex !in 0 until doc.countPages()) return@runCatching emptyList()
                val page = doc.loadPage(pageIndex)
                try {
                    val bounds = page.bounds
                    val pw = max(1f, bounds.x1 - bounds.x0)
                    val ph = max(1f, bounds.y1 - bounds.y0)
                    val st = page.toStructuredText()
                    try {
                        val spans = mutableListOf<LineSpan>()
                        val blocks = st.blocks ?: emptyArray()
                        for (block in blocks) {
                            val lines = block?.lines ?: continue
                            for (line in lines) {
                                val chars = line?.chars ?: continue
                                val lineBbox = line.bbox
                                val lineH = if (lineBbox != null) max(6f, lineBbox.y1 - lineBbox.y0) else 12f
                                val gapThreshold = max(16f, lineH * 2.15f)

                                val sb = StringBuilder()
                                var curX0 = Float.MAX_VALUE
                                var curY0 = Float.MAX_VALUE
                                var curX1 = -Float.MAX_VALUE
                                var curY1 = -Float.MAX_VALUE
                                var prevX1 = Float.NaN

                                fun flushSpan() {
                                    val txt = sb.toString().trim()
                                    if (txt.isNotEmpty() && curX1 > curX0 && curY1 > curY0) {
                                        spans.add(
                                            LineSpan(
                                                x0 = curX0,
                                                y0 = curY0,
                                                x1 = curX1,
                                                y1 = curY1,
                                                text = txt,
                                                fontPt = ((curY1 - curY0) * 0.78f).coerceIn(9f, 34f)
                                            )
                                        )
                                    }
                                    sb.setLength(0)
                                    curX0 = Float.MAX_VALUE
                                    curY0 = Float.MAX_VALUE
                                    curX1 = -Float.MAX_VALUE
                                    curY1 = -Float.MAX_VALUE
                                }

                                for (ch in chars) {
                                    if (ch == null || ch.c <= 0) continue
                                    val q = ch.quad
                                    val cx0 = min(min(q.ul_x, q.ll_x), min(q.ur_x, q.lr_x))
                                    val cx1 = max(max(q.ul_x, q.ll_x), max(q.ur_x, q.lr_x))
                                    val cy0 = min(min(q.ul_y, q.ur_y), min(q.ll_y, q.lr_y))
                                    val cy1 = max(max(q.ul_y, q.ur_y), max(q.ll_y, q.lr_y))

                                    if (!prevX1.isNaN() && (cx0 - prevX1) > gapThreshold) {
                                        flushSpan()
                                    }
                                    sb.append(Character.toChars(ch.c))
                                    if (!Character.isWhitespace(ch.c)) {
                                        if (cx0 < curX0) curX0 = cx0
                                        if (cy0 < curY0) curY0 = cy0
                                        if (cx1 > curX1) curX1 = cx1
                                        if (cy1 > curY1) curY1 = cy1
                                    }
                                    prevX1 = cx1
                                }
                                flushSpan()
                            }
                        }

                        // Group vertically adjacent spans in the same column into clean paragraph/cell blocks
                        val sorted = spans.sortedWith(compareBy<LineSpan> { it.y0 }.thenBy { it.x0 })
                        val grouped = mutableListOf<MutableList<LineSpan>>()
                        for (sp in sorted) {
                            val target = grouped.lastOrNull { grp ->
                                val last = grp.last()
                                val vGap = sp.y0 - last.y1
                                val spH = max(8f, sp.y1 - sp.y0)
                                val sameColLeft = abs(sp.x0 - grp.first().x0) <= max(18f, spH * 1.6f)
                                val horizOverlap = min(sp.x1, last.x1) > max(sp.x0, last.x0)
                                val similarFont = abs(sp.fontPt - last.fontPt) <= 3.5f
                                vGap in -4f..(spH * 0.95f) && sameColLeft && horizOverlap && similarFont
                            }
                            if (target != null) {
                                target.add(sp)
                            } else {
                                grouped.add(mutableListOf(sp))
                            }
                        }

                        grouped.mapIndexed { idx, grp ->
                            val x0 = grp.minOf { it.x0 }
                            val y0 = grp.minOf { it.y0 }
                            val x1 = grp.maxOf { it.x1 }
                            val y1 = grp.maxOf { it.y1 }
                            val l = ((x0 - bounds.x0) / pw).coerceIn(0f, 0.98f)
                            val t = ((y0 - bounds.y0) / ph).coerceIn(0f, 0.98f)
                            val r = ((x1 - bounds.x0) / pw).coerceIn(l + 0.015f, 1f)
                            val b = ((y1 - bounds.y0) / ph).coerceIn(t + 0.012f, 1f)
                            val txt = grp.joinToString("\n") { it.text }
                            val avgPt = grp.map { it.fontPt }.average().toFloat().coerceIn(9f, 34f)
                            ExistingPdfTextBlock(
                                id = "tb_${pageIndex}_$idx",
                                pageIndex = pageIndex,
                                leftNorm = l,
                                topNorm = t,
                                rightNorm = r,
                                bottomNorm = b,
                                text = txt,
                                estimatedFontPt = avgPt
                            )
                        }
                    } finally {
                        st.destroy()
                    }
                } finally {
                    page.destroy()
                }
            } finally {
                doc.destroy()
            }
        }
    }

    /**
     * Detects embedded raster image blocks on a PDF page via MuPDF StructuredText image blocks
     * (blocks with lines == null and a valid bbox >= 5% width/height).
     */
    suspend fun extractImageBlocks(
        pdfPath: String,
        pageIndex: Int,
        password: String? = null
    ): Result<List<ExistingPdfImageBlock>> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(pdfPath)
            try {
                if (doc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && doc.authenticatePassword(password)
                    if (!ok) return@runCatching emptyList()
                }
                if (pageIndex !in 0 until doc.countPages()) return@runCatching emptyList()
                val page = doc.loadPage(pageIndex)
                try {
                    val bounds = page.bounds
                    val pw = max(1f, bounds.x1 - bounds.x0)
                    val ph = max(1f, bounds.y1 - bounds.y0)
                    val st = page.toStructuredText("preserve-images")
                    try {
                        val out = mutableListOf<ExistingPdfImageBlock>()
                        val blocks = st.blocks ?: emptyArray()
                        blocks.forEachIndexed { idx, block ->
                            if (block != null && block.lines == null && block.bbox != null) {
                                val bb = block.bbox
                                val l = ((bb.x0 - bounds.x0) / pw).coerceIn(0f, 0.96f)
                                val t = ((bb.y0 - bounds.y0) / ph).coerceIn(0f, 0.96f)
                                val r = ((bb.x1 - bounds.x0) / pw).coerceIn(l + 0.02f, 1f)
                                val b = ((bb.y1 - bounds.y0) / ph).coerceIn(t + 0.02f, 1f)
                                if ((r - l) >= 0.05f && (b - t) >= 0.04f) {
                                    out.add(
                                        ExistingPdfImageBlock(
                                            id = "ib_${pageIndex}_$idx",
                                            pageIndex = pageIndex,
                                            leftNorm = l,
                                            topNorm = t,
                                            rightNorm = r,
                                            bottomNorm = b
                                        )
                                    )
                                }
                            }
                        }
                        out
                    } finally {
                        st.destroy()
                    }
                } finally {
                    page.destroy()
                }
            } finally {
                doc.destroy()
            }
        }
    }

    private fun applyCleanRedactionWithoutBlackBox(pdfPage: PDFPage, rect: Rect) {
        val redactAnnot = pdfPage.createAnnotation(PDFAnnotation.TYPE_REDACT)
        try {
            redactAnnot.setRect(rect)
            // NOTE: Never call setInteriorColor on TYPE_REDACT (MuPDF 1.28.5 throws "no IC property")!
            redactAnnot.update()
        } finally {
            redactAnnot.destroy()
        }
        val cleanApplied = runCatching {
            pdfPage.javaClass.getMethod(
                "applyRedactions",
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            ).invoke(pdfPage, false, 2)
            true
        }.getOrDefault(false)
        if (!cleanApplied) {
            pdfPage.applyRedactions()
        }
    }

    suspend fun replaceExistingTextBlock(
        sourcePath: String,
        outputPath: String,
        originalBlock: ExistingPdfTextBlock,
        newText: String,
        targetLeftNorm: Float,
        targetTopNorm: Float,
        targetRightNorm: Float,
        targetBottomNorm: Float,
        fontFamily: String = "Sans",
        fontSizePt: Float = 13f,
        isBold: Boolean = false,
        isItalic: Boolean = false,
        colorArgb: Int = 0xFF111827.toInt(),
        alignment: Int = 0,
        password: String? = null
    ): Result<Boolean> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                val page = pdf.loadPage(originalBlock.pageIndex)
                val pdfPage = page as? PDFPage ?: error("Page is not editable.")
                try {
                    val b = pdfPage.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)

                    val ol = PdfAnnotationCoordinateMath.toPdfX(originalBlock.leftNorm, b.x0, pw) - 1f
                    val ot = PdfAnnotationCoordinateMath.toPdfY(originalBlock.topNorm, b.y0, ph) - 1f
                    val orr = PdfAnnotationCoordinateMath.toPdfX(originalBlock.rightNorm, b.x0, pw) + 1f
                    val ob = PdfAnnotationCoordinateMath.toPdfY(originalBlock.bottomNorm, b.y0, ph) + 1f
                    applyCleanRedactionWithoutBlackBox(pdfPage, Rect(ol, ot, max(orr, ol + 6f), max(ob, ot + 6f)))

                    if (newText.isNotBlank()) {
                        val nl = PdfAnnotationCoordinateMath.toPdfX(min(targetLeftNorm, targetRightNorm), b.x0, pw)
                        val nt = PdfAnnotationCoordinateMath.toPdfY(min(targetTopNorm, targetBottomNorm), b.y0, ph)
                        val nr = PdfAnnotationCoordinateMath.toPdfX(max(targetLeftNorm, targetRightNorm), b.x0, pw)
                        val nb = PdfAnnotationCoordinateMath.toPdfY(max(targetTopNorm, targetBottomNorm), b.y0, ph)
                        val pdfFont = resolvePdfBase14Font(fontFamily, isBold, isItalic)
                        val rgb = PdfAnnotationCoordinateMath.argbToRgbFloats(colorArgb)
                        val freeText = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                        try {
                            freeText.setRect(Rect(nl, nt, max(nr, nl + 48f), max(nb, nt + fontSizePt * 1.5f)))
                            freeText.setDefaultAppearance(pdfFont, fontSizePt.coerceIn(8f, 56f), rgb)
                            runCatching {
                                freeText.javaClass.getMethod("setQuadding", Int::class.javaPrimitiveType)
                                    .invoke(freeText, alignment.coerceIn(0, 2))
                            }
                            freeText.setContents(newText)
                            freeText.setAuthor("Aura PDF Editz")
                            freeText.update()
                        } finally {
                            freeText.destroy()
                        }
                    }
                } finally {
                    page.destroy()
                }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                true
            } finally {
                pdf.destroy()
            }
        }
    }

    /**
     * Crops an embedded raster image from the PDF page into a standalone PNG file AND cleanly
     * strips the original image region from the working draft so it becomes a movable/resizable/replaceable layer!
     */
    suspend fun liftImageBlockToPngAndStrip(
        sourcePath: String,
        outputPdfPath: String,
        outputPngPath: String,
        block: ExistingPdfImageBlock,
        password: String? = null
    ): Result<Boolean> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                val page = pdf.loadPage(block.pageIndex)
                val pdfPage = page as? PDFPage ?: error("Page is not editable.")
                try {
                    val b = pdfPage.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)

                    // 1. Render crisp page & crop exact image region to PNG
                    val scale = (1400f / max(pw, ph)).coerceIn(1.0f, 3.0f)
                    val fullBmp = AndroidDrawDevice.drawPage(pdfPage, Matrix(scale, scale))
                    try {
                        val cx = (block.leftNorm * fullBmp.width).toInt().coerceIn(0, fullBmp.width - 2)
                        val cy = (block.topNorm * fullBmp.height).toInt().coerceIn(0, fullBmp.height - 2)
                        val cw = ((block.rightNorm - block.leftNorm) * fullBmp.width).toInt().coerceIn(2, fullBmp.width - cx)
                        val ch = ((block.bottomNorm - block.topNorm) * fullBmp.height).toInt().coerceIn(2, fullBmp.height - cy)
                        val cropped = Bitmap.createBitmap(fullBmp, cx, cy, cw, ch)
                        try {
                            val pngFile = File(outputPngPath).apply { parentFile?.mkdirs() }
                            FileOutputStream(pngFile).use { fos -> cropped.compress(Bitmap.CompressFormat.PNG, 95, fos) }
                        } finally {
                            cropped.recycle()
                        }
                    } finally {
                        fullBmp.recycle()
                    }

                    // 2. Cleanly strip original image area from working draft without black box
                    val ol = PdfAnnotationCoordinateMath.toPdfX(block.leftNorm, b.x0, pw)
                    val ot = PdfAnnotationCoordinateMath.toPdfY(block.topNorm, b.y0, ph)
                    val orr = PdfAnnotationCoordinateMath.toPdfX(block.rightNorm, b.x0, pw)
                    val ob = PdfAnnotationCoordinateMath.toPdfY(block.bottomNorm, b.y0, ph)
                    applyCleanRedactionWithoutBlackBox(pdfPage, Rect(ol, ot, max(orr, ol + 6f), max(ob, ot + 6f)))
                } finally {
                    page.destroy()
                }
                val outFile = File(outputPdfPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                true
            } finally {
                pdf.destroy()
            }
        }
    }


    /**
     * Renders a crisp high-DPI page bitmap alongside the page's exact PDF point dimensions
     * for OpenCV scanned-text style analysis and Telea background inpainting.
     */
    suspend fun renderPageBitmapForAnalysis(
        pdfPath: String,
        pageIndex: Int,
        maxSidePx: Int = 2000,
        password: String? = null
    ): Triple<Bitmap, Float, Float>? = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(pdfPath)
            try {
                if (doc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && doc.authenticatePassword(password)
                    if (!ok) return@runCatching null
                }
                if (pageIndex !in 0 until doc.countPages()) return@runCatching null
                val page = doc.loadPage(pageIndex)
                try {
                    val b = page.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)
                    val scale = (maxSidePx.toFloat() / max(pw, ph)).coerceIn(1.2f, 3.2f)
                    val bmp = AndroidDrawDevice.drawPage(page, Matrix(scale, scale))
                    Triple(bmp, pw, ph)
                } finally {
                    page.destroy()
                }
            } finally {
                doc.destroy()
            }
        }.getOrNull()
    }

    /**
     * Stamps an OpenCV-inpainted seamless paper patch over the old scanned text region in the
     * working draft PDF and bakes it cleanly into the page content stream.
     */
    suspend fun stampInpaintedPatchOntoDraft(
        sourcePath: String,
        outputPath: String,
        pageIndex: Int,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        patchPngPath: String,
        password: String? = null
    ): Result<Boolean> = withContext(ioDispatcher) {
        runCatching {
            val patchFile = File(patchPngPath)
            if (!patchFile.exists()) throw IllegalStateException("Inpainted patch missing.")
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                val page = pdf.loadPage(pageIndex)
                val pdfPage = page as? PDFPage ?: error("Page is not editable.")
                try {
                    val b = pdfPage.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)
                    val l = PdfAnnotationCoordinateMath.toPdfX(min(leftNorm, rightNorm), b.x0, pw)
                    val t = PdfAnnotationCoordinateMath.toPdfY(min(topNorm, bottomNorm), b.y0, ph)
                    val r = PdfAnnotationCoordinateMath.toPdfX(max(leftNorm, rightNorm), b.x0, pw)
                    val bot = PdfAnnotationCoordinateMath.toPdfY(max(topNorm, bottomNorm), b.y0, ph)

                    val stamp = pdfPage.createAnnotation(PDFAnnotation.TYPE_STAMP)
                    val fitzImg = Image(patchFile.absolutePath)
                    try {
                        stamp.setRect(Rect(l, t, max(r, l + 8f), max(bot, t + 8f)))
                        stamp.setStampImage(fitzImg)
                        stamp.setOpacity(1.0f)
                        stamp.update()
                    } finally {
                        fitzImg.destroy()
                        stamp.destroy()
                    }
                } finally {
                    page.destroy()
                }
                // Bake the inpainted patch cleanly into the page content so it fuses with the scan
                runCatching { pdf.bake(true, false) }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                true
            } finally {
                pdf.destroy()
            }
        }
    }

    companion object {
        fun resolvePdfBase14Font(family: String, isBold: Boolean, isItalic: Boolean): String = when (family.lowercase()) {
            "serif" -> when {
                isBold && isItalic -> "TiBI"
                isBold -> "TiBo"
                isItalic -> "TiIt"
                else -> "TiRo"
            }
            "mono" -> when {
                isBold && isItalic -> "CoBI"
                isBold -> "CoBo"
                isItalic -> "CoOb"
                else -> "Cour"
            }
            else -> when {
                isBold && isItalic -> "HeBI"
                isBold -> "HeBo"
                isItalic -> "HeOb"
                else -> "Helv"
            }
        }
    }
}
