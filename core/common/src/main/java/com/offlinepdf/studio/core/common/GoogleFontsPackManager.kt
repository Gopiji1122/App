package com.offlinepdf.studio.core.common

import android.content.Context
import android.graphics.Typeface
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Free, zero-backend, on-demand Google Fonts Pack manager.
 * Downloads open-source metric-compatible document fonts directly from Google Fonts GitHub
 * into app-private storage (filesDir/font_pack/) and caches Typeface instances for 90Hz rendering.
 * Never uploads any user data; gracefully falls back to Android system fonts when offline.
 */
@Singleton
class GoogleFontsPackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private data class FontVariantSpec(
        val fileName: String,
        val githubPath: String
    )

    private val fontDir: File by lazy {
        File(context.filesDir, "font_pack").apply { mkdirs() }
    }

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    private val specs: Map<String, FontVariantSpec> = mapOf(
        // Carlito — metric-identical Calibri replacement (Sans-Serif)
        "carlito_regular" to FontVariantSpec("Carlito-Regular.ttf", "ofl/carlito/Carlito-Regular.ttf"),
        "carlito_bold" to FontVariantSpec("Carlito-Bold.ttf", "ofl/carlito/Carlito-Bold.ttf"),
        "carlito_italic" to FontVariantSpec("Carlito-Italic.ttf", "ofl/carlito/Carlito-Italic.ttf"),
        "carlito_bolditalic" to FontVariantSpec("Carlito-BoldItalic.ttf", "ofl/carlito/Carlito-BoldItalic.ttf"),
        // Tinos — metric-identical Times New Roman replacement (Serif)
        "tinos_regular" to FontVariantSpec("Tinos-Regular.ttf", "ofl/tinos/Tinos-Regular.ttf"),
        "tinos_bold" to FontVariantSpec("Tinos-Bold.ttf", "ofl/tinos/Tinos-Bold.ttf"),
        "tinos_italic" to FontVariantSpec("Tinos-Italic.ttf", "ofl/tinos/Tinos-Italic.ttf"),
        "tinos_bolditalic" to FontVariantSpec("Tinos-BoldItalic.ttf", "ofl/tinos/Tinos-BoldItalic.ttf"),
        // Lato — clean humanist Sans-Serif (Arial / Helvetica / Segoe style)
        "lato_regular" to FontVariantSpec("Lato-Regular.ttf", "ofl/lato/Lato-Regular.ttf"),
        "lato_bold" to FontVariantSpec("Lato-Bold.ttf", "ofl/lato/Lato-Bold.ttf"),
        "lato_italic" to FontVariantSpec("Lato-Italic.ttf", "ofl/lato/Lato-Italic.ttf"),
        "lato_bolditalic" to FontVariantSpec("Lato-BoldItalic.ttf", "ofl/lato/Lato-BoldItalic.ttf"),
        // Cousine — metric-identical Courier New replacement (Monospace)
        "cousine_regular" to FontVariantSpec("Cousine-Regular.ttf", "ofl/cousine/Cousine-Regular.ttf"),
        "cousine_bold" to FontVariantSpec("Cousine-Bold.ttf", "ofl/cousine/Cousine-Bold.ttf"),
        "cousine_italic" to FontVariantSpec("Cousine-Italic.ttf", "ofl/cousine/Cousine-Italic.ttf"),
        "cousine_bolditalic" to FontVariantSpec("Cousine-BoldItalic.ttf", "ofl/cousine/Cousine-BoldItalic.ttf"),
        // Hind — crisp Devanagari + Latin font for Hindi & bilingual Indian scans
        "hind_regular" to FontVariantSpec("Hind-Regular.ttf", "ofl/hind/Hind-Regular.ttf"),
        "hind_bold" to FontVariantSpec("Hind-Bold.ttf", "ofl/hind/Hind-Bold.ttf")
    )

    fun isPackReady(): Boolean {
        val coreKeys = listOf("carlito_regular", "tinos_regular", "lato_regular", "cousine_regular", "hind_regular")
        return coreKeys.all { key ->
            val spec = specs[key] ?: return@all false
            val f = File(fontDir, spec.fileName)
            f.exists() && f.length() > 16_000L
        }
    }

    /**
     * Downloads any missing fonts from Google Fonts GitHub raw CDN (100% free, zero API keys).
     * Returns the count of successfully available font files on disk.
     */
    suspend fun ensureFontPackDownloaded(
        onProgress: (downloaded: Int, total: Int) -> Unit = { _, _ -> }
    ): Int = withContext(ioDispatcher) {
        val entries = specs.values.toList()
        var availableCount = 0
        entries.forEachIndexed { idx, spec ->
            val dest = File(fontDir, spec.fileName)
            if (dest.exists() && dest.length() > 16_000L) {
                availableCount++
                onProgress(idx + 1, entries.size)
                return@forEachIndexed
            }
            val downloaded = downloadSingleFont(spec, dest)
            if (downloaded) {
                availableCount++
            }
            onProgress(idx + 1, entries.size)
        }
        availableCount
    }

    private fun downloadSingleFont(spec: FontVariantSpec, dest: File): Boolean {
        val urlStr = "https://raw.githubusercontent.com/google/fonts/main/${spec.githubPath}"
        val tmp = File(fontDir, "${spec.fileName}.tmp")
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching false
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, 32 * 1024)
                    }
                }
                if (tmp.length() < 16_000L) {
                    tmp.delete()
                    return@runCatching false
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                true
            } finally {
                conn.disconnect()
            }
        }.getOrElse {
            runCatching { tmp.delete() }
            false
        }
    }

    /**
     * Resolves a cached Typeface for live Canvas & high-DPI PDF stamp rendering.
     * Falls back seamlessly to Android system Sans/Serif/Monospace if offline or not yet downloaded.
     */
    fun resolveTypeface(family: String, isBold: Boolean, isItalic: Boolean): Typeface {
        val normFam = family.trim().lowercase()
        val styleSuffix = when {
            isBold && isItalic -> "bolditalic"
            isBold -> "bold"
            isItalic -> "italic"
            else -> "regular"
        }
        val cacheKey = "${normFam}_$styleSuffix"
        typefaceCache[cacheKey]?.let { return it }

        val specKey = when (normFam) {
            "carlito", "calibri" -> "carlito_$styleSuffix"
            "tinos", "times" -> "tinos_$styleSuffix"
            "lato", "arial", "helvetica" -> "lato_$styleSuffix"
            "cousine", "courier" -> "cousine_$styleSuffix"
            "hind", "devanagari", "hindi" -> if (isBold) "hind_bold" else "hind_regular"
            else -> null
        }

        val resolved: Typeface = if (specKey != null) {
            val file = specs[specKey]?.let { File(fontDir, it.fileName) }
                ?: specs["${normFam}_regular"]?.let { File(fontDir, it.fileName) }
            if (file != null && file.exists() && file.length() > 16_000L) {
                runCatching {
                    val base = Typeface.createFromFile(file)
                    if (normFam == "hind" && isItalic) {
                        Typeface.create(base, if (isBold) Typeface.BOLD_ITALIC else Typeface.ITALIC)
                    } else {
                        base
                    }
                }.getOrElse { fallbackSystemTypeface(normFam, isBold, isItalic) }
            } else {
                fallbackSystemTypeface(normFam, isBold, isItalic)
            }
        } else {
            fallbackSystemTypeface(normFam, isBold, isItalic)
        }

        typefaceCache[cacheKey] = resolved
        return resolved
    }

    private fun fallbackSystemTypeface(normFam: String, isBold: Boolean, isItalic: Boolean): Typeface {
        val base = when (normFam) {
            "serif", "tinos", "times" -> Typeface.SERIF
            "mono", "cousine", "courier" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, style)
    }

    companion object {
        val SUPPORTED_FAMILIES = listOf("Carlito", "Tinos", "Lato", "Cousine", "Hind", "Sans", "Serif", "Mono")

        fun isCustomOrNonBase14Font(family: String): Boolean {
            return family.trim().lowercase() in setOf("carlito", "tinos", "lato", "cousine", "hind")
        }
    }
}
