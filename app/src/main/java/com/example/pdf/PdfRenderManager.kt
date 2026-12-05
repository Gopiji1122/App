package com.example.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed interface PageRenderResult {
    data class Success(val bitmap: Bitmap, val widthPoints: Int, val heightPoints: Int) : PageRenderResult
    data class Error(val message: String) : PageRenderResult
}

/**
 * Thread-safe, memory-bounded Android PdfRenderer manager with LRU caching
 * for crisp page rendering and thumbnails across large and mixed-size PDFs.
 */
class PdfRenderManager {
    private val mutex = Mutex()
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var currentPath: String? = null
    private var currentModifiedStamp: Long = 0L

    private val maxCacheKb = (Runtime.getRuntime().maxMemory() / 1024L / 6L).toInt().coerceIn(16_384, 65_536)
    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    suspend fun open(filePath: String): Result<Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val file = File(filePath)
                if (!file.exists()) error("File not found at $filePath")
                val mod = file.lastModified()
                if (currentPath == filePath && currentModifiedStamp == mod && renderer != null) {
                    return@runCatching renderer!!.pageCount
                }
                closeInternal()
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(pfd)
                fileDescriptor = pfd
                renderer = pdfRenderer
                currentPath = filePath
                currentModifiedStamp = mod
                pdfRenderer.pageCount
            }
        }
    }

    suspend fun invalidateCache() = mutex.withLock {
        bitmapCache.evictAll()
    }

    suspend fun renderPage(
        filePath: String,
        pageIndex: Int,
        targetWidthPx: Int,
        viewRotationDegrees: Int = 0
    ): PageRenderResult = withContext(Dispatchers.IO) {
        val safeWidth = targetWidthPx.coerceIn(120, 2600)
        val file = File(filePath)
        val mod = if (file.exists()) file.lastModified() else 0L
        val cacheKey = "$filePath|$mod|$pageIndex|$safeWidth|$viewRotationDegrees"

        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) {
                return@withContext PageRenderResult.Success(cached, cached.width, cached.height)
            }
        }

        mutex.withLock {
            try {
                if (!file.exists()) {
                    return@withContext PageRenderResult.Error("Document file is missing or moved.")
                }
                if (currentPath != filePath || currentModifiedStamp != mod || renderer == null) {
                    closeInternal()
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val pdfRenderer = PdfRenderer(pfd)
                    fileDescriptor = pfd
                    renderer = pdfRenderer
                    currentPath = filePath
                    currentModifiedStamp = mod
                }
                val activeRenderer = renderer ?: return@withContext PageRenderResult.Error("PDF renderer unavailable.")
                if (pageIndex !in 0 until activeRenderer.pageCount) {
                    return@withContext PageRenderResult.Error("Page ${pageIndex + 1} is out of bounds.")
                }

                activeRenderer.openPage(pageIndex).use { page ->
                    val pageWidthPt = page.width.coerceAtLeast(1)
                    val pageHeightPt = page.height.coerceAtLeast(1)
                    val scale = safeWidth.toFloat() / pageWidthPt.toFloat()
                    val outW = safeWidth
                    val outH = (pageHeightPt * scale).toInt().coerceIn(120, 3600)

                    val rawBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(rawBitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(rawBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    val finalBitmap = if (viewRotationDegrees % 360 != 0) {
                        val matrix = android.graphics.Matrix().apply { postRotate(viewRotationDegrees.toFloat()) }
                        val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                        if (rotated != rawBitmap) rawBitmap.recycle()
                        rotated
                    } else {
                        rawBitmap
                    }

                    bitmapCache.put(cacheKey, finalBitmap)
                    PageRenderResult.Success(finalBitmap, pageWidthPt, pageHeightPt)
                }
            } catch (sec: SecurityException) {
                PageRenderResult.Error("Document is password protected. Unlock it to render.")
            } catch (oom: OutOfMemoryError) {
                bitmapCache.evictAll()
                PageRenderResult.Error("Page is too large to render at this zoom level.")
            } catch (e: Exception) {
                PageRenderResult.Error(e.localizedMessage ?: "Unable to render page ${pageIndex + 1}.")
            }
        }
    }

    /**
     * Renders a standalone thumbnail without disturbing the active document renderer.
     */
    suspend fun renderStandaloneThumbnail(filePath: String, maxWidthPx: Int = 240): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) return@withContext null
        val key = "thumb|$filePath|${file.lastModified()}|$maxWidthPx"
        bitmapCache.get(key)?.let { if (!it.isRecycled) return@withContext it }

        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { tempRenderer ->
                    if (tempRenderer.pageCount <= 0) return@runCatching null
                    tempRenderer.openPage(0).use { page ->
                        val w = maxWidthPx.coerceIn(100, 420)
                        val h = (page.height.toFloat() / page.width.coerceAtLeast(1) * w).toInt().coerceIn(100, 600)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmapCache.put(key, bmp)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeInternal()
            bitmapCache.evictAll()
        }
    }

    private fun closeInternal() {
        runCatching { renderer?.close() }
        runCatching { fileDescriptor?.close() }
        renderer = null
        fileDescriptor = null
        currentPath = null
        currentModifiedStamp = 0L
    }
}
