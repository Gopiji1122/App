package com.example.data.db

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "pdf_studio_prefs")

enum class AppThemeMode { SYSTEM, LIGHT, DARK }
enum class PageAppearanceMode { ORIGINAL, WARM_PAPER, SEPIA, NIGHT_INVERT }
enum class ReaderViewMode { CONTINUOUS, SINGLE_PAGE, TWO_PAGE }
enum class ReaderFitMode { FIT_WIDTH, FIT_PAGE, ACTUAL_SIZE }
enum class OcrLanguage(val label: String) {
    ENGLISH("English"),
    HINDI("Hindi (Devanagari)"),
    MIXED("Hindi + English")
}

data class StudioSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val pageAppearance: PageAppearanceMode = PageAppearanceMode.ORIGINAL,
    val readerViewMode: ReaderViewMode = ReaderViewMode.CONTINUOUS,
    val readerFitMode: ReaderFitMode = ReaderFitMode.FIT_WIDTH,
    val aiAssistanceEnabled: Boolean = true,
    val aiPrivacyAcknowledged: Boolean = false,
    val defaultOcrLanguage: OcrLanguage = OcrLanguage.MIXED,
    val ttsSpeed: Float = 1.0f
)

class StudioPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PAGE_APPEARANCE = stringPreferencesKey("page_appearance")
        val READER_VIEW_MODE = stringPreferencesKey("reader_view_mode")
        val READER_FIT_MODE = stringPreferencesKey("reader_fit_mode")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val AI_PRIVACY_ACK = booleanPreferencesKey("ai_privacy_ack")
        val OCR_LANGUAGE = stringPreferencesKey("ocr_language")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
    }

    val settingsFlow: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        StudioSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() } ?: AppThemeMode.SYSTEM,
            pageAppearance = prefs[Keys.PAGE_APPEARANCE]?.let { runCatching { PageAppearanceMode.valueOf(it) }.getOrNull() } ?: PageAppearanceMode.ORIGINAL,
            readerViewMode = prefs[Keys.READER_VIEW_MODE]?.let { runCatching { ReaderViewMode.valueOf(it) }.getOrNull() } ?: ReaderViewMode.CONTINUOUS,
            readerFitMode = prefs[Keys.READER_FIT_MODE]?.let { runCatching { ReaderFitMode.valueOf(it) }.getOrNull() } ?: ReaderFitMode.FIT_WIDTH,
            aiAssistanceEnabled = prefs[Keys.AI_ENABLED] ?: true,
            aiPrivacyAcknowledged = prefs[Keys.AI_PRIVACY_ACK] ?: false,
            defaultOcrLanguage = prefs[Keys.OCR_LANGUAGE]?.let { runCatching { OcrLanguage.valueOf(it) }.getOrNull() } ?: OcrLanguage.MIXED,
            ttsSpeed = prefs[Keys.TTS_SPEED] ?: 1.0f
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.studioDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setPageAppearance(mode: PageAppearanceMode) {
        context.studioDataStore.edit { it[Keys.PAGE_APPEARANCE] = mode.name }
    }

    suspend fun setReaderViewMode(mode: ReaderViewMode) {
        context.studioDataStore.edit { it[Keys.READER_VIEW_MODE] = mode.name }
    }

    suspend fun setReaderFitMode(mode: ReaderFitMode) {
        context.studioDataStore.edit { it[Keys.READER_FIT_MODE] = mode.name }
    }

    suspend fun setAiAssistanceEnabled(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.AI_ENABLED] = enabled }
    }

    suspend fun setAiPrivacyAcknowledged(ack: Boolean) {
        context.studioDataStore.edit { it[Keys.AI_PRIVACY_ACK] = ack }
    }

    suspend fun setDefaultOcrLanguage(lang: OcrLanguage) {
        context.studioDataStore.edit { it[Keys.OCR_LANGUAGE] = lang.name }
    }

    suspend fun setTtsSpeed(speed: Float) {
        context.studioDataStore.edit { it[Keys.TTS_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }
}
