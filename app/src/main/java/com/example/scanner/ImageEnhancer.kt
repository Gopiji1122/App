package com.example.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class EnhancementMode(val label: String, val description: String) {
    ORIGINAL("Original", "Preserves captured colors faithfully"),
    AUTO("Auto", "Balances lighting, contrast & legibility"),
    COLOR("Colour", "Retains natural colour & stamps while clarifying text"),
    GRAYSCALE("Grayscale", "Clean balanced monochrome tones"),
    BLACK_AND_WHITE("B&W Doc", "Crisp high-contrast paper & ink without erasing fine strokes"),
    PHOTO("Photo", "Preserves photographic detail and tone gradations")
}

data class DocumentQuad(
    val topLeft: PointF = PointF(0.08f, 0.08f),
    val topRight: PointF = PointF(0.92f, 0.08f),
    val bottomRight: PointF = PointF(0.92f, 0.92f),
    val bottomLeft: PointF = PointF(0.08f, 0.92f),
    val confidence: Float = 0.5f,
    val isBoundaryUncertain: Boolean = false
)

data class ScanQualityAssessment(
    val sharpnessScore: Float, // higher is sharper
    val meanBrightness: Float, // 0..255
    val glareRatio: Float,     // 0..1
    val warnings: List<String>,
    val isLowQuality: Boolean
)

data class ScannedPageItem(
    val id: String,
    val originalPath: String,
    val processedPath: String,
    val quad: DocumentQuad = DocumentQuad(),
    val mode: EnhancementMode = EnhancementMode.AUTO,
    val rotationDegrees: Int = 0,
    val brightnessOffset: Float = 0f, // -40..40
    val contrastMultiplier: Float = 1.0f, // 0.7..1.5
    val quality: ScanQualityAssessment? = null
)

object ImageEnhancer {

    /**
     * Fast edge-contrast boundary estimator for real-time camera frames and imported photos.
     * Scans horizontal and vertical luminance profiles to locate the bright document sheet
     * against a darker or contrasting background; marks boundary uncertain if contrast is low.
     */
    fun detectDocumentQuad(bitmap: Bitmap): DocumentQuad {
        val sampleW = 96
        val sampleH = 128
        val scaled = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)
        val pixels = IntArray(sampleW * sampleH)
        scaled.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
        if (scaled != bitmap) scaled.recycle()

        val luma = FloatArray(sampleW * sampleH)
        var centerSum = 0f
        var centerCount = 0
        var borderSum = 0f
        var borderCount = 0

        for (y in 0 until sampleH) {
            for (x in 0 until sampleW) {
                val p = pixels[y * sampleW + x]
                val lum = 0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
                luma[y * sampleW + x] = lum
                if (x in (sampleW / 4)..(sampleW * 3 / 4) && y in (sampleH / 4)..(sampleH * 3 / 4)) {
                    centerSum += lum
                    centerCount++
                } else if (x < 6 || x >= sampleW - 6 || y < 6 || y >= sampleH - 6) {
                    borderSum += lum
                    borderCount++
                }
            }
        }

        val centerMean = centerSum / centerCount.coerceAtLeast(1)
        val borderMean = borderSum / borderCount.coerceAtLeast(1)
        val diff = abs(centerMean - borderMean)

        if (diff < 22f) {
            return DocumentQuad(
                topLeft = PointF(0.06f, 0.06f),
                topRight = PointF(0.94f, 0.06f),
                bottomRight = PointF(0.94f, 0.94f),
                bottomLeft = PointF(0.06f, 0.94f),
                confidence = 0.35f,
                isBoundaryUncertain = true
            )
        }

        val threshold = (centerMean + borderMean) / 2f
        val docIsBrighter = centerMean >= borderMean

        var minX = sampleW - 1
        var maxX = 0
        var minY = sampleH - 1
        var maxY = 0
        var matchCount = 0

