package com.offlinepdf.studio.core.ocr

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared persistent (memory + disk JSON) OCR cache across Viewer Search, Editor, and Scanner.
 * Once a page of a PDF is OCR'd anywhere in the app, its word bounding boxes and full text
 * are stored under a stable file key (path + size + lastModified) so OCR never restarts from zero.
 */
@Singleton
class OcrResultCache @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val cacheDir: File by lazy {
        File(context.cacheDir, "ocr_index_cache").apply { mkdirs() }
    }

    private val memoryCache = ConcurrentHashMap<String, ConcurrentHashMap<Int, List<OcrWordBox>>>()

    private fun keyForFile(filePath: String): String {
        val f = File(filePath)
        val raw = "${f.absolutePath}|${f.length()}|${f.lastModified()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun loadAllPages(filePath: String): Map<Int, List<OcrWordBox>> {
        val key = keyForFile(filePath)
        memoryCache[key]?.let { if (it.isNotEmpty()) return it.toMap() }

        val file = File(cacheDir, "$key.json")
        if (!file.exists()) return emptyMap()

        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val pagesMap = ConcurrentHashMap<Int, List<OcrWordBox>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val pKey = keys.next()
                val pageIdx = pKey.toIntOrNull() ?: continue
                val arr = root.optJSONArray(pKey) ?: continue
                val list = ArrayList<OcrWordBox>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    list.add(
                        OcrWordBox(
                            text = obj.optString("t", ""),
                            leftNorm = obj.optDouble("l", 0.0).toFloat(),
                            topNorm = obj.optDouble("y", 0.0).toFloat(),
                            rightNorm = obj.optDouble("r", 0.0).toFloat(),
                            bottomNorm = obj.optDouble("b", 0.0).toFloat()
                        )
                    )
                }
                pagesMap[pageIdx] = list
            }
            memoryCache[key] = pagesMap
            trimMemoryCacheIfNeeded(key)
            pagesMap.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun trimMemoryCacheIfNeeded(keepKey: String) {
        if (memoryCache.size <= 6) return
        val iter = memoryCache.keys.iterator()
        while (memoryCache.size > 6 && iter.hasNext()) {
            val k = iter.next()
            if (k != keepKey) iter.remove()
        }
    }

    fun savePage(filePath: String, pageIndex: Int, words: List<OcrWordBox>) {
        val key = keyForFile(filePath)
        val pagesMap = memoryCache.getOrPut(key) { ConcurrentHashMap() }
        trimMemoryCacheIfNeeded(key)
        pagesMap[pageIndex] = words
        persistToDisk(key, pagesMap)
    }

    fun savePageResult(filePath: String, pageResult: PageOcrResult) {
        val boxes = pageResult.words.map { w ->
            OcrWordBox(w.text, w.leftNorm, w.topNorm, w.rightNorm, w.bottomNorm)
        }
        savePage(filePath, pageResult.pageIndex, boxes)
    }

    fun getFullTextIfCached(filePath: String, pageIndex: Int): String? {
        val pages = loadAllPages(filePath)
        val words = pages[pageIndex] ?: return null
        return words.joinToString(" ") { it.text }.trim()
    }

    private fun persistToDisk(key: String, pagesMap: Map<Int, List<OcrWordBox>>) {
        runCatching {
            val root = JSONObject()
            for ((pIdx, words) in pagesMap) {
                val arr = JSONArray()
                for (w in words) {
                    arr.put(
                        JSONObject().apply {
                            put("t", w.text)
                            put("l", w.leftNorm.toDouble())
                            put("y", w.topNorm.toDouble())
                            put("r", w.rightNorm.toDouble())
                            put("b", w.bottomNorm.toDouble())
                        }
                    )
                }
                root.put(pIdx.toString(), arr)
            }
            val dest = File(cacheDir, "$key.json")
            val tmp = File(cacheDir, "$key.json.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        }
    }
}
