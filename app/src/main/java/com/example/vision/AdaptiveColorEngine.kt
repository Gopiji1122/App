package com.example.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Adaptive Auto-Coloring, Paper Profile Classification, Shadow Cleanup, and Smart Smudge Eraser Engine.
 *
 * Specifically trained and calibrated for three distinct real-world paper categories:
 * 1. WHITE_PAPER: Pure bright white illumination normalization with razor-sharp ink edges.
 * 2. ROUGH_NOTEBOOK: Neutralizes yellow/gray recycled paper cast and grain while rescuing faint pencil/pen strokes.
 * 3. COLORED_PAGE: Normalizes uneven lighting and shadows strictly relative to the sheet's authentic paper hue
 *    so colored forms, legal pads, and tinted pages keep true colors while text stays ultra-crisp.
 */
object AdaptiveColorEngine {

    data class EnhancementOutput(
        val bitmap: Bitmap,
        val detectedProfile: PaperProfile
    )

    /**
     * Classifies whether the scanned sheet is clean white paper, rough/ruled notebook copy,
     * or a distinctly colored/tinted page by analyzing the ink-free upper-luminance background quartile.
     */
    fun classifyPaperProfile(bitmap: Bitmap): PaperProfile {
        val w = bitmap.width
        val h = bitmap.height
        val stepX = max(1, w / 64)
        val stepY = max(1, h / 64)

        val lumaSamples = ArrayList<Int>(4096)
        val rSamples = ArrayList<Int>(4096)
        val gSamples = ArrayList<Int>(4096)
        val bSamples = ArrayList<Int>(4096)

        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                val c = bitmap.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                lumaSamples.add((77 * r + 150 * g + 29 * b) shr 8)
                rSamples.add(r)
                gSamples.add(g)
                bSamples.add(b)
            }
        }
        if (lumaSamples.isEmpty()) return PaperProfile.WHITE_PAPER

        val sortedLuma = lumaSamples.sorted()
        val p65 = sortedLuma[(sortedLuma.size * 0.65f).toInt().coerceAtMost(sortedLuma.lastIndex)]
        val p92 = sortedLuma[(sortedLuma.size * 0.92f).toInt().coerceAtMost(sortedLuma.lastIndex)]

        val bgSats = ArrayList<Float>()
        val bgHues = ArrayList<Float>()
        val bgLumas = ArrayList<Int>()
        val hsv = FloatArray(3)

        for (i in lumaSamples.indices) {
            val l = lumaSamples[i]
            if (l in p65..p92) {
                bgLumas.add(l)
                Color.RGBToHSV(rSamples[i], gSamples[i], bSamples[i], hsv)
                bgSats.add(hsv[1])
                bgHues.add(hsv[0])
            }
        }
        if (bgSats.isEmpty()) return PaperProfile.WHITE_PAPER

        bgSats.sort()
        bgHues.sort()
        bgLumas.sort()
        val medSat = bgSats[bgSats.size / 2]
        val medHue = bgHues[bgHues.size / 2]
        val medLuma = bgLumas[bgLumas.size / 2]

        // Measure local background grain/roughness on interior patches
        var diffSum = 0f
        var diffCount = 0
        for (y in stepY until h - stepY step stepY * 2) {
            for (x in stepX until w - stepX step stepX * 2) {
                val c1 = bitmap.getPixel(x, y)
                val c2 = bitmap.getPixel(min(w - 1, x + 2), y)
                val l1 = (77 * Color.red(c1) + 150 * Color.green(c1) + 29 * Color.blue(c1)) shr 8
                val l2 = (77 * Color.red(c2) + 150 * Color.green(c2) + 29 * Color.blue(c2)) shr 8
                if (l1 >= p65 && l2 >= p65) {
                    diffSum += abs(l1 - l2)
                    diffCount++
                }
            }
        }
        val roughness = if (diffCount > 0) diffSum / diffCount else 0f

        // Distinctly tinted/colored paper (blue, pink, green, vivid yellow, lavender, peach)
        val isWarmRecycledTone = medHue in 24f..58f && medSat < 0.21f && medLuma < 228
        return when {
            medSat >= 0.16f && !isWarmRecycledTone -> PaperProfile.COLORED_PAGE
            isWarmRecycledTone || medLuma < 206 || roughness > 7.2f -> PaperProfile.ROUGH_NOTEBOOK
            else -> PaperProfile.WHITE_PAPER
        }
    }

    /**
     * Runs the complete enhancement pipeline: paper profiling -> filter + shadow cleanup ->
     * fine-tune adjustments + sharpness -> manual smart smudge eraser strokes.
     */
    fun enhancePage(
        croppedBitmap: Bitmap,
        filterMode: ColorFilterMode,
        adjustments: PageAdjustments = PageAdjustments(),
        cleanupStrokes: List<CleanupStroke> = emptyList()
    ): EnhancementOutput {
        val profile = classifyPaperProfile(croppedBitmap)
        val effectiveFilter = if (filterMode == ColorFilterMode.AUTO_COLOR) {
            when (profile) {
                PaperProfile.WHITE_PAPER -> ColorFilterMode.CLEAN_WHITE
                PaperProfile.ROUGH_NOTEBOOK -> ColorFilterMode.ROUGH_COPY
                PaperProfile.COLORED_PAGE -> ColorFilterMode.COLORED_PAGE
            }
        } else {
            filterMode
        }

        val w = croppedBitmap.width
        val h = croppedBitmap.height
        val pixels = IntArray(w * h)
        croppedBitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val shadowStrength = adjustments.shadowCleanup.coerceIn(0f, 1f)
        val processed = when (effectiveFilter) {
            ColorFilterMode.ORIGINAL -> pixels.copyOf()
            ColorFilterMode.CLEAN_WHITE -> applyWhitePaperEnhancement(pixels, w, h, shadowStrength)
            ColorFilterMode.ROUGH_COPY -> applyRoughCopyEnhancement(pixels, w, h, shadowStrength)
            ColorFilterMode.COLORED_PAGE -> applyColoredPageEnhancement(pixels, w, h, shadowStrength)
            ColorFilterMode.CRISP_BW -> applyCrispBwEnhancement(pixels, w, h, shadowStrength)
            ColorFilterMode.WHITEBOARD -> applyWhiteboardEnhancement(pixels, w, h, shadowStrength)
            ColorFilterMode.AUTO_COLOR -> applyWhitePaperEnhancement(pixels, w, h, shadowStrength)
        }

        if (abs(adjustments.brightness) > 0.005f || abs(adjustments.contrast) > 0.005f) {
            applyBrightnessContrast(processed, adjustments.brightness, adjustments.contrast)
        }

        val sharpAmount = if (effectiveFilter == ColorFilterMode.ORIGINAL) {
            0f
        } else {
            adjustments.sharpness.coerceIn(0f, 1f)
        }
        val finalPixels = if (sharpAmount > 0.04f) {
            applyUnsharpMask(processed, w, h, sharpAmount)
        } else {
            processed
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(finalPixels, 0, w, 0, 0, w, h)

        if (cleanupStrokes.isNotEmpty()) {
            applyCleanupStrokes(outBitmap, cleanupStrokes)
        }

        return EnhancementOutput(
            bitmap = outBitmap,
            detectedProfile = profile
        )
    }

    /**
     * Estimates a smooth, ink-free local background illumination map (R, G, B channels) on a
     * coarse grid using the 88th-percentile pixel in each local cell (morphological background),
     * then smoothes the grid so shadows & lamps are captured cleanly without text halos.
     */
    private class BackgroundField(
        val gridW: Int,
        val gridH: Int,
        val rGrid: FloatArray,
        val gGrid: FloatArray,
        val bGrid: FloatArray,
        val medianR: Float,
        val medianG: Float,
        val medianB: Float
    ) {
        fun sampleAt(x: Int, y: Int, imgW: Int, imgH: Int, outRgb: FloatArray) {
            val gx = (x.toFloat() / imgW) * (gridW - 1)
            val gy = (y.toFloat() / imgH) * (gridH - 1)
            val x0 = gx.toInt().coerceIn(0, gridW - 1)
            val y0 = gy.toInt().coerceIn(0, gridH - 1)
            val x1 = (x0 + 1).coerceAtMost(gridW - 1)
            val y1 = (y0 + 1).coerceAtMost(gridH - 1)
            val fx = gx - x0
            val fy = gy - y0

            val i00 = y0 * gridW + x0
            val i10 = y0 * gridW + x1
            val i01 = y1 * gridW + x0
            val i11 = y1 * gridW + x1

            val w00 = (1f - fx) * (1f - fy)
            val w10 = fx * (1f - fy)
            val w01 = (1f - fx) * fy
            val w11 = fx * fy

            outRgb[0] = rGrid[i00] * w00 + rGrid[i10] * w10 + rGrid[i01] * w01 + rGrid[i11] * w11
            outRgb[1] = gGrid[i00] * w00 + gGrid[i10] * w10 + gGrid[i01] * w01 + gGrid[i11] * w11
            outRgb[2] = bGrid[i00] * w00 + bGrid[i10] * w10 + bGrid[i01] * w01 + bGrid[i11] * w11
        }
    }

    private fun estimateBackgroundField(pixels: IntArray, w: Int, h: Int): BackgroundField {
        val gridW = 24
        val gridH = 32
        val rGrid = FloatArray(gridW * gridH)
        val gGrid = FloatArray(gridW * gridH)
        val bGrid = FloatArray(gridW * gridH)

        val cellW = max(1f, w.toFloat() / gridW)
        val cellH = max(1f, h.toFloat() / gridH)

        val sampleLuma = IntArray(64)
        val sampleRgb = IntArray(64)

        for (gy in 0 until gridH) {
            val yStart = (gy * cellH).toInt().coerceIn(0, h - 1)
            val yEnd = ((gy + 1) * cellH).toInt().coerceIn(yStart + 1, h)
            val yStep = max(1, (yEnd - yStart) / 6)

            for (gx in 0 until gridW) {
                val xStart = (gx * cellW).toInt().coerceIn(0, w - 1)
                val xEnd = ((gx + 1) * cellW).toInt().coerceIn(xStart + 1, w)
                val xStep = max(1, (xEnd - xStart) / 6)

                var count = 0
                var y = yStart
                while (y < yEnd && count < 64) {
                    var x = xStart
                    while (x < xEnd && count < 64) {
                        val c = pixels[y * w + x]
                        val r = Color.red(c)
                        val g = Color.green(c)
                        val b = Color.blue(c)
                        sampleLuma[count] = (77 * r + 150 * g + 29 * b) shr 8
                        sampleRgb[count] = c
                        count++
                        x += xStep
                    }
                    y += yStep
                }

                // Pick upper-luminance 85th-percentile representative (pure paper, ignoring ink)
                if (count > 0) {
                    val indices = (0 until count).sortedBy { sampleLuma[it] }
                    val pIdx = indices[(count * 0.85f).toInt().coerceAtMost(count - 1)]
                    val c = sampleRgb[pIdx]
                    val idx = gy * gridW + gx
                    rGrid[idx] = Color.red(c).toFloat().coerceAtLeast(28f)
                    gGrid[idx] = Color.green(c).toFloat().coerceAtLeast(28f)
                    bGrid[idx] = Color.blue(c).toFloat().coerceAtLeast(28f)
                }
            }
        }

        // Smooth grid twice so lighting field transitions naturally without block seams
        repeat(2) {
            smoothGrid3x3(rGrid, gridW, gridH)
            smoothGrid3x3(gGrid, gridW, gridH)
            smoothGrid3x3(bGrid, gridW, gridH)
        }

        val medR = rGrid.sorted()[rGrid.size / 2]
        val medG = gGrid.sorted()[gGrid.size / 2]
        val medB = bGrid.sorted()[bGrid.size / 2]

        return BackgroundField(gridW, gridH, rGrid, gGrid, bGrid, medR, medG, medB)
    }

    private fun smoothGrid3x3(grid: FloatArray, gw: Int, gh: Int) {
        val copy = grid.copyOf()
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                var sum = 0f
                var weight = 0f
                for (dy in -1..1) {
                    val ny = (y + dy).coerceIn(0, gh - 1)
                    for (dx in -1..1) {
                        val nx = (x + dx).coerceIn(0, gw - 1)
                        val wt = if (dx == 0 && dy == 0) 4f else if (dx == 0 || dy == 0) 2f else 1f
                        sum += copy[ny * gw + nx] * wt
                        weight += wt
                    }
                }
                grid[y * gw + x] = sum / weight
            }
        }
    }

    /**
     * Profile 1: White paper — pure white background, shadow removal, crisp anti-aliased ink,
     * while preserving blue/red pen accents and stamps.
     */
    private fun applyWhitePaperEnhancement(
        pixels: IntArray,
        w: Int,
        h: Int,
        shadowStrength: Float
    ): IntArray {
        val bg = estimateBackgroundField(pixels, w, h)
        val out = IntArray(pixels.size)
        val localBg = FloatArray(3)
        val normBlend = 0.45f + 0.55f * shadowStrength

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = pixels[row + x]
                val r = Color.red(c).toFloat()
                val g = Color.green(c).toFloat()
                val b = Color.blue(c).toFloat()

                bg.sampleAt(x, y, w, h, localBg)
                val targetR = (r / localBg[0]) * 255f
                val targetG = (g / localBg[1]) * 255f
                val targetB = (b / localBg[2]) * 255f

                var nr = r + (targetR - r) * normBlend
                var ng = g + (targetG - g) * normBlend
                var nb = b + (targetB - b) * normBlend

                // Crisp document tone curve: push near-white paper to pure 255, deepen dark ink
                val luma = 0.299f * nr + 0.587f * ng + 0.114f * nb
                val maxCh = maxOf(nr, ng, nb)
                val minCh = minOf(nr, ng, nb)
                val chroma = maxCh - minCh

                if (luma > 218f && chroma < 28f) {
                    val lift = ((luma - 218f) / 37f).coerceIn(0f, 1f)
                    nr += (255f - nr) * lift
                    ng += (255f - ng) * lift
                    nb += (255f - nb) * lift
                } else {
                    // Gently deepen ink strokes for laser-sharp legibility
                    nr = applyDocumentSCurve(nr, blackPoint = 24f, whitePoint = 236f)
                    ng = applyDocumentSCurve(ng, blackPoint = 24f, whitePoint = 236f)
                    nb = applyDocumentSCurve(nb, blackPoint = 24f, whitePoint = 236f)
                }

                out[row + x] = Color.rgb(
                    nr.roundToInt().coerceIn(0, 255),
                    ng.roundToInt().coerceIn(0, 255),
                    nb.roundToInt().coerceIn(0, 255)
                )
            }
        }
        return out
    }

    /**
     * Profile 2: Rough / Ruled Notebook Copy — neutralizes yellowish/grayish recycled paper tint
     * and background fiber speckles while boosting faint pencil and ballpoint pen ink cleanly.
     */
    private fun applyRoughCopyEnhancement(
        pixels: IntArray,
        w: Int,
        h: Int,
        shadowStrength: Float
    ): IntArray {
        val bg = estimateBackgroundField(pixels, w, h)
        val out = IntArray(pixels.size)
        val localBg = FloatArray(3)
        val normBlend = 0.65f + 0.35f * shadowStrength

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = pixels[row + x]
                val r = Color.red(c).toFloat()
                val g = Color.green(c).toFloat()
                val b = Color.blue(c).toFloat()

                bg.sampleAt(x, y, w, h, localBg)
                // Per-channel division neutralizes warm yellow/gray recycled paper cast
                val divR = (r / localBg[0]) * 252f
                val divG = (g / localBg[1]) * 252f
                val divB = (b / localBg[2]) * 252f

                var nr = r + (divR - r) * normBlend
                var ng = g + (divG - g) * normBlend
                var nb = b + (divB - b) * normBlend

                val luma = 0.299f * nr + 0.587f * ng + 0.114f * nb
                val chroma = maxOf(nr, ng, nb) - minOf(nr, ng, nb)

                // Suppress rough recycled-paper grain near the background level while keeping blue/black ink sharp
                if (luma > 206f && chroma < 26f) {
                    val t = ((luma - 206f) / 42f).coerceIn(0f, 1f)
                    // Soft clean studio ivory-white background
                    nr += (253f - nr) * t
                    ng += (253f - ng) * t
                    nb += (252f - nb) * t
                } else {
                    // Boost ink contrast so faint pencil & rough-copy writing reads clearly
                    nr = applyDocumentSCurve(nr, blackPoint = 34f, whitePoint = 228f)
                    ng = applyDocumentSCurve(ng, blackPoint = 34f, whitePoint = 228f)
                    nb = applyDocumentSCurve(nb, blackPoint = 34f, whitePoint = 228f)
                    // Slight blue/ink saturation boost so pen ink stands out against ruled lines
                    val avg = (nr + ng + nb) / 3f
                    nr = avg + (nr - avg) * 1.18f
                    ng = avg + (ng - avg) * 1.18f
                    nb = avg + (nb - avg) * 1.18f
                }

                out[row + x] = Color.rgb(
                    nr.roundToInt().coerceIn(0, 255),
                    ng.roundToInt().coerceIn(0, 255),
                    nb.roundToInt().coerceIn(0, 255)
                )
            }
        }
        return out
    }

    /**
     * Profile 3: Colored / Tinted Page — flattens shadows and uneven lighting strictly by scaling
     * local illumination to the page's true median colored-paper tone, preserving authentic paper
     * hue/saturation while sharpening text contrast.
     */
    private fun applyColoredPageEnhancement(
        pixels: IntArray,
        w: Int,
        h: Int,
        shadowStrength: Float
    ): IntArray {
        val bg = estimateBackgroundField(pixels, w, h)
        val out = IntArray(pixels.size)
        val localBg = FloatArray(3)
        val normBlend = 0.55f + 0.45f * shadowStrength

        // Target uniform paper color: gently lifted version of the sheet's true median background color
        val maxMed = maxOf(bg.medianR, bg.medianG, bg.medianB).coerceAtLeast(1f)
        val targetLift = (242f / maxMed).coerceIn(1.0f, 1.28f)
        val targetPaperR = (bg.medianR * targetLift).coerceIn(40f, 252f)
        val targetPaperG = (bg.medianG * targetLift).coerceIn(40f, 252f)
        val targetPaperB = (bg.medianB * targetLift).coerceIn(40f, 252f)

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = pixels[row + x]
                val r = Color.red(c).toFloat()
                val g = Color.green(c).toFloat()
                val b = Color.blue(c).toFloat()

                bg.sampleAt(x, y, w, h, localBg)

                // Scale pixel relative to local background -> removes shadows while keeping true paper color!
                val normR = (r / localBg[0]) * targetPaperR
                val normG = (g / localBg[1]) * targetPaperG
                val normB = (b / localBg[2]) * targetPaperB

                var nr = r + (normR - r) * normBlend
                var ng = g + (normG - g) * normBlend
                var nb = b + (normB - b) * normBlend

                // Deepen dark ink relative to paper luminance without bleaching the colored background
                val pixelLuma = 0.299f * nr + 0.587f * ng + 0.114f * nb
                val paperLuma = 0.299f * targetPaperR + 0.587f * targetPaperG + 0.114f * targetPaperB
                val inkRatio = (pixelLuma / paperLuma.coerceAtLeast(1f)).coerceIn(0f, 1.2f)

                if (inkRatio < 0.82f) {
                    val darken = (0.76f + 0.24f * (inkRatio / 0.82f))
                    nr *= darken
                    ng *= darken
                    nb *= darken
                } else if (inkRatio > 0.94f) {
                    // Gently even out micro-noise toward true uniform colored paper
                    nr = nr * 0.72f + targetPaperR * 0.28f
                    ng = ng * 0.72f + targetPaperG * 0.28f
                    nb = nb * 0.72f + targetPaperB * 0.28f
                }

                out[row + x] = Color.rgb(
                    nr.roundToInt().coerceIn(0, 255),
                    ng.roundToInt().coerceIn(0, 255),
                    nb.roundToInt().coerceIn(0, 255)
                )
            }
        }
        return out
    }

    /**
     * Crisp B&W — high-contrast anti-aliased laser-print look.
     */
    private fun applyCrispBwEnhancement(
        pixels: IntArray,
        w: Int,
        h: Int,
        shadowStrength: Float
    ): IntArray {
        val bg = estimateBackgroundField(pixels, w, h)
        val out = IntArray(pixels.size)
        val localBg = FloatArray(3)
        val normBlend = 0.7f + 0.3f * shadowStrength

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = pixels[row + x]
                val luma = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                bg.sampleAt(x, y, w, h, localBg)
                val bgLuma = (0.299f * localBg[0] + 0.587f * localBg[1] + 0.114f * localBg[2]).coerceAtLeast(25f)
                val normLuma = luma + (((luma / bgLuma) * 255f) - luma) * normBlend
                // Smooth threshold ramp between 140..208 preserves clean font anti-aliasing
                val v = ((normLuma - 138f) / (206f - 138f)).coerceIn(0f, 1f)
                val crisp = (v * v * (3f - 2f * v) * 255f).roundToInt().coerceIn(0, 255)
                out[row + x] = Color.rgb(crisp, crisp, crisp)
            }
        }
        return out
    }

    /**
     * Whiteboard — aggressive glare cleanup + vivid marker boost.
     */
    private fun applyWhiteboardEnhancement(
        pixels: IntArray,
        w: Int,
        h: Int,
        shadowStrength: Float
    ): IntArray {
        val base = applyWhitePaperEnhancement(pixels, w, h, max(0.8f, shadowStrength))
        for (i in base.indices) {
            val c = base[i]
            val r = Color.red(c).toFloat()
            val g = Color.green(c).toFloat()
            val b = Color.blue(c).toFloat()
            val avg = (r + g + b) / 3f
            if (avg < 235f) {
                val sr = avg + (r - avg) * 1.45f
                val sg = avg + (g - avg) * 1.45f
                val sb = avg + (b - avg) * 1.45f
                base[i] = Color.rgb(
                    sr.roundToInt().coerceIn(0, 255),
                    sg.roundToInt().coerceIn(0, 255),
                    sb.roundToInt().coerceIn(0, 255)
                )
            }
        }
        return base
    }

    private fun applyDocumentSCurve(v: Float, blackPoint: Float, whitePoint: Float): Float {
        val stretched = ((v - blackPoint) / (whitePoint - blackPoint)).coerceIn(0f, 1f)
        // Mild S-curve keeps mid-tone ink dense and background clean
        val curved = stretched * 0.72f + (stretched * stretched * (3f - 2f * stretched)) * 0.28f
        return curved * 255f
    }

    private fun applyBrightnessContrast(pixels: IntArray, brightness: Float, contrast: Float) {
        val contrastFactor = (1f + contrast).coerceIn(0.55f, 1.75f)
        val brightOffset = brightness * 255f
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((Color.red(c) - 128f) * contrastFactor + 128f + brightOffset).roundToInt().coerceIn(0, 255)
            val g = ((Color.green(c) - 128f) * contrastFactor + 128f + brightOffset).roundToInt().coerceIn(0, 255)
            val b = ((Color.blue(c) - 128f) * contrastFactor + 128f + brightOffset).roundToInt().coerceIn(0, 255)
            pixels[i] = Color.rgb(r, g, b)
        }
    }

    /**
     * Lightweight 3x3 unsharp mask sharpening luminance details for razor-sharp document text.
     */
    private fun applyUnsharpMask(pixels: IntArray, w: Int, h: Int, strength: Float): IntArray {
        val out = pixels.copyOf()
        val amount = strength * 0.85f
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = pixels[row + x]
                val cL = pixels[row + x - 1]
                val cR = pixels[row + x + 1]
                val cU = pixels[row - w + x]
                val cD = pixels[row + w + x]

                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)

                val blurR = (Color.red(cL) + Color.red(cR) + Color.red(cU) + Color.red(cD) + r * 4) shr 3
                val blurG = (Color.green(cL) + Color.green(cR) + Color.green(cU) + Color.green(cD) + g * 4) shr 3
                val blurB = (Color.blue(cL) + Color.blue(cR) + Color.blue(cU) + Color.blue(cD) + b * 4) shr 3

                val sr = (r + (r - blurR) * amount).roundToInt().coerceIn(0, 255)
                val sg = (g + (g - blurG) * amount).roundToInt().coerceIn(0, 255)
                val sb = (b + (b - blurB) * amount).roundToInt().coerceIn(0, 255)
                out[row + x] = Color.rgb(sr, sg, sb)
            }
        }
        return out
    }

    /**
     * Applies manual Smudge / Stain Eraser strokes.
     * In SMART_PAPER_MATCH mode, automatically samples the surrounding upper-luminance paper color
     * around each stroke so stains, shadows, or finger edges blend seamlessly into white, rough, or colored paper!
     */
    fun applyCleanupStrokes(bitmap: Bitmap, strokes: List<CleanupStroke>) {
        if (strokes.isEmpty()) return
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val minDim = min(w, h)

        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            val radiusPx = (stroke.radiusNorm * minDim).coerceIn(6f, minDim * 0.18f)
            val fillColor = when (stroke.mode) {
                EraserBrushMode.PURE_WHITE -> Color.WHITE
                EraserBrushMode.SMART_PAPER_MATCH -> sampleLocalPaperColor(bitmap, stroke, radiusPx)
            }

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = radiusPx * 2f
            }

            if (stroke.points.size == 1) {
                paint.style = Paint.Style.FILL
                val p = stroke.points.first()
                canvas.drawCircle(p.x * w, p.y * h, radiusPx, paint)
            } else {
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.x * w, first.y * h)
                for (i in 1 until stroke.points.size) {
                    val p = stroke.points[i]
                    path.lineTo(p.x * w, p.y * h)
                }
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun sampleLocalPaperColor(bitmap: Bitmap, stroke: CleanupStroke, radiusPx: Float): Int {
        val w = bitmap.width
        val h = bitmap.height
        val ringDist = (radiusPx * 1.45f).coerceAtLeast(10f)
        val candidates = ArrayList<Int>(32)
        val sampleSteps = max(1, stroke.points.size / 6)

        for (i in stroke.points.indices step sampleSteps) {
            val cx = stroke.points[i].x * w
            val cy = stroke.points[i].y * h
            val offsets = arrayOf(
                ringDist to 0f,
                -ringDist to 0f,
                0f to ringDist,
                0f to -ringDist,
                ringDist * 0.7f to ringDist * 0.7f,
                -ringDist * 0.7f to -ringDist * 0.7f
            )
            for ((dx, dy) in offsets) {
                val sx = (cx + dx).roundToInt().coerceIn(0, w - 1)
                val sy = (cy + dy).roundToInt().coerceIn(0, h - 1)
                candidates.add(bitmap.getPixel(sx, sy))
            }
        }

        if (candidates.isEmpty()) return Color.WHITE
        // Sort by luminance and pick 80th percentile so surrounding dark text isn't sampled
        candidates.sortBy { c -> (77 * Color.red(c) + 150 * Color.green(c) + 29 * Color.blue(c)) shr 8 }
        return candidates[(candidates.size * 0.80f).toInt().coerceAtMost(candidates.lastIndex)]
    }
}
