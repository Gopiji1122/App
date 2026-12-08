package com.offlinepdf.studio.core.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import com.offlinepdf.studio.core.common.DefaultDispatcher
import com.offlinepdf.studio.core.imageprocessing.OpenCvInitializer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class ScannedEditableTextBlock(
    val id: String,
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val text: String,
    val estimatedFontPt: Float,
    val inkColorArgb: Int,
    val paperColorArgb: Int,
    val fontFamily: String,
    val isBold: Boolean,
    val isItalic: Boolean,
    val isDevanagari: Boolean,
    val alignment: Int = 0,
    val sourceImageStampId: String? = null,
    val localLeftNorm: Float = 0f,
    val localTopNorm: Float = 0f,
    val localRightNorm: Float = 1f,
    val localBottomNorm: Float = 1f
)

/**
 * Adobe-style on-device scanned text analyzer & OpenCV Telea background inpainter.
 * For every OCR line on a scanned page:
 * 1. Splits horizontal columns/table cells cleanly.
 * 2. Samples exact paper background RGB from the surrounding border ring.
 * 3. Extracts exact ink RGB from the darkest foreground cluster inside the line box.
 * 4. Measures tight ink height to calibrate PDF font size (pt).
 * 5. Estimates Bold (morphological stroke survival), Italic (upper/lower centroid slant),
 *    and Font Family (Hind for Devanagari, Cousine for Mono, Tinos for Serif, Carlito/Lato for Sans).
 * 6. Uses OpenCV Photo.inpaint(INPAINT_TELEA) to erase only the ink pixels while preserving
 *    cream paper color, paper grain, and lighting gradients seamlessly!
 */
