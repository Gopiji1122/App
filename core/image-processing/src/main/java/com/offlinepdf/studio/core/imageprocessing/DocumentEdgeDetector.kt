package com.offlinepdf.studio.core.imageprocessing

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class FrameDetectionResult(
    val quad: DocumentQuad?,
    val confidence: Float = 0f,
    val sharpnessScore: Double = 100.0,
    val meanLuminance: Double = 128.0,
    val usedNeuralModel: Boolean = false
) {
    val isSharpEnough: Boolean get() = sharpnessScore >= 5.0
    val isWellExposed: Boolean get() = meanLuminance in 18.0..250.0
}

class QuadStabilityTracker(
    private val requiredSteadyFrames: Int = 4,
    private val maxMovementDelta: Float = 0.055f,
    private val cooldownMillis: Long = 2200L,
    private val maxMissedFrames: Int = 3
) {
    private var smoothedQuad: DocumentQuad? = null
    private var lastValidConfidence: Float = 0f
    private var steadyCount: Int = 0
    private var missedCount: Int = 0
    private var lastTriggerMillis: Long = 0L

    data class StabilityState(
        val detectedQuad: DocumentQuad?,
        val confidence: Float,
        val progress: Float,
        val shouldAutoCapture: Boolean,
        val qualityHint: String? = null
    )

    fun onFrame(rawQuad: DocumentQuad?, nowMillis: Long = System.currentTimeMillis()): StabilityState {
        return onFrameEvaluated(
            result = FrameDetectionResult(
                quad = rawQuad,
                confidence = if (rawQuad != null) 0.85f else 0f
            ),
            nowMillis = nowMillis
        )
    }

    fun onFrameEvaluated(
        result: FrameDetectionResult,
        sensitivity: String = "NORMAL",
        nowMillis: Long = System.currentTimeMillis()
    ): StabilityState {
        val rawQuad = result.quad
        val minConf = when (sensitivity) {
            "HIGH" -> 0.35f
            "LOW" -> 0.62f
            else -> 0.45f
        }
        val effectiveDelta = when (sensitivity) {
            "HIGH" -> 0.075f
            "LOW" -> 0.040f
            else -> maxMovementDelta
        }

        if (rawQuad == null || result.confidence < minConf) {
            missedCount++
            if (missedCount > maxMissedFrames) {
                smoothedQuad = null
                lastValidConfidence = 0f
                steadyCount = 0
                return StabilityState(null, 0f, 0f, false, null)
            }
            val progress = (steadyCount.toFloat() / requiredSteadyFrames.toFloat()).coerceIn(0f, 1f)
            return StabilityState(smoothedQuad, lastValidConfidence, progress, false, null)
        }

        missedCount = 0
        lastValidConfidence = result.confidence
        val prev = smoothedQuad
        val nextSmoothed = if (prev == null) rawQuad else prev.lerp(rawQuad, 0.45f)
        smoothedQuad = nextSmoothed

        if (!result.isSharpEnough) {
            steadyCount = (steadyCount - 1).coerceAtLeast(0)
            return StabilityState(nextSmoothed, lastValidConfidence, steadyCount.toFloat() / requiredSteadyFrames, false, "Focusing — hold still")
        }
        if (!result.isWellExposed) {
            steadyCount = (steadyCount - 1).coerceAtLeast(0)
            val hint = if (result.meanLuminance < 18.0) "Low light — try flash" else "Too bright — tilt slightly"
            return StabilityState(nextSmoothed, lastValidConfidence, steadyCount.toFloat() / requiredSteadyFrames, false, hint)
        }

        if (prev != null && rawQuad.maxCornerDelta(prev) <= effectiveDelta) {
            steadyCount++
        } else {
            steadyCount = 1
        }

        val progress = (steadyCount.toFloat() / requiredSteadyFrames.toFloat()).coerceIn(0f, 1f)
        val cooldownReady = (nowMillis - lastTriggerMillis) >= cooldownMillis
        val trigger = steadyCount >= requiredSteadyFrames && cooldownReady
        if (trigger) {
            lastTriggerMillis = nowMillis
            steadyCount = 0
        }
        return StabilityState(nextSmoothed, lastValidConfidence, progress, trigger, null)
    }

    fun reset() {
        smoothedQuad = null
        lastValidConfidence = 0f
        steadyCount = 0
        missedCount = 0
    }
}

