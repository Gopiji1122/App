package com.offlinepdf.studio.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Rect as FitzRect
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.offlinepdf.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin parser for user page range expressions like "1-3, 5, 8-10" (1-based input -> 0-based indices).
 */
object PdfPageRangeParser {
    fun parse(spec: String, totalPages: Int): Result<IntArray> = runCatching {
        require(totalPages > 0) { "PDF has no pages." }
        val cleaned = spec.trim()
        require(cleaned.isNotBlank()) { "Enter page numbers, e.g. 1-3, 5." }

        val out = mutableListOf<Int>()
        for (tokenRaw in cleaned.split(",")) {
            val token = tokenRaw.trim()
            if (token.isEmpty()) continue
            if (token.contains("-")) {
                val parts = token.split("-").map { it.trim() }
                require(parts.size == 2) { "Invalid range '$token'." }
                val start = parts[0].toIntOrNull() ?: error("Invalid start page in '$token'.")
                val end = parts[1].toIntOrNull() ?: error("Invalid end page in '$token'.")
                require(start in 1..totalPages && end in 1..totalPages) {
                    "Range '$token' is outside 1..$totalPages."
                }
                if (start <= end) {
                    for (p in start..end) out.add(p - 1)
                } else {
                    for (p in start downTo end) out.add(p - 1)
                }
            } else {
                val single = token.toIntOrNull() ?: error("Invalid page number '$token'.")
                require(single in 1..totalPages) { "Page $single is outside 1..$totalPages." }
                out.add(single - 1)
            }
        }
        require(out.isNotEmpty()) { "No valid pages selected." }
        out.toIntArray()
    }
}

data class OrganizerPageSpec(
    val sourcePageIndex: Int,
    val extraRotationDeg: Int = 0
)



enum class BlankPageSize(val label: String, val wPt: Int, val hPt: Int) {
    A4("A4", 595, 842),
    A3("A3", 842, 1191),
    LETTER("Letter", 612, 792),
    LEGAL("Legal", 612, 1008)
}

data class PdfMetadataInfo(
    val title: String = "",
    val author: String = "",
    val subject: String = "",
    val keywords: String = "",
    val creator: String = "",
    val producer: String = "",
    val pageCount: Int = 0
)

enum class BlankPageStyle(val label: String) {
    BLANK("Blank White"),
    RULED("Ruled Lines"),
    GRID("Square Grid")
}

enum class PdfCompressPreset(val label: String, val description: String, val dpi: Int, val jpegQuality: Int) {
    LOSSLESS("Lossless Vector Optimize", "Preserves 100% vector text, links & bookmarks; deduplicates streams.", 0, 100),
    BALANCED("Flatten & Compress (150 DPI)", "Flattens pages to JPEG images — best for heavy scans.", 150, 75),
    MAXIMUM("Max Flatten (110 DPI)", "Smallest flattened image PDF for quick sharing.", 110, 58)
}

data class PdfToolExecutionSummary(
    val outputPath: String,
    val pageCount: Int,
    val outputSizeBytes: Long,
    val inputSizeBytes: Long = 0L
)

/**
 * 100% offline PDF manipulation engine powered by MuPDF 1.28.5 JNI (PDFDocument)
 * and Android PdfDocument. Never overwrites source files.
 */
