package com.offlinepdf.studio.core.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.util.LruCache
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.Outline
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.offlinepdf.studio.core.common.IoDispatcher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

@Singleton
class MuPdfEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : PdfEngine {

    override suspend fun openDocument(localFilePath: String): PdfOpenResult =
        withContext(ioDispatcher) {
            val file = File(localFilePath)
            if (!file.exists() || file.length() == 0L) {
                return@withContext PdfOpenResult.Error("PDF file is missing or empty.")
            }

            try {
                val nativeDoc = Document.openDocument(localFilePath)
                val handle = MuPdfDocumentHandle(nativeDoc)
                if (nativeDoc.needsPassword()) {
                    PdfOpenResult.PasswordRequired(handle)
                } else {
                    PdfOpenResult.Opened(handle, handle.getMetadata())
                }
            } catch (t: Throwable) {
                PdfOpenResult.Error(
                    message = t.localizedMessage ?: "Failed to open PDF document.",
                    cause = t
                )
            }
        }
}

/**
 * Thread-safe wrapper around MuPDF's native [Document].
 * Separates full-resolution page cache from thumbnail cache and always releases
 * native [com.artifex.mupdf.fitz.Page] and [com.artifex.mupdf.fitz.StructuredText] objects.
 */
class MuPdfDocumentHandle(
    private val document: Document
) : PdfDocumentHandle {

    private val lock = Any()
    @Volatile
    private var closed = false

    private val maxPageCacheKb: Int = ((Runtime.getRuntime().maxMemory() / 1024L) / 10L)
        .toInt()
        .coerceIn(8 * 1024, 32 * 1024)

    private val pageCache = object : LruCache<String, Bitmap>(maxPageCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    private val thumbCache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    override val pageCount: Int
        get() = synchronized(lock) {
            if (closed) 0 else document.countPages()
        }

    override val isPasswordProtected: Boolean
        get() = synchronized(lock) {
            !closed && document.needsPassword()
        }

    override fun authenticate(password: String): Boolean = synchronized(lock) {
        if (closed) return false
        document.authenticatePassword(password)
    }

    override fun getMetadata(): PdfMetadata = synchronized(lock) {
        if (closed) return PdfMetadata()
        PdfMetadata(
            title = document.getMetaData(Document.META_INFO_TITLE).orEmpty(),
            author = document.getMetaData(Document.META_INFO_AUTHOR).orEmpty(),
            subject = document.getMetaData(Document.META_INFO_SUBJECT).orEmpty(),
            creator = document.getMetaData(Document.META_INFO_CREATOR).orEmpty(),
            producer = document.getMetaData(Document.META_INFO_PRODUCER).orEmpty(),
            format = document.getMetaData(Document.META_FORMAT).orEmpty().ifBlank { "PDF" },
            encryption = document.getMetaData(Document.META_ENCRYPTION).orEmpty().ifBlank { "None" },
            pageCount = document.countPages()
        )
    }

    override fun getPageSize(pageIndex: Int): PdfPageSize = synchronized(lock) {
        check(!closed) { "Document is closed" }
        val page = document.loadPage(pageIndex)
        try {
            val bounds = page.bounds
            PdfPageSize(
                widthPt = max(1f, bounds.x1 - bounds.x0),
                heightPt = max(1f, bounds.y1 - bounds.y0)
            )
        } finally {
            page.destroy()
        }
    }

    override fun getOutline(): List<PdfOutlineEntry> = synchronized(lock) {
        if (closed) return emptyList()
        val roots = runCatching { document.loadOutline() }.getOrNull() ?: return emptyList()
        val result = mutableListOf<PdfOutlineEntry>()
        flattenOutline(roots, 0, result)
        result
    }

    private fun flattenOutline(
        nodes: Array<Outline>,
        depth: Int,
        out: MutableList<PdfOutlineEntry>
    ) {
        for (node in nodes) {
            val loc = runCatching { document.resolveLink(node) }.getOrNull()
            val pageNum = if (loc != null) document.pageNumberFromLocation(loc) else -1
            if (!node.title.isNullOrBlank() && pageNum >= 0) {
                out.add(PdfOutlineEntry(title = node.title.trim(), pageIndex = pageNum, depth = depth))
            }
            val children = node.down
            if (children != null && children.isNotEmpty() && depth < 5) {
                flattenOutline(children, depth + 1, out)
            }
        }
    }

    override fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        rotationDegrees: Int,
        invertColors: Boolean
    ): Bitmap {
        val safeWidth = targetWidthPx.coerceIn(120, 2600)
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        val cacheKey = "${pageIndex}_${safeWidth}_${normalizedRot}_${invertColors}"

        pageCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }

        val rendered = renderInternal(pageIndex, safeWidth, normalizedRot, invertColors)
        pageCache.put(cacheKey, rendered)
        return rendered
    }


    /**
     * High-zoom tile renderer using MuPDF's AndroidDrawDevice(bitmap, patchX, patchY):
     * Renders ONLY the visible zoomed sub-rectangle at full vector sharpness (up to 7x zoom)
     * without allocating an enormous full-page bitmap.
     */
    override fun renderRegion(
        pageIndex: Int,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        zoomedFullPageWidthPx: Int,
        invertColors: Boolean
    ): Bitmap = synchronized(lock) {
        check(!closed) { "Document is closed" }
        val page = document.loadPage(pageIndex)
        try {
            val bounds = page.bounds
            val pageW = max(1f, bounds.x1 - bounds.x0)
            val pageH = max(1f, bounds.y1 - bounds.y0)
            val l = leftNorm.coerceIn(0f, 0.99f)
            val t = topNorm.coerceIn(0f, 0.99f)
            val r = rightNorm.coerceIn(l + 0.01f, 1f)
            val b = bottomNorm.coerceIn(t + 0.01f, 1f)
            val spanW = (r - l).coerceAtLeast(0.01f)
            val spanH = (b - t).coerceAtLeast(0.01f)

            // Uniformly cap full-page scale so the ENTIRE requested region (l,t,r,b) fits inside
            // the safe bitmap budget (max 2400x3000) without ever cropping or distorting the page!
            var scale = zoomedFullPageWidthPx.coerceIn(720, 7600).toFloat() / pageW
            val reqTileW = spanW * pageW * scale
            val reqTileH = spanH * pageH * scale
            val maxTileW = 2400f
            val maxTileH = 3000f
            if (reqTileW > maxTileW || reqTileH > maxTileH) {
                val downFactor = minOf(maxTileW / reqTileW, maxTileH / reqTileH)
                scale *= downFactor
            }

            val fullW = (pageW * scale).toInt().coerceAtLeast(1)
            val fullH = (pageH * scale).toInt().coerceAtLeast(1)
            val patchX = (l * fullW).toInt()
            val patchY = (t * fullH).toInt()
            val tileW = (spanW * fullW).toInt().coerceIn(64, 2400)
            val tileH = (spanH * fullH).toInt().coerceIn(64, 3000)

            val tileBmp = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
            tileBmp.eraseColor(android.graphics.Color.WHITE)

            val ctm = Matrix(scale, scale)
            val dev = AndroidDrawDevice(tileBmp, patchX, patchY)
            try {
                page.run(dev, ctm, null)
                dev.close()
            } finally {
                dev.destroy()
            }
            if (invertColors) applyNightInversion(tileBmp) else tileBmp
        } finally {
            page.destroy()
        }
    }

    override fun renderThumbnail(pageIndex: Int, targetWidthPx: Int): Bitmap {
        val safeWidth = targetWidthPx.coerceIn(96, 360)
        val cacheKey = "thumb_${pageIndex}_${safeWidth}"
        thumbCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val rendered = renderInternal(pageIndex, safeWidth, 0, false)
        thumbCache.put(cacheKey, rendered)
        return rendered
    }

    private fun renderInternal(
        pageIndex: Int,
        targetWidthPx: Int,
        normalizedRot: Int,
        invertColors: Boolean
    ): Bitmap = synchronized(lock) {
        check(!closed) { "Document is closed" }
        val page = document.loadPage(pageIndex)
        try {
            val bounds = page.bounds
            val pageWidthPt = max(1f, bounds.x1 - bounds.x0)
            val pageHeightPt = max(1f, bounds.y1 - bounds.y0)
            val isQuarterTurn = normalizedRot == 90 || normalizedRot == 270
            val effectiveWidthPt = if (isQuarterTurn) pageHeightPt else pageWidthPt
            val scale = targetWidthPx.toFloat() / effectiveWidthPt

            val ctm = Matrix(scale, scale)
            if (normalizedRot != 0) {
                ctm.rotate(normalizedRot.toFloat())
            }

            val baseBitmap = AndroidDrawDevice.drawPage(page, ctm)
            if (invertColors) applyNightInversion(baseBitmap) else baseBitmap
        } finally {
            page.destroy()
        }
    }

    override fun searchPage(pageIndex: Int, query: String): PdfSearchHit? = synchronized(lock) {
        if (closed || query.isBlank()) return null
        val page = document.loadPage(pageIndex)
        try {
            val bounds = page.bounds
            val pageW = max(1f, bounds.x1 - bounds.x0)
            val pageH = max(1f, bounds.y1 - bounds.y0)

            // Supports both MuPDF Quad[] and Quad[][] return shapes safely across versions
            val rawResult: Any? = page.search(query)
            val quads = collectQuads(rawResult)
            if (quads.isEmpty()) return null

            val boxes = quads.map { q ->
                val minX = minOf(q.ul_x, q.ur_x, q.ll_x, q.lr_x)
                val maxX = maxOf(q.ul_x, q.ur_x, q.ll_x, q.lr_x)
                val minY = minOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y)
                val maxY = maxOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y)
                PdfGeometryHelper.normalizeBox(
                    minX = minX,
                    minY = minY,
                    maxX = maxX,
                    maxY = maxY,
                    pageLeft = bounds.x0,
                    pageTop = bounds.y0,
                    pageWidth = pageW,
                    pageHeight = pageH
                )
            }
            PdfSearchHit(pageIndex = pageIndex, boxes = boxes)
        } finally {
            page.destroy()
        }
    }

    private fun collectQuads(raw: Any?): List<Quad> {
        val list = mutableListOf<Quad>()
        when (raw) {
            is Quad -> list.add(raw)
            is Array<*> -> raw.forEach { item -> list.addAll(collectQuads(item)) }
        }
        return list
    }

    override fun extractPageText(pageIndex: Int): String = synchronized(lock) {
        if (closed) return ""
        val page = document.loadPage(pageIndex)
        try {
            val stext = page.toStructuredText()
            try {
                val sb = StringBuilder()
                val blocks = stext.blocks ?: emptyArray()
                for (block in blocks) {
                    val lines = block?.lines ?: continue
                    for (line in lines) {
                        val chars = line?.chars ?: continue
                        for (ch in chars) {
                            if (ch != null && ch.c > 0) {
                                sb.append(Character.toChars(ch.c))
                            }
                        }
                        sb.appendLine()
                    }
                    sb.appendLine()
                }
                sb.toString().trim()
            } finally {
                stext.destroy()
            }
        } catch (_: Throwable) {
            ""
        } finally {
            page.destroy()
        }
    }

    override fun getPageLinks(pageIndex: Int): List<PdfPageLink> = synchronized(lock) {
        if (closed) return emptyList()
        val page = runCatching { document.loadPage(pageIndex) }.getOrNull() ?: return emptyList()
        try {
            val bounds = page.bounds
            val pageW = max(1f, bounds.x1 - bounds.x0)
            val pageH = max(1f, bounds.y1 - bounds.y0)
            val links = runCatching { page.links }.getOrNull() ?: return emptyList()
            val out = mutableListOf<PdfPageLink>()
            for (link in links) {
                if (link == null) continue
                val r = link.bounds ?: continue
                val l = ((r.x0 - bounds.x0) / pageW).coerceIn(0f, 1f)
                val t = ((r.y0 - bounds.y0) / pageH).coerceIn(0f, 1f)
                val ri = ((r.x1 - bounds.x0) / pageW).coerceIn(0f, 1f)
                val b = ((r.y1 - bounds.y0) / pageH).coerceIn(0f, 1f)
                if (ri - l < 0.005f || b - t < 0.005f) continue
                val rawUri = link.uri.orEmpty().trim()
                val isExternal = rawUri.startsWith("http://", true) ||
                    rawUri.startsWith("https://", true) ||
                    rawUri.startsWith("mailto:", true) ||
                    rawUri.startsWith("tel:", true)
                val targetPage = if (!isExternal) {
                    val loc = runCatching { document.resolveLink(link) }.getOrNull()
                    if (loc != null) runCatching { document.pageNumberFromLocation(loc) }.getOrDefault(-1) else -1
                } else -1
                if (isExternal || targetPage >= 0) {
                    out.add(
                        PdfPageLink(
                            leftNorm = l,
                            topNorm = t,
                            rightNorm = ri,
                            bottomNorm = b,
                            uri = if (isExternal) rawUri else "",
                            targetPageIndex = targetPage
                        )
                    )
                }
            }
            out
        } finally {
            page.destroy()
        }
    }

    private fun applyNightInversion(source: Bitmap): Bitmap {
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        -0.92f, 0f, 0f, 0f, 238f,
                        0f, -0.92f, 0f, 0f, 238f,
                        0f, 0f, -0.92f, 0f, 238f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        val inverted = Bitmap.createBitmap(
            source.width,
            source.height,
            source.config ?: Bitmap.Config.ARGB_8888
        )
        try {
            Canvas(inverted).drawBitmap(source, 0f, 0f, paint)
        } finally {
            if (!source.isRecycled) source.recycle()
        }
        return inverted
    }

    override fun close() {
        synchronized(lock) {
            if (!closed) {
                closed = true
                pageCache.evictAll()
                thumbCache.evictAll()
                document.destroy()
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PdfEngineModule {
    @Binds
    @Singleton
    abstract fun bindPdfEngine(impl: MuPdfEngine): PdfEngine
}
