package com.cantoscribe.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cantoscribe.app.model.AsrModelSpec
import com.cantoscribe.app.model.LanguageMode
import com.cantoscribe.app.model.ScriptMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "cantoscribe_prefs")

data class UserSettings(
    val selectedModel: AsrModelSpec = AsrModelSpec.DEFAULT,
    val languageMode: LanguageMode = LanguageMode.AUTO,
    val scriptMode: ScriptMode = ScriptMode.HK_TRADITIONAL,
    val enablePunctuation: Boolean = true,
    val autoCopyClipboard: Boolean = true,
    val showTimestamps: Boolean = false,
    val saveHistory: Boolean = true,
    val numThreads: Int = 4,
    val autoUnloadMinutes: Int = 2,
    val checkUpdatesOnStartup: Boolean = true,
    val dismissedUpdateTag: String = "",
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val SELECTED_MODEL = stringPreferencesKey("selected_model")
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val SCRIPT_MODE = stringPreferencesKey("script_mode")
        val ENABLE_PUNCTUATION = booleanPreferencesKey("enable_punctuation")
        val AUTO_COPY = booleanPreferencesKey("auto_copy_clipboard")
        val SHOW_TIMESTAMPS = booleanPreferencesKey("show_timestamps")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val NUM_THREADS = intPreferencesKey("num_threads")
        val AUTO_UNLOAD_MINUTES = intPreferencesKey("auto_unload_minutes")
        val CHECK_UPDATES_ON_STARTUP = booleanPreferencesKey("check_updates_on_startup")
        val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            selectedModel = AsrModelSpec.fromId(prefs[Keys.SELECTED_MODEL] ?: AsrModelSpec.DEFAULT.id),
            languageMode = LanguageMode.fromId(prefs[Keys.LANGUAGE_MODE] ?: LanguageMode.AUTO.id),
            scriptMode = ScriptMode.fromId(prefs[Keys.SCRIPT_MODE] ?: ScriptMode.HK_TRADITIONAL.id),
            enablePunctuation = prefs[Keys.ENABLE_PUNCTUATION] ?: true,
            autoCopyClipboard = prefs[Keys.AUTO_COPY] ?: true,
            showTimestamps = prefs[Keys.SHOW_TIMESTAMPS] ?: false,
            saveHistory = prefs[Keys.SAVE_HISTORY] ?: true,
            numThreads = (prefs[Keys.NUM_THREADS] ?: 4).coerceIn(1, 8),
            autoUnloadMinutes = (prefs[Keys.AUTO_UNLOAD_MINUTES] ?: 2).coerceIn(0, 30),
            checkUpdatesOnStartup = prefs[Keys.CHECK_UPDATES_ON_STARTUP] ?: true,
            dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG] ?: "",
        )
    }

    suspend fun setSelectedModel(model: AsrModelSpec) {
        context.dataStore.edit { it[Keys.SELECTED_MODEL] = model.id }
    }

    suspend fun setLanguageMode(mode: LanguageMode) {
        context.dataStore.edit { it[Keys.LANGUAGE_MODE] = mode.id }
    }

    suspend fun setScriptMode(mode: ScriptMode) {
        context.dataStore.edit { it[Keys.SCRIPT_MODE] = mode.id }
    }

    suspend fun setEnablePunctuation(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_PUNCTUATION] = enabled }
    }

    suspend fun setAutoCopyClipboard(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_COPY] = enabled }
    }

    suspend fun setShowTimestamps(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_TIMESTAMPS] = enabled }
    }

    suspend fun setSaveHistory(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setNumThreads(threads: Int) {
        context.dataStore.edit { it[Keys.NUM_THREADS] = threads.coerceIn(1, 8) }
    }

    suspend fun setAutoUnloadMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.AUTO_UNLOAD_MINUTES] = minutes.coerceIn(0, 30) }
    }

    suspend fun setCheckUpdatesOnStartup(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CHECK_UPDATES_ON_STARTUP] = enabled }
    }

    suspend fun setDismissedUpdateTag(tag: String) {
        context.dataStore.edit { it[Keys.DISMISSED_UPDATE_TAG] = tag }
    }
}