@Singleton
class DocumentEdgeDetector @Inject constructor(
    private val neuralDetector: NeuralDocAlignerDetector
) {
    private var reusableYBytes = ByteArray(0)

    private data class SpineLine(
        val slope: Double,      // x = slope * y + intercept (in scaled pixel coordinates)
        val intercept: Double
    )

    val isNeuralActive: Boolean
        get() = neuralDetector.isModelReady

    /**
     * Primary live-camera analyzer accepting an upright RGB Bitmap (typically 320..480px)
     * so Neural DocAligner (RGB 256x256), Book-Spine Refinement, and Adaptive Otsu-V HSV Paper Mask run cleanly.
     */
    fun analyzeCameraBitmap(bitmap: Bitmap): FrameDetectionResult {
        val rgba = Mat()
        val rgb = Mat()
        val gray = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)

            val sharpness = computeLaplacianVariance(gray)
            val meanLuma = Core.mean(gray).`val`[0]

            // Stage 0: Neural DocAligner (LCNet100 ONNX) + Open-Book Spine Refinement
            val neuralHit = neuralDetector.detectFromRgbMat(rgb)
            if (neuralHit != null) {
                val refined = refineNeuralQuadWithBookSpine(rgb, neuralHit.first)
                return FrameDetectionResult(
                    quad = refined,
                    confidence = neuralHit.second,
                    sharpnessScore = sharpness,
                    meanLuminance = meanLuma,
                    usedNeuralModel = true
                )
            }

            // Stage 1: Adaptive Otsu-V Color-Aware White-Paper Mask + Slanted Book Spine Separator
            val hsvHit = detectPaperByColorSaturation(rgb)
            if (hsvHit != null) {
                return FrameDetectionResult(
                    quad = hsvHit.first,
                    confidence = hsvHit.second,
                    sharpnessScore = sharpness,
                    meanLuminance = meanLuma,
                    usedNeuralModel = false
                )
            }

            // Stage 2: Classic multi-stage grayscale contour detector with convex-hull finger bridging
            val (quad, conf) = detectBestQuadFromGray(gray)
            FrameDetectionResult(
                quad = quad,
                confidence = conf,
                sharpnessScore = sharpness,
                meanLuminance = meanLuma,
                usedNeuralModel = false
            )
        } catch (_: Throwable) {
            FrameDetectionResult(null, 0f)
        } finally {
            gray.release()
            rgb.release()
            rgba.release()
        }
    }

    /**
     * Legacy zero-Bitmap Y-plane entrypoint kept for compatibility.
     */
    fun analyzeYPlane(
        yBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int
    ): FrameDetectionResult {
        if (width <= 0 || height <= 0) return FrameDetectionResult(null, 0f)
        val needed = width * height
        if (reusableYBytes.size != needed) reusableYBytes = ByteArray(needed)

        val dup = yBuffer.duplicate()
        dup.rewind()
        if (rowStride == width) {
            dup.get(reusableYBytes, 0, needed)
        } else {
            var dstOffset = 0
            for (row in 0 until height) {
                dup.position(row * rowStride)
                dup.get(reusableYBytes, dstOffset, width)
                dstOffset += width
            }
        }

        val rawGray = Mat(height, width, CvType.CV_8UC1)
        val uprightGray = Mat()
        return try {
            rawGray.put(0, 0, reusableYBytes)
            when ((rotationDegrees % 360 + 360) % 360) {
                90 -> Core.rotate(rawGray, uprightGray, Core.ROTATE_90_CLOCKWISE)
                180 -> Core.rotate(rawGray, uprightGray, Core.ROTATE_180)
                270 -> Core.rotate(rawGray, uprightGray, Core.ROTATE_90_COUNTERCLOCKWISE)
                else -> rawGray.copyTo(uprightGray)
            }
            val sharpness = computeLaplacianVariance(uprightGray)
            val meanLuma = Core.mean(uprightGray).`val`[0]
            val (quad, conf) = detectBestQuadFromGray(uprightGray)
            FrameDetectionResult(quad, conf, sharpness, meanLuma, false)
        } catch (_: Throwable) {
            FrameDetectionResult(null, 0f)
        } finally {
            uprightGray.release()
            rawGray.release()
        }
    }

    /**
     * Full-photo still detection (used right after capture and when tapping Auto in Crop).
     */
    fun detectDocumentQuad(bitmap: Bitmap): DocumentQuad? {
        val rgba = Mat()
        val rgb = Mat()
        val gray = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)

            // Stage 0: Neural DocAligner + Open-Book Spine Refinement
            val neuralHit = neuralDetector.detectFromRgbMat(rgb)
            if (neuralHit != null) {
                return refineNeuralQuadWithBookSpine(rgb, neuralHit.first)
            }

            // Stage 1: Adaptive Otsu-V HSV Paper Mask + Slanted Book Spine Separator
            val hsvHit = detectPaperByColorSaturation(rgb)
            if (hsvHit != null) return hsvHit.first

            // Stage 2: Grayscale Canny + Otsu with finger-resistant convex hull quad fitting
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
            detectBestQuadFromGray(gray).first
        } catch (_: Throwable) {
            null
        } finally {
            gray.release()
            rgb.release()
            rgba.release()
        }
    }

    /**
     * If NeuralDocAligner snapped its left or right edge onto the outer frame border (merging an
     * adjacent open-book/notebook page), detect the slanted dark spine crease and snap those two
     * corners cleanly onto the spine line.
     */
    private fun refineNeuralQuadWithBookSpine(rgb: Mat, quad: DocumentQuad): DocumentQuad {
        val hugsLeft = quad.topLeft.x < 0.06f && quad.bottomLeft.x < 0.06f
        val hugsRight = quad.topRight.x > 0.94f && quad.bottomRight.x > 0.94f
        if (!hugsLeft && !hugsRight) return quad

        val targetMax = 380.0
        val scale = min(1.0, targetMax / max(rgb.width(), rgb.height()).toDouble())
        val small = Mat()
        val hsv = Mat()
        val gray = Mat()
        val mask = Mat()
        val hsvChannels = ArrayList<Mat>()
        val otsuTmp = Mat()
        return try {
            if (scale < 1.0) {
                Imgproc.resize(rgb, small, Size(rgb.width() * scale, rgb.height() * scale))
            } else {
                rgb.copyTo(small)
            }
            Imgproc.cvtColor(small, hsv, Imgproc.COLOR_RGB2HSV)
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)

            Core.split(hsv, hsvChannels)
            val otsuV = Imgproc.threshold(hsvChannels[2], otsuTmp, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            val vMin = otsuV.coerceIn(115.0, 168.0)
            Core.inRange(hsv, Scalar(0.0, 0.0, vMin), Scalar(180.0, 68.0, 255.0), mask)

            val w = small.cols()
            val h = small.rows()
            val grayBytes = ByteArray(w * h)
            val maskBytes = ByteArray(w * h)
            gray.get(0, 0, grayBytes)
            mask.get(0, 0, maskBytes)

            var out = quad
            if (hugsLeft) {
                val spineL = detectSlantedBookSpine(grayBytes, maskBytes, w, h, isLeftSide = true)
                if (spineL != null) {
                    val topX = ((spineL.slope * (out.topLeft.y * h) + spineL.intercept) / w.toDouble()).toFloat()
                    val botX = ((spineL.slope * (out.bottomLeft.y * h) + spineL.intercept) / w.toDouble()).toFloat()
                    if (topX in 0.06f..0.32f && botX in 0.03f..0.32f &&
                        topX < out.topRight.x - 0.35f && botX < out.bottomRight.x - 0.35f
                    ) {
                        out = out.copy(
                            topLeft = NormalizedPoint(topX.coerceIn(0f, 1f), out.topLeft.y),
                            bottomLeft = NormalizedPoint(botX.coerceIn(0f, 1f), out.bottomLeft.y)
                        )
                    }
                }
            }
            if (hugsRight) {
                val spineR = detectSlantedBookSpine(grayBytes, maskBytes, w, h, isLeftSide = false)
                if (spineR != null) {
                    val topX = ((spineR.slope * (out.topRight.y * h) + spineR.intercept) / w.toDouble()).toFloat()
                    val botX = ((spineR.slope * (out.bottomRight.y * h) + spineR.intercept) / w.toDouble()).toFloat()
                    if (topX in 0.68f..0.94f && botX in 0.68f..0.97f &&
                        topX > out.topLeft.x + 0.35f && botX > out.bottomLeft.x + 0.35f
                    ) {
                        out = out.copy(
                            topRight = NormalizedPoint(topX.coerceIn(0f, 1f), out.topRight.y),
                            bottomRight = NormalizedPoint(botX.coerceIn(0f, 1f), out.bottomRight.y)
                        )
                    }
                }
            }
            out
        } catch (_: Throwable) {
            quad
        } finally {
            hsvChannels.forEach { it.release() }
            otsuTmp.release()
            mask.release()
            gray.release()
            hsv.release()
            small.release()
        }
    }

    /**
     * Isolates bright, low-saturation paper sheets (white/cream/off-white) against colorful,
     * patterned, or gray backgrounds (bedsheets, blankets, wooden desks, gray floors) using an
     * adaptive Otsu threshold on the HSV Value channel plus slanted open-book spine separation.
     */
    private fun detectPaperByColorSaturation(rgb: Mat): Pair<DocumentQuad, Float>? {
        val targetMax = 380.0
        val scale = min(1.0, targetMax / max(rgb.width(), rgb.height()).toDouble())
        val small = Mat()
        val hsv = Mat()
        val gray = Mat()
        val mask = Mat()
        val hsvChannels = ArrayList<Mat>()
        val otsuTmp = Mat()
        val closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        val openKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        return try {
            if (scale < 1.0) {
                Imgproc.resize(rgb, small, Size(rgb.width() * scale, rgb.height() * scale))
            } else {
                rgb.copyTo(small)
            }
            Imgproc.cvtColor(small, hsv, Imgproc.COLOR_RGB2HSV)
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)

            // Adaptive Otsu-V threshold cleanly separates bright book paper from darker gray floors
            Core.split(hsv, hsvChannels)
            val otsuV = Imgproc.threshold(hsvChannels[2], otsuTmp, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            val vMin = otsuV.coerceIn(115.0, 168.0)

            Core.inRange(hsv, Scalar(0.0, 0.0, vMin), Scalar(180.0, 68.0, 255.0), mask)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, openKernel)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, closeKernel)

            // Separate adjacent open-book / notebook page across slanted dark spine crease
            val w = small.cols()
            val h = small.rows()
            val grayBytes = ByteArray(w * h)
            val maskBytes = ByteArray(w * h)
            gray.get(0, 0, grayBytes)
            mask.get(0, 0, maskBytes)

            val spineL = detectSlantedBookSpine(grayBytes, maskBytes, w, h, isLeftSide = true)
            val spineR = detectSlantedBookSpine(grayBytes, maskBytes, w, h, isLeftSide = false)
            var maskModified = false
            if (spineL != null) {
                for (y in 0 until h) {
                    val cut = (spineL.slope * y + spineL.intercept + 2.0).toInt().coerceIn(0, w)
                    val rowOff = y * w
                    for (x in 0 until cut) {
                        maskBytes[rowOff + x] = 0
                    }
                }
                maskModified = true
            }
            if (spineR != null) {
                for (y in 0 until h) {
                    val cut = (spineR.slope * y + spineR.intercept - 2.0).toInt().coerceIn(0, w)
                    val rowOff = y * w
                    for (x in cut until w) {
                        maskBytes[rowOff + x] = 0
                    }
                }
                maskModified = true
            }
            if (maskModified) {
                mask.put(0, 0, maskBytes)
            }

            findBestQuadInBinary(mask, w, h, stageBonus = 0.06f)
        } finally {
            hsvChannels.forEach { it.release() }
            otsuTmp.release()
            openKernel.release()
            closeKernel.release()
            mask.release()
            gray.release()
            hsv.release()
            small.release()
        }
    }

    /**
     * Detects a slanted book/notebook spine crease near the left (4%..28%) or right (72%..96%)
     * side of the frame by scanning 4 horizontal bands for a dark luminance valley flanked by
     * bright white paper on both sides, then fitting a collinear line x = slope * y + intercept
     * (with leave-one-out outlier rejection for heavy text blocks).
     */
    private fun detectSlantedBookSpine(
        grayBytes: ByteArray,
        maskBytes: ByteArray,
        w: Int,
        h: Int,
        isLeftSide: Boolean
    ): SpineLine? {
        if (w < 40 || h < 40) return null

        val bands = arrayOf(
            (h * 0.18).toInt() to (h * 0.34).toInt(),
            (h * 0.34).toInt() to (h * 0.50).toInt(),
            (h * 0.50).toInt() to (h * 0.66).toInt(),
            (h * 0.66).toInt() to (h * 0.82).toInt()
        )
        val edgeX0 = if (isLeftSide) 0 else (w * 0.95).toInt()
        val edgeX1 = if (isLeftSide) max(2, (w * 0.05).toInt()) else w
        val searchX0 = if (isLeftSide) (w * 0.04).toInt() else (w * 0.72).toInt()
        val searchX1 = if (isLeftSide) (w * 0.28).toInt() else (w * 0.96).toInt()
        if (searchX1 - searchX0 < 5) return null

        // Verify adjacent bright paper actually touches the outer border in at least 2 bands
        var edgePaperBands = 0
        for ((y0, y1) in bands) {
            val (ratio, luma) = bandEdgeStats(grayBytes, maskBytes, w, y0, y1, edgeX0, edgeX1)
            if (ratio >= 0.45 && luma >= 135.0) edgePaperBands++
        }
        if (edgePaperBands < 2) return null

        val ptsY = DoubleArray(4)
        val ptsX = DoubleArray(4)
        val drops = DoubleArray(4)
        var count = 0
        val colMean = DoubleArray(w)
        val smoothed = DoubleArray(w)

        for ((y0, y1) in bands) {
            val (ratio, _) = bandEdgeStats(grayBytes, maskBytes, w, y0, y1, edgeX0, edgeX1)
            if (ratio < 0.35) continue

            val bandRows = max(1, y1 - y0)
            for (x in 0 until w) {
                var sum = 0
                for (y in y0 until y1) {
                    sum += grayBytes[y * w + x].toInt() and 0xFF
                }
                colMean[x] = sum.toDouble() / bandRows
            }
            for (x in 0 until w) {
                val prev = colMean[max(0, x - 1)]
                val curr = colMean[x]
                val next = colMean[min(w - 1, x + 1)]
                smoothed[x] = 0.25 * prev + 0.50 * curr + 0.25 * next
            }

            var xMin = searchX0
            var vMin = smoothed[searchX0]
            for (x in searchX0 + 1 until searchX1) {
                if (smoothed[x] < vMin) {
                    vMin = smoothed[x]
                    xMin = x
                }
            }

            val lStart = max(0, xMin - (w * 0.14).toInt())
            val lEnd = max(lStart + 1, xMin - 2)
            val rStart = min(w - 1, xMin + 3)
            val rEnd = min(w, xMin + (w * 0.16).toInt())
            if (lEnd <= lStart || rEnd <= rStart) continue

            var lPeak = 0.0
            for (x in lStart until lEnd) if (smoothed[x] > lPeak) lPeak = smoothed[x]
            var rPeak = 0.0
            for (x in rStart until rEnd) if (smoothed[x] > rPeak) rPeak = smoothed[x]

            val drop = min(lPeak, rPeak) - vMin
            if (lPeak >= 140.0 && rPeak >= 140.0 && drop >= 9.5) {
                ptsY[count] = 0.5 * (y0 + y1)
                ptsX[count] = xMin.toDouble()
                drops[count] = drop
                count++
            }
        }

        if (count < 3) return null
        var maxDrop = 0.0
        for (i in 0 until count) if (drops[i] > maxDrop) maxDrop = drops[i]
        if (maxDrop < 15.0) return null

        // Try fitting all detected bands first
        fitCollinearSpine(ptsY, ptsX, count, skipIndex = -1, width = w)?.let { (line, _) ->
            return line
        }

        // If 4 bands had 1 text-block outlier, try leave-one-out 3-band subsets
        if (count == 4) {
            var bestLine: SpineLine? = null
            var bestResid = Double.MAX_VALUE
            for (skip in 0 until 4) {
                val res = fitCollinearSpine(ptsY, ptsX, count, skipIndex = skip, width = w)
                if (res != null && res.second < bestResid) {
                    bestResid = res.second
                    bestLine = res.first
                }
            }
            return bestLine
        }
        return null
    }

    private fun bandEdgeStats(
        grayBytes: ByteArray,
        maskBytes: ByteArray,
        w: Int,
        y0: Int,
        y1: Int,
        x0: Int,
        x1: Int
    ): Pair<Double, Double> {
        var maskHits = 0
        var lumaSum = 0L
        var total = 0
        for (y in y0 until y1) {
            val rowOff = y * w
            for (x in x0 until x1) {
                if ((maskBytes[rowOff + x].toInt() and 0xFF) > 0) maskHits++
                lumaSum += (grayBytes[rowOff + x].toInt() and 0xFF)
                total++
            }
        }
        if (total == 0) return 0.0 to 0.0
        return (maskHits.toDouble() / total) to (lumaSum.toDouble() / total)
    }

    private fun fitCollinearSpine(
        ptsY: DoubleArray,
        ptsX: DoubleArray,
        count: Int,
        skipIndex: Int,
        width: Int
    ): Pair<SpineLine, Double>? {
        var n = 0
        var sumY = 0.0
        var sumX = 0.0
        for (i in 0 until count) {
            if (i == skipIndex) continue
            sumY += ptsY[i]
            sumX += ptsX[i]
            n++
        }
        if (n < 3) return null
        val ym = sumY / n
        val xm = sumX / n
        var num = 0.0
        var den = 0.0
        for (i in 0 until count) {
            if (i == skipIndex) continue
            val dy = ptsY[i] - ym
            num += dy * (ptsX[i] - xm)
            den += dy * dy
        }
        if (den < 1e-3) return null
        val slope = num / den
        val intercept = xm - slope * ym
        if (abs(slope) > 0.35) return null

        var maxResid = 0.0
        for (i in 0 until count) {
            if (i == skipIndex) continue
            val resid = abs(ptsX[i] - (slope * ptsY[i] + intercept))
            if (resid > maxResid) maxResid = resid
        }
        if (maxResid > width * 0.045) return null
        return SpineLine(slope, intercept) to maxResid
    }

    private fun computeLaplacianVariance(gray: Mat): Double {
        val sample = Mat()
        val lap = Mat()
        val mean = MatOfDouble()
        val std = MatOfDouble()
        return try {
            val scale = min(1.0, 320.0 / max(gray.width(), gray.height()).toDouble())
            if (scale < 1.0) {
                Imgproc.resize(gray, sample, Size(gray.width() * scale, gray.height() * scale))
            } else {
                gray.copyTo(sample)
            }
            Imgproc.Laplacian(sample, lap, CvType.CV_64F)
            Core.meanStdDev(lap, mean, std)
            val s = std.toArray().firstOrNull() ?: 0.0
            s * s
        } finally {
            std.release()
            mean.release()
            lap.release()
            sample.release()
        }
    }

    private fun detectBestQuadFromGray(gray: Mat): Pair<DocumentQuad?, Float> {
        val targetMax = 400.0
        val scale = min(1.0, targetMax / max(gray.width(), gray.height()).toDouble())
        val small = Mat()
        val blurred = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        return try {
            if (scale < 1.0) {
                Imgproc.resize(gray, small, Size(gray.width() * scale, gray.height() * scale))
            } else {
                gray.copyTo(small)
            }
            Imgproc.GaussianBlur(small, blurred, Size(5.0, 5.0), 0.0)

            var bestQuad: DocumentQuad? = null
            var bestScore = 0f

            // Stage A: Adaptive Canny
            val canny = Mat()
            try {
                val meanVal = Core.mean(blurred).`val`[0]
                val low = max(18.0, meanVal * 0.45)
                val high = min(220.0, max(low * 2.3, meanVal * 1.15))
                Imgproc.Canny(blurred, canny, low, high)
                Imgproc.morphologyEx(canny, canny, Imgproc.MORPH_CLOSE, kernel)
                findBestQuadInBinary(canny, small.width(), small.height(), 0.0f)?.let { (q, s) ->
                    if (s > bestScore) { bestQuad = q; bestScore = s }
                }
            } finally {
                canny.release()
            }

            // Stage B: Otsu Threshold
            if (bestScore < 0.72f) {
                val otsu = Mat()
                try {
                    Imgproc.threshold(blurred, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
                    Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_CLOSE, kernel)
                    findBestQuadInBinary(otsu, small.width(), small.height(), -0.02f)?.let { (q, s) ->
                        if (s > bestScore) { bestQuad = q; bestScore = s }
                    }
                } finally {
                    otsu.release()
                }
            }

            bestQuad to bestScore
        } finally {
            kernel.release()
            blurred.release()
            small.release()
        }
    }

    private fun findBestQuadInBinary(
        binary: Mat,
        w: Int,
        h: Int,
        stageBonus: Float
    ): Pair<DocumentQuad, Float>? {
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        val imgArea = (w * h).toDouble()
        val minArea = imgArea * 0.08
        val maxArea = imgArea * 0.94 // Allow close-up notebook scans while rejecting full-frame noise

        var bestQuad: DocumentQuad? = null
        var bestScore = 0f
        val epsilons = doubleArrayOf(0.02, 0.03, 0.04, 0.055, 0.07)

        try {
            Imgproc.findContours(binary, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val sorted = contours.sortedByDescending { Imgproc.contourArea(it) }.take(10)
            for (c in sorted) {
                val area = Imgproc.contourArea(c)
                if (area < minArea || area > maxArea) continue

                val hullIdx = MatOfInt()
                val hull2f = MatOfPoint2f()
                val approx = MatOfPoint2f()
                try {
                    // Convex hull smoothly bridges over fingers/thumbs holding page corners or edges
                    Imgproc.convexHull(c, hullIdx)
                    val cPts = c.toArray()
                    val hIndices = hullIdx.toArray()
                    if (hIndices.size < 4) continue
                    val hullPts = Array(hIndices.size) { cPts[hIndices[it]] }
                    hull2f.fromArray(*hullPts)

                    val peri = Imgproc.arcLength(hull2f, true)
                    var quadPts: Array<Point>? = null
                    for (eps in epsilons) {
                        Imgproc.approxPolyDP(hull2f, approx, eps * peri, true)
                        val candidate = approx.toArray()
                        if (candidate.size == 4) {
                            quadPts = candidate
                            break
                        }
                    }
                    // Fallback to minimum-area rotated bounding box for curved book pages
                    if (quadPts == null) {
                        val rotatedRect = Imgproc.minAreaRect(hull2f)
                        val boxPts = Array(4) { Point() }
                        rotatedRect.points(boxPts)
                        quadPts = boxPts
                    }

                    val normPts = quadPts.map {
                        NormalizedPoint(
                            (it.x / w.toDouble()).toFloat().coerceIn(0f, 1f),
                            (it.y / h.toDouble()).toFloat().coerceIn(0f, 1f)
                        )
                    }
                    val areaRatio = (area / imgArea).toFloat()
                    val borderTouchCount = normPts.count { p ->
                        p.x <= 0.02f || p.x >= 0.98f || p.y <= 0.02f || p.y >= 0.98f
                    }
                    // Reject full-screen or low-contrast background bleed hugging the frame
                    if (borderTouchCount >= 4 || (borderTouchCount >= 3 && areaRatio > 0.72f)) continue

                    val ordered = orderCorners(normPts)
                    val angleScore = scoreCornerAngles(ordered)
                    if (angleScore <= 0f) continue
                    val areaScore = when {
                        areaRatio in 0.16f..0.86f -> 1.0f
                        else -> 0.72f
                    }
                    val score = (0.55f * angleScore + 0.45f * areaScore + stageBonus).coerceIn(0f, 1f)
                    if (score > bestScore) {
                        bestScore = score
                        bestQuad = ordered
                    }
                } finally {
                    approx.release()
                    hull2f.release()
                    hullIdx.release()
                }
            }
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
        }

        return bestQuad?.let { it to bestScore }
    }

    private fun orderCorners(pts: List<NormalizedPoint>): DocumentQuad {
        val sortedBySum = pts.sortedBy { it.x + it.y }
        val sortedByDiff = pts.sortedBy { it.y - it.x }
        return DocumentQuad(
            topLeft = sortedBySum.first(),
            bottomRight = sortedBySum.last(),
            topRight = sortedByDiff.first(),
            bottomLeft = sortedByDiff.last()
        )
    }

    private fun scoreCornerAngles(q: DocumentQuad): Float {
        val pts = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
        var maxDeviation = 0.0
        for (i in 0 until 4) {
            val prev = pts[(i + 3) % 4]
            val curr = pts[i]
            val next = pts[(i + 1) % 4]
            val v1x = prev.x - curr.x
            val v1y = prev.y - curr.y
            val v2x = next.x - curr.x
            val v2y = next.y - curr.y
            val len1 = hypot(v1x.toDouble(), v1y.toDouble())
            val len2 = hypot(v2x.toDouble(), v2y.toDouble())
            if (len1 < 0.05 || len2 < 0.05) return 0f
            val cos = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1.0, 1.0)
            val deg = Math.toDegrees(acos(cos))
            if (deg < 45.0 || deg > 135.0) return 0f
            maxDeviation = max(maxDeviation, abs(deg - 90.0))
        }
        return (1.0 - maxDeviation / 50.0).toFloat().coerceIn(0.15f, 1.0f)
    }
}