@Singleton
class MuPdfToolsEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private fun openWritablePdf(path: String, password: String? = null): PDFDocument {
        val doc = Document.openDocument(path)
        val pdf = doc as? PDFDocument ?: run {
            doc.destroy()
            throw IllegalStateException("File is not a valid PDF document.")
        }
        if (pdf.needsPassword()) {
            val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
            if (!ok) {
                pdf.destroy()
                throw IllegalStateException("Password required or incorrect for this PDF.")
            }
        }
        return pdf
    }

    suspend fun renderFirstPageThumbnail(
        pdfPath: String,
        maxWidthPx: Int = 160
    ): Bitmap? = withContext(ioDispatcher) {
        runCatching {
            val pdf = openWritablePdf(pdfPath)
            try {
                if (pdf.countPages() <= 0) return@runCatching null
                val page = pdf.loadPage(0)
                try {
                    val b = page.bounds
                    val wPt = max(1f, b.x1 - b.x0)
                    val scale = maxWidthPx / wPt
                    renderPageToBitmap(page, scale)
                } finally {
                    page.destroy()
                }
            } finally {
                pdf.destroy()
            }
        }.getOrNull()
    }

    suspend fun getPageCount(pdfPath: String, password: String? = null): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val pdf = openWritablePdf(pdfPath, password)
            try {
                pdf.countPages()
            } finally {
                pdf.destroy()
            }
        }
    }

    suspend fun renderPageThumbnails(
        pdfPath: String,
        maxWidthPx: Int = 280,
        password: String? = null
    ): Result<List<Bitmap>> = withContext(ioDispatcher) {
        runCatching {
            val pdf = openWritablePdf(pdfPath, password)
            try {
                val count = pdf.countPages()
                val thumbs = ArrayList<Bitmap>(count)
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    val page = pdf.loadPage(i)
                    try {
                        val b = page.bounds
                        val wPt = max(1f, b.x1 - b.x0)
                        val hPt = max(1f, b.y1 - b.y0)
                        val scale = maxWidthPx / wPt
                        val wPx = max(1, (wPt * scale).roundToInt())
                        val hPx = max(1, (hPt * scale).roundToInt())
                        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        val dev = AndroidDrawDevice(bmp, 0, 0, 0, 0, wPx, hPx)
                        try {
                            page.run(dev, Matrix(scale, scale), null)
                        } finally {
                            dev.close()
                            dev.destroy()
                        }
                        thumbs.add(bmp)
                    } finally {
                        page.destroy()
                    }
                }
                thumbs
            } finally {
                pdf.destroy()
            }
        }
    }

    /**
     * 1. Merge 2+ PDFs into a single new PDF document.
     */
    suspend fun mergePdfs(
        sourcePaths: List<String>,
        outputPath: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            require(sourcePaths.size >= 2) { "Select at least 2 PDF files to merge." }
            val dst = PDFDocument()
            var totalPages = 0
            var inputBytes = 0L
            try {
                sourcePaths.forEachIndexed { idx, srcPath ->
                    coroutineContext.ensureActive()
                    onProgress(idx + 1, sourcePaths.size)
                    inputBytes += File(srcPath).length()
                    val src = openWritablePdf(srcPath)
                    try {
                        val count = src.countPages()
                        for (p in 0 until count) {
                            dst.graftPage(-1, src, p)
                            totalPages++
                        }
                    } finally {
                        src.destroy()
                    }
                }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                dst.save(outFile.absolutePath, "garbage=deduplicate,compress")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = totalPages,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = inputBytes
                )
            } finally {
                dst.destroy()
            }
        }
    }

    /**
     * 2. Split / Extract specific page ranges into a new PDF.
     */
    suspend fun extractPages(
        sourcePath: String,
        pageRangeSpec: String,
        outputPath: String,
        password: String? = null
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            try {
                val total = src.countPages()
                val indices = PdfPageRangeParser.parse(pageRangeSpec, total).getOrThrow()
                src.rearrangePages(indices)
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                src.save(outFile.absolutePath, "garbage=deduplicate,compress")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = indices.size,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * 3. Page Organizer: reorder, duplicate, delete, and rotate individual pages in one pass.
     */
    suspend fun organizePages(
        sourcePath: String,
        specs: List<OrganizerPageSpec>,
        outputPath: String,
        password: String? = null
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            require(specs.isNotEmpty()) { "Keep at least 1 page in the document." }
            val src = openWritablePdf(sourcePath, password)
            val dst = PDFDocument()
            try {
                val srcCount = src.countPages()
                specs.forEachIndexed { dstIdx, spec ->
                    coroutineContext.ensureActive()
                    require(spec.sourcePageIndex in 0 until srcCount) {
                        "Invalid page index ${spec.sourcePageIndex + 1}."
                    }
                    dst.graftPage(-1, src, spec.sourcePageIndex)
                    val delta = ((spec.extraRotationDeg % 360) + 360) % 360
                    if (delta != 0) {
                        val pageObj = dst.findPage(dstIdx)
                        val existingRot = runCatching { pageObj.get("Rotate").asInteger() }.getOrDefault(0)
                        val newRot = ((existingRot + delta) % 360 + 360) % 360
                        pageObj.put("Rotate", newRot)
                    }
                }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                dst.save(outFile.absolutePath, "garbage=deduplicate,compress")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = specs.size,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                dst.destroy()
                src.destroy()
            }
        }
    }

    /**
     * 4. Optimize / Compress PDF (Lossless MuPDF stream compaction OR rasterized JPEG downsampling).
     */
    suspend fun optimizePdf(
        sourcePath: String,
        preset: PdfCompressPreset,
        outputPath: String,
        password: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val inSize = File(sourcePath).length()
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val src = openWritablePdf(sourcePath, password)
            try {
                val count = src.countPages()
                if (preset == PdfCompressPreset.LOSSLESS) {
                    onProgress(1, 1)
                    src.save(
                        outFile.absolutePath,
                        "garbage=deduplicate,compress,compress-images,compress-fonts,objstms"
                    )
                } else {
                    val outDoc = PdfDocument()
                    try {
                        val scale = preset.dpi / 72f
                        for (i in 0 until count) {
                            coroutineContext.ensureActive()
                            onProgress(i + 1, count)
                            val page = src.loadPage(i)
                            try {
                                val b = page.bounds
                                val wPt = max(1, (b.x1 - b.x0).roundToInt())
                                val hPt = max(1, (b.y1 - b.y0).roundToInt())
                                val wPx = max(1, ((b.x1 - b.x0) * scale).roundToInt()).coerceAtMost(2400)
                                val hPx = max(1, ((b.y1 - b.y0) * scale).roundToInt()).coerceAtMost(3200)
                                val effScale = min(wPx / max(1f, b.x1 - b.x0), hPx / max(1f, b.y1 - b.y0))

                                val rawBmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
                                rawBmp.eraseColor(Color.WHITE)
                                val dev = AndroidDrawDevice(rawBmp, 0, 0, 0, 0, wPx, hPx)
                                try {
                                    page.run(dev, Matrix(effScale, effScale), null)
                                } finally {
                                    dev.close()
                                    dev.destroy()
                                }

                                // Re-encode through JPEG so Android PdfDocument embeds a compact DCT stream
                                val baos = java.io.ByteArrayOutputStream()
                                rawBmp.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, baos)
                                rawBmp.recycle()
                                val jpegBytes = baos.toByteArray()
                                val compactBmp = android.graphics.BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)

                                val pageInfo = PdfDocument.PageInfo.Builder(wPt, hPt, i + 1).create()
                                val pdfPage = outDoc.startPage(pageInfo)
                                if (compactBmp != null) {
                                    pdfPage.canvas.drawBitmap(
                                        compactBmp,
                                        null,
                                        RectF(0f, 0f, wPt.toFloat(), hPt.toFloat()),
                                        Paint(Paint.FILTER_BITMAP_FLAG)
                                    )
                                    compactBmp.recycle()
                                }
                                outDoc.finishPage(pdfPage)
                            } finally {
                                page.destroy()
                            }
                        }
                        FileOutputStream(outFile).use { outDoc.writeTo(it) }
                    } finally {
                        outDoc.close()
                    }
                }
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = count,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = inSize
                )
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * 5. Protect PDF with AES-256 user/owner password.
     */
    suspend fun protectPdf(
        sourcePath: String,
        userPassword: String,
        ownerPassword: String,
        outputPath: String,
        existingPassword: String? = null
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val cleanUser = userPassword.trim()
            val cleanOwner = ownerPassword.trim().ifBlank { cleanUser }
            require(cleanUser.isNotBlank()) { "Enter a password to protect the PDF." }
            require(!cleanUser.contains(",") && !cleanOwner.contains(",")) {
                "Passwords cannot contain commas (',')."
            }
            val src = openWritablePdf(sourcePath, existingPassword)
            try {
                val count = src.countPages()
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val opts = "garbage,compress,encrypt=aes-256,user-password=$cleanUser,owner-password=$cleanOwner"
                src.save(outFile.absolutePath, opts)
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = count,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * 6. Unlock / Remove password protection from a PDF.
     */
    suspend fun unlockPdf(
        sourcePath: String,
        currentPassword: String,
        outputPath: String
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, currentPassword)
            try {
                val count = src.countPages()
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                src.save(outFile.absolutePath, "garbage,compress,encrypt=none")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = count,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * 7. Adds a 100% VECTOR (non-rasterizing) semi-transparent text watermark onto every page
     * using MuPDF PDFAnnotation.TYPE_FREE_TEXT — preserves selectable text, links, bookmarks, and forms!
     */
    suspend fun addTextWatermark(
        sourcePath: String,
        watermarkText: String,
        colorArgb: Int,
        alphaPercent: Int,
        outputPath: String,
        password: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val cleanText = watermarkText.trim()
            require(cleanText.isNotBlank()) { "Enter watermark text." }
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val rgb = PdfAnnotationCoordinateMath.argbToRgbFloats(colorArgb)
            val opacity = (alphaPercent.coerceIn(10, 85) / 100f)
            try {
                val count = src.countPages()
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    onProgress(i + 1, count)
                    val page = src.loadPage(i)
                    val pdfPage = page as? PDFPage
                    try {
                        if (pdfPage != null) {
                            val b = pdfPage.bounds
                            val w = max(1f, b.x1 - b.x0)
                            val h = max(1f, b.y1 - b.y0)
                            val fontSize = (min(w, h) * 0.085f).coerceIn(22f, 54f)
                            val boxW = (w * 0.76f).coerceAtLeast(120f)
                            val boxH = (fontSize * 1.6f).coerceAtLeast(36f)
                            val l = b.x0 + (w - boxW) / 2f
                            val t = b.y0 + (h - boxH) / 2f
                            val annot = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                            try {
                                annot.setRect(FitzRect(l, t, l + boxW, t + boxH))
                                annot.setDefaultAppearance("Helv", fontSize, rgb)
                                annot.setOpacity(opacity)
                                annot.setContents(cleanText)
                                annot.setAuthor("Aura PDF Editz Watermark")
                                annot.update()
                            } finally {
                                annot.destroy()
                            }
                        }
                    } finally {
                        page.destroy()
                    }
                }
                src.save(outFile.absolutePath, "garbage=deduplicate,compress")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = count,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * 8. Export PDF pages to high-DPI PNG or JPEG images inside a ZIP archive (or single image if 1 page).
     */
    suspend fun exportPdfToImages(
        sourcePath: String,
        outputPath: String,
        asPng: Boolean = false,
        dpi: Int = 180,
        password: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            try {
                val count = src.countPages()
                val scale = dpi / 72f
                val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val ext = if (asPng) "png" else "jpg"
                val quality = if (asPng) 100 else 90

                if (count == 1) {
                    onProgress(1, 1)
                    val page = src.loadPage(0)
                    try {
                        val bmp = renderPageToBitmap(page, scale)
                        try {
                            FileOutputStream(outFile).use { bmp.compress(format, quality, it) }
                        } finally {
                            bmp.recycle()
                        }
                    } finally {
                        page.destroy()
                    }
                } else {
                    ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                        for (i in 0 until count) {
                            coroutineContext.ensureActive()
                            onProgress(i + 1, count)
                            val page = src.loadPage(i)
                            try {
                                val bmp = renderPageToBitmap(page, scale)
                                try {
                                    zos.putNextEntry(ZipEntry(String.format(Locale.US, "page_%03d.%s", i + 1, ext)))
                                    bmp.compress(format, quality, zos)
                                    zos.closeEntry()
                                } finally {
                                    bmp.recycle()
                                }
                            } finally {
                                page.destroy()
                            }
                        }
                    }
                }
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = count,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * Renders every page of a PDF to temporary JPEG files (for offline Tesseract OCR).
     */
    suspend fun renderPdfPagesToTempImages(
        sourcePath: String,
        dpi: Int = 200,
        password: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<List<File>> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            val tmpDir = File(context.cacheDir, "ocr_pdf_pages_${System.currentTimeMillis()}").apply { mkdirs() }
            val files = mutableListOf<File>()
            try {
                val count = src.countPages()
                val scale = dpi / 72f
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    onProgress(i + 1, count)
                    val page = src.loadPage(i)
                    try {
                        val bmp = renderPageToBitmap(page, scale)
                        try {
                            val imgFile = File(tmpDir, String.format(Locale.US, "ocr_p_%03d.jpg", i + 1))
                            FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            files.add(imgFile)
                        } finally {
                            bmp.recycle()
                        }
                    } finally {
                        page.destroy()
                    }
                }
                files
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * Creates a real multi-page A4 Blank, Ruled, or Grid PDF offline.
     */
    suspend fun createBlankPdf(
        outputPath: String,
        pageCount: Int = 1,
        style: BlankPageStyle = BlankPageStyle.BLANK,
        pageSize: BlankPageSize = BlankPageSize.A4,
        landscape: Boolean = false
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val pages = pageCount.coerceIn(1, 50)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val wPt = if (landscape) pageSize.hPt else pageSize.wPt
            val hPt = if (landscape) pageSize.wPt else pageSize.hPt
            val pdfDoc = PdfDocument()
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, 120, 144, 180)
                strokeWidth = 0.8f
            }
            val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(95, 220, 80, 80)
                strokeWidth = 1.0f
            }
            try {
                for (i in 1..pages) {
                    val info = PdfDocument.PageInfo.Builder(wPt, hPt, i).create()
                    val page = pdfDoc.startPage(info)
                    val c = page.canvas
                    c.drawColor(Color.WHITE)
                    when (style) {
                        BlankPageStyle.BLANK -> Unit
                        BlankPageStyle.RULED -> {
                            c.drawLine(64f, 0f, 64f, hPt.toFloat(), marginPaint)
                            var y = 72f
                            while (y < hPt - 48f) {
                                c.drawLine(0f, y, wPt.toFloat(), y, linePaint)
                                y += 26f
                            }
                        }
                        BlankPageStyle.GRID -> {
                            var x = 24f
                            while (x < wPt) {
                                c.drawLine(x, 0f, x, hPt.toFloat(), linePaint)
                                x += 24f
                            }
                            var y = 24f
                            while (y < hPt) {
                                c.drawLine(0f, y, wPt.toFloat(), y, linePaint)
                                y += 24f
                            }
                        }
                    }
                    pdfDoc.finishPage(page)
                }
                FileOutputStream(outFile).use { pdfDoc.writeTo(it) }
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = pages,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = 0L
                )
            } finally {
                pdfDoc.close()
            }
        }
    }


    /**
     * Extracts selectable Unicode text from all pages of a PDF via MuPDF.
     */
    suspend fun extractAllText(
        sourcePath: String,
        password: String? = null
    ): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            try {
                val count = src.countPages()
                val sb = StringBuilder()
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    val page = src.loadPage(i)
                    try {
                        val st = page.toStructuredText()
                        val txt = st.asText().orEmpty().trim()
                        if (sb.isNotEmpty()) sb.append("\n\n")
                        sb.append("--- Page ${i + 1} ---\n").append(txt)
                    } finally {
                        page.destroy()
                    }
                }
                sb.toString()
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * Adds 100% VECTOR (non-rasterizing) page numbers, header, and footer annotations via MuPDF —
     * preserves original selectable text, links, forms, and bookmarks completely!
     */
    suspend fun addPageNumbersAndHeaderFooter(
        sourcePath: String,
        outputPath: String,
        includePageNumbers: Boolean = true,
        headerText: String = "",
        footerText: String = "",
        password: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val rgb = floatArrayOf(0.22f, 0.25f, 0.32f)
            try {
                val count = src.countPages()
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    onProgress(i + 1, count)
                    val page = src.loadPage(i)
                    val pdfPage = page as? PDFPage
                    try {
                        if (pdfPage != null) {
                            val b = pdfPage.bounds
                            val w = max(1f, b.x1 - b.x0)
                            val h = max(1f, b.y1 - b.y0)
                            if (headerText.isNotBlank()) {
                                val ha = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                                try {
                                    ha.setRect(FitzRect(b.x0 + 32f, b.y0 + 10f, b.x1 - 32f, b.y0 + 30f))
                                    ha.setDefaultAppearance("Helv", 10f, rgb)
                                    ha.setContents(headerText.trim())
                                    ha.setAuthor("Aura PDF Editz Header")
                                    ha.update()
                                } finally {
                                    ha.destroy()
                                }
                            }
                            val bottomLine = buildString {
                                if (footerText.isNotBlank()) append(footerText.trim())
                                if (includePageNumbers) {
                                    if (isNotEmpty()) append("   •   ")
                                    append("Page ${i + 1} of $count")
                                }
                            }
                            if (bottomLine.isNotBlank()) {
                                val fa = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                                try {
                                    fa.setRect(FitzRect(b.x0 + 32f, b.y1 - 28f, b.x1 - 32f, b.y1 - 8f))
                                    fa.setDefaultAppearance("Helv", 10f, rgb)
                                    fa.setContents(bottomLine)
                                    fa.setAuthor("Aura PDF Editz Footer")
                                    fa.update()
                                } finally {
                                    fa.destroy()
                                }
                            }
                        }
                    } finally {
                        page.destroy()
                    }
                }
                src.save(outFile.absolutePath, "garbage=deduplicate,compress")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = count,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * Reads PDF /Info metadata fields via MuPDF.
     */
    suspend fun readMetadata(sourcePath: String, password: String? = null): Result<PdfMetadataInfo> =
        withContext(ioDispatcher) {
            runCatching {
                val src = openWritablePdf(sourcePath, password)
                try {
                    PdfMetadataInfo(
                        title = src.getMetaData(Document.META_INFO_TITLE).orEmpty(),
                        author = src.getMetaData(Document.META_INFO_AUTHOR).orEmpty(),
                        subject = src.getMetaData("info:Subject").orEmpty(),
                        keywords = src.getMetaData("info:Keywords").orEmpty(),
                        creator = src.getMetaData("info:Creator").orEmpty(),
                        producer = src.getMetaData("info:Producer").orEmpty(),
                        pageCount = src.countPages()
                    )
                } finally {
                    src.destroy()
                }
            }
        }

    /**
     * Updates or strips PDF metadata fields and saves a clean copy via MuPDF.
     */
    suspend fun updateMetadata(
        sourcePath: String,
        outputPath: String,
        title: String,
        author: String,
        subject: String,
        keywords: String,
        stripAll: Boolean = false,
        password: String? = null
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            try {
                val count = src.countPages()
                src.setMetaData(Document.META_INFO_TITLE, if (stripAll) "" else title)
                src.setMetaData(Document.META_INFO_AUTHOR, if (stripAll) "" else author)
                src.setMetaData("info:Subject", if (stripAll) "" else subject)
                src.setMetaData("info:Keywords", if (stripAll) "" else keywords)
                if (stripAll) {
                    src.setMetaData("info:Creator", "")
                    src.setMetaData("info:Producer", "")
                }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                src.save(outFile.absolutePath, "garbage=deduplicate,compress")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = count,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }


    /**
     * Adobe Acrobat Pro Feature: Global Find & Replace Text across all pages.
     * Locates every matching text quad via MuPDF, permanently redacts the original glyphs,
     * and writes clean vector replacement text in the exact bounding box.
     */
    suspend fun findAndReplaceAllText(
        sourcePath: String,
        outputPath: String,
        findQuery: String,
        replaceWith: String,
        colorArgb: Int = Color.BLACK,
        password: String? = null
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val query = findQuery.trim()
            require(query.isNotEmpty()) { "Enter text to find." }
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val rgb = PdfAnnotationCoordinateMath.argbToRgbFloats(colorArgb)
            var replacedCount = 0
            try {
                val total = src.countPages()
                for (pIdx in 0 until total) {
                    coroutineContext.ensureActive()
                    val page = src.loadPage(pIdx)
                    val pdfPage = page as? PDFPage ?: continue
                    try {
                        val rawQuads = pdfPage.search(query)
                        val quads = mutableListOf<com.artifex.mupdf.fitz.Quad>()
                        fun collect(item: Any?) {
                            when (item) {
                                is com.artifex.mupdf.fitz.Quad -> quads.add(item)
                                is Array<*> -> item.forEach { collect(it) }
                            }
                        }
                        collect(rawQuads)
                        if (quads.isEmpty()) continue

                        val rects = quads.map { q ->
                            val minX = minOf(q.ul_x, q.ur_x, q.ll_x, q.lr_x)
                            val maxX = maxOf(q.ul_x, q.ur_x, q.ll_x, q.lr_x)
                            val minY = minOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y)
                            val maxY = maxOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y)
                            FitzRect(minX - 0.5f, minY - 0.5f, maxX + 0.5f, maxY + 0.5f)
                        }
                        for (r in rects) {
                            val redact = pdfPage.createAnnotation(PDFAnnotation.TYPE_REDACT)
                            try {
                                redact.setRect(r)
                                redact.setInteriorColor(floatArrayOf(1f, 1f, 1f))
                                redact.update()
                            } finally {
                                redact.destroy()
                            }
                        }
                        pdfPage.applyRedactions()

                        if (replaceWith.isNotEmpty()) {
                            for (r in rects) {
                                val estFont = ((r.y1 - r.y0) * 0.78f).coerceIn(7f, 32f)
                                val ft = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                                try {
                                    ft.setRect(FitzRect(r.x0, r.y0, max(r.x1, r.x0 + replaceWith.length * estFont * 0.55f), max(r.y1, r.y0 + estFont * 1.35f)))
                                    ft.setDefaultAppearance("Helv", estFont, rgb)
                                    ft.setContents(replaceWith)
                                    ft.setAuthor("Aura PDF Find & Replace")
                                    ft.update()
                                } finally {
                                    ft.destroy()
                                }
                            }
                        }
                        replacedCount += rects.size
                    } finally {
                        page.destroy()
                    }
                }
                if (replacedCount > 0) {
                    src.save(outFile.absolutePath, "garbage=deduplicate,compress")
                }
                replacedCount
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * Adobe Acrobat Pro Feature: Crop PDF Page Margins (Trim / CropBox) across current or all pages.
     */
    suspend fun cropPdfPages(
        sourcePath: String,
        outputPath: String,
        leftMarginNorm: Float,
        topMarginNorm: Float,
        rightMarginNorm: Float,
        bottomMarginNorm: Float,
        targetPageIndex: Int? = null,
        password: String? = null
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            try {
                val total = src.countPages()
                val indices = if (targetPageIndex != null && targetPageIndex in 0 until total) {
                    listOf(targetPageIndex)
                } else {
                    (0 until total).toList()
                }
                for (pIdx in indices) {
                    val page = src.loadPage(pIdx)
                    val b = try { page.bounds } finally { page.destroy() }
                    val w = max(1f, b.x1 - b.x0)
                    val h = max(1f, b.y1 - b.y0)
                    val nx0 = b.x0 + w * leftMarginNorm.coerceIn(0f, 0.4f)
                    val ny0 = b.y0 + h * topMarginNorm.coerceIn(0f, 0.4f)
                    val nx1 = b.x1 - w * rightMarginNorm.coerceIn(0f, 0.4f)
                    val ny1 = b.y1 - h * bottomMarginNorm.coerceIn(0f, 0.4f)
                    val pageObj = src.findPage(pIdx)
                    val cropArr = src.newArray()
                    cropArr.push(nx0)
                    cropArr.push(ny0)
                    cropArr.push(nx1)
                    cropArr.push(ny1)
                    pageObj.put("CropBox", cropArr)
                }
                src.save(outFile.absolutePath, "garbage=deduplicate,compress")
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = total,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = File(sourcePath).length()
                )
            } finally {
                src.destroy()
            }
        }
    }

    private fun renderPageToBitmap(page: com.artifex.mupdf.fitz.Page, scale: Float): Bitmap {
        val b = page.bounds
        val wPt = max(1f, b.x1 - b.x0)
        val hPt = max(1f, b.y1 - b.y0)
        val wPx = max(1, (wPt * scale).roundToInt()).coerceAtMost(2400)
        val hPx = max(1, (hPt * scale).roundToInt()).coerceAtMost(3200)
        val effScale = min(wPx / wPt, hPx / hPt)
        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val dev = AndroidDrawDevice(bmp, 0, 0, 0, 0, wPx, hPx)
        try {
            page.run(dev, Matrix(effScale, effScale), null)
        } finally {
            dev.close()
            dev.destroy()
        }
        return bmp
    }
}
