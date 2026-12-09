package com.offlinepdf.studio.core.pdf

import android.graphics.Bitmap
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import android.graphics.Canvas
import android.graphics.Color
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.offlinepdf.studio.core.common.GoogleFontsPackManager
import com.offlinepdf.studio.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Proxy
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

data class ExistingPdfTextBlock(
    val id: String,
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val text: String,
    val estimatedFontPt: Float,
    val fontFamily: String = "Carlito",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val colorArgb: Int = 0xFF111827.toInt(),
    val hasNativeFontMetadata: Boolean = false,
    val rotationDeg: Float = 0f
)

data class ExistingPdfImageBlock(
    val id: String,
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val label: String = "Image"
)

/**
 * 100% offline MuPDF existing-text & embedded-image detector + clean replacement engine.
 * - Splits horizontal gaps (> 2.2x char height) so table cells & side-by-side labels get separate boxes.
 * - Detects embedded raster images (StructuredText image blocks) without falsely boxing vector shapes.
 * - Uses TYPE_REDACT without setInteriorColor (avoiding MuPDF 1.28.5 "no IC property" error) and
 *   applyRedactions(false, 2) so old text/images are stripped cleanly with zero black box.
 */
@Singleton
class MuPdfExistingTextEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val fontPackManager: GoogleFontsPackManager
) {
    private data class CharStyleInfo(
        val fontFamily: String,
        val isBold: Boolean,
        val isItalic: Boolean,
        val colorArgb: Int,
        val sizePt: Float,
        val hasNativeFont: Boolean = false,
        val rotationDeg: Float = 0f
    )

    private data class LineSpan(
        val x0: Float,
        val y0: Float,
        val x1: Float,
        val y1: Float,
        val text: String,
        val fontPt: Float,
        val fontFamily: String,
        val isBold: Boolean,
        val isItalic: Boolean,
        val colorArgb: Int,
        val hasNativeFont: Boolean = false,
        val rotationDeg: Float = 0f
    )

    private fun resolveStyleFromFontObj(fontObj: Any?, rawSize: Float, rawArgb: Int, fallbackH: Float): CharStyleInfo {
        val colorArgb = if ((rawArgb ushr 24) == 0) (rawArgb or (0xFF shl 24)) else rawArgb
        val sizePt = (if (rawSize in 4f..96f) rawSize else fallbackH * 0.96f).coerceIn(7f, 48f)

        val fontName = if (fontObj != null) {
            runCatching { fontObj.javaClass.getMethod("getName").invoke(fontObj) as? String }.getOrNull()
                ?: (readFieldAny(fontObj, "name") as? String)
                ?: runCatching { fontObj.toString() }.getOrNull()?.takeIf { !it.contains("@") }
                ?: ""
        } else ""

        val nativeBold = fontObj?.let { f -> runCatching { f.javaClass.getMethod("isBold").invoke(f) as? Boolean }.getOrNull() } ?: false
        val nativeItalic = fontObj?.let { f -> runCatching { f.javaClass.getMethod("isItalic").invoke(f) as? Boolean }.getOrNull() } ?: false
        val nativeSerif = fontObj?.let { f -> runCatching { f.javaClass.getMethod("isSerif").invoke(f) as? Boolean }.getOrNull() } ?: false
        val nativeMono = fontObj?.let { f -> runCatching { f.javaClass.getMethod("isMono").invoke(f) as? Boolean }.getOrNull() } ?: false

        val lower = fontName.lowercase()
        val isBold = nativeBold || lower.contains("bold") || lower.contains("black") || lower.contains("heavy") ||
            lower.contains("semibold") || lower.contains("demi") || lower.endsWith("-bd") || lower.contains("hebo") || lower.contains("tibo") || lower.contains("cobo")
        val isItalic = nativeItalic || lower.contains("italic") || lower.contains("oblique") || lower.contains("slant") ||
            lower.endsWith("-it") || lower.contains("heob") || lower.contains("tiit") || lower.contains("coob")
        val family = when {
            nativeMono || lower.contains("courier") || lower.contains("mono") || lower.contains("consolas") || lower.contains("cousine") -> "Cousine"
            nativeSerif || lower.contains("times") || lower.contains("serif") || lower.contains("georgia") ||
                lower.contains("cambria") || lower.contains("garamond") || lower.contains("tinos") -> "Tinos"
            lower.contains("devanagari") || lower.contains("mangal") || lower.contains("hind") -> "Hind"
            lower.contains("helvetica") || lower.contains("arial") || lower.contains("lato") -> "Lato"
            else -> "Carlito"
        }
        val hasNative = fontName.isNotBlank() || nativeBold || nativeItalic || nativeSerif || nativeMono
        return CharStyleInfo(family, isBold, isItalic, colorArgb, sizePt, hasNative)
    }

    private fun readFieldAny(obj: Any, name: String): Any? {
        val cls = obj.javaClass
        return runCatching { cls.getField(name).get(obj) }.getOrNull()
            ?: runCatching { cls.getDeclaredField(name).apply { isAccessible = true }.get(obj) }.getOrNull()
    }

    private fun readCharStyle(ch: Any, fallbackH: Float): CharStyleInfo {
        val rawArgb = (readFieldAny(ch, "argb") as? Number)?.toInt()
            ?: (readFieldAny(ch, "color") as? Number)?.toInt()
            ?: 0xFF111827.toInt()
        val rawSize = (readFieldAny(ch, "size") as? Number)?.toFloat() ?: 0f
        val fontObj = readFieldAny(ch, "font")
        return resolveStyleFromFontObj(fontObj, rawSize, rawArgb, fallbackH)
    }

    suspend fun extractTextBlocks(
        pdfPath: String,
        pageIndex: Int,
        password: String? = null
    ): Result<List<ExistingPdfTextBlock>> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(pdfPath)
            try {
                if (doc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && doc.authenticatePassword(password)
                    if (!ok) return@runCatching emptyList()
                }
                if (pageIndex !in 0 until doc.countPages()) return@runCatching emptyList()
                val page = doc.loadPage(pageIndex)
                try {
                    val bounds = page.bounds
                    val pw = max(1f, bounds.x1 - bounds.x0)
                    val ph = max(1f, bounds.y1 - bounds.y0)
                    val st = page.toStructuredText()
                    try {
                        val spans = mutableListOf<LineSpan>()
                        // Prefer official StructuredText.walk(StructuredTextWalker) onChar(c, origin, font, size, quad, argb)
                        // so exact PDF Font (Bold/Italic/Serif/Mono), exact Size (pt), and exact Color (argb) are 100% preserved!
                        val walkedOk = runCatching {
                            val walkerCls = Class.forName("com.artifex.mupdf.fitz.StructuredTextWalker")
                            val walkMethod = st.javaClass.getMethod("walk", walkerCls)
                            val sb = StringBuilder()
                            var curX0 = Float.MAX_VALUE
                            var curY0 = Float.MAX_VALUE
                            var curX1 = -Float.MAX_VALUE
                            var curY1 = -Float.MAX_VALUE
                            var prevX1 = Float.NaN
                            var curStyle: CharStyleInfo? = null
                            var lineGapThreshold = 18f
                            var rotSum = 0.0
                            var rotCount = 0

                            fun flushWalkSpan() {
                                val txt = sb.toString().trim()
                                val stInfo = curStyle
                                if (txt.isNotEmpty() && curX1 > curX0 && curY1 > curY0 && stInfo != null) {
                                    val isDev = txt.any { it in '\u0900'..'\u097F' }
                                    spans.add(
                                        LineSpan(
                                            x0 = curX0,
                                            y0 = curY0,
                                            x1 = curX1,
                                            y1 = curY1,
                                            text = txt,
                                            fontPt = stInfo.sizePt,
                                            fontFamily = if (isDev) "Hind" else stInfo.fontFamily,
                                            isBold = stInfo.isBold,
                                            isItalic = stInfo.isItalic,
                                            colorArgb = stInfo.colorArgb,
                                            hasNativeFont = stInfo.hasNativeFont,
                                            rotationDeg = if (rotCount > 0) {
                                                val avg = (rotSum / rotCount).toFloat()
                                                if (abs(avg) < 1.5f) 0f else avg
                                            } else 0f
                                        )
                                    )
                                }
                                sb.setLength(0)
                                curX0 = Float.MAX_VALUE; curY0 = Float.MAX_VALUE
                                curX1 = -Float.MAX_VALUE; curY1 = -Float.MAX_VALUE
                                curStyle = null
                                rotSum = 0.0; rotCount = 0
                            }

                            val proxy = Proxy.newProxyInstance(
                                walkerCls.classLoader,
                                arrayOf(walkerCls)
                            ) { _, method, args ->
                                when (method.name) {
                                    "beginLine" -> {
                                        flushWalkSpan()
                                        prevX1 = Float.NaN
                                        val lb = args?.getOrNull(0) as? Rect
                                        val lh = if (lb != null) max(6f, lb.y1 - lb.y0) else 12f
                                        lineGapThreshold = max(16f, lh * 2.15f)
                                    }
                                    "endLine", "endTextBlock" -> {
                                        flushWalkSpan()
                                        prevX1 = Float.NaN
                                    }
                                    "onChar" -> {
                                        if (args != null && args.size >= 6) {
                                            val codePoint = (args[0] as? Number)?.toInt() ?: 0
                                            if (codePoint > 0) {
                                                val fontObj = args[2]
                                                val charSize = (args[3] as? Number)?.toFloat() ?: 0f
                                                val q = args[4] as? com.artifex.mupdf.fitz.Quad
                                                val argb = (args[5] as? Number)?.toInt() ?: 0xFF111827.toInt()
                                                if (q != null) {
                                                    val cx0 = min(min(q.ul_x, q.ll_x), min(q.ur_x, q.lr_x))
                                                    val cx1 = max(max(q.ul_x, q.ll_x), max(q.ur_x, q.lr_x))
                                                    val cy0 = min(min(q.ul_y, q.ur_y), min(q.ll_y, q.lr_y))
                                                    val cy1 = max(max(q.ul_y, q.ur_y), max(q.ll_y, q.lr_y))
                                                    val isWs = Character.isWhitespace(codePoint)
                                                    if (!prevX1.isNaN() && (cx0 - prevX1) > lineGapThreshold) {
                                                        flushWalkSpan()
                                                    }
                                                    if (!isWs) {
                                                        val isSymbolOrPunct = !Character.isLetterOrDigit(codePoint) && codePoint !in 0x0900..0x097F
                                                        val stInfo = resolveStyleFromFontObj(fontObj, charSize, argb, max(6f, cy1 - cy0))
                                                        val prev = curStyle
                                                        if (prev != null && !isSymbolOrPunct) {
                                                            val styleChanged = prev.fontFamily != stInfo.fontFamily ||
                                                                prev.isBold != stInfo.isBold ||
                                                                prev.isItalic != stInfo.isItalic ||
                                                                prev.colorArgb != stInfo.colorArgb ||
                                                                abs(prev.sizePt - stInfo.sizePt) > 1.2f
                                                            if (styleChanged) flushWalkSpan()
                                                        }
                                                        if (curStyle == null) curStyle = stInfo
                                                    }
                                                    sb.append(Character.toChars(codePoint))
                                                    if (!isWs) {
                                                        if (cx0 < curX0) curX0 = cx0
                                                        if (cy0 < curY0) curY0 = cy0
                                                        if (cx1 > curX1) curX1 = cx1
                                                        if (cy1 > curY1) curY1 = cy1
                                                        val dx = (q.ur_x - q.ul_x).toDouble()
                                                        val dy = (q.ur_y - q.ul_y).toDouble()
                                                        if (dx * dx + dy * dy > 0.25) {
                                                            rotSum += Math.toDegrees(atan2(dy, dx))
                                                            rotCount++
                                                        }
                                                    }
                                                    prevX1 = cx1
                                                }
                                            }
                                        }
                                    }
                                }
                                null
                            }
                            walkMethod.invoke(st, proxy)
                            flushWalkSpan()
                            spans.isNotEmpty()
                        }.getOrDefault(false)

                        if (!walkedOk) {
                        spans.clear()
                        val blocks = st.blocks ?: emptyArray()
                        for (block in blocks) {
                            val lines = block?.lines ?: continue
                            for (line in lines) {
                                val chars = line?.chars ?: continue
                                val lineBbox = line.bbox
                                val lineH = if (lineBbox != null) max(6f, lineBbox.y1 - lineBbox.y0) else 12f
                                val gapThreshold = max(16f, lineH * 2.15f)

                                val sb = StringBuilder()
                                var curX0 = Float.MAX_VALUE
                                var curY0 = Float.MAX_VALUE
                                var curX1 = -Float.MAX_VALUE
                                var curY1 = -Float.MAX_VALUE
                                var prevX1 = Float.NaN
                                var curStyle: CharStyleInfo? = null
                                var rotSum = 0.0
                                var rotCount = 0

                                fun flushSpan() {
                                    val txt = sb.toString().trim()
                                    val stInfo = curStyle
                                    if (txt.isNotEmpty() && curX1 > curX0 && curY1 > curY0 && stInfo != null) {
                                        val isDev = txt.any { it in '\u0900'..'\u097F' }
                                        spans.add(
                                            LineSpan(
                                                x0 = curX0,
                                                y0 = curY0,
                                                x1 = curX1,
                                                y1 = curY1,
                                                text = txt,
                                                fontPt = stInfo.sizePt,
                                                fontFamily = if (isDev) "Hind" else stInfo.fontFamily,
                                                isBold = stInfo.isBold,
                                                isItalic = stInfo.isItalic,
                                                colorArgb = stInfo.colorArgb,
                                                hasNativeFont = stInfo.hasNativeFont,
                                                rotationDeg = if (rotCount > 0) {
                                                    val avg = (rotSum / rotCount).toFloat()
                                                    if (abs(avg) < 1.5f) 0f else avg
                                                } else 0f
                                            )
                                        )
                                    }
                                    sb.setLength(0)
                                    curX0 = Float.MAX_VALUE
                                    curY0 = Float.MAX_VALUE
                                    curX1 = -Float.MAX_VALUE
                                    curY1 = -Float.MAX_VALUE
                                    curStyle = null
                                    rotSum = 0.0; rotCount = 0
                                }

                                for (ch in chars) {
                                    if (ch == null || ch.c <= 0) continue
                                    val q = ch.quad
                                    val cx0 = min(min(q.ul_x, q.ll_x), min(q.ur_x, q.lr_x))
                                    val cx1 = max(max(q.ul_x, q.ll_x), max(q.ur_x, q.lr_x))
                                    val cy0 = min(min(q.ul_y, q.ur_y), min(q.ll_y, q.lr_y))
                                    val cy1 = max(max(q.ul_y, q.ur_y), max(q.ll_y, q.lr_y))
                                    val isWs = Character.isWhitespace(ch.c)

                                    if (!prevX1.isNaN() && (cx0 - prevX1) > gapThreshold) {
                                        flushSpan()
                                    }
                                    if (!isWs) {
                                        val stInfo = readCharStyle(ch, max(6f, cy1 - cy0))
                                        val prev = curStyle
                                        if (prev != null) {
                                            val styleChanged = prev.fontFamily != stInfo.fontFamily ||
                                                prev.isBold != stInfo.isBold ||
                                                prev.isItalic != stInfo.isItalic ||
                                                prev.colorArgb != stInfo.colorArgb ||
                                                abs(prev.sizePt - stInfo.sizePt) > 1.2f
                                            if (styleChanged) {
                                                flushSpan()
                                            }
                                        }
                                        if (curStyle == null) curStyle = stInfo
                                    }
                                    sb.append(Character.toChars(ch.c))
                                    if (!isWs) {
                                        if (cx0 < curX0) curX0 = cx0
                                        if (cy0 < curY0) curY0 = cy0
                                        if (cx1 > curX1) curX1 = cx1
                                        if (cy1 > curY1) curY1 = cy1
                                        val dx = (q.ur_x - q.ul_x).toDouble()
                                        val dy = (q.ur_y - q.ul_y).toDouble()
                                        if (dx * dx + dy * dy > 0.25) {
                                            rotSum += Math.toDegrees(atan2(dy, dx))
                                            rotCount++
                                        }
                                    }
                                    prevX1 = cx1
                                }
                                flushSpan()
                            }
                        }
                        }

                        // Group vertically adjacent spans ONLY when font, bold, italic, color & size all match identically!
                        val sorted = spans.sortedWith(compareBy<LineSpan> { it.y0 }.thenBy { it.x0 })
                        val grouped = mutableListOf<MutableList<LineSpan>>()
                        for (sp in sorted) {
                            val target = grouped.lastOrNull { grp ->
                                val last = grp.last()
                                val vGap = sp.y0 - last.y1
                                val spH = max(8f, sp.y1 - sp.y0)
                                val sameColLeft = abs(sp.x0 - grp.first().x0) <= max(18f, spH * 1.6f)
                                val horizOverlap = min(sp.x1, last.x1) > max(sp.x0, last.x0)
                                val sameStyle = sp.fontFamily == last.fontFamily &&
                                    sp.isBold == last.isBold &&
                                    sp.isItalic == last.isItalic &&
                                    sp.colorArgb == last.colorArgb &&
                                    abs(sp.fontPt - last.fontPt) <= 1.2f && abs(sp.rotationDeg - last.rotationDeg) <= 3f
                                vGap in -4f..(spH * 0.95f) && sameColLeft && horizOverlap && sameStyle
                            }
                            if (target != null) {
                                target.add(sp)
                            } else {
                                grouped.add(mutableListOf(sp))
                            }
                        }

                        grouped.mapIndexed { idx, grp ->
                            val first = grp.first()
                            val x0 = grp.minOf { it.x0 }
                            val y0 = grp.minOf { it.y0 }
                            val x1 = grp.maxOf { it.x1 }
                            val y1 = grp.maxOf { it.y1 }
                            val l = ((x0 - bounds.x0) / pw).coerceIn(0f, 0.98f)
                            val t = ((y0 - bounds.y0) / ph).coerceIn(0f, 0.98f)
                            val r = ((x1 - bounds.x0) / pw).coerceIn(l + 0.015f, 1f)
                            val b = ((y1 - bounds.y0) / ph).coerceIn(t + 0.012f, 1f)
                            val txt = grp.joinToString("\n") { it.text }
                            val avgPt = grp.map { it.fontPt }.average().toFloat().coerceIn(7f, 48f)
                            ExistingPdfTextBlock(
                                id = "tb_${pageIndex}_$idx",
                                pageIndex = pageIndex,
                                leftNorm = l,
                                topNorm = t,
                                rightNorm = r,
                                bottomNorm = b,
                                text = txt,
                                estimatedFontPt = avgPt,
                                fontFamily = first.fontFamily,
                                isBold = first.isBold,
                                isItalic = first.isItalic,
                                colorArgb = first.colorArgb,
                                hasNativeFontMetadata = first.hasNativeFont,
                                rotationDeg = first.rotationDeg
                            )
                        }
                    } finally {
                        st.destroy()
                    }
                } finally {
                    page.destroy()
                }
            } finally {
                doc.destroy()
            }
        }
    }

    /**
     * Detects embedded raster image blocks on a PDF page via MuPDF StructuredText image blocks
     * (blocks with lines == null and a valid bbox >= 5% width/height).
     */
    suspend fun extractImageBlocks(
        pdfPath: String,
        pageIndex: Int,
        password: String? = null
    ): Result<List<ExistingPdfImageBlock>> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(pdfPath)
            try {
                if (doc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && doc.authenticatePassword(password)
                    if (!ok) return@runCatching emptyList()
                }
                if (pageIndex !in 0 until doc.countPages()) return@runCatching emptyList()
                val page = doc.loadPage(pageIndex)
                try {
                    val bounds = page.bounds
                    val pw = max(1f, bounds.x1 - bounds.x0)
                    val ph = max(1f, bounds.y1 - bounds.y0)
                    val st = page.toStructuredText("preserve-images")
                    val out = mutableListOf<ExistingPdfImageBlock>()
                    try {
                        // 1. Official MuPDF 1.28 StructuredText.walk(StructuredTextWalker) -> onImageBlock(Rect bbox, Matrix, Image)
                        runCatching {
                            val walkerCls = Class.forName("com.artifex.mupdf.fitz.StructuredTextWalker")
                            val walkMethod = st.javaClass.getMethod("walk", walkerCls)
                            val proxy = Proxy.newProxyInstance(
                                walkerCls.classLoader,
                                arrayOf(walkerCls)
                            ) { _, method, args ->
                                if (method.name == "onImageBlock" && args != null && args.isNotEmpty()) {
                                    val bb = args[0] as? Rect
                                    if (bb != null) {
                                        val l = ((bb.x0 - bounds.x0) / pw).coerceIn(0f, 0.96f)
                                        val t = ((bb.y0 - bounds.y0) / ph).coerceIn(0f, 0.96f)
                                        val r = ((bb.x1 - bounds.x0) / pw).coerceIn(l + 0.02f, 1f)
                                        val b = ((bb.y1 - bounds.y0) / ph).coerceIn(t + 0.02f, 1f)
                                        if ((r - l) >= 0.04f && (b - t) >= 0.04f) {
                                            out.add(
                                                ExistingPdfImageBlock(
                                                    id = "ib_${pageIndex}_${out.size}",
                                                    pageIndex = pageIndex,
                                                    leftNorm = l,
                                                    topNorm = t,
                                                    rightNorm = r,
                                                    bottomNorm = b
                                                )
                                            )
                                        }
                                    }
                                }
                                null
                            }
                            walkMethod.invoke(st, proxy)
                        }
                        if (out.isEmpty()) {
                        val blocks = st.blocks ?: emptyArray()
                        blocks.forEachIndexed { idx, block ->
                            if (block != null && block.lines == null && block.bbox != null) {
                                val bb = block.bbox
                                val l = ((bb.x0 - bounds.x0) / pw).coerceIn(0f, 0.96f)
                                val t = ((bb.y0 - bounds.y0) / ph).coerceIn(0f, 0.96f)
                                val r = ((bb.x1 - bounds.x0) / pw).coerceIn(l + 0.02f, 1f)
                                val b = ((bb.y1 - bounds.y0) / ph).coerceIn(t + 0.02f, 1f)
                                if ((r - l) >= 0.05f && (b - t) >= 0.04f) {
                                    out.add(
                                        ExistingPdfImageBlock(
                                            id = "ib_${pageIndex}_$idx",
                                            pageIndex = pageIndex,
                                            leftNorm = l,
                                            topNorm = t,
                                            rightNorm = r,
                                            bottomNorm = b
                                        )
                                    )
                                }
                            }
                        }
                        }
                    } finally {
                        st.destroy()
                    }
                    // MuPDF Java's StructuredText often misses some XObject images; always merge with
                    // PDF XObject /Subtype /Image + CTM (cm / Do) content-stream parsing with IoU deduplication!
                    val pdfDoc = doc as? PDFDocument
                    val combined = if (pdfDoc != null) {
                        val streamImgs = extractImageBlocksFromPdfStream(pdfDoc, pageIndex, bounds)
                        if (out.isEmpty()) {
                            streamImgs
                        } else {
                            val merged = out.toMutableList()
                            for (si in streamImgs) {
                                val dup = merged.any { ex ->
                                    val ix0 = max(si.leftNorm, ex.leftNorm)
                                    val iy0 = max(si.topNorm, ex.topNorm)
                                    val ix1 = min(si.rightNorm, ex.rightNorm)
                                    val iy1 = min(si.bottomNorm, ex.bottomNorm)
                                    if (ix1 <= ix0 || iy1 <= iy0) {
                                        false
                                    } else {
                                        val inter = (ix1 - ix0) * (iy1 - iy0)
                                        val a1 = max(0.0001f, (si.rightNorm - si.leftNorm) * (si.bottomNorm - si.topNorm))
                                        val a2 = max(0.0001f, (ex.rightNorm - ex.leftNorm) * (ex.bottomNorm - ex.topNorm))
                                        inter / max(0.0001f, a1 + a2 - inter) > 0.45f
                                    }
                                }
                                if (!dup) {
                                    merged.add(si.copy(id = "ib_${pageIndex}_${merged.size}"))
                                }
                            }
                            merged
                        }
                    } else {
                        out
                    }
                    combined
                } finally {
                    page.destroy()
                }
            } finally {
                doc.destroy()
            }
        }
    }


    private fun extractImageBlocksFromPdfStream(
        pdfDoc: PDFDocument,
        pageIndex: Int,
        bounds: Rect
    ): List<ExistingPdfImageBlock> = runCatching {
        val rawPageObj = pdfDoc.findPage(pageIndex) ?: return@runCatching emptyList()
        val resolveMethod = runCatching { rawPageObj.javaClass.getMethod("resolve") }.getOrNull()
        fun res(obj: Any?): Any? = if (obj != null && resolveMethod != null) {
            runCatching { resolveMethod.invoke(obj) }.getOrDefault(obj)
        } else obj

        val pageObj = res(rawPageObj) ?: return@runCatching emptyList()
        val getStrMethod = pageObj.javaClass.getMethod("get", String::class.java)
        val isArrayMethod = pageObj.javaClass.getMethod("isArray")
        val isStreamMethod = pageObj.javaClass.getMethod("isStream")
        val readStreamMethod = pageObj.javaClass.getMethod("readStream")
        val getIdxMethod = pageObj.javaClass.getMethod("get", Int::class.javaPrimitiveType)
        val sizeMethod = pageObj.javaClass.getMethod("size")

        fun collectImageNames(resObj: Any?): Set<String> {
            val resolvedRes = res(resObj) ?: return emptySet()
            val xobjects = res(getStrMethod.invoke(resolvedRes, "XObject")) ?: return emptySet()
            val dictStr = xobjects.toString()
            val keys = Regex("""/([^\s/<>\[\]()]+)""").findAll(dictStr).map { it.groupValues[1] }.toSet()
            val imgNames = mutableSetOf<String>()
            for (k in keys) {
                val entry = res(runCatching { getStrMethod.invoke(xobjects, k) }.getOrNull()) ?: continue
                val subtype = runCatching { res(getStrMethod.invoke(entry, "Subtype"))?.toString() }.getOrNull() ?: ""
                if (subtype == "/Image" || subtype == "Image") {
                    imgNames.add(k)
                }
            }
            return imgNames
        }

        val resources = res(getStrMethod.invoke(pageObj, "Resources"))
        val imageNames = collectImageNames(resources)
        val xobjectsDict = if (resources != null) res(getStrMethod.invoke(resources, "XObject")) else null

        // Also check Form XObjects (1 level deep) in case an image is wrapped inside a Form XObject
        val formStreams = mutableMapOf<String, Pair<String, Set<String>>>()
        if (xobjectsDict != null) {
            val allKeys = Regex("""/([^\s/<>\[\]()]+)""").findAll(xobjectsDict.toString()).map { it.groupValues[1] }.toSet()
            for (k in allKeys) {
                if (k in imageNames) continue
                val entry = res(runCatching { getStrMethod.invoke(xobjectsDict, k) }.getOrNull()) ?: continue
                val subtype = runCatching { getStrMethod.invoke(entry, "Subtype")?.toString() }.getOrNull() ?: ""
                if ((subtype == "/Form" || subtype == "Form") && (isStreamMethod.invoke(entry) as? Boolean) == true) {
                    val fRes = runCatching { getStrMethod.invoke(entry, "Resources") }.getOrNull()
                    val fImgs = collectImageNames(fRes)
                    if (fImgs.isNotEmpty()) {
                        val bytes = runCatching { readStreamMethod.invoke(entry) as? ByteArray }.getOrNull()
                        if (bytes != null) {
                            formStreams[k] = String(bytes, Charsets.ISO_8859_1) to fImgs
                        }
                    }
                }
            }
        }

        if (imageNames.isEmpty() && formStreams.isEmpty()) return@runCatching emptyList()

        // Read uncompressed page content stream(s)
        val contentsObj = res(getStrMethod.invoke(pageObj, "Contents")) ?: return@runCatching emptyList()
        val sb = StringBuilder()
        if ((isArrayMethod.invoke(contentsObj) as? Boolean) == true) {
            val arrLen = (sizeMethod.invoke(contentsObj) as? Int) ?: 0
            for (i in 0 until arrLen) {
                val item = res(getIdxMethod.invoke(contentsObj, i)) ?: continue
                if ((isStreamMethod.invoke(item) as? Boolean) == true) {
                    val bytes = readStreamMethod.invoke(item) as? ByteArray ?: continue
                    sb.append(String(bytes, Charsets.ISO_8859_1)).append('\n')
                }
            }
        } else if ((isStreamMethod.invoke(contentsObj) as? Boolean) == true) {
            val bytes = readStreamMethod.invoke(contentsObj) as? ByteArray
            if (bytes != null) sb.append(String(bytes, Charsets.ISO_8859_1))
        }
        val streamText = sb.toString()
        if (streamText.isBlank()) return@runCatching emptyList()

        val pw = max(1f, bounds.x1 - bounds.x0)
        val ph = max(1f, bounds.y1 - bounds.y0)
        val results = mutableListOf<ExistingPdfImageBlock>()

        fun concat(m: FloatArray, cur: FloatArray): FloatArray = floatArrayOf(
            m[0] * cur[0] + m[1] * cur[2],
            m[0] * cur[1] + m[1] * cur[3],
            m[2] * cur[0] + m[3] * cur[2],
            m[2] * cur[1] + m[3] * cur[3],
            m[4] * cur[0] + m[5] * cur[2] + cur[4],
            m[4] * cur[1] + m[5] * cur[3] + cur[5]
        )

        val tokenRegex = Regex("""(?:/[^\s/\[\]()<>]+|[-+]?(?:\d+\.?\d*|\.\d+)|[A-Za-z*'"]+)""")
        val stripTextBlockRegex = Regex("""\bBT\b[\s\S]*?\bET\b""")
        val stripLiteralStrRegex = Regex("""\((?:\\.|[^\\)])*\)""")
        val stripHexStrRegex = Regex("""<[0-9A-Fa-f\s]*>""")

        fun parseStream(text: String, initialCtm: FloatArray, validImgs: Set<String>, allowForms: Boolean) {
            val sanitized = stripHexStrRegex.replace(
                stripLiteralStrRegex.replace(
                    stripTextBlockRegex.replace(text, " "),
                    " "
                ),
                " "
            )
            val tokens = tokenRegex.findAll(sanitized).map { it.value }.toList()
            val ctmStack = ArrayDeque<FloatArray>()
            var ctm = initialCtm.copyOf()
            val operands = mutableListOf<String>()
            for (tok in tokens) {
                when (tok) {
                    "q" -> { ctmStack.addLast(ctm.copyOf()); operands.clear() }
                    "Q" -> { if (ctmStack.isNotEmpty()) ctm = ctmStack.removeLast(); operands.clear() }
                    "cm" -> {
                        if (operands.size >= 6) {
                            val n = operands.size
                            val a = operands[n - 6].toFloatOrNull()
                            val b = operands[n - 5].toFloatOrNull()
                            val c = operands[n - 4].toFloatOrNull()
                            val d = operands[n - 3].toFloatOrNull()
                            val e = operands[n - 2].toFloatOrNull()
                            val f = operands[n - 1].toFloatOrNull()
                            if (a != null && b != null && c != null && d != null && e != null && f != null) {
                                ctm = concat(floatArrayOf(a, b, c, d, e, f), ctm)
                            }
                        }
                        operands.clear()
                    }
                    "Do" -> {
                        val name = operands.lastOrNull()?.removePrefix("/")
                        if (name != null && name in validImgs) {
                            val xs = floatArrayOf(ctm[4], ctm[0] + ctm[4], ctm[2] + ctm[4], ctm[0] + ctm[2] + ctm[4])
                            val ys = floatArrayOf(ctm[5], ctm[1] + ctm[5], ctm[3] + ctm[5], ctm[1] + ctm[3] + ctm[5])
                            val minX = xs.minOrNull() ?: 0f
                            val maxX = xs.maxOrNull() ?: 0f
                            val minY = ys.minOrNull() ?: 0f
                            val maxY = ys.maxOrNull() ?: 0f
                            val l = ((minX - bounds.x0) / pw).coerceIn(0f, 0.96f)
                            val r = ((maxX - bounds.x0) / pw).coerceIn(l + 0.02f, 1f)
                            val t = (1f - (maxY - bounds.y0) / ph).coerceIn(0f, 0.96f)
                            val b = (1f - (minY - bounds.y0) / ph).coerceIn(t + 0.02f, 1f)
                            if ((r - l) >= 0.04f && (b - t) >= 0.04f) {
                                results.add(
                                    ExistingPdfImageBlock(
                                        id = "ib_${pageIndex}_${results.size}",
                                        pageIndex = pageIndex,
                                        leftNorm = l,
                                        topNorm = t,
                                        rightNorm = r,
                                        bottomNorm = b
                                    )
                                )
                            }
                        } else if (allowForms && name != null && name in formStreams) {
                            formStreams[name]?.let { (fText, fImgs) -> parseStream(fText, ctm, fImgs, allowForms = false) }
                        }
                        operands.clear()
                    }
                    else -> {
                        val isOp = tok.startsWith("/") || tok[0].isDigit() || tok[0] == '-' || tok[0] == '+' || tok[0] == '.'
                        if (isOp) {
                            operands.add(tok)
                            if (operands.size > 12) operands.removeAt(0)
                        } else {
                            operands.clear()
                        }
                    }
                }
            }
        }

        parseStream(streamText, floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f), imageNames, allowForms = true)
        results
    }.getOrDefault(emptyList())

    private fun applyCleanRedactionWithoutBlackBox(
        pdfPage: PDFPage,
        rect: Rect,
        redactImages: Boolean = true
    ) {
        val redactAnnot = pdfPage.createAnnotation(PDFAnnotation.TYPE_REDACT)
        try {
            redactAnnot.setRect(rect)
            // NOTE: Never call setInteriorColor on TYPE_REDACT (MuPDF 1.28.5 throws "no IC property")!
            redactAnnot.update()
        } finally {
            redactAnnot.destroy()
        }
        // MuPDF image_method: 0 = PDF_REDACT_IMAGE_NONE (preserve background photos/banners when redacting text!),
        // 2 = PDF_REDACT_IMAGE_PIXELS (cleanly erase raster pixels when lifting an image).
        val imageMethod = if (redactImages) 2 else 0
        val cleanApplied = runCatching {
            pdfPage.javaClass.getMethod(
                "applyRedactions",
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            ).invoke(pdfPage, false, imageMethod)
            true
        }.getOrDefault(false)
        if (!cleanApplied) {
            pdfPage.applyRedactions()
        }
    }

    suspend fun replaceExistingTextBlock(
        sourcePath: String,
        outputPath: String,
        originalBlock: ExistingPdfTextBlock,
        newText: String,
        targetLeftNorm: Float,
        targetTopNorm: Float,
        targetRightNorm: Float,
        targetBottomNorm: Float,
        fontFamily: String = "Sans",
        fontSizePt: Float = 13f,
        isBold: Boolean = false,
        isItalic: Boolean = false,
        colorArgb: Int = 0xFF111827.toInt(),
        alignment: Int = 0,
        password: String? = null
    ): Result<Boolean> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                val page = pdf.loadPage(originalBlock.pageIndex)
                val pdfPage = page as? PDFPage ?: error("Page is not editable.")
                try {
                    val b = pdfPage.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)

                    val ol = PdfAnnotationCoordinateMath.toPdfX(originalBlock.leftNorm, b.x0, pw) - 0.5f
                    val ot = PdfAnnotationCoordinateMath.toPdfY(originalBlock.topNorm, b.y0, ph) - 0.25f
                    val orr = PdfAnnotationCoordinateMath.toPdfX(originalBlock.rightNorm, b.x0, pw) + 0.5f
                    val ob = PdfAnnotationCoordinateMath.toPdfY(originalBlock.bottomNorm, b.y0, ph) + 0.25f
                    applyCleanRedactionWithoutBlackBox(
                        pdfPage,
                        Rect(ol, ot, max(orr, ol + 4f), max(ob, ot + 4f)),
                        redactImages = false
                    )

                    if (newText.isNotBlank()) {
                        val nl = PdfAnnotationCoordinateMath.toPdfX(min(targetLeftNorm, targetRightNorm), b.x0, pw)
                        val nt = PdfAnnotationCoordinateMath.toPdfY(min(targetTopNorm, targetBottomNorm), b.y0, ph)
                        val nr = PdfAnnotationCoordinateMath.toPdfX(max(targetLeftNorm, targetRightNorm), b.x0, pw)
                        val nb = PdfAnnotationCoordinateMath.toPdfY(max(targetTopNorm, targetBottomNorm), b.y0, ph)
                        val boxW = max(nr - nl, 48f)
                        val boxH = max(nb - nt, fontSizePt * 1.5f)
                        val needsUnicodeOrCustomRender = newText.any { it.code > 127 } ||
                            GoogleFontsPackManager.isCustomOrNonBase14Font(fontFamily)
                        val renderedStamp = if (needsUnicodeOrCustomRender) {
                            renderUnicodeReplacementPng(
                                text = newText,
                                fontFamily = fontFamily,
                                fontSizePt = fontSizePt.coerceIn(8f, 56f),
                                isBold = isBold,
                                isItalic = isItalic,
                                colorArgb = colorArgb,
                                alignment = alignment,
                                boxWidthPt = boxW,
                                boxHeightPt = boxH
                            )
                        } else null

                        if (renderedStamp != null) {
                            val (pngFile, finalW, finalH) = renderedStamp
                            val stamp = pdfPage.createAnnotation(PDFAnnotation.TYPE_STAMP)
                            try {
                                stamp.setRect(Rect(nl, nt, nl + finalW, nt + finalH))
                                stamp.setStampImage(Image(pngFile.absolutePath))
                                stamp.setAuthor("Aura PDF Editz")
                                stamp.update()
                            } finally {
                                stamp.destroy()
                                runCatching { pngFile.delete() }
                            }
                        } else {
                            val pdfFont = resolvePdfBase14Font(fontFamily, isBold, isItalic)
                            val rgb = PdfAnnotationCoordinateMath.argbToRgbFloats(colorArgb)
                            val freeText = pdfPage.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT)
                            try {
                                freeText.setRect(Rect(nl, nt, nl + boxW, nt + boxH))
                                freeText.setDefaultAppearance(pdfFont, fontSizePt.coerceIn(8f, 56f), rgb)
                                runCatching {
                                    freeText.javaClass.getMethod("setQuadding", Int::class.javaPrimitiveType)
                                        .invoke(freeText, alignment.coerceIn(0, 2))
                                }
                                freeText.setContents(newText)
                                freeText.setAuthor("Aura PDF Editz")
                                freeText.update()
                            } finally {
                                freeText.destroy()
                            }
                        }
                    }
                } finally {
                    page.destroy()
                }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                true
            } finally {
                pdf.destroy()
            }
        }
    }

    /**
     * Crops an embedded raster image from the PDF page into a standalone PNG file AND cleanly
     * strips the original image region from the working draft so it becomes a movable/resizable/replaceable layer!
     */
    suspend fun liftImageBlockToPngAndStrip(
        sourcePath: String,
        outputPdfPath: String,
        outputPngPath: String,
        block: ExistingPdfImageBlock,
        password: String? = null
    ): Result<Boolean> = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                val page = pdf.loadPage(block.pageIndex)
                val pdfPage = page as? PDFPage ?: error("Page is not editable.")
                try {
                    val b = pdfPage.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)

                    // 1. Render crisp page, sample exterior background color, and crop exact image/shape region to PNG
                    val scale = (1400f / max(pw, ph)).coerceIn(1.0f, 3.0f)
                    val fullBmp = AndroidDrawDevice.drawPage(pdfPage, Matrix(scale, scale))
                    var exteriorBgArgb = 0xFFFFFFFF.toInt()
                    try {
                        val cx = (block.leftNorm * fullBmp.width).toInt().coerceIn(0, fullBmp.width - 2)
                        val cy = (block.topNorm * fullBmp.height).toInt().coerceIn(0, fullBmp.height - 2)
                        val cw = ((block.rightNorm - block.leftNorm) * fullBmp.width).toInt().coerceIn(2, fullBmp.width - cx)
                        val ch = ((block.bottomNorm - block.topNorm) * fullBmp.height).toInt().coerceIn(2, fullBmp.height - cy)
                        // Sample 4 corners just outside the shape/image to get the clean page background color
                        val sx0 = (cx - 3).coerceAtLeast(0)
                        val sy0 = (cy - 3).coerceAtLeast(0)
                        val sx1 = (cx + cw + 2).coerceAtMost(fullBmp.width - 1)
                        val sy1 = (cy + ch + 2).coerceAtMost(fullBmp.height - 1)
                        val cornerPixels = listOf(
                            fullBmp.getPixel(sx0, sy0),
                            fullBmp.getPixel(sx1, sy0),
                            fullBmp.getPixel(sx0, sy1),
                            fullBmp.getPixel(sx1, sy1)
                        )
                        val rMed = cornerPixels.map { (it shr 16) and 0xFF }.sorted()[2]
                        val gMed = cornerPixels.map { (it shr 8) and 0xFF }.sorted()[2]
                        val bMed = cornerPixels.map { it and 0xFF }.sorted()[2]
                        exteriorBgArgb = (0xFF shl 24) or (rMed shl 16) or (gMed shl 8) or bMed

                        val rawCropped = Bitmap.createBitmap(fullBmp, cx, cy, cw, ch)
                        val cropped = if (block.label != "Image") {
                            val mut = rawCropped.copy(Bitmap.Config.ARGB_8888, true)
                            rawCropped.recycle()
                            val px = IntArray(mut.width * mut.height)
                            mut.getPixels(px, 0, mut.width, 0, 0, mut.width, mut.height)
                            for (i in px.indices) {
                                val c = px[i]
                                val r = (c shr 16) and 0xFF
                                val g = (c shr 8) and 0xFF
                                val bl = c and 0xFF
                                if (r >= 246 && g >= 246 && bl >= 246) {
                                    px[i] = 0
                                }
                            }
                            mut.setPixels(px, 0, mut.width, 0, 0, mut.width, mut.height)
                            mut
                        } else {
                            rawCropped
                        }
                        try {
                            val pngFile = File(outputPngPath).apply { parentFile?.mkdirs() }
                            FileOutputStream(pngFile).use { fos -> cropped.compress(Bitmap.CompressFormat.PNG, 95, fos) }
                        } finally {
                            cropped.recycle()
                        }
                    } finally {
                        fullBmp.recycle()
                    }

                    // 2. Cleanly remove original raster image / vector shape from working draft (zero ghost copy left behind!)
                    val ol = PdfAnnotationCoordinateMath.toPdfX(block.leftNorm, b.x0, pw) - 1.5f
                    val ot = PdfAnnotationCoordinateMath.toPdfY(block.topNorm, b.y0, ph) - 1.5f
                    val orr = PdfAnnotationCoordinateMath.toPdfX(block.rightNorm, b.x0, pw) + 1.5f
                    val ob = PdfAnnotationCoordinateMath.toPdfY(block.bottomNorm, b.y0, ph) + 1.5f
                    val targetRect = Rect(ol, ot, max(orr, ol + 6f), max(ob, ot + 6f))
                    applyCleanRedactionWithoutBlackBox(pdfPage, targetRect)

                    // Stamp & bake a clean background-color cover patch so vector fills/paths that MuPDF's
                    // 2-arg redaction doesn't strip are completely erased from the draft background!
                    val coverFile = File.createTempFile("shape_erase_", ".png")
                    val coverBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(exteriorBgArgb) }
                    try {
                        FileOutputStream(coverFile).use { fos -> coverBmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
                        val coverStamp = pdfPage.createAnnotation(PDFAnnotation.TYPE_STAMP)
                        val fitzCover = Image(coverFile.absolutePath)
                        try {
                            coverStamp.setRect(targetRect)
                            coverStamp.setStampImage(fitzCover)
                            coverStamp.setOpacity(1.0f)
                            coverStamp.update()
                        } finally {
                            fitzCover.destroy()
                            coverStamp.destroy()
                        }
                    } finally {
                        coverBmp.recycle()
                        runCatching { coverFile.delete() }
                    }
                } finally {
                    page.destroy()
                }
                runCatching { pdf.bake(true, false) }
                val outFile = File(outputPdfPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                true
            } finally {
                pdf.destroy()
            }
        }
    }


    /**
     * Renders a crisp high-DPI page bitmap alongside the page's exact PDF point dimensions
     * for OpenCV scanned-text style analysis and Telea background inpainting.
     */
    suspend fun renderPageBitmapForAnalysis(
        pdfPath: String,
        pageIndex: Int,
        maxSidePx: Int = 2000,
        password: String? = null
    ): Triple<Bitmap, Float, Float>? = withContext(ioDispatcher) {
        runCatching {
            val doc = Document.openDocument(pdfPath)
            try {
                if (doc.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && doc.authenticatePassword(password)
                    if (!ok) return@runCatching null
                }
                if (pageIndex !in 0 until doc.countPages()) return@runCatching null
                val page = doc.loadPage(pageIndex)
                try {
                    val b = page.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)
                    val scale = (maxSidePx.toFloat() / max(pw, ph)).coerceIn(1.2f, 3.2f)
                    val bmp = AndroidDrawDevice.drawPage(page, Matrix(scale, scale))
                    Triple(bmp, pw, ph)
                } finally {
                    page.destroy()
                }
            } finally {
                doc.destroy()
            }
        }.getOrNull()
    }

    /**
     * Stamps an OpenCV-inpainted seamless paper patch over the old scanned text region in the
     * working draft PDF and bakes it cleanly into the page content stream.
     */
    suspend fun stampInpaintedPatchOntoDraft(
        sourcePath: String,
        outputPath: String,
        pageIndex: Int,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        patchPngPath: String,
        password: String? = null
    ): Result<Boolean> = withContext(ioDispatcher) {
        runCatching {
            val patchFile = File(patchPngPath)
            if (!patchFile.exists()) throw IllegalStateException("Inpainted patch missing.")
            val doc = Document.openDocument(sourcePath)
            val pdf = doc as? PDFDocument ?: run {
                doc.destroy()
                throw IllegalStateException("Not a valid PDF document.")
            }
            try {
                if (pdf.needsPassword()) {
                    val ok = !password.isNullOrEmpty() && pdf.authenticatePassword(password)
                    if (!ok) throw IllegalStateException("Password required.")
                }
                val page = pdf.loadPage(pageIndex)
                val pdfPage = page as? PDFPage ?: error("Page is not editable.")
                try {
                    val b = pdfPage.bounds
                    val pw = max(1f, b.x1 - b.x0)
                    val ph = max(1f, b.y1 - b.y0)
                    val l = PdfAnnotationCoordinateMath.toPdfX(min(leftNorm, rightNorm), b.x0, pw)
                    val t = PdfAnnotationCoordinateMath.toPdfY(min(topNorm, bottomNorm), b.y0, ph)
                    val r = PdfAnnotationCoordinateMath.toPdfX(max(leftNorm, rightNorm), b.x0, pw)
                    val bot = PdfAnnotationCoordinateMath.toPdfY(max(topNorm, bottomNorm), b.y0, ph)

                    val stamp = pdfPage.createAnnotation(PDFAnnotation.TYPE_STAMP)
                    val fitzImg = Image(patchFile.absolutePath)
                    try {
                        stamp.setRect(Rect(l, t, max(r, l + 8f), max(bot, t + 8f)))
                        stamp.setStampImage(fitzImg)
                        stamp.setOpacity(1.0f)
                        stamp.update()
                    } finally {
                        fitzImg.destroy()
                        stamp.destroy()
                    }
                } finally {
                    page.destroy()
                }
                // Bake the inpainted patch cleanly into the page content so it fuses with the scan
                runCatching { pdf.bake(true, false) }
                val outFile = File(outputPath).apply { parentFile?.mkdirs() }
                val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                pdf.save(tmp.absolutePath, "garbage=deduplicate,compress")
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                true
            } finally {
                pdf.destroy()
            }
        }
    }

    private fun renderUnicodeReplacementPng(
        text: String,
        fontFamily: String,
        fontSizePt: Float,
        isBold: Boolean,
        isItalic: Boolean,
        colorArgb: Int,
        alignment: Int,
        boxWidthPt: Float,
        boxHeightPt: Float
    ): Triple<File, Float, Float>? = runCatching {
        val scale = 3.0f
        val widthPx = (boxWidthPt * scale).toInt().coerceIn(96, 2200)
        val tp = TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG).apply {
            color = colorArgb
            textSize = fontSizePt * scale
            typeface = fontPackManager.resolveTypeface(fontFamily, isBold, isItalic)
        }
        val layoutAlign = when (alignment) {
            1 -> Layout.Alignment.ALIGN_CENTER
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        val padPx = (2f * scale).toInt()
        val innerW = (widthPx - padPx * 2).coerceAtLeast(32)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, innerW)
            .setAlignment(layoutAlign)
            .setIncludePad(true)
            .build()
        val contentH = layout.height + padPx * 2
        val heightPx = max((boxHeightPt * scale).toInt(), contentH).coerceIn(48, 2200)
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.TRANSPARENT)
            canvas.save()
            canvas.translate(padPx.toFloat(), padPx.toFloat())
            layout.draw(canvas)
            canvas.restore()
            val out = File.createTempFile("unicode_replace_", ".png")
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Triple(out, widthPx / scale, heightPx / scale)
        } finally {
            bmp.recycle()
        }
    }.getOrNull()

    companion object {
        fun resolvePdfBase14Font(family: String, isBold: Boolean, isItalic: Boolean): String = when (family.lowercase()) {
            "serif" -> when {
                isBold && isItalic -> "TiBI"
                isBold -> "TiBo"
                isItalic -> "TiIt"
                else -> "TiRo"
            }
            "mono" -> when {
                isBold && isItalic -> "CoBI"
                isBold -> "CoBo"
                isItalic -> "CoOb"
                else -> "Cour"
            }
            else -> when {
                isBold && isItalic -> "HeBI"
                isBold -> "HeBo"
                isItalic -> "HeOb"
                else -> "Helv"
            }
        }
    }
}
