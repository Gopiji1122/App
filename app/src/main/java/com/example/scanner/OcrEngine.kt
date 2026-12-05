package com.example.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.db.OcrLanguage
import com.example.pdf.OcrTextBox
import com.example.pdf.PageSizePreset
import com.example.pdf.PdfEngine
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrPageResult(
    val pageIndex: Int,
    val recognizedText: String,
    val boxes: List<OcrTextBox>,
    val hasLowConfidenceWarning: Boolean,
    val warningNote: String? = null
)

data class OcrDocumentResult(
    val language: OcrLanguage,
    val pages: List<OcrPageResult>,
    val searchablePdfFile: File? = null
)

/**
 * On-device ML Kit OCR supporting English (Latin), Hindi (Devanagari), and Mixed Hindi-English pages.
 * Keeps OCR transcript distinct from the original scanned image and honestly flags low-confidence pages.
 */
class OcrEngine(private val pdfEngine: PdfEngine) {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        language: OcrLanguage,
        pageIndex: Int = 0
    ): OcrPageResult = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        val image = InputImage.fromBitmap(bitmap, 0)
        val w = bitmap.width.coerceAtLeast(1).toFloat()
        val h = bitmap.height.coerceAtLeast(1).toFloat()

        val rawLines = mutableListOf<Triple<Rect, String, Float?>>()

        when (language) {
            OcrLanguage.ENGLISH -> {
                val res = latinRecognizer.process(image).awaitTask()
                extractLines(res, rawLines)
            }
            OcrLanguage.HINDI -> {
                val res = devanagariRecognizer.process(image).awaitTask()
                extractLines(res, rawLines)
            }
            OcrLanguage.MIXED -> {
                val devRes = devanagariRecognizer.process(image).awaitTask()
                val latRes = latinRecognizer.process(image).awaitTask()
                val devLines = mutableListOf<Triple<Rect, String, Float?>>()
                val latLines = mutableListOf<Triple<Rect, String, Float?>>()
                extractLines(devRes, devLines)
                extractLines(latRes, latLines)

                // Prefer Devanagari line where Devanagari script chars exist; add non-overlapping Latin lines
                rawLines.addAll(devLines)
                for (lat in latLines) {
                    val overlapsDevanagari = devLines.any { dev ->
                        val hasDevanagariChars = dev.second.any { it.code in 0x0900..0x097F }
                        hasDevanagariChars && rectsOverlapSignificantly(dev.first, lat.first)
                    }
                    if (!overlapsDevanagari) {
                        val duplicate = rawLines.any { existing ->
                            rectsOverlapSignificantly(existing.first, lat.first) &&
                                existing.second.equals(lat.second, ignoreCase = true)
                        }
                        if (!duplicate) rawLines.add(lat)
                    }
                }
            }
        }

        // Reading-order sort: top-to-bottom bands, then left-to-right
        val sorted = rawLines.sortedWith(
            compareBy<Triple<Rect, String, Float?>> { it.first.top / 24 }
                .thenBy { it.first.left }
        )

        val boxes = sorted.map { (rect, text, conf) ->
            OcrTextBox(
                text = text,
                leftNorm = (rect.left / w).coerceIn(0f, 1f),
                topNorm = (rect.top / h).coerceIn(0f, 1f),
                rightNorm = (rect.right / w).coerceIn(0f, 1f),
                bottomNorm = (rect.bottom / h).coerceIn(0f, 1f),
                confidence = conf
            )
        }

        val combinedText = sorted.joinToString("\n") { it.second }.trim()
        val lowConf = combinedText.length < 15
        val note = when {
            combinedText.isEmpty() -> "No readable printed text detected on page ${pageIndex + 1}. Handwriting, low contrast, or decorative graphics may reduce accuracy."
            lowConf -> "Very little text recognized on page ${pageIndex + 1}; verify transcript accuracy manually."
            else -> null
        }

        OcrPageResult(
            pageIndex = pageIndex,
            recognizedText = combinedText,
            boxes = boxes,
            hasLowConfidenceWarning = lowConf,
            warningNote = note
        )
    }

    /**
     * Runs OCR over selected pages of an existing PDF and optionally outputs a new Searchable PDF
     * preserving the original page appearance while embedding an invisible searchable text layer.
     */
    suspend fun runOcrOnPdf(
        sourcePath: String,
        pageIndices: List<Int>,
        language: OcrLanguage,
        createSearchablePdf: Boolean,
        outputBaseName: String,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<OcrDocumentResult> = withContext(Dispatchers.IO) {
        runCatching {
            val srcFile = File(sourcePath)
            if (!srcFile.exists()) error("Source PDF not found.")

            val pageResults = mutableListOf<OcrPageResult>()
            val renderedBitmaps = mutableListOf<Bitmap>()

            try {
                ParcelFileDescriptor.open(srcFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val targets = if (pageIndices.isEmpty()) (0 until renderer.pageCount).toList() else pageIndices
                        targets.forEachIndexed { pos, idx ->
                            coroutineContext.ensureActive()
                            onProgress(pos.toFloat() / targets.size.coerceAtLeast(1), "Recognizing page ${idx + 1} (${language.label})...")
                            if (idx in 0 until renderer.pageCount) {
                                renderer.openPage(idx).use { page ->
                                    val scale = 2.0f
                                    val w = (page.width * scale).toInt().coerceIn(700, 2000)
                                    val h = (page.height * scale).toInt().coerceIn(700, 2800)
                                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    Canvas(bmp).drawColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    val ocrRes = recognizeBitmap(bmp, language, idx)
                                    pageResults.add(ocrRes)
                                    if (createSearchablePdf) {
                                        renderedBitmaps.add(bmp)
                                    } else {
                                        bmp.recycle()
                                    }
                                }
                            }
                        }
                    }
                }

                val searchableFile = if (createSearchablePdf && renderedBitmaps.isNotEmpty()) {
                    onProgress(0.92f, "Embedding searchable text layer...")
                    pdfEngine.createPdfFromBitmaps(
                        bitmaps = renderedBitmaps,
                        outputName = "${outputBaseName}_searchable",
                        pageSize = PageSizePreset.ORIGINAL,
                        jpegQuality = 90,
                        ocrLayers = pageResults.map { it.boxes }
                    ).getOrThrow()
                } else null

                onProgress(1f, "OCR complete")
                OcrDocumentResult(
                    language = language,
                    pages = pageResults,
                    searchablePdfFile = searchableFile
                )
            } finally {
                renderedBitmaps.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    private fun extractLines(textResult: Text, out: MutableList<Triple<Rect, String, Float?>>) {
        for (block in textResult.textBlocks) {
            for (line in block.lines) {
                val rect = line.boundingBox ?: continue
                val txt = line.text.trim()
                if (txt.isNotEmpty()) {
                    out.add(Triple(rect, txt, line.confidence))
                }
            }
        }
    }

    private fun rectsOverlapSignificantly(a: Rect, b: Rect): Boolean {
        val interLeft = maxOf(a.left, b.left)
        val interTop = maxOf(a.top, b.top)
        val interRight = minOf(a.right, b.right)
        val interBottom = minOf(a.bottom, b.bottom)
        if (interRight <= interLeft || interBottom <= interTop) return false
        val interArea = (interRight - interLeft).toFloat() * (interBottom - interTop).toFloat()
        val minArea = minOf(a.width() * a.height(), b.width() * b.height()).coerceAtLeast(1).toFloat()
        return interArea / minArea > 0.45f
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exc ->
        if (cont.isActive) cont.resumeWithException(exc)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
