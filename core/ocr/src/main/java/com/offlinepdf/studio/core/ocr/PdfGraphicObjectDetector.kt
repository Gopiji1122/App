package com.offlinepdf.studio.core.ocr

import android.graphics.Bitmap
import android.graphics.Color
import com.offlinepdf.studio.core.common.DefaultDispatcher
import com.offlinepdf.studio.core.imageprocessing.OpenCvInitializer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

data class DetectedGraphicObject(
    val id: String,
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val kindLabel: String
)

/**
 * OpenCV 4.12.0 visual graphic & vector object detector for PDF pages.
 * Detects embedded raster images, bordered images, circles, rectangles/rounded boxes,
 * arrows, and lines directly on the rendered PDF page while masking out native text
 * and skipping multi-cell data tables so table text cells remain individually editable.
 */
@Singleton
class PdfGraphicObjectDetector @Inject constructor(
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    /**
     * @param pageBitmap Rendered PDF page bitmap (recommended maxSide ~1000-1200px).
     * @param pageIndex 0-based page index.
     * @param nativeTextRects Normalized [left, top, right, bottom] rects of native MuPDF text blocks.
     * @param existingImageRects Already-detected native PDF image rects to avoid duplicates.
     */
    suspend fun detectGraphicObjects(
        pageBitmap: Bitmap,
        pageIndex: Int,
        nativeTextRects: List<FloatArray>,
        existingImageRects: List<FloatArray> = emptyList()
    ): List<DetectedGraphicObject> = withContext(defaultDispatcher) {
        if (pageBitmap.isRecycled || pageBitmap.width < 32 || pageBitmap.height < 32) {
            return@withContext emptyList()
        }
        val cvReady = runCatching { OpenCvInitializer.ensureInitialized() }.getOrDefault(false)
        if (!cvReady) return@withContext emptyList()

        // If this is a full-page scanned image (no native text + an existing native image covers >= 65% of the page),
        // do NOT spawn stray amber graphic boxes over scanned text lines — Edit Scan handles scanned pages!
        val hasFullPageImage = existingImageRects.any { er ->
            er.size >= 4 && ((er[2] - er[0]).coerceAtLeast(0f) * (er[3] - er[1]).coerceAtLeast(0f)) >= 0.65f
        }
        if (nativeTextRects.isEmpty() && hasFullPageImage) {
            return@withContext emptyList()
        }

        val w = pageBitmap.width
        val h = pageBitmap.height

        runCatching {
            val rgba = Mat()
            val bgr = Mat()
            val gray = Mat()
            val mask = Mat.zeros(h, w, CvType.CV_8UC1)
            val closed = Mat()
            val hierarchy = Mat()
            val contours = ArrayList<MatOfPoint>()
            try {
                Utils.bitmapToMat(pageBitmap, rgba)
                Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)

                // Mask out native text areas with white ONLY when they are small standalone text lines,
                // leaving large colored fills / borders intact while preventing text strokes from forming false shapes.
                for (tr in nativeTextRects) {
                    if (tr.size < 4) continue
                    val tx0 = (tr[0] * w - 2f).toInt().coerceIn(0, w - 1)
                    val ty0 = (tr[1] * h - 2f).toInt().coerceIn(0, h - 1)
                    val tx1 = (tr[2] * w + 2f).toInt().coerceIn(tx0 + 1, w)
                    val ty1 = (tr[3] * h + 2f).toInt().coerceIn(ty0 + 1, h)
                    // Sample 4 outer corners and take the brightest pixel so dark ink/border at 1 corner never paints the text box dark!
                    val corners = listOf(
                        pageBitmap.getPixel(tx0.coerceIn(0, w - 1), ty0.coerceIn(0, h - 1)),
                        pageBitmap.getPixel((tx1 - 1).coerceIn(0, w - 1), ty0.coerceIn(0, h - 1)),
                        pageBitmap.getPixel(tx0.coerceIn(0, w - 1), (ty1 - 1).coerceIn(0, h - 1)),
                        pageBitmap.getPixel((tx1 - 1).coerceIn(0, w - 1), (ty1 - 1).coerceIn(0, h - 1))
                    )
                    val samplePx = corners.maxByOrNull { Color.red(it) + Color.green(it) + Color.blue(it) } ?: corners.first()
                    val fillColor = Scalar(
                        Color.blue(samplePx).toDouble(),
                        Color.green(samplePx).toDouble(),
                        Color.red(samplePx).toDouble()
                    )
                    Imgproc.rectangle(
                        bgr,
                        Point(tx0.toDouble(), ty0.toDouble()),
                        Point(tx1.toDouble(), ty1.toDouble()),
                        fillColor,
                        -1
                    )
                }

                // Build foreground non-white mask (catches both dark borders/lines AND light pastel fills like cream/sky-blue!)
                Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
                val bgrChannels = ArrayList<Mat>(3)
                Core.split(bgr, bgrChannels)
                val minCh = Mat()
                val maxCh = Mat()
                val chroma = Mat()
                val darkMask = Mat()
                val colorMask = Mat()
                try {
                    Core.min(bgrChannels[0], bgrChannels[1], minCh)
                    Core.min(minCh, bgrChannels[2], minCh)
                    Core.max(bgrChannels[0], bgrChannels[1], maxCh)
                    Core.max(maxCh, bgrChannels[2], maxCh)
                    Core.subtract(maxCh, minCh, chroma)

                    Imgproc.threshold(gray, darkMask, 244.0, 255.0, Imgproc.THRESH_BINARY_INV)
                    Imgproc.threshold(chroma, colorMask, 10.0, 255.0, Imgproc.THRESH_BINARY)
                    Core.bitwise_or(darkMask, colorMask, mask)
                } finally {
                    bgrChannels.forEach { it.release() }
                    minCh.release(); maxCh.release(); chroma.release()
                    darkMask.release(); colorMask.release()
                }

                // Directional morphological close connects dashed borders (horizontal + vertical dashes)
                // and arrow shafts/heads cleanly WITHOUT merging adjacent separate shapes!
                val kSq = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
                val kH = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(13.0, 3.0))
                val kV = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 13.0))
                val cSq = Mat(); val cH = Mat(); val cV = Mat()
                try {
                    Imgproc.morphologyEx(mask, cSq, Imgproc.MORPH_CLOSE, kSq)
                    Imgproc.morphologyEx(mask, cH, Imgproc.MORPH_CLOSE, kH)
                    Imgproc.morphologyEx(mask, cV, Imgproc.MORPH_CLOSE, kV)
                    Core.bitwise_or(cSq, cH, closed)
                    Core.bitwise_or(closed, cV, closed)
                } finally {
                    kSq.release(); kH.release(); kV.release()
                    cSq.release(); cH.release(); cV.release()
                }

                Imgproc.findContours(closed, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

                val pageArea = (w * h).toDouble()
                val detected = mutableListOf<DetectedGraphicObject>()

                for (cnt in contours) {
                    val br = Imgproc.boundingRect(cnt)
                    val l = (br.x.toFloat() / w).coerceIn(0f, 0.98f)
                    val t = (br.y.toFloat() / h).coerceIn(0f, 0.98f)
                    val r = ((br.x + br.width).toFloat() / w).coerceIn(l + 0.01f, 1f)
                    val b = ((br.y + br.height).toFloat() / h).coerceIn(t + 0.005f, 1f)
                    val rw = r - l
                    val rh = b - t
                    val rectArea = (br.width.toDouble() * br.height.toDouble())
                    val areaFrac = rectArea / pageArea

                    // Skip tiny dust specks OR thin 1px page divider rules at top/bottom margins
                    val isLongLineOrArrow = (rw >= 0.09f && rh in 0.003f..0.045f) || (rh >= 0.09f && rw in 0.003f..0.045f)
                    val isSubstantialObj = rw >= 0.055f && rh >= 0.035f && areaFrac >= 0.0022
                    if (!isLongLineOrArrow && !isSubstantialObj) continue
                    // Skip full-page outer header divider rule (width > 78% and super thin < 0.8% height)
                    if (rw > 0.78f && rh < 0.008f) continue
                    // Skip near-100% page frame border
                    if (rw > 0.96f && rh > 0.96f) continue

                    // Skip multi-cell data tables (rectangles containing >= 4 separate native text blocks inside!)
                    val enclosedTextCount = nativeTextRects.count { tr ->
                        tr.size >= 4 &&
                            ((tr[0] + tr[2]) * 0.5f) in l..r &&
                            ((tr[1] + tr[3]) * 0.5f) in t..b
                    }
                    if (enclosedTextCount >= 4) continue

                    // Skip duplicates or sub-regions already contained inside a MuPDF native image
                    val dupNative = existingImageRects.any { er ->
                        er.size >= 4 && (
                            iou(l, t, r, b, er[0], er[1], er[2], er[3]) > 0.45f ||
                                containmentRatio(l, t, r, b, er[0], er[1], er[2], er[3]) >= 0.40f
                            )
                    }
                    if (dupNative) continue

                    // Classify shape vs image cleanly via OpenCV contour geometry
                    val cntArea = Imgproc.contourArea(cnt)
                    val cnt2f = MatOfPoint2f(*cnt.toArray())
                    val approx = MatOfPoint2f()
                    val perim: Double
                    val vertices: Int
                    try {
                        perim = Imgproc.arcLength(cnt2f, true).coerceAtLeast(1.0)
                        Imgproc.approxPolyDP(cnt2f, approx, 0.025 * perim, true)
                        vertices = approx.rows()
                    } finally {
                        cnt2f.release()
                        approx.release()
                    }
                    val circularity = (4.0 * PI * cntArea) / (perim * perim)

                    val aspect = br.width.toFloat() / max(1, br.height).toFloat()
                    val extent = cntArea / max(1.0, rectArea)

                    val kindLabel = when {
                        isLongLineOrArrow -> if (vertices >= 5) "Arrow" else "Line"
                        circularity >= 0.72 && aspect in 0.72f..1.38f -> "Circle"
                        circularity in 0.48..0.72 && aspect in 0.75f..1.35f && vertices >= 6 -> "Arc"
                        areaFrac >= 0.14 -> "Image"
                        vertices in 5..9 && extent < 0.65 -> "Arrow"
                        vertices == 4 || extent >= 0.78 -> "Box"
                        else -> "Shape"
                    }

                    // Expand thin lines slightly vertically/horizontally so they are easy to tap with a finger
                    val tapL = if (rh > rw * 3f) (l - 0.012f).coerceAtLeast(0f) else l
                    val tapR = if (rh > rw * 3f) (r + 0.012f).coerceAtMost(1f) else r
                    val tapT = if (rw > rh * 3f) (t - 0.010f).coerceAtLeast(0f) else t
                    val tapB = if (rw > rh * 3f) (b + 0.010f).coerceAtMost(1f) else b

                    detected.add(
                        DetectedGraphicObject(
                            id = "obj_${pageIndex}_${detected.size}",
                            pageIndex = pageIndex,
                            leftNorm = tapL,
                            topNorm = tapT,
                            rightNorm = tapR,
                            bottomNorm = tapB,
                            kindLabel = kindLabel
                        )
                    )
                }
                detected
            } finally {
                contours.forEach { it.release() }
                rgba.release(); bgr.release(); gray.release()
                mask.release(); closed.release(); hierarchy.release()
            }
        }.getOrDefault(emptyList())
    }

    private fun iou(l1: Float, t1: Float, r1: Float, b1: Float, l2: Float, t2: Float, r2: Float, b2: Float): Float {
        val ix0 = max(l1, l2)
        val iy0 = max(t1, t2)
        val ix1 = min(r1, r2)
        val iy1 = min(b1, b2)
        if (ix1 <= ix0 || iy1 <= iy0) return 0f
        val inter = (ix1 - ix0) * (iy1 - iy0)
        val a1 = max(0.0001f, (r1 - l1) * (b1 - t1))
        val a2 = max(0.0001f, (r2 - l2) * (b2 - t2))
        return inter / (a1 + a2 - inter).coerceAtLeast(0.0001f)
    }

    private fun containmentRatio(l1: Float, t1: Float, r1: Float, b1: Float, l2: Float, t2: Float, r2: Float, b2: Float): Float {
        val ix0 = max(l1, l2)
        val iy0 = max(t1, t2)
        val ix1 = min(r1, r2)
        val iy1 = min(b1, b2)
        if (ix1 <= ix0 || iy1 <= iy0) return 0f
        val inter = (ix1 - ix0) * (iy1 - iy0)
        val a1 = max(0.0001f, (r1 - l1) * (b1 - t1))
        return inter / a1
    }
}
