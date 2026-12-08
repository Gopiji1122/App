package com.example.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Projective homography perspective warper, book two-page splitter, and ID card dual-side A4 composer.
 */
object PerspectiveWarper {

    private const val DEFAULT_MAX_EDGE = 2048

    /**
     * Applies an exact 4-point perspective transformation (homography) to rectify any skewed/tilted
     * quadrilateral into a flat top-down rectangular scan.
     */
    fun warpDocument(
        source: Bitmap,
        quad: DocumentQuad,
        pageSizePreset: PageSizePreset = PageSizePreset.AUTO,
        rotationDegrees: Int = 0,
        maxEdgePx: Int = DEFAULT_MAX_EDGE
    ): Bitmap {
        val ordered = quad.ordered().clamped()
        val srcW = source.width.toFloat()
        val srcH = source.height.toFloat()

        val tlX = ordered.topLeft.x * srcW
        val tlY = ordered.topLeft.y * srcH
        val trX = ordered.topRight.x * srcW
        val trY = ordered.topRight.y * srcH
        val brX = ordered.bottomRight.x * srcW
        val brY = ordered.bottomRight.y * srcH
        val blX = ordered.bottomLeft.x * srcW
        val blY = ordered.bottomLeft.y * srcH

        val topWidth = hypot(trX - tlX, trY - tlY)
        val bottomWidth = hypot(brX - blX, brY - blY)
        val leftHeight = hypot(blX - tlX, blY - tlY)
        val rightHeight = hypot(brX - trX, brY - trY)

        val naturalW = max(topWidth, bottomWidth).coerceAtLeast(16f)
        val naturalH = max(leftHeight, rightHeight).coerceAtLeast(16f)

        val targetAspect = pageSizePreset.aspectRatio ?: (naturalW / naturalH).coerceIn(0.3f, 3.2f)

        var outW: Int
        var outH: Int
        if (naturalW >= naturalH) {
            outW = naturalW.roundToInt().coerceIn(320, maxEdgePx)
            outH = (outW / targetAspect).roundToInt().coerceIn(240, maxEdgePx)
            if (outH > maxEdgePx) {
                outH = maxEdgePx
                outW = (outH * targetAspect).roundToInt().coerceAtLeast(240)
            }
        } else {
            outH = naturalH.roundToInt().coerceIn(320, maxEdgePx)
            outW = (outH * targetAspect).roundToInt().coerceIn(240, maxEdgePx)
            if (outW > maxEdgePx) {
                outW = maxEdgePx
                outH = (outW / targetAspect).roundToInt().coerceAtLeast(240)
            }
        }

        val srcPoints = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPoints = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        val mapped = matrix.setPolyToPoly(srcPoints, 0, dstPoints, 0, 4)

        val warped = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        if (mapped) {
            canvas.drawBitmap(source, matrix, paint)
        } else {
            val fallbackRect = RectF(0f, 0f, outW.toFloat(), outH.toFloat())
            canvas.drawBitmap(source, null, fallbackRect, paint)
        }

        val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
        if (normalizedRotation == 0) {
            return warped
        }

        val rotMatrix = Matrix().apply { postRotate(normalizedRotation.toFloat()) }
        val rotated = Bitmap.createBitmap(warped, 0, 0, warped.width, warped.height, rotMatrix, true)
        if (rotated !== warped) {
            warped.recycle()
        }
        return rotated
    }

    /**
     * Splits a perspective-corrected open-book spread into Left and Right sequential pages,
     * applying gentle center-gutter shadow lifting along the spine crease.
     */
    fun splitBookSpread(
        spreadBitmap: Bitmap,
        splitRatio: Float = 0.5f,
        liftGutterShadow: Boolean = true
    ): Pair<Bitmap, Bitmap> {
        val w = spreadBitmap.width
        val h = spreadBitmap.height
        val safeRatio = splitRatio.coerceIn(0.32f, 0.68f)
        val splitX = (w * safeRatio).roundToInt().coerceIn(8, w - 8)

        val working = if (liftGutterShadow) {
            brightenBookGutter(spreadBitmap, splitX)
        } else {
            spreadBitmap
        }

        val leftPage = Bitmap.createBitmap(working, 0, 0, splitX, h)
        val rightPage = Bitmap.createBitmap(working, splitX, 0, w - splitX, h)
        if (working !== spreadBitmap) {
            working.recycle()
        }
        return leftPage to rightPage
    }

    private fun brightenBookGutter(src: Bitmap, splitX: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val sigma = max(12f, w * 0.055f)
        val invTwoSigmaSq = 1f / (2f * sigma * sigma)
        val gainLut = FloatArray(w) { x ->
            val dist = (x - splitX).toFloat()
            1f + 0.24f * exp(-(dist * dist) * invTwoSigmaSq)
        }

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val gain = gainLut[x]
                if (gain > 1.005f) {
                    val c = pixels[row + x]
                    val r = (Color.red(c) * gain).roundToInt().coerceIn(0, 255)
                    val g = (Color.green(c) * gain).roundToInt().coerceIn(0, 255)
                    val b = (Color.blue(c) * gain).roundToInt().coerceIn(0, 255)
                    pixels[row + x] = Color.rgb(r, g, b)
                }
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Composites Front and Back scans of an ID card cleanly onto a single printable A4 portrait page
     * adhering to ISO/IEC 7810 ID-1 card proportions (85.6mm x 53.98mm).
     */
    fun composeIdCardA4Sheet(
        frontCard: Bitmap,
        backCard: Bitmap,
        pageWidthPx: Int = 1654,
        pageHeightPx: Int = 2339
    ): Bitmap {
        val sheet = Bitmap.createBitmap(pageWidthPx, pageHeightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)

        val cardRatio = 85.6f / 53.98f
        val targetCardW = pageWidthPx * 0.66f
        val targetCardH = targetCardW / cardRatio
        val left = (pageWidthPx - targetCardW) * 0.5f
        val gap = pageHeightPx * 0.08f
        val topFirst = (pageHeightPx - (targetCardH * 2f + gap)) * 0.5f
        val topSecond = topFirst + targetCardH + gap

        val frontRect = RectF(left, topFirst, left + targetCardW, topFirst + targetCardH)
        val backRect = RectF(left, topSecond, left + targetCardW, topSecond + targetCardH)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(60, 30, 40, 55)
            strokeWidth = 3f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 90, 100, 115)
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }

        canvas.drawText("FRONT", pageWidthPx * 0.5f, topFirst - 22f, labelPaint)
        canvas.drawBitmap(frontCard, null, frontRect, imgPaint)
        canvas.drawRect(frontRect, borderPaint)

        canvas.drawText("BACK", pageWidthPx * 0.5f, topSecond - 22f, labelPaint)
        canvas.drawBitmap(backCard, null, backRect, imgPaint)
        canvas.drawRect(backRect, borderPaint)

        return sheet
    }
}
