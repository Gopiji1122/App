package com.example.vision

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * High-accuracy on-device real-time quadrilateral document edge detector.
 *
 * Uses a dual-cue pipeline so documents, tilted books, rough notebooks, and colored pages
 * are detected accurately across both dark and light backgrounds:
 *  - Cue A: Border-calibrated foreground segmentation (luminance + chroma distance from desk surface)
 *  - Cue B: Sobel gradient magnitude + adaptive edge thresholding + morphological closing
 * Both candidate regions extract their exact outer convex hull and apply minimum-area-loss
 * polygon reduction to 4 corners followed by geometric confidence scoring.
 */
object QuadEdgeDetector {

    private const val ANALYSIS_MAX_DIM = 220

    /**
     * Detects document quadrilateral boundaries directly from a Bitmap (captured photo, gallery image, or test image).
     */
    fun detectFromBitmap(bitmap: Bitmap): QuadDetectionResult {
        val srcW = bitmap.width
        val srcH = bitmap.height
        if (srcW < 16 || srcH < 16) {
            return fallbackResult()
        }
        val scale = ANALYSIS_MAX_DIM.toFloat() / max(srcW, srcH).toFloat()
        val w = (srcW * scale).roundToInt().coerceAtLeast(32)
        val h = (srcH * scale).roundToInt().coerceAtLeast(32)

        val scaled = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }

        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        val luma = IntArray(w * h)
        val rArr = IntArray(w * h)
        val gArr = IntArray(w * h)
        val bArr = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            rArr[i] = r
            gArr[i] = g
            bArr[i] = b
            luma[i] = (77 * r + 150 * g + 29 * b) shr 8
        }

        return detectFromPlanes(
            luma = luma,
            rArr = rArr,
            gArr = gArr,
            bArr = bArr,
            width = w,
            height = h,
            originalWidth = srcW,
            originalHeight = srcH
        )
    }

    /**
     * Ultra-fast real-time detector operating directly on CameraX Y-plane luminance bytes
     * with zero full-frame RGB conversion overhead.
     */
    fun detectFromYPlane(
        yBytes: ByteArray,
        rowStride: Int,
        pixelStride: Int,
        frameWidth: Int,
        frameHeight: Int,
        rotationDegrees: Int
    ): QuadDetectionResult {
        if (frameWidth < 32 || frameHeight < 32) return fallbackResult()

        val rotatedW = if (rotationDegrees == 90 || rotationDegrees == 270) frameHeight else frameWidth
        val rotatedH = if (rotationDegrees == 90 || rotationDegrees == 270) frameWidth else frameHeight

        val scale = ANALYSIS_MAX_DIM.toFloat() / max(rotatedW, rotatedH).toFloat()
        val w = (rotatedW * scale).roundToInt().coerceAtLeast(32)
        val h = (rotatedH * scale).roundToInt().coerceAtLeast(32)
        val luma = IntArray(w * h)

        for (dy in 0 until h) {
            val normY = (dy + 0.5f) / h
            for (dx in 0 until w) {
                val normX = (dx + 0.5f) / w
                // Map upright normalized coordinates back to raw sensor buffer coordinates
                val (sxNorm, syNorm) = when (rotationDegrees) {
                    90 -> normY to (1f - normX)
                    180 -> (1f - normX) to (1f - normY)
                    270 -> (1f - normY) to normX
                    else -> normX to normY
                }
                val sx = (sxNorm * frameWidth).toInt().coerceIn(0, frameWidth - 1)
                val sy = (syNorm * frameHeight).toInt().coerceIn(0, frameHeight - 1)
                val idx = sy * rowStride + sx * pixelStride
                luma[dy * w + dx] = if (idx in yBytes.indices) (yBytes[idx].toInt() and 0xFF) else 0
            }
        }

        return detectFromPlanes(
            luma = luma,
            rArr = null,
            gArr = null,
            bArr = null,
            width = w,
            height = h,
            originalWidth = rotatedW,
            originalHeight = rotatedH
        )
    }

    private fun detectFromPlanes(
        luma: IntArray,
        rArr: IntArray?,
        gArr: IntArray?,
        bArr: IntArray?,
        width: Int,
        height: Int,
        originalWidth: Int,
        originalHeight: Int
    ): QuadDetectionResult {
        val smoothed = gaussianBlur3x3(luma, width, height)
        val candidates = mutableListOf<Pair<DocumentQuad, Float>>()

        // Cue A: Border-calibrated foreground segmentation (excels on white, rough, and colored paper on desks)
        val fgMask = buildForegroundMask(smoothed, rArr, gArr, bArr, width, height)
        extractQuadFromBinaryMask(fgMask, width, height, smoothed)?.let { candidates.add(it) }

        // Cue A2: Otsu luminance segmentation (bright paper over dark background)
        val otsuMask = buildOtsuMask(smoothed, width, height)
        extractQuadFromBinaryMask(otsuMask, width, height, smoothed)?.let { candidates.add(it) }

        // Cue B: Sobel gradient contour detection (excels on low-contrast or same-tone surfaces)
        val edgeMask = buildSobelEdgeMask(smoothed, width, height)
        extractQuadFromEdgeMask(edgeMask, width, height, smoothed)?.let { candidates.add(it) }

        val best = candidates.maxByOrNull { it.second }
        if (best != null && best.second >= 0.42f) {
            val ordered = best.first.ordered().clamped()
            val aspect = ordered.estimatedAspectRatio(originalWidth, originalHeight)
            return QuadDetectionResult(
                quad = ordered,
                confidence = best.second.coerceIn(0f, 1f),
                detectedPageSize = PageSizePreset.inferFromAspect(aspect),
                foundDocument = true
            )
        }
        return fallbackResult()
    }

    private fun fallbackResult(): QuadDetectionResult = QuadDetectionResult(
        quad = DocumentQuad.defaultCentered(),
        confidence = 0f,
        detectedPageSize = PageSizePreset.AUTO,
        foundDocument = false
    )

    private fun gaussianBlur3x3(src: IntArray, w: Int, h: Int): IntArray {
        val dst = IntArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - 1)
            val y2 = min(h - 1, y + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - 1)
                val x2 = min(w - 1, x + 1)
                val sum =
                    src[y0 * w + x0] + 2 * src[y0 * w + x] + src[y0 * w + x2] +
                        2 * src[y * w + x0] + 4 * src[y * w + x] + 2 * src[y * w + x2] +
                        src[y2 * w + x0] + 2 * src[y2 * w + x] + src[y2 * w + x2]
                dst[y * w + x] = sum shr 4
            }
        }
        return dst
    }

    /**
     * Samples the outer perimeter strip to estimate the desk/table surface color & brightness,
     * then marks interior pixels that significantly differ from the desk surface.
     */
    private fun buildForegroundMask(
        luma: IntArray,
        rArr: IntArray?,
        gArr: IntArray?,
        bArr: IntArray?,
        w: Int,
        h: Int
    ): BooleanArray {
        val marginX = max(2, (w * 0.035f).toInt())
        val marginY = max(2, (h * 0.035f).toInt())

        val borderLuma = ArrayList<Int>(w * 4 + h * 4)
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0

        for (y in 0 until h) {
            for (x in 0 until w) {
                if (x < marginX || x >= w - marginX || y < marginY || y >= h - marginY) {
                    val idx = y * w + x
                    borderLuma.add(luma[idx])
                    if (rArr != null && gArr != null && bArr != null) {
                        sumR += rArr[idx]
                        sumG += gArr[idx]
                        sumB += bArr[idx]
                    }
                    count++
                }
            }
        }
        if (count == 0) return BooleanArray(w * h)
        borderLuma.sort()
        val bgLuma = borderLuma[borderLuma.size / 2]
        val bgSpread = (borderLuma[(borderLuma.size * 0.85f).toInt().coerceAtMost(borderLuma.lastIndex)] -
            borderLuma[(borderLuma.size * 0.15f).toInt()]).coerceAtLeast(10)
        val bgR = (sumR / count).toInt()
        val bgG = (sumG / count).toInt()
        val bgB = (sumB / count).toInt()

        val lumaThreshold = max(24, (bgSpread * 1.15f).toInt()).coerceAtMost(62)
        val chromaThreshold = max(32, (bgSpread * 1.35f).toInt()).coerceAtMost(78)

        val raw = BooleanArray(w * h)
        for (i in luma.indices) {
            val dl = abs(luma[i] - bgLuma)
            val isFg = if (rArr != null && gArr != null && bArr != null) {
                val dc = maxOf(abs(rArr[i] - bgR), abs(gArr[i] - bgG), abs(bArr[i] - bgB))
                dl > lumaThreshold || dc > chromaThreshold
            } else {
                dl > lumaThreshold
            }
            raw[i] = isFg
        }

        // Morphological close (dilate then erode) to fill text holes inside the sheet
        return erode3x3(dilate3x3(raw, w, h), w, h)
    }

    private fun buildOtsuMask(luma: IntArray, w: Int, h: Int): BooleanArray {
        val hist = IntArray(256)
        for (v in luma) hist[v.coerceIn(0, 255)]++
        val total = luma.size.toFloat()
        var sumAll = 0f
        for (t in 0..255) sumAll += t * hist[t]

        var sumB = 0f
        var wB = 0f
        var maxVar = -1f
        var bestT = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0f) continue
            val wF = total - wB
            if (wF == 0f) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > maxVar) {
                maxVar = between
                bestT = t
            }
        }

        // Determine if paper is brighter than border
        var borderAbove = 0
        var borderTotal = 0
        for (x in 0 until w) {
            if (luma[x] > bestT) borderAbove++
            if (luma[(h - 1) * w + x] > bestT) borderAbove++
            borderTotal += 2
        }
        val invert = borderAbove > borderTotal * 0.65f
        val mask = BooleanArray(w * h)
        for (i in luma.indices) {
            val above = luma[i] > bestT
            mask[i] = if (invert) !above else above
        }
        return erode3x3(dilate3x3(mask, w, h), w, h)
    }

    private fun buildSobelEdgeMask(luma: IntArray, w: Int, h: Int): BooleanArray {
        val mag = IntArray(w * h)
        val hist = IntArray(256)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -luma[(y - 1) * w + (x - 1)] + luma[(y - 1) * w + (x + 1)] -
                    2 * luma[y * w + (x - 1)] + 2 * luma[y * w + (x + 1)] -
                    luma[(y + 1) * w + (x - 1)] + luma[(y + 1) * w + (x + 1)]
                val gy = -luma[(y - 1) * w + (x - 1)] - 2 * luma[(y - 1) * w + x] - luma[(y - 1) * w + (x + 1)] +
                    luma[(y + 1) * w + (x - 1)] + 2 * luma[(y + 1) * w + x] + luma[(y + 1) * w + (x + 1)]
                val m = min(255, (abs(gx) + abs(gy)) shr 2)
                mag[y * w + x] = m
                hist[m]++
            }
        }

        // Top 10% strongest gradient pixels
        val targetCount = (w * h * 0.10f).toInt()
        var acc = 0
        var threshold = 28
        for (v in 255 downTo 14) {
            acc += hist[v]
            if (acc >= targetCount) {
                threshold = max(18, v)
                break
            }
        }

        val edges = BooleanArray(w * h)
        for (i in mag.indices) {
            edges[i] = mag[i] >= threshold
        }
        return dilate3x3(edges, w, h)
    }

    private fun dilate3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val dst = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                if (src[row + x] || src[row + x - 1] || src[row + x + 1] ||
                    src[row - w + x] || src[row + w + x] ||
                    src[row - w + x - 1] || src[row - w + x + 1] ||
                    src[row + w + x - 1] || src[row + w + x + 1]
                ) {
                    dst[row + x] = true
                }
            }
        }
        return dst
    }

    private fun erode3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val dst = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                if (src[row + x] && src[row + x - 1] && src[row + x + 1] &&
                    src[row - w + x] && src[row + w + x]
                ) {
                    dst[row + x] = true
                }
            }
        }
        return dst
    }

    /**
     * Finds the largest interior connected foreground component, computes its convex hull,
     * simplifies the hull to the optimal 4 corners, and scores geometric quality.
     */
    private fun extractQuadFromBinaryMask(
        mask: BooleanArray,
        w: Int,
        h: Int,
        luma: IntArray
    ): Pair<DocumentQuad, Float>? {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var bestBoundary: List<Pair<Int, Int>>? = null
        var bestCount = 0
        val minAreaPx = (w * h * 0.08f).toInt()
        val maxAreaPx = (w * h * 0.95f).toInt()

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val start = y * w + x
                if (!mask[start] || visited[start]) continue

                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true
                val boundary = ArrayList<Pair<Int, Int>>()
                var borderTouchCount = 0

                while (head < tail) {
                    val idx = queue[head++]
                    val cx = idx % w
                    val cy = idx / w
                    if (cx <= 1 || cx >= w - 2 || cy <= 1 || cy >= h - 2) {
                        borderTouchCount++
                    }
                    var isBoundary = false
                    val nbs = intArrayOf(
                        if (cx > 0) idx - 1 else -1,
                        if (cx < w - 1) idx + 1 else -1,
                        if (cy > 0) idx - w else -1,
                        if (cy < h - 1) idx + w else -1
                    )
                    for (nb in nbs) {
                        if (nb == -1 || !mask[nb]) {
                            isBoundary = true
                        } else if (!visited[nb]) {
                            visited[nb] = true
                            queue[tail++] = nb
                        }
                    }
                    if (isBoundary) {
                        boundary.add(cx to cy)
                    }
                }

                // Reject background-connected flood blobs covering almost the whole frame perimeter
                val perimeterPx = 2 * (w + h)
                if (tail in minAreaPx..maxAreaPx &&
                    borderTouchCount < perimeterPx * 0.72f &&
                    tail > bestCount
                ) {
                    bestCount = tail
                    bestBoundary = boundary
                }
            }
        }

        val boundaryPts = bestBoundary ?: return null
        return fitAndScoreQuad(boundaryPts, bestCount.toFloat(), w, h, luma)
    }

    private fun extractQuadFromEdgeMask(
        edgeMask: BooleanArray,
        w: Int,
        h: Int,
        luma: IntArray
    ): Pair<DocumentQuad, Float>? {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var bestComponent: List<Pair<Int, Int>>? = null
        var bestSpanArea = 0f

        for (y in 2 until h - 2) {
            for (x in 2 until w - 2) {
                val start = y * w + x
                if (!edgeMask[start] || visited[start]) continue
                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                val pts = ArrayList<Pair<Int, Int>>()

                while (head < tail) {
                    val idx = queue[head++]
                    val cx = idx % w
                    val cy = idx / w
                    pts.add(cx to cy)
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    for (dy in -1..1) {
                        val ny = cy + dy
                        if (ny !in 1 until h - 1) continue
                        for (dx in -1..1) {
                            val nx = cx + dx
                            if (nx !in 1 until w - 1) continue
                            val nb = ny * w + nx
                            if (edgeMask[nb] && !visited[nb]) {
                                visited[nb] = true
                                queue[tail++] = nb
                            }
                        }
                    }
                }

                val bboxArea = (maxX - minX) * (maxY - minY).toFloat()
                if (pts.size >= 40 && bboxArea > w * h * 0.12f && bboxArea < w * h * 0.96f && bboxArea > bestSpanArea) {
                    bestSpanArea = bboxArea
                    bestComponent = pts
                }
            }
        }

        val pts = bestComponent ?: return null
        return fitAndScoreQuad(pts, null, w, h, luma)
    }

    private fun fitAndScoreQuad(
        points: List<Pair<Int, Int>>,
        filledPixelArea: Float?,
        w: Int,
        h: Int,
        luma: IntArray
    ): Pair<DocumentQuad, Float>? {
        val hull = convexHull(points)
        if (hull.size < 4) return null

        val quadPts = reduceHullToQuad(hull) ?: return null
        val normPts = quadPts.map { (px, py) ->
            NormalizedPoint(px / w.toFloat(), py / h.toFloat())
        }
        val quad = DocumentQuad.fromUnorderedPoints(normPts)

        val area = quad.area()
        if (area < 0.08f || area > 0.96f || !quad.isConvex()) return null

        val imageAspect = w.toFloat() / h.toFloat()
        val (minAngle, maxAngle) = quad.interiorAngleRangeDegrees(imageAspect)
        if (minAngle < 40f || maxAngle > 142f) return null

        // Rectangularity / hull fit quality
        val hullAreaPx = polygonAreaPx(hull)
        val quadAreaPx = area * w * h
        val fitRatio = if (hullAreaPx > 1f) {
            min(quadAreaPx, hullAreaPx) / max(quadAreaPx, hullAreaPx)
        } else 0f

        val solidity = if (filledPixelArea != null && quadAreaPx > 1f) {
            (filledPixelArea / quadAreaPx).coerceIn(0f, 1.15f).let {
                if (it > 1f) 2f - it else it
            }
        } else {
            fitRatio
        }

        // Measure average contrast jump across the 4 quadrilateral borders
        val edgeContrast = measureQuadBorderContrast(quad, luma, w, h)

        val angleScore = (1f - (abs(90f - minAngle) + abs(maxAngle - 90f)) / 130f).coerceIn(0f, 1f)
        val areaScore = when {
            area in 0.18f..0.88f -> 1f
            area < 0.18f -> (area / 0.18f).coerceIn(0f, 1f)
            else -> ((0.96f - area) / 0.08f).coerceIn(0f, 1f)
        }
        val contrastScore = (edgeContrast / 45f).coerceIn(0f, 1f)

        val confidence = (
            fitRatio * 0.30f +
                solidity * 0.25f +
                contrastScore * 0.25f +
                angleScore * 0.12f +
                areaScore * 0.08f
            ).coerceIn(0f, 1f)

        return quad to confidence
    }

    /**
     * Andrew's Monotone Chain convex hull in O(N log N).
     */
    private fun convexHull(points: List<Pair<Int, Int>>): List<Pair<Float, Float>> {
        val sorted = points.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        if (sorted.size < 3) return sorted.map { it.first.toFloat() to it.second.toFloat() }

        fun cross(o: Pair<Int, Int>, a: Pair<Int, Int>, b: Pair<Int, Int>): Long =
            (a.first - o.first).toLong() * (b.second - o.second) -
                (a.second - o.second).toLong() * (b.first - o.first)

        val lower = ArrayList<Pair<Int, Int>>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0L) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }

        val upper = ArrayList<Pair<Int, Int>>()
        for (i in sorted.lastIndex downTo 0) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0L) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }

        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        return (lower + upper).map { it.first.toFloat() to it.second.toFloat() }
    }

    /**
     * Iteratively simplifies a convex hull down to 4 vertices by removing the vertex
     * whose removal loses the minimum triangle area (Visvalingam-Whyatt convex reduction).
     * This recovers exact tilted document corners with sub-pixel geometric stability.
     */
    private fun reduceHullToQuad(hull: List<Pair<Float, Float>>): List<Pair<Float, Float>>? {
        if (hull.size < 4) return null
        val poly = hull.toMutableList()
        while (poly.size > 4) {
            var minIdx = 0
            var minTriArea = Float.MAX_VALUE
            val n = poly.size
            for (i in 0 until n) {
                val prev = poly[(i - 1 + n) % n]
                val curr = poly[i]
                val next = poly[(i + 1) % n]
                val triArea = abs(
                    (prev.first * (curr.second - next.second) +
                        curr.first * (next.second - prev.second) +
                        next.first * (prev.second - curr.second)) * 0.5f
                )
                if (triArea < minTriArea) {
                    minTriArea = triArea
                    minIdx = i
                }
            }
            poly.removeAt(minIdx)
        }
        return poly
    }

    private fun polygonAreaPx(poly: List<Pair<Float, Float>>): Float {
        var sum = 0f
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            sum += a.first * b.second - b.first * a.second
        }
        return abs(sum) * 0.5f
    }

    /**
     * Samples pixels just inside vs just outside each of the 4 quadrilateral edges
     * to verify a real physical document boundary.
     */
    private fun measureQuadBorderContrast(
        quad: DocumentQuad,
        luma: IntArray,
        w: Int,
        h: Int
    ): Float {
        val pts = quad.asList().map { (it.x * w) to (it.y * h) }
        val cx = pts.sumOf { it.first.toDouble() }.toFloat() / 4f
        val cy = pts.sumOf { it.second.toDouble() }.toFloat() / 4f

        var totalDiff = 0f
        var samples = 0
        val offset = max(3f, min(w, h) * 0.03f)

        for (edge in 0 until 4) {
            val a = pts[edge]
            val b = pts[(edge + 1) % 4]
            val ex = b.first - a.first
            val ey = b.second - a.second
            val len = hypot(ex, ey).coerceAtLeast(1f)
            // Normal pointing inward toward centroid
            var nx = -ey / len
            var ny = ex / len
            val midX = (a.first + b.first) * 0.5f
            val midY = (a.second + b.second) * 0.5f
            if (nx * (cx - midX) + ny * (cy - midY) < 0f) {
                nx = -nx
                ny = -ny
            }

            for (s in 1..6) {
                val t = s / 7f
                val px = a.first + ex * t
                val py = a.second + ey * t
                val ix = (px + nx * offset).roundToInt().coerceIn(0, w - 1)
                val iy = (py + ny * offset).roundToInt().coerceIn(0, h - 1)
                val ox = (px - nx * offset).roundToInt().coerceIn(0, w - 1)
                val oy = (py - ny * offset).roundToInt().coerceIn(0, h - 1)
                totalDiff += abs(luma[iy * w + ix] - luma[oy * w + ox])
                samples++
            }
        }
        return if (samples > 0) totalDiff / samples else 0f
    }
}

