package com.offlinepdf.studio.core.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import com.offlinepdf.studio.core.common.DefaultDispatcher
import com.offlinepdf.studio.core.common.IoDispatcher
import com.offlinepdf.studio.core.imageprocessing.OpenCvDocumentProcessor
import com.offlinepdf.studio.core.imageprocessing.OpenCvInitializer
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import com.offlinepdf.studio.core.imageprocessing.PositionedOcrWord
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

data class OcrLanguageStatus(
    val engAvailable: Boolean,
    val hinAvailable: Boolean
) {
    fun supports(langCode: String): Boolean = when (langCode) {
        "eng" -> engAvailable
        "hin" -> hinAvailable
        "eng+hin" -> engAvailable && hinAvailable
        else -> engAvailable
    }
}

data class OcrWordBox(
    val text: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

data class PageOcrResult(
    val pageIndex: Int,
    val fullText: String,
    val words: List<PositionedOcrWord>
)

sealed interface OcrRunResult {
    data class Success(val pages: List<PageOcrResult>) : OcrRunResult
    data class MissingLanguageData(val missingCodes: List<String>) : OcrRunResult
    data class Error(val message: String) : OcrRunResult
}

@Singleton
class TesseractOcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val processor: OpenCvDocumentProcessor,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    private val tessRootDir: File by lazy { File(context.filesDir, "tesseract").apply { mkdirs() } }
    private val tessDataDir: File by lazy { File(tessRootDir, "tessdata").apply { mkdirs() } }

    @Volatile
    private var activeTessApi: TessBaseAPI? = null

    /**
     * Checks whether local traineddata files exist in app-private storage, extracting any
     * bundled APK assets/tessdata traineddata files first. Never downloads from the internet.
     */
    suspend fun checkLanguageAvailability(): OcrLanguageStatus = withContext(ioDispatcher) {
        extractBundledAssetsIfPresent()
        OcrLanguageStatus(
            engAvailable = File(tessDataDir, "eng.traineddata").let { it.exists() && it.length() > 100_000L },
            hinAvailable = File(tessDataDir, "hin.traineddata").let { it.exists() && it.length() > 100_000L }
        )
    }

    private fun extractBundledAssetsIfPresent() {
        val assetFiles = runCatching { context.assets.list("tessdata") }.getOrNull() ?: return
        for (name in assetFiles) {
            if (!name.endsWith(".traineddata")) continue
            val dest = File(tessDataDir, name)
            if (dest.exists() && dest.length() > 100_000L) continue
            runCatching {
                context.assets.open("tessdata/$name").use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output, 64 * 1024) }
                }
            }
        }
    }

    /**
     * Imports a user-provided .traineddata file (e.g. eng.traineddata or hin.traineddata)
     * from local storage via SAF so OCR works 100% offline.
     */
    suspend fun importTrainedDataFile(uri: Uri, targetLangCode: String): Boolean = withContext(ioDispatcher) {
        val safeCode = if (targetLangCode == "hin") "hin" else "eng"
        val dest = File(tessDataDir, "$safeCode.traineddata")
        val tmp = File(tessDataDir, "$safeCode.traineddata.tmp")
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output, 64 * 1024) }
            } ?: return@runCatching false
            if (tmp.length() < 100_000L) {
                tmp.delete()
                return@runCatching false
            }
            if (dest.exists()) dest.delete()
            tmp.renameTo(dest)
        }.getOrDefault(false)
    }


    /**
     * Downloads official Tesseract tessdata_fast language packs (eng ~4MB, hin ~1.1MB) on demand
     * from GitHub when missing locally, so scanned-PDF OCR & Edit Scan Text work out-of-the-box.
     */
    suspend fun ensureLanguageDataAvailable(langCodes: List<String> = listOf("eng", "hin")): OcrLanguageStatus =
        withContext(ioDispatcher) {
            extractBundledAssetsIfPresent()
            for (code in langCodes) {
                val safe = if (code == "hin") "hin" else "eng"
                val dest = File(tessDataDir, "$safe.traineddata")
                if (dest.exists() && dest.length() > 100_000L) continue
                val tmp = File(tessDataDir, "$safe.traineddata.tmp")
                runCatching {
                    val repo = if (safe == "hin") "tessdata_best" else "tessdata_fast"
                    val url = URL("https://raw.githubusercontent.com/tesseract-ocr/$repo/main/$safe.traineddata")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8_000
                        readTimeout = 25_000
                        instanceFollowRedirects = true
                        requestMethod = "GET"
                    }
                    try {
                        if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                            conn.inputStream.use { input ->
                                FileOutputStream(tmp).use { output -> input.copyTo(output, 64 * 1024) }
                            }
                            if (tmp.length() > 100_000L) {
                                if (dest.exists()) dest.delete()
                                if (!tmp.renameTo(dest)) {
                                    tmp.copyTo(dest, overwrite = true)
                                    tmp.delete()
                                }
                            } else {
                                tmp.delete()
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                }.onFailure {
                    runCatching { tmp.delete() }
                }
            }
            OcrLanguageStatus(
                engAvailable = File(tessDataDir, "eng.traineddata").let { it.exists() && it.length() > 100_000L },
                hinAvailable = File(tessDataDir, "hin.traineddata").let { it.exists() && it.length() > 100_000L }
            )
        }

    fun cancelOngoingOcr() {
        runCatching { activeTessApi?.stop() }
    }

    /**
     * Runs real offline multi-page Tesseract OCR with progress reporting, cancellation support,
     * and word bounding-box extraction for Searchable PDF generation.
     */
    suspend fun recognizePages(
        imagePaths: List<String>,
        languageCode: String,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): OcrRunResult = withContext(defaultDispatcher) {
        val status = checkLanguageAvailability()
        val requiredCodes = languageCode.split("+").filter { it.isNotBlank() }
        val missing = requiredCodes.filter { !status.supports(it) }
        if (missing.isNotEmpty()) {
            return@withContext OcrRunResult.MissingLanguageData(missing)
        }

        val tess = TessBaseAPI()
        activeTessApi = tess
        try {
            val initialized = tess.init(tessRootDir.absolutePath, languageCode)
            if (!initialized) {
                return@withContext OcrRunResult.Error("Failed to initialize Tesseract for '$languageCode'.")
            }

            val results = mutableListOf<PageOcrResult>()
            imagePaths.forEachIndexed { idx, path ->
                coroutineContext.ensureActive()
                onProgress(idx + 1, imagePaths.size)
                val bmp = processor.decodeDownsampledBitmap(path, maxSide = 2000)
                    ?: return@withContext OcrRunResult.Error("Could not decode page #${idx + 1} for OCR.")
                try {
                    tess.setImage(bmp)
                    val text = tess.getUTF8Text().orEmpty().trim()
                    val words = extractWordBoxes(tess, bmp.width.toFloat(), bmp.height.toFloat())
                    results.add(PageOcrResult(pageIndex = idx, fullText = text, words = words))
                } finally {
                    bmp.recycle()
                }
            }
            OcrRunResult.Success(results)
        } catch (t: Throwable) {
            OcrRunResult.Error(t.localizedMessage ?: "OCR cancelled or failed.")
        } finally {
            activeTessApi = null
            runCatching { tess.recycle() }
        }
    }

    /**
     * Silent background OCR indexer for scanned PDF pages in the Viewer:
     * Reuses a single TessBaseAPI instance across all target pages, recycles each rendered
     * bitmap immediately, and streams word-level normalized bounding boxes page-by-page.
     */
    suspend fun recognizeBitmapsSequentially(
        pageIndices: List<Int>,
        renderPageBitmap: suspend (Int) -> Bitmap?,
        onPageIndexed: (pageIndex: Int, words: List<OcrWordBox>) -> Unit
    ) = withContext(defaultDispatcher) {
        if (pageIndices.isEmpty()) return@withContext
        val status = checkLanguageAvailability()
        val langCode = when {
            status.engAvailable && status.hinAvailable -> "eng+hin"
            status.engAvailable -> "eng"
            status.hinAvailable -> "hin"
            else -> return@withContext
        }
        val tess = TessBaseAPI()
        try {
            val inited = tess.init(tessRootDir.absolutePath, langCode) ||
                (langCode != "eng" && status.engAvailable && tess.init(tessRootDir.absolutePath, "eng"))
            if (!inited) return@withContext
            for (pageIdx in pageIndices) {
                coroutineContext.ensureActive()
                val bmp = runCatching { renderPageBitmap(pageIdx) }.getOrNull() ?: continue
                try {
                    if (bmp.isRecycled || bmp.width <= 2 || bmp.height <= 2) continue
                    tess.setImage(bmp)
                    // Trigger recognition before iterating word bounding boxes
                    tess.getUTF8Text()
                    val words = extractWordBoxes(tess, bmp.width.toFloat(), bmp.height.toFloat()).map { w ->
                        OcrWordBox(
                            text = w.text,
                            leftNorm = w.leftNorm,
                            topNorm = w.topNorm,
                            rightNorm = w.rightNorm,
                            bottomNorm = w.bottomNorm
                        )
                    }
                    onPageIndexed(pageIdx, words)
                } finally {
                    runCatching { if (!bmp.isRecycled) bmp.recycle() }
                }
            }
        } catch (_: Throwable) {
            // Cancelled or background OCR interrupted cleanly
        } finally {
            runCatching { tess.recycle() }
        }
    }


    /**
     * High-recall OCR specifically tuned for scanned PDF pages & bordered/cream document cards:
     * 1. Preprocesses with OpenCV adaptive thresholding so tinted/cream paper & outer card borders
     *    never trick Tesseract's layout analyzer into skipping the entire scanned region.
     * 2. Uses PSM_SPARSE_TEXT (11) to detect every line inside boxes, tables, and forms.
     */
    suspend fun recognizeScannedPageWords(
        pageBitmap: Bitmap,
        excludeRegions: List<FloatArray> = emptyList()
    ): List<OcrWordBox> = withContext(defaultDispatcher) {
        if (pageBitmap.isRecycled || pageBitmap.width < 16 || pageBitmap.height < 16) return@withContext emptyList()
        val status = checkLanguageAvailability()
        val langCode = when {
            status.engAvailable && status.hinAvailable -> "eng+hin"
            status.engAvailable -> "eng"
            status.hinAvailable -> "hin"
            else -> return@withContext emptyList()
        }

        val ocrBitmap: Bitmap = runCatching {
            if (OpenCvInitializer.ensureInitialized()) {
                val rgba = Mat()
                val gray = Mat()
                val upscaled = Mat()
                val enhanced = Mat()
                val denoised = Mat()
                val binary = Mat()
                val outRgba = Mat()
                try {
                    Utils.bitmapToMat(pageBitmap, rgba)
                    Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)

                    // Upscale dense/small scans toward ~2400px (300 DPI) so fine Hindi matras & symbols (₹, ©, ®, °) stay sharp
                    val maxDim = kotlin.math.max(gray.cols(), gray.rows())
                    val workGray = if (maxDim in 400..2100) {
                        val f = (2400.0 / maxDim.toDouble()).coerceAtMost(1.8)
                        Imgproc.resize(gray, upscaled, Size(gray.cols() * f, gray.rows() * f), 0.0, 0.0, Imgproc.INTER_CUBIC)
                        upscaled
                    } else {
                        gray
                    }

                    // Mask out embedded photo regions with white so adaptiveThreshold never turns photo texture into fake OCR text!
                    if (excludeRegions.isNotEmpty()) {
                        val ww = workGray.cols()
                        val wh = workGray.rows()
                        for (reg in excludeRegions) {
                            if (reg.size < 4) continue
                            val rx0 = (reg[0] * ww).toInt().coerceIn(0, ww - 1)
                            val ry0 = (reg[1] * wh).toInt().coerceIn(0, wh - 1)
                            val rx1 = (reg[2] * ww).toInt().coerceIn(rx0 + 1, ww)
                            val ry1 = (reg[3] * wh).toInt().coerceIn(ry0 + 1, wh)
                            Imgproc.rectangle(
                                workGray,
                                org.opencv.core.Point(rx0.toDouble(), ry0.toDouble()),
                                org.opencv.core.Point(rx1.toDouble(), ry1.toDouble()),
                                org.opencv.core.Scalar(255.0),
                                -1
                            )
                        }
                    }

                    // Gentle CLAHE local contrast + light denoise preserves Devanagari shirorekha & tiny matras
                    val clahe = Imgproc.createCLAHE(2.0, Size(8.0, 8.0))
                    clahe.apply(workGray, enhanced)
                    Imgproc.GaussianBlur(enhanced, denoised, Size(3.0, 3.0), 0.0)

                    // Softer C=9.0 prevents breaking thin Hindi matras (ि, ी, ु, ू, ृ) & fine symbols
                    Imgproc.adaptiveThreshold(
                        denoised,
                        binary,
                        255.0,
                        Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                        Imgproc.THRESH_BINARY,
                        35,
                        11.0
                    )
                    Imgproc.cvtColor(binary, outRgba, Imgproc.COLOR_GRAY2RGBA)
                    Bitmap.createBitmap(outRgba.cols(), outRgba.rows(), Bitmap.Config.ARGB_8888).also {
                        Utils.matToBitmap(outRgba, it)
                    }
                } finally {
                    rgba.release(); gray.release(); upscaled.release()
                    enhanced.release(); denoised.release(); binary.release(); outRgba.release()
                }
            } else {
                pageBitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
        }.getOrElse { pageBitmap.copy(Bitmap.Config.ARGB_8888, false) }

        val tess = TessBaseAPI()
        try {
            val inited = tess.init(tessRootDir.absolutePath, langCode) ||
                (langCode != "eng" && status.engAvailable && tess.init(tessRootDir.absolutePath, "eng"))
            if (!inited) return@withContext emptyList()

            // Configure 300 DPI + interword spaces + PSM_SPARSE_TEXT for crisp Hindi/English & symbol boxes
            runCatching {
                tess.setVariable("user_defined_dpi", "300")
                tess.setVariable("preserve_interword_spaces", "1")
            }
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
            tess.setImage(ocrBitmap)
            tess.getUTF8Text()
            extractWordBoxes(tess, ocrBitmap.width.toFloat(), ocrBitmap.height.toFloat()).map { w ->
                OcrWordBox(
                    text = w.text,
                    leftNorm = w.leftNorm,
                    topNorm = w.topNorm,
                    rightNorm = w.rightNorm,
                    bottomNorm = w.bottomNorm
                )
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { tess.recycle() }
            runCatching { if (!ocrBitmap.isRecycled) ocrBitmap.recycle() }
        }
    }

    private fun extractWordBoxes(tess: TessBaseAPI, imgW: Float, imgH: Float): List<PositionedOcrWord> {
        if (imgW <= 1f || imgH <= 1f) return emptyList()
        val out = mutableListOf<PositionedOcrWord>()
        val iter = runCatching { tess.resultIterator }.getOrNull() ?: return emptyList()
        try {
            iter.begin()
            do {
                val word = iter.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim()
                val rect = iter.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                val conf = runCatching { iter.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD) }.getOrDefault(100f)
                val cleanWord = word.orEmpty()
                val realCount = cleanWord.count { it.isLetterOrDigit() || it in '\u0900'..'\u097F' }
                val realRatio = if (cleanWord.isEmpty()) 0f else realCount.toFloat() / cleanWord.length.toFloat()
                val minConf = when {
                    cleanWord.isEmpty() -> 101f
                    realCount == 0 || cleanWord.length == 1 -> 74f
                    realRatio < 0.60f -> 76f
                    else -> 52f
                }
                if (!word.isNullOrBlank() && rect != null && conf >= minConf) {
                    val rw = (rect.right - rect.left).toFloat()
                    val rh = (rect.bottom - rect.top).toFloat()
                    // Allow large headings up to 11% page height while rejecting full-page graphic/stamp boxes
                    if (rw >= 3f && rh >= 5f && rh <= imgH * 0.11f && rw <= imgW * 0.65f) {
                        out.add(
                            PositionedOcrWord(
                                text = word,
                                leftNorm = (rect.left / imgW).coerceIn(0f, 1f),
                                topNorm = (rect.top / imgH).coerceIn(0f, 1f),
                                rightNorm = (rect.right / imgW).coerceIn(0f, 1f),
                                bottomNorm = (rect.bottom / imgH).coerceIn(0f, 1f)
                            )
                        )
                    }
                }
            } while (iter.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        } catch (_: Throwable) {
            // Fall back cleanly if iterator fails on a blank page
        } finally {
            runCatching { iter.delete() }
        }
        return out
    }
}
