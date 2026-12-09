package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ruangkuliah_prefs")

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val selectedWhisperTier: String = "whisper-base",
    val cloudAiConsentGranted: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val autoBookmarkPhrases: List<String> = DEFAULT_AUTO_BOOKMARK_PHRASES,
    val activeRecordingSessionId: Long = -1L,
    val activeRecordingFilePath: String = "",
    val activeRecordingCourseId: Long = -1L
) {
    companion object {
        val DEFAULT_AUTO_BOOKMARK_PHRASES = listOf(
            "Ini penting",
            "Perhatikan baik-baik",
            "Ingat",
            "Ini akan keluar di ujian",
            "Kesimpulannya"
        )
    }
}

class AppPreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val WHISPER_TIER = stringPreferencesKey("whisper_tier")
        val CLOUD_AI_CONSENT = booleanPreferencesKey("cloud_ai_consent")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val AUTO_BOOKMARK_PHRASES = stringPreferencesKey("auto_bookmark_phrases")
        val ACTIVE_REC_SESSION_ID = longPreferencesKey("active_rec_session_id")
        val ACTIVE_REC_FILE_PATH = stringPreferencesKey("active_rec_file_path")
        val ACTIVE_REC_COURSE_ID = longPreferencesKey("active_rec_course_id")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val theme = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.SYSTEM)
        val phrasesJson = prefs[Keys.AUTO_BOOKMARK_PHRASES]
        val phrases = if (phrasesJson.isNullOrBlank()) {
            AppSettings.DEFAULT_AUTO_BOOKMARK_PHRASES
        } else {
            runCatching { Json.decodeFromString<List<String>>(phrasesJson) }
                .getOrDefault(AppSettings.DEFAULT_AUTO_BOOKMARK_PHRASES)
        }
        AppSettings(
            themeMode = theme,
            selectedWhisperTier = prefs[Keys.WHISPER_TIER] ?: "whisper-base",
            cloudAiConsentGranted = prefs[Keys.CLOUD_AI_CONSENT] ?: false,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            autoBookmarkPhrases = phrases,
            activeRecordingSessionId = prefs[Keys.ACTIVE_REC_SESSION_ID] ?: -1L,
            activeRecordingFilePath = prefs[Keys.ACTIVE_REC_FILE_PATH] ?: "",
            activeRecordingCourseId = prefs[Keys.ACTIVE_REC_COURSE_ID] ?: -1L
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setSelectedWhisperTier(tierId: String) {
        context.dataStore.edit { it[Keys.WHISPER_TIER] = tierId }
    }

    suspend fun setCloudAiConsentGranted(granted: Boolean) {
        context.dataStore.edit { it[Keys.CLOUD_AI_CONSENT] = granted }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setAutoBookmarkPhrases(phrases: List<String>) {
        context.dataStore.edit {
            it[Keys.AUTO_BOOKMARK_PHRASES] = Json.encodeToString(phrases.filter { p -> p.isNotBlank() })
        }
    }

    suspend fun saveRecordingCheckpoint(sessionId: Long, courseId: Long, filePath: String) {
        context.dataStore.edit {
            it[Keys.ACTIVE_REC_SESSION_ID] = sessionId
            it[Keys.ACTIVE_REC_COURSE_ID] = courseId
            it[Keys.ACTIVE_REC_FILE_PATH] = filePath
        }
    }

    suspend fun clearRecordingCheckpoint() {
        context.dataStore.edit {
            it[Keys.ACTIVE_REC_SESSION_ID] = -1L
            it[Keys.ACTIVE_REC_COURSE_ID] = -1L
            it[Keys.ACTIVE_REC_FILE_PATH] = ""
        }
    }
}