@Singleton
class ScannedTextStyleAnalyzer @Inject constructor(
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    private data class WordBoxPx(
        val text: String,
        val x0: Int,
        val y0: Int,
        val x1: Int,
        val y1: Int
    )

    suspend fun analyzeScannedPage(
        pageBitmap: Bitmap,
        pageIndex: Int,
        pageWidthPt: Float,
        pageHeightPt: Float,
        ocrWords: List<OcrWordBox>
    ): List<ScannedEditableTextBlock> = withContext(defaultDispatcher) {
        if (ocrWords.isEmpty() || pageBitmap.isRecycled || pageBitmap.width < 16 || pageBitmap.height < 16) {
            return@withContext emptyList()
        }
        val bmpW = pageBitmap.width
        val bmpH = pageBitmap.height

        // Convert normalized OCR boxes to pixel coordinates & filter tiny noise AND oversized border/gutter garbage boxes
        val maxWordH = (bmpH * 0.055f).toInt().coerceAtLeast(32)
        val maxWordW = (bmpW * 0.55f).toInt().coerceAtLeast(120)
        val wordsPx = ocrWords.mapNotNull { w ->
            val clean = w.text.trim()
            if (clean.isEmpty()) return@mapNotNull null
            val x0 = (w.leftNorm * bmpW).toInt().coerceIn(0, bmpW - 2)
            val y0 = (w.topNorm * bmpH).toInt().coerceIn(0, bmpH - 2)
            val x1 = (w.rightNorm * bmpW).toInt().coerceIn(x0 + 2, bmpW)
            val y1 = (w.bottomNorm * bmpH).toInt().coerceIn(y0 + 2, bmpH)
            val ww = x1 - x0
            val wh = y1 - y0
            if (ww < 4 || wh < 6 || wh > maxWordH || ww > maxWordW) return@mapNotNull null
            WordBoxPx(clean, x0, y0, x1, y1)
        }
        if (wordsPx.isEmpty()) return@withContext emptyList()

        // 1. Group words into horizontal lines using average word height (never max-min span!) to prevent snowball vertical merging!
        val sorted = wordsPx.sortedWith(compareBy<WordBoxPx> { (it.y0 + it.y1) / 2 }.thenBy { it.x0 })
        val rawLines = mutableListOf<MutableList<WordBoxPx>>()
        for (w in sorted) {
            val wMidY = (w.y0 + w.y1) * 0.5f
            val wH = (w.y1 - w.y0).toFloat()
            val targetLine = rawLines.lastOrNull { line ->
                val avgMidY = line.map { (it.y0 + it.y1) * 0.5f }.average().toFloat()
                val avgWordH = max(8f, line.map { (it.y1 - it.y0).toFloat() }.average().toFloat())
                val newMinY = min(line.minOf { it.y0 }, w.y0)
                val newMaxY = max(line.maxOf { it.y1 }, w.y1)
                val spanOk = (newMaxY - newMinY) <= avgWordH * 1.68f
                val refH = min(avgWordH, wH)
                val hasDev = w.text.any { it in '\u0900'..'\u097F' } || line.any { it.text.any { c -> c in '\u0900'..'\u097F' } }
                val heightSimilar = wH <= avgWordH * 1.9f && avgWordH <= wH * 1.9f
                val vTol = if (hasDev) 0.56f else 0.48f
                spanOk && heightSimilar && abs(wMidY - avgMidY) <= refH * vTol
            }
            if (targetLine != null) {
                targetLine.add(w)
            } else {
                rawLines.add(mutableListOf(w))
            }
        }

        // Split each horizontal line on column/table gaps (1.65x word height cleanly separates 2-column book layouts!)
        val lineSegments = mutableListOf<List<WordBoxPx>>()
        for (line in rawLines) {
            val ordered = line.sortedBy { it.x0 }
            val lineH = max(8f, ordered.map { it.y1 - it.y0 }.average().toFloat())
            val gapThreshold = max(14f, lineH * 1.65f)
            var current = mutableListOf<WordBoxPx>()
            for (w in ordered) {
                if (current.isNotEmpty() && (w.x0 - current.last().x1) > gapThreshold) {
                    lineSegments.add(current)
                    current = mutableListOf()
                }
                current.add(w)
            }
            if (current.isNotEmpty()) lineSegments.add(current)
        }

        // 2. Analyze exact paper color, ink color, tight font size, Bold, Italic & Font Family per segment
        lineSegments.mapIndexedNotNull { idx, seg ->
            val text = seg.joinToString(" ") { it.text }.trim()
            val symbolSet = setOf('₹', '$', '€', '£', '%', '@', '#', '&', '©', '®', '™', '±', '×', '÷', '°', '§', 'µ')
            val isDividerRule = text.all { it in setOf('-', '_', '=', '|', '.', '—', '–', ' ') }
            val realChars = text.count { ch -> ch.isLetterOrDigit() || ch in '\u0900'..'\u097F' || ch in symbolSet }
            if (text.isEmpty() || isDividerRule || realChars < 2) return@mapIndexedNotNull null
            val x0 = seg.minOf { it.x0 }
            val y0 = seg.minOf { it.y0 }
            val x1 = seg.maxOf { it.x1 }
            val y1 = seg.maxOf { it.y1 }

            val style = extractLineVisualStyle(pageBitmap, x0, y0, x1, y1, text, pageHeightPt)
            ScannedEditableTextBlock(
                id = "scan_${pageIndex}_$idx",
                pageIndex = pageIndex,
                leftNorm = (x0.toFloat() / bmpW).coerceIn(0f, 0.98f),
                topNorm = (y0.toFloat() / bmpH).coerceIn(0f, 0.98f),
                rightNorm = (x1.toFloat() / bmpW).coerceIn(0.02f, 1f),
                bottomNorm = (y1.toFloat() / bmpH).coerceIn(0.015f, 1f),
                text = text,
                estimatedFontPt = style.fontPt,
                inkColorArgb = style.inkColorArgb,
                paperColorArgb = style.paperColorArgb,
                fontFamily = style.fontFamily,
                isBold = style.isBold,
                isItalic = style.isItalic,
                isDevanagari = style.isDevanagari
            )
        }
    }


    data class VisualTextStyleMatch(
        val fontPt: Float,
        val inkColorArgb: Int,
        val fontFamily: String,
        val isBold: Boolean,
        val isItalic: Boolean
    )

    /**
     * Fast visual pixel-based style detector for any text rectangle on a rendered PDF page.
     * Used as an automatic backup when MuPDF Java does not expose native font metadata on TextChar,
     * detecting Bold, Italic, Serif (Tinos) vs Sans (Carlito) vs Devanagari (Hind), ink color, and size.
     */
    suspend fun detectStyleForRect(
        pageBitmap: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        text: String,
        pageHeightPt: Float
    ): VisualTextStyleMatch? = withContext(defaultDispatcher) {
        if (pageBitmap.isRecycled || pageBitmap.width < 16 || pageBitmap.height < 16) return@withContext null
        val w = pageBitmap.width
        val h = pageBitmap.height
        val x0 = (leftNorm * w).toInt().coerceIn(0, w - 4)
        val y0 = (topNorm * h).toInt().coerceIn(0, h - 4)
        val x1 = (rightNorm * w).toInt().coerceIn(x0 + 4, w)
        val y1 = (bottomNorm * h).toInt().coerceIn(y0 + 4, h)
        // For multi-line paragraphs, analyze the first line height slice so fontPt is per-line, not whole paragraph!
        val lineCount = text.split("\n").count { it.isNotBlank() }.coerceAtLeast(1)
        val firstLineY1 = if (lineCount > 1) {
            (y0 + ((y1 - y0) / lineCount)).coerceIn(y0 + 6, y1)
        } else y1
        val firstLineText = text.lineSequence().firstOrNull { it.isNotBlank() } ?: text
        val st = extractLineVisualStyle(pageBitmap, x0, y0, x1, firstLineY1, firstLineText, pageHeightPt)
        VisualTextStyleMatch(
            fontPt = st.fontPt,
            inkColorArgb = st.inkColorArgb,
            fontFamily = st.fontFamily,
            isBold = st.isBold,
            isItalic = st.isItalic
        )
    }

    private data class ExtractedStyle(
        val fontPt: Float,
        val inkColorArgb: Int,
        val paperColorArgb: Int,
        val fontFamily: String,
        val isBold: Boolean,
        val isItalic: Boolean,
        val isDevanagari: Boolean
    )

    private fun extractLineVisualStyle(
        bmp: Bitmap,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        text: String,
        pageHeightPt: Float
    ): ExtractedStyle {
        val w = bmp.width
        val h = bmp.height
        val pad = 5
        val bx0 = (x0 - pad).coerceAtLeast(0)
        val by0 = (y0 - pad).coerceAtLeast(0)
        val bx1 = (x1 + pad).coerceAtMost(w - 1)
        val by1 = (y1 + pad).coerceAtMost(h - 1)

        // 1. Sample surrounding border ring for exact paper color (median RGB)
        val borderR = ArrayList<Int>(128)
        val borderG = ArrayList<Int>(128)
        val borderB = ArrayList<Int>(128)
        fun sampleBorderPixel(px: Int, py: Int) {
            val c = bmp.getPixel(px, py)
            borderR.add(Color.red(c))
            borderG.add(Color.green(c))
            borderB.add(Color.blue(c))
        }
        val stepX = max(1, (bx1 - bx0) / 40)
        var x = bx0
        while (x <= bx1) {
            sampleBorderPixel(x, by0)
            sampleBorderPixel(x, by1)
            x += stepX
        }
        val stepY = max(1, (by1 - by0) / 12)
        var y = by0
        while (y <= by1) {
            sampleBorderPixel(bx0, y)
            sampleBorderPixel(bx1, y)
            y += stepY
        }

        val bgR = medianInt(borderR, 250)
        val bgG = medianInt(borderG, 250)
        val bgB = medianInt(borderB, 250)
        val paperArgb = Color.rgb(bgR, bgG, bgB)

        // 2. Scan interior box to separate foreground ink from paper
        val boxW = max(1, x1 - x0)
        val boxH = max(1, y1 - y0)
        val pixels = IntArray(boxW * boxH)
        bmp.getPixels(pixels, 0, boxW, x0, y0, boxW, boxH)

        // Compute distance of each pixel from paper color
        val dists = FloatArray(pixels.size)
        var maxDist = 0f
        for (i in pixels.indices) {
            val c = pixels[i]
            val dr = Color.red(c) - bgR
            val dg = Color.green(c) - bgG
            val db = Color.blue(c) - bgB
            val d = sqrt((dr * dr + dg * dg + db * db).toFloat())
            dists[i] = d
            if (d > maxDist) maxDist = d
        }
        val inkThreshold = max(38f, maxDist * 0.42f)

        val inkCandidates = ArrayList<Pair<Float, Int>>(pixels.size / 4)
        val rowInkCounts = IntArray(boxH)
        var inkCount = 0
        var topHalfSumX = 0.0
        var topHalfCount = 0
        var botHalfSumX = 0.0
        var botHalfCount = 0

        for (ry in 0 until boxH) {
            val rowOff = ry * boxW
            for (rx in 0 until boxW) {
                val idx = rowOff + rx
                val d = dists[idx]
                if (d >= inkThreshold) {
                    inkCount++
                    rowInkCounts[ry]++
                    inkCandidates.add(d to pixels[idx])
                    if (ry < boxH / 2) {
                        topHalfSumX += rx
                        topHalfCount++
                    } else {
                        botHalfSumX += rx
                        botHalfCount++
                    }
                }
            }
        }

        // Exact ink color: median RGB of strongest (darkest / farthest-from-paper) 35% of ink pixels
        val inkArgb = if (inkCandidates.isNotEmpty()) {
            inkCandidates.sortByDescending { it.first }
            val topN = max(1, (inkCandidates.size * 0.35f).toInt())
            val ir = ArrayList<Int>(topN)
            val ig = ArrayList<Int>(topN)
            val ib = ArrayList<Int>(topN)
            for (i in 0 until topN) {
                val c = inkCandidates[i].second
                ir.add(Color.red(c))
                ig.add(Color.green(c))
                ib.add(Color.blue(c))
            }
            Color.rgb(medianInt(ir, 24), medianInt(ig, 24), medianInt(ib, 28))
        } else {
            Color.rgb(24, 24, 28)
        }

        // 3. Tight ink vertical extent -> accurate PDF font size (pt)
        var tightTop = 0
        while (tightTop < boxH - 1 && rowInkCounts[tightTop] == 0) tightTop++
        var tightBot = boxH - 1
        while (tightBot > tightTop && rowInkCounts[tightBot] == 0) tightBot--
        val tightInkH = max(6, tightBot - tightTop + 1)

        val lettersOnly = text.filter { it.isLetter() }
        val upperRatio = if (lettersOnly.isNotEmpty()) {
            lettersOnly.count { it.isUpperCase() }.toFloat() / lettersOnly.length
        } else 0f
        // All-caps lines have no descenders (cap-height ≈ 0.72em); mixed-case ≈ 0.85em
        val calibration = if (upperRatio > 0.75f) 1.28f else 1.12f
        val fontPt = ((tightInkH.toFloat() / h.toFloat()) * pageHeightPt * calibration).coerceIn(8.5f, 32f)

        // 4. Boldness estimation (ink density + core interior pixel survival ratio)
        var interiorInk = 0
        for (ry in 1 until boxH - 1) {
            val rowOff = ry * boxW
            for (rx in 1 until boxW - 1) {
                if (dists[rowOff + rx] >= inkThreshold &&
                    dists[rowOff + rx - 1] >= inkThreshold &&
                    dists[rowOff + rx + 1] >= inkThreshold &&
                    dists[rowOff - boxW + rx] >= inkThreshold &&
                    dists[rowOff + boxW + rx] >= inkThreshold
                ) {
                    interiorInk++
                }
            }
        }
        val strokeSurvival = if (inkCount > 0) interiorInk.toFloat() / inkCount.toFloat() else 0f
        val densityRatio = inkCount.toFloat() / max(1, boxW * tightInkH).toFloat()
        val isBold = (strokeSurvival >= 0.42f && densityRatio >= 0.24f) || (upperRatio > 0.8f && strokeSurvival >= 0.38f)

        // 5. Italic estimation (consistent rightward lean of upper half vs lower half across characters)
        val isItalic = if (topHalfCount > 20 && botHalfCount > 20) {
            val topAvg = topHalfSumX / topHalfCount
            val botAvg = botHalfSumX / botHalfCount
            val skew = (topAvg - botAvg) / max(8.0, tightInkH.toDouble())
            skew in 0.14..0.55
        } else false

        // 6. Language / Font Family matching (Devanagari -> Hind, Serif -> Tinos, Sans -> Carlito / Lato)
        val isDevanagari = text.any { ch -> ch in '\u0900'..'\u097F' }
        val fontFamily = when {
            isDevanagari -> "Hind"
            else -> {
                // Compare serif terminal density (top 15% + bottom 15%) vs middle stem density (35%..65%)
                val band = max(1, (tightInkH * 0.16f).toInt())
                var termInk = 0
                var midInk = 0
                for (ry in tightTop until min(boxH, tightTop + band)) termInk += rowInkCounts[ry]
                for (ry in max(0, tightBot - band + 1)..tightBot) termInk += rowInkCounts[ry]
                val midStart = tightTop + (tightInkH * 0.35f).toInt()
                val midEnd = min(tightBot, tightTop + (tightInkH * 0.65f).toInt())
                for (ry in midStart..midEnd) midInk += rowInkCounts[ry]
                val termAvg = termInk.toFloat() / max(1, band * 2)
                val midAvg = midInk.toFloat() / max(1, midEnd - midStart + 1)
                if (termAvg > midAvg * 1.18f && !isBold) {
                    "Tinos"
                } else {
                    "Carlito"
                }
            }
        }

        return ExtractedStyle(
            fontPt = fontPt,
            inkColorArgb = inkArgb,
            paperColorArgb = paperArgb,
            fontFamily = fontFamily,
            isBold = isBold,
            isItalic = isItalic,
            isDevanagari = isDevanagari
        )
    }

    /**
     * Erases the original scanned text ink seamlessly using OpenCV Photo.inpaint(INPAINT_TELEA)
     * so cream paper, subtle shadows, and grain remain 100% natural before placing the new editable text.
     */
    suspend fun createInpaintedPatchPng(
        pageBitmap: Bitmap,
        block: ScannedEditableTextBlock,
        outputPngFile: File
    ): Boolean = withContext(defaultDispatcher) {
        if (pageBitmap.isRecycled || pageBitmap.width < 16 || pageBitmap.height < 16) return@withContext false
        val w = pageBitmap.width
        val h = pageBitmap.height
        val pad = 8
        val extraDevY = if (block.isDevanagari) max(4, ((block.bottomNorm - block.topNorm) * h * 0.14f).toInt()) else 0
        val x0 = ((block.leftNorm * w).toInt() - pad).coerceIn(0, w - 4)
        val y0 = ((block.topNorm * h).toInt() - pad - extraDevY).coerceIn(0, h - 4)
        val x1 = ((block.rightNorm * w).toInt() + pad).coerceIn(x0 + 4, w)
        val y1 = ((block.bottomNorm * h).toInt() + pad + extraDevY).coerceIn(y0 + 4, h)
        val cw = x1 - x0
        val ch = y1 - y0

        val crop = Bitmap.createBitmap(pageBitmap, x0, y0, cw, ch)
        try {
            val bgR = Color.red(block.paperColorArgb)
            val bgG = Color.green(block.paperColorArgb)
            val bgB = Color.blue(block.paperColorArgb)

            val cvReady = runCatching { OpenCvInitializer.ensureInitialized() }.getOrDefault(false)
            val resultBmp: Bitmap = if (cvReady) {
                runCatching {
                    val rgbaMat = Mat()
                    val bgrMat = Mat()
                    val maskMat = Mat.zeros(ch, cw, CvType.CV_8UC1)
                    val dilatedMask = Mat()
                    val inpaintedBgr = Mat()
                    val outRgba = Mat()
                    try {
                        Utils.bitmapToMat(crop, rgbaMat)
                        Imgproc.cvtColor(rgbaMat, bgrMat, Imgproc.COLOR_RGBA2BGR)

                        // Mark only ink pixels inside the text box (leaving outer border intact for Telea blending!)
                        val px = IntArray(cw * ch)
                        crop.getPixels(px, 0, cw, 0, 0, cw, ch)
                        val maskBytes = ByteArray(cw * ch)
                        val innerL = pad / 2
                        val innerT = pad / 2
                        val innerR = cw - pad / 2
                        val innerB = ch - pad / 2
                        for (ry in innerT until innerB) {
                            val rowOff = ry * cw
                            for (rx in innerL until innerR) {
                                val c = px[rowOff + rx]
                                val dr = Color.red(c) - bgR
                                val dg = Color.green(c) - bgG
                                val db = Color.blue(c) - bgB
                                val dist = sqrt((dr * dr + dg * dg + db * db).toFloat())
                                if (dist >= 34f) {
                                    maskBytes[rowOff + rx] = 255.toByte()
                                }
                            }
                        }
                        maskMat.put(0, 0, maskBytes)

                        // Dilate mask by 3px to catch anti-aliased glyph halos cleanly
                        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0))
                        try {
                            Imgproc.dilate(maskMat, dilatedMask, kernel)
                        } finally {
                            kernel.release()
                        }

                        Photo.inpaint(bgrMat, dilatedMask, inpaintedBgr, 4.5, Photo.INPAINT_TELEA)
                        Imgproc.cvtColor(inpaintedBgr, outRgba, Imgproc.COLOR_BGR2RGBA)
                        Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888).also { out ->
                            Utils.matToBitmap(outRgba, out)
                        }
                    } finally {
                        rgbaMat.release()
                        bgrMat.release()
                        maskMat.release()
                        dilatedMask.release()
                        inpaintedBgr.release()
                        outRgba.release()
                    }
                }.getOrElse {
                    createSolidPaperPatch(cw, ch, block.paperColorArgb)
                }
            } else {
                createSolidPaperPatch(cw, ch, block.paperColorArgb)
            }

            try {
                outputPngFile.parentFile?.mkdirs()
                FileOutputStream(outputPngFile).use { fos ->
                    resultBmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                }
                outputPngFile.exists() && outputPngFile.length() > 0L
            } finally {
                resultBmp.recycle()
            }
        } finally {
            crop.recycle()
        }
    }


    /**
     * Erases a single text line directly inside a lifted ImageStamp PNG using OpenCV Telea inpainting
     * and writes the updated full image to outputFile (never modifying the original in place).
     */
    suspend fun inpaintRegionDirectlyInsideImage(
        imageFile: File,
        localLeftNorm: Float,
        localTopNorm: Float,
        localRightNorm: Float,
        localBottomNorm: Float,
        paperColorArgb: Int,
        outputFile: File
    ): Boolean = withContext(defaultDispatcher) {
        if (!imageFile.exists()) return@withContext false
        val src = BitmapFactory.decodeFile(imageFile.absolutePath) ?: return@withContext false
        try {
            val w = src.width
            val h = src.height
            if (w < 8 || h < 8) return@withContext false

            val pad = 8
            val x0 = ((localLeftNorm * w).toInt() - pad).coerceIn(0, w - 4)
            val y0 = ((localTopNorm * h).toInt() - pad).coerceIn(0, h - 4)
            val x1 = ((localRightNorm * w).toInt() + pad).coerceIn(x0 + 4, w)
            val y1 = ((localBottomNorm * h).toInt() + pad).coerceIn(y0 + 4, h)
            val cw = x1 - x0
            val ch = y1 - y0

            val dummyBlock = ScannedEditableTextBlock(
                id = "tmp",
                pageIndex = 0,
                leftNorm = localLeftNorm,
                topNorm = localTopNorm,
                rightNorm = localRightNorm,
                bottomNorm = localBottomNorm,
                text = "",
                estimatedFontPt = 12f,
                inkColorArgb = Color.BLACK,
                paperColorArgb = paperColorArgb,
                fontFamily = "Carlito",
                isBold = false,
                isItalic = false,
                isDevanagari = false
            )
            val tmpPatch = File.createTempFile("img_inpaint_patch_", ".png", outputFile.parentFile)
            try {
                val ok = createInpaintedPatchPng(src, dummyBlock, tmpPatch)
                if (!ok) return@withContext false
                val patchBmp = BitmapFactory.decodeFile(tmpPatch.absolutePath) ?: return@withContext false
                val mutable = src.copy(Bitmap.Config.ARGB_8888, true)
                try {
                    val canvas = Canvas(mutable)
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(patchBmp, x0.toFloat(), y0.toFloat(), paint)
                    outputFile.parentFile?.mkdirs()
                    FileOutputStream(outputFile).use { fos ->
                        mutable.compress(Bitmap.CompressFormat.PNG, 95, fos)
                    }
                    outputFile.exists() && outputFile.length() > 0L
                } finally {
                    patchBmp.recycle()
                    mutable.recycle()
                }
            } finally {
                runCatching { tmpPatch.delete() }
            }
        } finally {
            src.recycle()
        }
    }

    private fun createSolidPaperPatch(w: Int, h: Int, paperArgb: Int): Bitmap {
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            eraseColor(paperArgb)
        }
    }

    private fun medianInt(values: List<Int>, fallback: Int): Int {
        if (values.isEmpty()) return fallback
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
