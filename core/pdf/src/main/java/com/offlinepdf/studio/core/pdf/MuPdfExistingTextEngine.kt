package com.offlinepdf.studio.core.pdf

import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Rect
import com.offlinepdf.studio.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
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

/**
 * 100% offline MuPDF existing-text block detector & vector replacement engine.
 * - Extracts paragraph blocks via StructuredText.TextBlock for Adobe-style tap-to-edit existing PDF text.
 * - Cleanly strips old text operators via TYPE_REDACT (white page fill + applyRedactions) and writes
 *   updated vector text (Sans/Serif/Mono, Bold/Italic, size, color, Left/Center/Right alignment).
 */
@Singleton
class MuPdfExistingTextEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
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
                        val out = mutableListOf<ExistingPdfTextBlock>()
                        val blocks = st.blocks ?: emptyArray()
                        blocks.forEachIndexed { idx, block ->
                            val lines = block?.lines ?: return@forEachIndexed
                            val sb = StringBuilder()
                            for (line in lines) {
                                val chars = line?.chars ?: continue
                                for (ch in chars) {
                                    if (ch != null && ch.c > 0) sb.append(Character.toChars(ch.c))
                                }
                                sb.append('\n')
                            }
                            val text = sb.toString().trim()
                            if (text.isEmpty()) return@forEachIndexed
                            val bb = block.bbox ?: return@forEachIndexed
                            val l = ((bb.x0 - bounds.x0) / pw).coerceIn(0f, 0.98f)
                            val t = ((bb.y0 - bounds.y0) / ph).coerceIn(0f, 0.98f)
                            val r = ((bb.x1 - bounds.x0) / pw).coerceIn(l + 0.02f, 1f)
                            val b = ((bb.y1 - bounds.y0) / ph).coerceIn(t + 0.015f, 1f)
                            val estPt = ((bb.y1 - bb.y0) / max(1, lines.size) * 0.78f).coerceIn(9f, 34f)
                            out.add(
                                ExistingPdfTextBlock(
                                    id = "tb_${pageIndex}_$idx",
                                    pageIndex = pageIndex,
                                    leftNorm = l,
                                    topNorm = t,
                                    rightNorm = r,
                                    bottomNorm = b,
                                    text = text,
                                    estimatedFontPt = estPt
                                )
                            )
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

                    // 1. Cleanly strip original text operators with white page fill so old text cannot ghost or be searched
                    val ol = PdfAnnotationCoordinateMath.toPdfX(originalBlock.leftNorm, b.x0, pw) - 1f
                    val ot = PdfAnnotationCoordinateMath.toPdfY(originalBlock.topNorm, b.y0, ph) - 1f
                    val orr = PdfAnnotationCoordinateMath.toPdfX(originalBlock.rightNorm, b.x0, pw) + 1f
                    val ob = PdfAnnotationCoordinateMath.toPdfY(originalBlock.bottomNorm, b.y0, ph) + 1f
                    val redactAnnot = pdfPage.createAnnotation(PDFAnnotation.TYPE_REDACT)
                    try {
                        redactAnnot.setRect(Rect(ol, ot, max(orr, ol + 6f), max(ob, ot + 6f)))
                        redactAnnot.setInteriorColor(floatArrayOf(1f, 1f, 1f))
                        redactAnnot.update()
                    } finally {
                        redactAnnot.destroy()
                    }
                    pdfPage.applyRedactions()

                    // 2. Write the updated vector text cleanly if non-blank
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