        for (y in 3 until sampleH - 3) {
            for (x in 3 until sampleW - 3) {
                val lum = luma[y * sampleW + x]
                val isDoc = if (docIsBrighter) lum >= threshold else lum <= threshold
                if (isDoc) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    matchCount++
                }
            }
        }

        val areaRatio = matchCount.toFloat() / (sampleW * sampleH)
        if (areaRatio < 0.15f || (maxX - minX) < sampleW * 0.3f || (maxY - minY) < sampleH * 0.3f) {
            return DocumentQuad(confidence = 0.4f, isBoundaryUncertain = true)
        }

        val left = (minX.toFloat() / sampleW).coerceIn(0.02f, 0.35f)
        val right = (maxX.toFloat() / sampleW).coerceIn(0.65f, 0.98f)
        val top = (minY.toFloat() / sampleH).coerceIn(0.02f, 0.35f)
        val bottom = (maxY.toFloat() / sampleH).coerceIn(0.65f, 0.98f)

        return DocumentQuad(
            topLeft = PointF(left, top),
            topRight = PointF(right, top),
            bottomRight = PointF(right, bottom),
            bottomLeft = PointF(left, bottom),
            confidence = (diff / 90f).coerceIn(0.55f, 0.95f),
            isBoundaryUncertain = false
        )
    }

    /**
     * Evaluates blur (edge gradient variance), lighting brightness, and glare ratio.
     * Gives actionable guidance without automatically rejecting evidence captures.
     */
    fun assessImageQuality(bitmap: Bitmap): ScanQualityAssessment {
        val w = 160
        val h = (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1) * w).toInt().coerceIn(80, 240)
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        if (scaled != bitmap) scaled.recycle()

        val luma = FloatArray(w * h)
        var sumLuma = 0f
        var overexposed = 0
        for (i in px.indices) {
            val c = px[i]
            val l = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            luma[i] = l
            sumLuma += l
            if (l > 246f) overexposed++
        }
        val meanBrightness = sumLuma / px.size.coerceAtLeast(1)
        val glareRatio = overexposed.toFloat() / px.size.coerceAtLeast(1)

        // Laplacian edge sharpness estimate
        var lapSum = 0.0
        var lapSqSum = 0.0
        var count = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val center = luma[y * w + x]
                val lap = abs(
                    4f * center -
                        luma[y * w + (x - 1)] -
                        luma[y * w + (x + 1)] -
                        luma[(y - 1) * w + x] -
                        luma[(y + 1) * w + x]
                )
                lapSum += lap
                lapSqSum += lap * lap
                count++
            }
        }
        val meanLap = lapSum / count.coerceAtLeast(1)
        val variance = (lapSqSum / count.coerceAtLeast(1) - meanLap * meanLap).toFloat().coerceAtLeast(0f)

        val warnings = mutableListOf<String>()
        if (bitmap.width < 600 || bitmap.height < 600) {
            warnings.add("Low image resolution — fine text may appear soft.")
        }
        if (variance < 45f) {
            warnings.add("Possible blur detected — hold steady or retake for sharper text.")
        }
        if (meanBrightness < 68f) {
            warnings.add("Low lighting detected — move to brighter light or enable flash.")
        } else if (glareRatio > 0.32f && meanBrightness > 225f) {
            warnings.add("Possible glare or overexposure detected — tilt slightly to avoid reflection.")
        }

        return ScanQualityAssessment(
            sharpnessScore = variance,
            meanBrightness = meanBrightness,
            glareRatio = glareRatio,
            warnings = warnings,
            isLowQuality = warnings.isNotEmpty()
        )
    }

    /**
     * Real projective 4-corner perspective warp using Android Matrix.setPolyToPoly.
     */
    suspend fun applyPerspectiveCrop(source: Bitmap, quad: DocumentQuad): Bitmap = withContext(Dispatchers.Default) {
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()

        val tlX = quad.topLeft.x.coerceIn(0f, 1f) * sw
        val tlY = quad.topLeft.y.coerceIn(0f, 1f) * sh
        val trX = quad.topRight.x.coerceIn(0f, 1f) * sw
        val trY = quad.topRight.y.coerceIn(0f, 1f) * sh
        val brX = quad.bottomRight.x.coerceIn(0f, 1f) * sw
        val brY = quad.bottomRight.y.coerceIn(0f, 1f) * sh
        val blX = quad.bottomLeft.x.coerceIn(0f, 1f) * sw
        val blY = quad.bottomLeft.y.coerceIn(0f, 1f) * sh

        val widthTop = hypot(trX - tlX, trY - tlY)
        val widthBottom = hypot(brX - blX, brY - blY)
        val heightLeft = hypot(blX - tlX, blY - tlY)
        val heightRight = hypot(brX - trX, brY - trY)

        val outW = max(widthTop, widthBottom).toInt().coerceIn(240, 2200)
        val outH = max(heightLeft, heightRight).toInt().coerceIn(240, 3000)

        val srcPoly = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPoly = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (ok) {
            canvas.drawBitmap(source, matrix, paint)
        } else {
            canvas.drawBitmap(Bitmap.createScaledBitmap(source, outW, outH, true), 0f, 0f, paint)
        }
        output
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val m = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    /**
     * Applies one of 6 calibrated document enhancement profiles while protecting
     * thin handwriting, pencil marks, coloured stamps, and small printed characters.
     */
    suspend fun applyEnhancement(
        source: Bitmap,
        mode: EnhancementMode,
        brightnessOffset: Float = 0f,
        contrastMultiplier: Float = 1.0f
    ): Bitmap = withContext(Dispatchers.Default) {
        if (mode == EnhancementMode.ORIGINAL && brightnessOffset == 0f && contrastMultiplier == 1.0f) {
            return@withContext source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val cm = ColorMatrix()
        when (mode) {
            EnhancementMode.ORIGINAL -> Unit
            EnhancementMode.PHOTO -> {
                // Gentle natural color vibrance & shadow preservation
                cm.postConcat(contrastBrightnessMatrix(1.06f, 4f))
            }
            EnhancementMode.AUTO -> {
                // Balanced document readability: gently lifts paper background & sharpens ink contrast
                cm.postConcat(contrastBrightnessMatrix(1.26f, 10f))
                val sat = ColorMatrix().apply { setSaturation(1.08f) }
                cm.postConcat(sat)
            }
            EnhancementMode.COLOR -> {
                // Keeps natural color stamps/highlights while lifting dim paper tint
                cm.postConcat(contrastBrightnessMatrix(1.32f, 14f))
                val sat = ColorMatrix().apply { setSaturation(1.18f) }
                cm.postConcat(sat)
            }
            EnhancementMode.GRAYSCALE -> {
                val gray = ColorMatrix().apply { setSaturation(0f) }
                cm.postConcat(gray)
                cm.postConcat(contrastBrightnessMatrix(1.28f, 12f))
            }
            EnhancementMode.BLACK_AND_WHITE -> {
                // Soft-knee document B&W (preserves faint ink/pencil instead of harsh hard-binarization)
                val gray = ColorMatrix().apply { setSaturation(0f) }
                cm.postConcat(gray)
                cm.postConcat(contrastBrightnessMatrix(1.75f, 18f))
            }
        }

        if (brightnessOffset != 0f || contrastMultiplier != 1.0f) {
            cm.postConcat(contrastBrightnessMatrix(contrastMultiplier, brightnessOffset))
        }

        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(source, 0f, 0f, paint)
        out
    }

    private fun contrastBrightnessMatrix(contrast: Float, brightness: Float): ColorMatrix {
        val c = contrast.coerceIn(0.5f, 2.4f)
        val translate = (-0.5f * c + 0.5f) * 255f + brightness
        return ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, translate,
                0f, c, 0f, 0f, translate,
                0f, 0f, c, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
}
