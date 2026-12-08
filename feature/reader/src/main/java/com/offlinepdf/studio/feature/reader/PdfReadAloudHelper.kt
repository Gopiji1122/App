package com.offlinepdf.studio.feature.reader

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/**
 * 100% offline Read Aloud (Text-to-Speech) helper for reading PDF pages aloud.
 */
class PdfReadAloudHelper(
    context: Context,
    private val onStateChanged: (Boolean) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = onStateChanged(true)
                    override fun onDone(utteranceId: String?) = onStateChanged(false)
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = onStateChanged(false)
                })
                pendingText?.let { text ->
                    pendingText = null
                    speakInternal(text)
                }
            }
        }
    }

    fun speak(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            onStateChanged(false)
            return
        }
        if (!ready) {
            pendingText = cleaned
            return
        }
        speakInternal(cleaned)
    }

    private fun speakInternal(text: String) {
        val engine = tts ?: return
        val chunks = text.chunked(2800)
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunk, mode, null, "aura_tts_${UUID.randomUUID()}")
        }
        onStateChanged(true)
    }

    fun stop() {
        pendingText = null
        runCatching { tts?.stop() }
        onStateChanged(false)
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }
}
