package com.offlinepdf.studio.core.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Quad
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
    val extraRotationDeg: Int = 0,
    val isBlankInsert: Boolean = false,
    val replacementPdfPath: String? = null,
    val replacementPageIndex: Int = 0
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
    MAXIMUM("Max Flatten (110 DPI)", "Small flattened image PDF for quick sharing.", 110, 58),
    EXTREME("Extreme Force Compress (75 DPI)", "Smallest possible file while keeping exact page setup.", 75, 35)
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

enum class PageNumberPosition(val label: String, val isTop: Boolean, val quadding: Int) {
    TOP_LEFT("Top Left", true, 0),
    TOP_CENTER("Top Center", true, 1),
    TOP_RIGHT("Top Right", true, 2),
    BOTTOM_LEFT("Bottom Left", false, 0),
    BOTTOM_CENTER("Bottom Center", false, 1),
    BOTTOM_RIGHT("Bottom Right", false, 2)
}

enum class PageNumberScope(val label: String) {
    ALL("All Pages"),
    SKIP_FIRST("Skip Cover (2..N)"),
    ODD("Odd Pages"),
    EVEN("Even Pages"),
    CUSTOM("Custom Range")
}

data class PageNumbersConfig(
    val includePageNumbers: Boolean = true,
    val position: PageNumberPosition = PageNumberPosition.BOTTOM_CENTER,
    val formatTemplate: String = "Page {page} of {total}",
    val startNumber: Int = 1,
    val scope: PageNumberScope = PageNumberScope.ALL,
    val customRange: String = "",
    val fontSizePt: Float = 10f,
    val colorArgb: Int = 0xFF334155.toInt(),
    val marginPt: Float = 24f,
    val headerText: String = "",
    val footerText: String = ""
)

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
    ): Bitmap? = renderSinglePagePreview(pdfPath, 0, maxWidthPx)

    suspend fun renderSinglePagePreview(
        pdfPath: String,
        pageIndex: Int,
        maxWidthPx: Int = 720,
        password: String? = null
    ): Bitmap? = withContext(ioDispatcher) {
        runCatching {
            val pdf = openWritablePdf(pdfPath, password)
            try {
                val count = pdf.countPages()
                if (count <= 0) return@runCatching null
                val safeIdx = pageIndex.coerceIn(0, count - 1)
                val page = pdf.loadPage(safeIdx)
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
     * 2b. Split PDF into multiple part files of [chunkSize] pages each.
     */
    suspend fun splitPdfIntoChunks(
        sourcePath: String,
        chunkSize: Int,
        outputDir: File,
        baseName: String,
        password: String? = null
    ): Result<List<File>> = withContext(ioDispatcher) {
        runCatching {
            val safeChunk = chunkSize.coerceAtLeast(1)
            outputDir.mkdirs()
            val src = openWritablePdf(sourcePath, password)
            val created = mutableListOf<File>()
            try {
                val total = src.countPages()
                require(total > 0) { "PDF has no pages." }
                var startIdx = 0
                var partNum = 1
                while (startIdx < total) {
                    coroutineContext.ensureActive()
                    val endIdx = min(total - 1, startIdx + safeChunk - 1)
                    val dst = PDFDocument()
                    try {
                        for (pIdx in startIdx..endIdx) {
                            dst.graftPage(-1, src, pIdx)
                        }
                        val outFile = File(
                            outputDir,
                            "${baseName}_part${partNum}_p${startIdx + 1}-${endIdx + 1}.pdf"
                        )
                        dst.save(outFile.absolutePath, "garbage=deduplicate,compress")
                        created.add(outFile)
                    } finally {
                        dst.destroy()
                    }
                    startIdx = endIdx + 1
                    partNum++
                }
                created
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * 2c. Split PDF into 2 parts at [splitAfterPageOneBased] (1..splitAfter and splitAfter+1..total).
     */
    suspend fun splitPdfAtPage(
        sourcePath: String,
        splitAfterPageOneBased: Int,
        outputDir: File,
        baseName: String,
        password: String? = null
    ): Result<List<File>> = withContext(ioDispatcher) {
        runCatching {
            outputDir.mkdirs()
            val src = openWritablePdf(sourcePath, password)
            val created = mutableListOf<File>()
            try {
                val total = src.countPages()
                require(total >= 2) { "Need at least 2 pages to split into two parts." }
                val splitAt = splitAfterPageOneBased.coerceIn(1, total - 1)
                val ranges = listOf(0 until splitAt, splitAt until total)
                ranges.forEachIndexed { idx, range ->
                    coroutineContext.ensureActive()
                    val dst = PDFDocument()
                    try {
                        for (pIdx in range) {
                            dst.graftPage(-1, src, pIdx)
                        }
                        val outFile = File(
                            outputDir,
                            "${baseName}_part${idx + 1}_p${range.first + 1}-${range.last + 1}.pdf"
                        )
                        dst.save(outFile.absolutePath, "garbage=deduplicate,compress")
                        created.add(outFile)
                    } finally {
                        dst.destroy()
                    }
                }
                created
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
            val extraDocs = mutableMapOf<String, PDFDocument>()
            var blankDoc: PDFDocument? = null
            var blankTempFile: File? = null
            try {
                val srcCount = src.countPages()
                specs.forEachIndexed { dstIdx, spec ->
                    coroutineContext.ensureActive()
                    when {
                        spec.isBlankInsert -> {
                            val resolvedBlank = blankDoc ?: run {
                                val tmpB = File.createTempFile("org_blank_", ".pdf")
                                blankTempFile = tmpB
                                val bPdf = android.graphics.pdf.PdfDocument()
                                val pInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, 1).create()
                                val p = bPdf.startPage(pInfo)
                                p.canvas.drawColor(android.graphics.Color.WHITE)
                                bPdf.finishPage(p)
                                FileOutputStream(tmpB).use { bPdf.writeTo(it) }
                                bPdf.close()
                                openWritablePdf(tmpB.absolutePath, null).also { blankDoc = it }
                            }
                            dst.graftPage(-1, resolvedBlank, 0)
                        }
                        !spec.replacementPdfPath.isNullOrBlank() -> {
                            val repDoc = extraDocs.getOrPut(spec.replacementPdfPath) {
                                openWritablePdf(spec.replacementPdfPath, null)
                            }
                            val repIdx = spec.replacementPageIndex.coerceIn(0, (repDoc.countPages() - 1).coerceAtLeast(0))
                            dst.graftPage(-1, repDoc, repIdx)
                        }
                        else -> {
                            require(spec.sourcePageIndex in 0 until srcCount) {
                                "Invalid page index ${spec.sourcePageIndex + 1}."
                            }
                            dst.graftPage(-1, src, spec.sourcePageIndex)
                        }
                    }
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
                extraDocs.values.forEach { runCatching { it.destroy() } }
                runCatching { blankDoc?.destroy() }
                runCatching { blankTempFile?.delete() }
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
     * 4b. Target-Size Compression: tries lossless first, then steps down DPI & JPEG quality
     * while preserving exact page dimensions (wPt x hPt) until output <= [targetBytes].
     */
    suspend fun compressToTargetSize(
        sourcePath: String,
        targetBytes: Long,
        outputPath: String,
        password: String? = null,
        onProgress: (String) -> Unit = {}
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val inSize = File(sourcePath).length()
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val safeTarget = targetBytes.coerceAtLeast(10_240L)

            // Step 1: Try lossless first
            onProgress("Trying lossless optimization...")
            val losslessTmp = File.createTempFile("cmp_ll_", ".pdf")
            try {
                val llRes = optimizePdf(sourcePath, PdfCompressPreset.LOSSLESS, losslessTmp.absolutePath, password)
                if (llRes.isSuccess && losslessTmp.exists() && losslessTmp.length() <= safeTarget) {
                    losslessTmp.copyTo(outFile, overwrite = true)
                    return@runCatching llRes.getOrThrow().copy(outputPath = outFile.absolutePath)
                }
            } finally {
                runCatching { losslessTmp.delete() }
            }

            // Step 2: Ladder of (dpi, jpegQuality) preserving exact page setup
            val ladder = listOf(
                150 to 75,
                125 to 62,
                105 to 50,
                88 to 38,
                72 to 28,
                58 to 20,
                48 to 15
            )
            var bestFile: File? = null
            var bestCount = 0
            try {
                for ((idx, pair) in ladder.withIndex()) {
                    coroutineContext.ensureActive()
                    val (dpi, q) = pair
                    onProgress("Compressing pass ${idx + 1}/${ladder.size} (${dpi} DPI, Q$q)...")
                    val passFile = File.createTempFile("cmp_pass_${idx}_", ".pdf")
                    val src = openWritablePdf(sourcePath, password)
                    try {
                        val count = src.countPages()
                        bestCount = count
                        val outDoc = PdfDocument()
                        try {
                            val scale = dpi / 72f
                            for (i in 0 until count) {
                                coroutineContext.ensureActive()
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
                                    val baos = java.io.ByteArrayOutputStream()
                                    rawBmp.compress(Bitmap.CompressFormat.JPEG, q, baos)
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
                            FileOutputStream(passFile).use { outDoc.writeTo(it) }
                        } finally {
                            outDoc.close()
                        }
                    } finally {
                        src.destroy()
                    }
                    val prevBest = bestFile
                    val currentBest = if (prevBest == null || passFile.length() < prevBest.length()) {
                        prevBest?.delete()
                        bestFile = passFile
                        passFile
                    } else {
                        passFile.delete()
                        prevBest
                    }
                    if (currentBest.length() <= safeTarget) {
                        break
                    }
                }
                val finalBest = bestFile ?: error("Compression produced no output.")
                finalBest.copyTo(outFile, overwrite = true)
                PdfToolExecutionSummary(
                    outputPath = outFile.absolutePath,
                    pageCount = bestCount,
                    outputSizeBytes = outFile.length(),
                    inputSizeBytes = inSize
                )
            } finally {
                runCatching { bestFile?.delete() }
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
        targetPages: Set<Int>? = null,
        fontScale: Float = 1.0f,
        fontFamily: String = "Helv",
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val cleanText = watermarkText.trim()
            require(cleanText.isNotBlank()) { "Enter watermark text." }
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val rgb = PdfAnnotationCoordinateMath.argbToRgbFloats(colorArgb)
            val opacity = (alphaPercent.coerceIn(10, 85) / 100f)
            val pdfFont = when (fontFamily) {
                "Serif" -> "TiRo"
                "Mono" -> "Cour"
                else -> "Helv"
            }
            try {
                val count = src.countPages()
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    onProgress(i + 1, count)
                    if (targetPages != null && i !in targetPages) continue
                    val page = src.loadPage(i)
                    val pdfPage = page as? PDFPage
                    try {
                        if (pdfPage != null) {
                            val b = pdfPage.bounds
                            val w = max(1f, b.x1 - b.x0)
                            val h = max(1f, b.y1 - b.y0)
                            val fontSize = (min(w, h) * 0.085f * fontScale.coerceIn(0.6f, 1.8f)).coerceIn(16f, 84f)
                            val boxW = (w * 0.80f).coerceAtLeast(120f)
                            val boxH = (fontSize * 1.6f).coerceAtLeast(36f)
                            val l = b.x0 + (w - boxW) / 2f
                            val t = b.y0 + (h - boxH) / 2f
                            val annot = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                            try {
                                annot.setRect(FitzRect(l, t, l + boxW, t + boxH))
                                annot.setDefaultAppearance(pdfFont, fontSize, rgb)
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
    ): Result<String> = extractTextPerPage(sourcePath, password).map { pages ->
        pages.mapIndexed { idx, txt -> "--- Page ${idx + 1} ---\n$txt" }.joinToString("\n\n")
    }

    /**
     * Adds 100% VECTOR (non-rasterizing) page numbers, header, and footer annotations via MuPDF —
     * preserves original selectable text, links, forms, and bookmarks completely!
     */
    suspend fun addImageWatermark(
        sourcePath: String,
        imagePath: String,
        alphaPercent: Int,
        scaleFraction: Float,
        outputPath: String,
        password: String? = null,
        targetPages: Set<Int>? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val imgFile = File(imagePath)
            require(imgFile.exists()) { "Watermark image not found." }
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val opacity = (alphaPercent.coerceIn(10, 85) / 100f)
            val frac = scaleFraction.coerceIn(0.18f, 0.85f)
            try {
                val count = src.countPages()
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    onProgress(i + 1, count)
                    if (targetPages != null && i !in targetPages) continue
                    val page = src.loadPage(i)
                    val pdfPage = page as? PDFPage
                    try {
                        if (pdfPage != null) {
                            val b = pdfPage.bounds
                            val w = max(1f, b.x1 - b.x0)
                            val h = max(1f, b.y1 - b.y0)
                            val boxW = w * frac
                            val boxH = min(h * frac, boxW)
                            val l = b.x0 + (w - boxW) / 2f
                            val t = b.y0 + (h - boxH) / 2f
                            val img = Image(imgFile.absolutePath)
                            val annot = pdfPage.createAnnotation(PDFAnnotation.TYPE_STAMP)
                            try {
                                annot.setRect(FitzRect(l, t, l + boxW, t + boxH))
                                annot.setStampImage(img)
                                annot.setOpacity(opacity)
                                annot.setAuthor("Aura PDF Editz Watermark")
                                annot.update()
                            } finally {
                                annot.destroy()
                                img.destroy()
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

    suspend fun extractSinglePageText(
        sourcePath: String,
        pageIndex: Int,
        password: String? = null
    ): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val doc = openWritablePdf(sourcePath, password)
            try {
                if (pageIndex !in 0 until doc.countPages()) return@runCatching ""
                val page = doc.loadPage(pageIndex)
                try {
                    val stext = page.toStructuredText()
                    try {
                        val sb = StringBuilder()
                        stext.blocks?.forEach { block ->
                            block?.lines?.forEach { line ->
                                line?.chars?.forEach { ch ->
                                    if (ch != null && ch.c > 0) sb.append(Character.toChars(ch.c))
                                }
                                sb.appendLine()
                            }
                            sb.appendLine()
                        }
                        sb.toString().trim()
                    } finally {
                        stext.destroy()
                    }
                } finally {
                    page.destroy()
                }
            } finally {
                doc.destroy()
            }
        }
    }

    suspend fun extractTextPerPage(
        sourcePath: String,
        password: String? = null
    ): Result<List<String>> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            try {
                val count = src.countPages()
                val list = ArrayList<String>(count)
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    val page = src.loadPage(i)
                    try {
                        val st = page.toStructuredText()
                        list.add(st.asText().orEmpty().trim())
                    } finally {
                        page.destroy()
                    }
                }
                list
            } finally {
                src.destroy()
            }
        }
    }

    suspend fun exportTextAsDocx(
        pagesText: List<String>,
        title: String,
        outputPath: String
    ): Result<File> = withContext(ioDispatcher) {
        runCatching {
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            fun xmlEscape(s: String): String = s
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")

            val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

            val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

            val bodySb = StringBuilder()
            bodySb.append("<w:p><w:pPr><w:pStyle w:val=\"Title\"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val=\"32\"/></w:rPr><w:t xml:space=\"preserve\">${xmlEscape(title)}</w:t></w:r></w:p>")
            pagesText.forEachIndexed { idx, pageTxt ->
                if (idx > 0) {
                    bodySb.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                }
                val lines = pageTxt.lines()
                if (lines.isEmpty() || (lines.size == 1 && lines[0].isBlank())) {
                    bodySb.append("<w:p><w:r><w:t xml:space=\"preserve\"> </w:t></w:r></w:p>")
                } else {
                    lines.forEach { line ->
                        bodySb.append("<w:p><w:r><w:t xml:space=\"preserve\">${xmlEscape(line)}</w:t></w:r></w:p>")
                    }
                }
            }
            val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodySb
    <w:sectPr/>
  </w:body>
</w:document>"""

            ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                fun putEntry(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                putEntry("[Content_Types].xml", contentTypes)
                putEntry("_rels/.rels", rels)
                putEntry("word/document.xml", documentXml)
            }
            outFile
        }
    }

    suspend fun exportTextAsCsv(
        pagesText: List<String>,
        outputPath: String
    ): Result<File> = withContext(ioDispatcher) {
        runCatching {
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            fun csvCell(s: String): String {
                val escaped = s.replace("\"", "\"\"")
                return "\"$escaped\""
            }
            val sb = StringBuilder()
            sb.append("\uFEFF") // UTF-8 BOM for Excel Hindi/Unicode compatibility
            sb.append("Page,Row,Columns...\n")
            pagesText.forEachIndexed { pageIdx, pageTxt ->
                var rowNum = 1
                pageTxt.lines().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) {
                        val cols = trimmed.split(Regex("\\t+|\\s{2,}")).map { csvCell(it.trim()) }
                        sb.append("${pageIdx + 1},$rowNum,${cols.joinToString(",")}\n")
                        rowNum++
                    }
                }
            }
            outFile.writeText(sb.toString(), Charsets.UTF_8)
            outFile
        }
    }

    suspend fun exportTextAsHtml(
        pagesText: List<String>,
        title: String,
        outputPath: String
    ): Result<File> = withContext(ioDispatcher) {
        runCatching {
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            fun htmlEsc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            val sections = pagesText.mapIndexed { idx, txt ->
                "<section class=\"page\"><h2>Page ${idx + 1}</h2><pre>${htmlEsc(txt)}</pre></section>"
            }.joinToString("\n")
            val html = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>${htmlEsc(title)}</title>
<style>
body{font-family:system-ui,-apple-system,sans-serif;background:#f8fafc;color:#0f172a;margin:24px;line-height:1.55}
h1{font-size:22px;margin-bottom:16px}
.page{background:#fff;border:1px solid #e2e8f0;border-radius:10px;padding:16px;margin-bottom:16px}
.page h2{font-size:13px;color:#2563eb;margin:0 0 8px 0}
pre{white-space:pre-wrap;font-family:inherit;margin:0;font-size:14px}
</style>
</head>
<body>
<h1>${htmlEsc(title)}</h1>
$sections
</body>
</html>"""
            outFile.writeText(html, Charsets.UTF_8)
            outFile
        }
    }

    suspend fun addPageNumbersAndHeaderFooter(
        sourcePath: String,
        outputPath: String,
        config: PageNumbersConfig = PageNumbersConfig(),
        password: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            val outFile = File(outputPath).apply { parentFile?.mkdirs() }
            val r = ((config.colorArgb shr 16) and 0xFF) / 255f
            val g = ((config.colorArgb shr 8) and 0xFF) / 255f
            val bCol = (config.colorArgb and 0xFF) / 255f
            val rgb = floatArrayOf(r, g, bCol)
            val fontSize = config.fontSizePt.coerceIn(7f, 24f)
            val margin = config.marginPt.coerceIn(8f, 64f)
            try {
                val count = src.countPages()
                val customIndices: Set<Int> = if (config.scope == PageNumberScope.CUSTOM && config.customRange.isNotBlank()) {
                    PdfPageRangeParser.parse(config.customRange, count).getOrThrow().toSet()
                } else {
                    emptySet()
                }
                val startOffset = if (config.scope == PageNumberScope.SKIP_FIRST) 1 else 0
                val logicalTotal = (count - startOffset).coerceAtLeast(1)

                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    onProgress(i + 1, count)
                    val shouldApply = when (config.scope) {
                        PageNumberScope.ALL -> true
                        PageNumberScope.SKIP_FIRST -> i >= 1
                        PageNumberScope.ODD -> (i + 1) % 2 == 1
                        PageNumberScope.EVEN -> (i + 1) % 2 == 0
                        PageNumberScope.CUSTOM -> i in customIndices
                    }
                    if (!shouldApply) continue

                    val logicalNum = (config.startNumber + (i - startOffset)).coerceAtLeast(0)
                    val page = src.loadPage(i)
                    val pdfPage = page as? PDFPage
                    try {
                        if (pdfPage != null) {
                            val b = pdfPage.bounds
                            val w = max(1f, b.x1 - b.x0)
                            val boxH = max(18f, fontSize * 1.9f)
                            val horizPad = margin.coerceAtMost(w * 0.25f)

                            val resolvedNumber = if (config.includePageNumbers) {
                                formatPageNumberTemplate(config.formatTemplate, logicalNum, logicalTotal)
                            } else {
                                ""
                            }
                            val resolvedHeader = if (config.headerText.isNotBlank()) {
                                formatPageNumberTemplate(config.headerText.trim(), logicalNum, logicalTotal)
                            } else {
                                ""
                            }
                            val resolvedFooter = if (config.footerText.isNotBlank()) {
                                formatPageNumberTemplate(config.footerText.trim(), logicalNum, logicalTotal)
                            } else {
                                ""
                            }

                            // Stamp Header if provided (and if page number is also top-center, combine cleanly)
                            if (resolvedHeader.isNotBlank()) {
                                val topText = if (resolvedNumber.isNotBlank() && config.position.isTop && config.position == PageNumberPosition.TOP_CENTER) {
                                    "$resolvedHeader   •   $resolvedNumber"
                                } else {
                                    resolvedHeader
                                }
                                val ha = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                                try {
                                    ha.setRect(FitzRect(b.x0 + horizPad, b.y0 + margin, b.x1 - horizPad, b.y0 + margin + boxH))
                                    ha.setDefaultAppearance("Helv", fontSize, rgb)
                                    runCatching { ha.javaClass.getMethod("setQuadding", Int::class.javaPrimitiveType).invoke(ha, 1) }
                                    ha.setContents(topText)
                                    ha.setAuthor("Aura PDF Editz Header")
                                    ha.update()
                                } finally {
                                    ha.destroy()
                                }
                            }

                            // Stamp Footer if provided
                            if (resolvedFooter.isNotBlank()) {
                                val bottomText = if (resolvedNumber.isNotBlank() && !config.position.isTop && config.position == PageNumberPosition.BOTTOM_CENTER) {
                                    "$resolvedFooter   •   $resolvedNumber"
                                } else {
                                    resolvedFooter
                                }
                                val fa = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                                try {
                                    fa.setRect(FitzRect(b.x0 + horizPad, b.y1 - margin - boxH, b.x1 - horizPad, b.y1 - margin))
                                    fa.setDefaultAppearance("Helv", fontSize, rgb)
                                    runCatching { fa.javaClass.getMethod("setQuadding", Int::class.javaPrimitiveType).invoke(fa, 1) }
                                    fa.setContents(bottomText)
                                    fa.setAuthor("Aura PDF Editz Footer")
                                    fa.update()
                                } finally {
                                    fa.destroy()
                                }
                            }

                            // Stamp standalone Page Number if not already merged into header/footer center
                            val mergedIntoTop = resolvedHeader.isNotBlank() && config.position == PageNumberPosition.TOP_CENTER
                            val mergedIntoBottom = resolvedFooter.isNotBlank() && config.position == PageNumberPosition.BOTTOM_CENTER
                            if (resolvedNumber.isNotBlank() && !mergedIntoTop && !mergedIntoBottom) {
                                val na = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                                try {
                                    val yTop = if (config.position.isTop) b.y0 + margin else b.y1 - margin - boxH
                                    val yBot = if (config.position.isTop) b.y0 + margin + boxH else b.y1 - margin
                                    na.setRect(FitzRect(b.x0 + horizPad, yTop, b.x1 - horizPad, yBot))
                                    na.setDefaultAppearance("Helv", fontSize, rgb)
                                    runCatching {
                                        na.javaClass.getMethod("setQuadding", Int::class.javaPrimitiveType)
                                            .invoke(na, config.position.quadding)
                                    }
                                    na.setContents(resolvedNumber)
                                    na.setAuthor("Aura PDF Editz Page Number")
                                    na.update()
                                } finally {
                                    na.destroy()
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

    private fun formatPageNumberTemplate(template: String, pageNum: Int, totalPages: Int): String {
        val romanLower = toRomanNumeral(pageNum).lowercase(Locale.US)
        val romanUpper = toRomanNumeral(pageNum)
        val padded = String.format(Locale.US, "%02d", pageNum)
        return template
            .replace("{page02}", padded)
            .replace("{page}", pageNum.toString())
            .replace("{total}", totalPages.toString())
            .replace("{roman}", romanLower)
            .replace("{ROMAN}", romanUpper)
    }

    private fun toRomanNumeral(num: Int): String {
        if (num <= 0) return num.toString()
        val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val numerals = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var rem = num
        val sb = StringBuilder()
        for (idx in values.indices) {
            while (rem >= values[idx]) {
                rem -= values[idx]
                sb.append(numerals[idx])
            }
        }
        return sb.toString()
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
     * Flattens annotations and/or form widgets into the page content stream and optionally strips metadata.
     */
    suspend fun sanitizeAndFlattenPdf(
        sourcePath: String,
        outputPath: String,
        flattenAnnotations: Boolean = true,
        flattenForms: Boolean = true,
        stripMetadata: Boolean = true,
        password: String? = null
    ): Result<PdfToolExecutionSummary> = withContext(ioDispatcher) {
        runCatching {
            val src = openWritablePdf(sourcePath, password)
            try {
                val count = src.countPages()
                if (flattenAnnotations || flattenForms) {
                    runCatching { src.bake(flattenAnnotations, flattenForms) }
                }
                if (stripMetadata) {
                    src.setMetaData(Document.META_INFO_TITLE, "")
                    src.setMetaData(Document.META_INFO_AUTHOR, "")
                    src.setMetaData("info:Subject", "")
                    src.setMetaData("info:Keywords", "")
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
     * Link Remover: removes clickable Link annotations (/Subtype /Link) from all pages or a single page.
     * Supports filtering by external URLs only and/or matching a domain/keyword (e.g. "t.me", "youtube").
     * Returns the total number of removed links.
     */
    suspend fun removeLinksFromPdf(
        sourcePath: String,
        outputPath: String,
        externalOnly: Boolean = false,
        keywordFilter: String = "",
        pageIndexFilter: Int? = null,
        password: String? = null
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val kw = keywordFilter.trim().lowercase(Locale.US)
            val src = openWritablePdf(sourcePath, password)
            var removedCount = 0
            try {
                val total = src.countPages()
                val indices = if (pageIndexFilter != null && pageIndexFilter in 0 until total) {
                    listOf(pageIndexFilter)
                } else {
                    (0 until total).toList()
                }
                for (i in indices) {
                    coroutineContext.ensureActive()
                    val page = src.loadPage(i)
                    try {
                        val pdfPage = page as? PDFPage ?: continue
                        val pageObj = runCatching {
                            pdfPage.javaClass.getMethod("getObject").invoke(pdfPage) as? PDFObject
                        }.getOrNull()
                        val annotsArr = pageObj?.get("Annots")
                        if (annotsArr != null && annotsArr.isArray) {
                            val size = annotsArr.size()
                            for (idx in size - 1 downTo 0) {
                                val annotObj = runCatching { annotsArr.get(idx) }.getOrNull() ?: continue
                                val subtype = runCatching { annotObj.get("Subtype")?.asName() }.getOrNull()
                                if (subtype != "/Link" && subtype != "Link") continue

                                val actionObj = runCatching { annotObj.get("A") }.getOrNull()
                                val uriStr = runCatching { actionObj?.get("URI")?.asString() }.getOrNull().orEmpty()
                                val isExternal = uriStr.isNotBlank() ||
                                    runCatching { actionObj?.get("S")?.asName() }.getOrNull().let { it == "/URI" || it == "URI" }

                                if (externalOnly && !isExternal) continue
                                if (kw.isNotBlank() && !uriStr.lowercase(Locale.US).contains(kw)) continue

                                runCatching { annotsArr.delete(idx) }
                                removedCount++
                            }
                        }
                    } finally {
                        page.destroy()
                    }
                }
                src.save(outputPath, "garbage=3,deflate")
                removedCount
            } finally {
                src.destroy()
            }
        }
    }

    /**
     * Watermark Remover:
     * 1) Strips /Subtype /Watermark annotations, Watermark-tagged Stamp/FreeText annotations (Aura/Adobe/Foxit/WPS).
     * 2) Clears Adobe/Word/Canva Form XObject watermark layers (/PieceInfo ADBE_CompoundType Watermark, /OC Watermark, /Watermark* XObjects).
     * 3) Optionally strips embedded/baked text watermarks matching [watermarkTextFilter] using MuPDF redaction without black boxes.
     * Returns total watermark elements removed.
     */
    suspend fun removeWatermarksFromPdf(
        sourcePath: String,
        outputPath: String,
        watermarkTextFilter: String = "",
        removeAutoDetected: Boolean = true,
        pageIndexFilter: Int? = null,
        password: String? = null
    ): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val textQuery = watermarkTextFilter.trim()
            val textQueryLower = textQuery.lowercase(Locale.US)
            val src = openWritablePdf(sourcePath, password)
            var removedCount = 0
            try {
                val total = src.countPages()
                val indices = if (pageIndexFilter != null && pageIndexFilter in 0 until total) {
                    listOf(pageIndexFilter)
                } else {
                    (0 until total).toList()
                }
                for (i in indices) {
                    coroutineContext.ensureActive()
                    val page = src.loadPage(i)
                    try {
                        val pdfPage = page as? PDFPage ?: continue
                        val pageObj = runCatching {
                            pdfPage.javaClass.getMethod("getObject").invoke(pdfPage) as? PDFObject
                        }.getOrNull()

                        // 1. Remove annotation-based watermarks (/Watermark, Stamp/FreeText tagged Watermark or matching text)
                        val annotsArr = pageObj?.get("Annots")
                        if (annotsArr != null && annotsArr.isArray) {
                            val size = annotsArr.size()
                            for (idx in size - 1 downTo 0) {
                                val annotObj = runCatching { annotsArr.get(idx) }.getOrNull() ?: continue
                                val subtype = runCatching { annotObj.get("Subtype")?.asName() }.getOrNull().orEmpty()
                                val author = runCatching { annotObj.get("T")?.asString() }.getOrNull().orEmpty().lowercase(Locale.US)
                                val subj = runCatching { annotObj.get("Subj")?.asString() }.getOrNull().orEmpty().lowercase(Locale.US)
                                val contents = runCatching { annotObj.get("Contents")?.asString() }.getOrNull().orEmpty().lowercase(Locale.US)
                                val nm = runCatching { annotObj.get("NM")?.asString() }.getOrNull().orEmpty().lowercase(Locale.US)

                                val isExplicitWatermark = subtype == "/Watermark" || subtype == "Watermark" ||
                                    author.contains("watermark") || subj.contains("watermark") || nm.contains("watermark")
                                val matchesText = textQueryLower.isNotBlank() &&
                                    (contents.contains(textQueryLower) || subj.contains(textQueryLower) || author.contains(textQueryLower))

                                if ((removeAutoDetected && isExplicitWatermark) || matchesText) {
                                    runCatching { annotsArr.delete(idx) }
                                    removedCount++
                                }
                            }
                        }

                        // 2. Clear Form XObject watermark layers (Adobe Acrobat / MS Word / Canva / LibreOffice)
                        if (removeAutoDetected && pageObj != null) {
                            val xobjs = runCatching { pageObj.get("Resources")?.get("XObject") }.getOrNull()
                            if (xobjs != null && xobjs.isDictionary) {
                                val keys = mutableListOf<String>()
                                runCatching {
                                    // MuPDF PDFObject implements Iterable<PDFObject> for dictionary keys
                                    val iter = (xobjs as? Iterable<*>)?.iterator()
                                    if (iter != null) {
                                        while (iter.hasNext()) {
                                            val kObj = iter.next() as? PDFObject ?: continue
                                            val kName = runCatching { kObj.asName() }.getOrNull()
                                            if (!kName.isNullOrBlank()) keys.add(kName)
                                        }
                                    }
                                }
                                for (rawKey in keys) {
                                    val cleanKey = rawKey.removePrefix("/")
                                    val xObj = runCatching { xobjs.get(cleanKey) }.getOrNull() ?: continue
                                    val xSub = runCatching { xObj.get("Subtype")?.asName() }.getOrNull().orEmpty()
                                    val ocName = runCatching { xObj.get("OC")?.get("Name")?.asString() }.getOrNull().orEmpty()
                                    val pieceInfo = runCatching { xObj.get("PieceInfo")?.toString() }.getOrNull().orEmpty()

                                    val looksLikeWatermark = cleanKey.lowercase(Locale.US).contains("watermark") ||
                                        ocName.lowercase(Locale.US).contains("watermark") ||
                                        pieceInfo.contains("Watermark", ignoreCase = true)

                                    if (looksLikeWatermark && (xSub == "/Form" || xSub == "Form" || xSub == "/Image" || xSub == "Image")) {
                                        val cleared = runCatching {
                                            val m = xObj.javaClass.methods.firstOrNull {
                                                (it.name == "writeStream" || it.name == "writeRawStream") &&
                                                    it.parameterTypes.size == 1 &&
                                                    it.parameterTypes[0] == ByteArray::class.java
                                            }
                                            if (m != null) {
                                                m.invoke(xObj, ByteArray(0))
                                                true
                                            } else {
                                                val del = xobjs.javaClass.methods.firstOrNull {
                                                    it.name == "delete" && it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java
                                                }
                                                if (del != null) {
                                                    del.invoke(xobjs, cleanKey)
                                                    true
                                                } else false
                                            }
                                        }.getOrDefault(false)
                                        if (cleared) removedCount++
                                    }
                                }
                            }
                        }

                        // 3. Remove baked/embedded text watermark via clean MuPDF redaction (no black box)
                        if (textQuery.isNotBlank()) {
                            val rawSearch: Any? = runCatching { page.search(textQuery) }.getOrNull()
                            val quads = mutableListOf<Quad>()
                            fun collect(obj: Any?) {
                                when (obj) {
                                    is Quad -> quads.add(obj)
                                    is Array<*> -> obj.forEach { collect(it) }
                                }
                            }
                            collect(rawSearch)
                            if (quads.isNotEmpty()) {
                                quads.forEach { q ->
                                    val minX = minOf(q.ul_x, q.ur_x, q.ll_x, q.lr_x)
                                    val maxX = maxOf(q.ul_x, q.ur_x, q.ll_x, q.lr_x)
                                    val minY = minOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y)
                                    val maxY = maxOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y)
                                    val ra = pdfPage.createAnnotation(PDFAnnotation.TYPE_REDACT)
                                    try {
                                        ra.setRect(FitzRect(minX, minY, maxX, maxY))
                                        ra.update()
                                    } finally {
                                        ra.destroy()
                                    }
                                }
                                val appliedClean = runCatching {
                                    val m = pdfPage.javaClass.getMethod(
                                        "applyRedactions",
                                        Boolean::class.javaPrimitiveType,
                                        Int::class.javaPrimitiveType
                                    )
                                    m.invoke(pdfPage, false, 2)
                                    true
                                }.getOrDefault(false)
                                if (!appliedClean) {
                                    runCatching { pdfPage.applyRedactions() }
                                }
                                removedCount += quads.size
                            }
                        }
                    } finally {
                        page.destroy()
                    }
                }
                src.save(outputPath, "garbage=3,deflate")
                removedCount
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