/**
 * Temporal stabilizer for live CameraX viewfinder tracking and auto-capture lock countdown.
 */
class QuadTemporalSmoother(
    private val smoothingAlpha: Float = 0.32f,
    private val stableDeltaThreshold: Float = 0.022f,
    private val framesToLock: Int = 10
) {
    private var smoothedQuad: DocumentQuad? = null
    private var stableFrames: Int = 0
    private var missedFrames: Int = 0

    data class StabilizedState(
        val quad: DocumentQuad?,
        val confidence: Float,
        val stabilityProgress: Float,
        val isReadyForAutoCapture: Boolean,
        val detectedPageSize: PageSizePreset
    )

    fun update(result: QuadDetectionResult): StabilizedState {
        if (!result.foundDocument || result.confidence < 0.45f) {
            missedFrames++
            stableFrames = 0
            if (missedFrames > 5) {
                smoothedQuad = null
            }
            return StabilizedState(
                quad = smoothedQuad,
                confidence = if (smoothedQuad != null) 0.3f else 0f,
                stabilityProgress = 0f,
                isReadyForAutoCapture = false,
                detectedPageSize = result.detectedPageSize
            )
        }

        missedFrames = 0
        val prev = smoothedQuad
        val next = if (prev == null) {
            result.quad
        } else {
            val delta = prev.maxCornerDelta(result.quad)
            // Snap faster on large scene movements, smooth gently on micro-jitter
            val adaptiveAlpha = if (delta > 0.14f) 0.65f else smoothingAlpha
            prev.lerp(result.quad, adaptiveAlpha)
        }

        val motion = prev?.maxCornerDelta(next) ?: 1f
        if (motion <= stableDeltaThreshold && result.confidence >= 0.52f) {
            stableFrames = (stableFrames + 1).coerceAtMost(framesToLock)
        } else {
            stableFrames = (stableFrames - 2).coerceAtLeast(0)
        }

        smoothedQuad = next
        val progress = stableFrames.toFloat() / framesToLock.toFloat()
        return StabilizedState(
            quad = next,
            confidence = result.confidence,
            stabilityProgress = progress,
            isReadyForAutoCapture = stableFrames >= framesToLock,
            detectedPageSize = result.detectedPageSize
        )
    }

    fun resetLock() {
        stableFrames = 0
    }
}
