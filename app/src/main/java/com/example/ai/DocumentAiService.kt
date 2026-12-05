package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "DocumentAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class AiMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

enum class DocumentAiQuickAction(val label: String, val promptTemplate: String) {
    SUMMARIZE(
        "Summarize",
        "Provide a clear, structured summary of this document. Separate 'Extracted Facts (with page references)' from 'Generated Summary'."
    ),
    KEY_FACTS(
        "Key Dates & Amounts",
        "Extract all key dates, names, monetary amounts, deadlines, and section references verbatim from the document with exact page numbers. Do not invent missing values."
    ),
    STUDY_NOTES(
        "Study Notes & TOC",
        "Create a concise table of contents and structured study notes referencing exact page numbers."
    ),
    EXPLAIN_SIMPLE(
        "Simplify Passage",
        "Explain the most dense or technical clauses of this document in clear, plain language while citing the exact page numbers."
    ),
    TRANSLATE_HINDI(
        "Translate to Hindi",
        "Translate the main content and key points of this document accurately into clear Hindi (Devanagari), preserving page references."
    )
}

/**
 * Optional Document AI Assistant powered by Firebase AI Logic.
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL) and split coroutine timeouts.
 */
class DocumentAiService {

    private val systemPrompt = content {
        text(
            "You are the optional Document Assistant inside PDF Studio. " +
                "STRICT QUALITY & TRUST RULES:\n" +
                "1. Always cite page numbers like [Page 3] whenever referencing document content.\n" +
                "2. Clearly label 'Extracted Facts' separately from 'Generated Summary / Analysis'.\n" +
                "3. NEVER invent facts, dates, names, or amounts that are not present in the provided text. If information is missing or the page is unreadable/image-only, state that clearly.\n" +
                "4. Keep responses concise, calm, and well-structured."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamDocumentQuery(
        documentTitle: String,
        pagesText: List<String>,
        userQuestion: String,
        onPartialText: (String) -> Unit
    ): Result<String> {
        return try {
            val truncatedWarning = StringBuilder()
            val contextBuilder = StringBuilder()
            contextBuilder.appendLine("Document: $documentTitle (Total pages: ${pagesText.size})")
            var totalChars = 0
            val charBudget = 36_000
            var includedPages = 0
            for ((idx, text) in pagesText.withIndex()) {
                val clean = text.trim()
                val pageBlock = if (clean.isEmpty()) {
                    "--- Page ${idx + 1} ---\n[No embedded text — scanned or image-only page]\n"
                } else {
                    "--- Page ${idx + 1} ---\n$clean\n"
                }
                if (totalChars + pageBlock.length > charBudget) {
                    truncatedWarning.append("Note: Document truncated after page $includedPages due to length limits.")
                    break
                }
                contextBuilder.append(pageBlock)
                totalChars += pageBlock.length
                includedPages++
            }

            val fullPrompt = buildString {
                appendLine(contextBuilder.toString())
                if (truncatedWarning.isNotEmpty()) appendLine(truncatedWarning.toString())
                appendLine()
                appendLine("User Request: $userQuestion")
            }

            val resultText = runWithFallback { model ->
                val acc = StringBuilder()
                model.generateContentStream(fullPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        onPartialText(acc.toString())
                    }
                }
                acc.toString()
            }

            if (resultText.isBlank()) {
                Result.failure(IllegalStateException("Assistant returned an empty response."))
            } else {
                Result.success(resultText)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI streaming timed out after fallback", e)
            Result.failure(Exception("Assistant request timed out. Please try again with fewer pages or a shorter question."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI streaming failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Document AI request failed."))
        }
    }
}
