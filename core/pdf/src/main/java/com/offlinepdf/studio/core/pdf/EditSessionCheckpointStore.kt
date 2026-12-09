package com.offlinepdf.studio.core.pdf

import android.content.Context
import com.offlinepdf.studio.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stage 4: Durable JSON autosave checkpoint for uncommitted editor annotations.
 * Survives force-stop, process death, and device restart without storing oversized blobs in Room.
 */
@Singleton
class EditSessionCheckpointStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val checkpointDir: File by lazy {
        File(context.filesDir, "edit_checkpoints").apply { mkdirs() }
    }

    private fun fileFor(documentKey: String): File {
        val safe = documentKey.hashCode().toUInt().toString(16)
        return File(checkpointDir, "ckpt_$safe.json")
    }

    suspend fun saveCheckpoint(documentKey: String, annotations: List<PdfEditAnnotation>) = withContext(ioDispatcher) {
        val f = fileFor(documentKey)
        if (annotations.isEmpty()) {
            runCatching { if (f.exists()) f.delete() }
            return@withContext
        }
        runCatching {
            val arr = JSONArray()
            annotations.forEach { a ->
                val obj = JSONObject()
                obj.put("id", a.id)
                obj.put("pageIndex", a.pageIndex)
                obj.put("colorArgb", a.colorArgb)
                when (a) {
                    is PdfEditAnnotation.Markup -> {
                        obj.put("type", "MARKUP")
                        obj.put("kind", a.kind.name)
                        obj.put("l", a.leftNorm); obj.put("t", a.topNorm)
                        obj.put("r", a.rightNorm); obj.put("b", a.bottomNorm)
                    }
                    is PdfEditAnnotation.StickyNote -> {
                        obj.put("type", "NOTE")
                        obj.put("x", a.xNorm); obj.put("y", a.yNorm); obj.put("text", a.text)
                    }
                    is PdfEditAnnotation.FreeText -> {
                        obj.put("type", "TEXT")
                        obj.put("x", a.xNorm); obj.put("y", a.yNorm)
                        obj.put("w", a.widthNorm); obj.put("h", a.heightNorm)
                        obj.put("text", a.text); obj.put("fs", a.fontSizePt)
                        obj.put("bold", a.isBold); obj.put("italic", a.isItalic)
                        obj.put("bg", a.bgColorArgb); obj.put("rot", a.rotationDeg); obj.put("op", a.opacity)
                        obj.put("ul", a.isUnderline); obj.put("ff", a.fontFamily); obj.put("align", a.alignment)
                    }
                    is PdfEditAnnotation.ImageStamp -> {
                        obj.put("type", "IMAGE")
                        obj.put("path", a.imagePath)
                        obj.put("l", a.leftNorm); obj.put("t", a.topNorm)
                        obj.put("r", a.rightNorm); obj.put("b", a.bottomNorm)
                        obj.put("rot", a.rotationDeg); obj.put("op", a.opacity)
                    }
                    is PdfEditAnnotation.Shape -> {
                        obj.put("type", "SHAPE")
                        obj.put("kind", a.kind.name)
                        obj.put("sx", a.startXNorm); obj.put("sy", a.startYNorm)
                        obj.put("ex", a.endXNorm); obj.put("ey", a.endYNorm)
                        obj.put("sw", a.strokeWidthPt)
                    }
                    is PdfEditAnnotation.Hyperlink -> {
                        obj.put("type", "HYPERLINK")
                        obj.put("l", a.leftNorm.toDouble())
                        obj.put("t", a.topNorm.toDouble())
                        obj.put("r", a.rightNorm.toDouble())
                        obj.put("b", a.bottomNorm.toDouble())
                        obj.put("url", a.url)
                        obj.put("targetPage", a.targetPageIndex)
                        obj.put("label", a.displayText)
                        obj.put("linkStyle", a.linkStyle)
                    }
                    is PdfEditAnnotation.Ink -> {
                        obj.put("type", "INK")
                        obj.put("sw", a.strokeWidthPt); obj.put("op", a.opacity); obj.put("sig", a.isSignature)
                        val sArr = JSONArray()
                        a.strokes.forEach { stroke ->
                            val pArr = JSONArray()
                            stroke.forEach { pt -> pArr.put(JSONArray().put(pt.x).put(pt.y)) }
                            sArr.put(pArr)
                        }
                        obj.put("strokes", sArr)
                    }
                }
                arr.put(obj)
            }
            val tmp = File(checkpointDir, "${f.name}.tmp")
            tmp.writeText(arr.toString())
            if (f.exists()) f.delete()
            tmp.renameTo(f)
        }
    }

    suspend fun loadCheckpoint(documentKey: String): List<PdfEditAnnotation> = withContext(ioDispatcher) {
        val f = fileFor(documentKey)
        if (!f.exists()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(f.readText())
            val out = mutableListOf<PdfEditAnnotation>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                val pIdx = o.getInt("pageIndex")
                val col = o.getInt("colorArgb")
                when (o.getString("type")) {
                    "MARKUP" -> out.add(
                        PdfEditAnnotation.Markup(
                            id, pIdx, col, PdfMarkupKind.valueOf(o.getString("kind")),
                            o.getDouble("l").toFloat(), o.getDouble("t").toFloat(),
                            o.getDouble("r").toFloat(), o.getDouble("b").toFloat()
                        )
                    )
                    "NOTE" -> out.add(
                        PdfEditAnnotation.StickyNote(id, pIdx, col, o.getDouble("x").toFloat(), o.getDouble("y").toFloat(), o.getString("text"))
                    )
                    "TEXT" -> out.add(
                        PdfEditAnnotation.FreeText(
                            id, pIdx, col,
                            o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
                            o.getDouble("w").toFloat(), o.getDouble("h").toFloat(),
                            o.getString("text"), o.getDouble("fs").toFloat(),
                            o.optBoolean("bold", false), o.optBoolean("italic", false),
                            o.optInt("bg", 0), o.optDouble("rot", 0.0).toFloat(), o.optDouble("op", 1.0).toFloat(),
                            o.optBoolean("ul", false), o.optString("ff", "Sans"), o.optInt("align", 0)
                        )
                    )
                    "IMAGE" -> {
                        val path = o.getString("path")
                        if (File(path).exists()) {
                            out.add(
                                PdfEditAnnotation.ImageStamp(
                                    id, pIdx, col, path,
                                    o.getDouble("l").toFloat(), o.getDouble("t").toFloat(),
                                    o.getDouble("r").toFloat(), o.getDouble("b").toFloat(),
                                    o.optDouble("rot", 0.0).toFloat(), o.optDouble("op", 1.0).toFloat()
                                )
                            )
                        }
                    }
                    "SHAPE" -> out.add(
                        PdfEditAnnotation.Shape(
                            id, pIdx, col, PdfShapeKind.valueOf(o.getString("kind")),
                            o.getDouble("sx").toFloat(), o.getDouble("sy").toFloat(),
                            o.getDouble("ex").toFloat(), o.getDouble("ey").toFloat(),
                            o.getDouble("sw").toFloat()
                        )
                    )
                    "HYPERLINK" -> out.add(
                        PdfEditAnnotation.Hyperlink(
                            id = id,
                            pageIndex = pIdx,
                            colorArgb = col,
                            leftNorm = o.getDouble("l").toFloat(),
                            topNorm = o.getDouble("t").toFloat(),
                            rightNorm = o.getDouble("r").toFloat(),
                            bottomNorm = o.getDouble("b").toFloat(),
                            url = o.optString("url", ""),
                            targetPageIndex = o.optInt("targetPage", -1),
                            displayText = o.optString("label", ""),
                            linkStyle = o.optInt("linkStyle", 0)
                        )
                    )
                    "INK" -> {
                        val sArr = o.getJSONArray("strokes")
                        val strokes = mutableListOf<List<PdfNormPoint>>()
                        for (j in 0 until sArr.length()) {
                            val pArr = sArr.getJSONArray(j)
                            val pts = mutableListOf<PdfNormPoint>()
                            for (k in 0 until pArr.length()) {
                                val pair = pArr.getJSONArray(k)
                                pts.add(PdfNormPoint(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat()))
                            }
                            if (pts.size >= 2) strokes.add(pts)
                        }
                        if (strokes.isNotEmpty()) {
                            out.add(
                                PdfEditAnnotation.Ink(
                                    id, pIdx, col, o.getDouble("sw").toFloat(),
                                    o.optDouble("op", 1.0).toFloat(), strokes, o.optBoolean("sig", false)
                                )
                            )
                        }
                    }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun clearCheckpoint(documentKey: String) = withContext(ioDispatcher) {
        runCatching { fileFor(documentKey).delete() }
    }
}
