package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

/**
 * Manages app-private image and exported PDF storage plus Play-compliant FileProvider URIs.
 */
class LocalFileStorage(private val context: Context) {

    val scansDir: File by lazy {
        File(context.filesDir, "scans").apply { mkdirs() }
    }

    val exportsDir: File by lazy {
        File(context.filesDir, "exports").apply { mkdirs() }
    }

    fun createRawImageFile(prefix: String = "raw"): File =
        File(scansDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")

    fun createProcessedImageFile(prefix: String = "scan"): File =
        File(scansDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")

    fun createExportPdfFile(title: String): File {
        val safeName = title.trim()
            .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
            .replace(Regex("\\s+"), "_")
            .ifBlank { "PDF_Scan" }
            .take(40)
        return File(exportsDir, "${safeName}_${System.currentTimeMillis()}.pdf")
    }

    fun saveBitmapAsJpeg(bitmap: Bitmap, file: File, quality: Int = 92): File {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), out)
        }
        return file
    }

    fun copyUriToRawFile(uri: Uri): File? {
        return runCatching {
            val dest = createRawImageFile("import")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            dest
        }.getOrNull()
    }

    fun decodeSampledBitmap(path: String, maxDimension: Int = 2200): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / inSampleSize > maxDimension * 1.5f) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, decodeOpts)
    }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists()) file.delete()
        }
    }

    fun getShareableUri(file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }
}
