package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.omr.SheetTemplateType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "lmcmarker_prefs")

data class AppSettings(
    val autoCapture: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val activeExamId: Long = -1L,
    val defaultTemplateId: String = SheetTemplateType.BGD_COLOR.id
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val ACTIVE_EXAM_ID = longPreferencesKey("active_exam_id")
        val DEFAULT_TEMPLATE_ID = stringPreferencesKey("default_template_id")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            autoCapture = prefs[Keys.AUTO_CAPTURE] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            activeExamId = prefs[Keys.ACTIVE_EXAM_ID] ?: -1L,
            defaultTemplateId = prefs[Keys.DEFAULT_TEMPLATE_ID] ?: SheetTemplateType.BGD_COLOR.id
        )
    }

    suspend fun setAutoCapture(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_CAPTURE] = enabled }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setActiveExamId(examId: Long) {
        context.settingsDataStore.edit { it[Keys.ACTIVE_EXAM_ID] = examId }
    }

    suspend fun setDefaultTemplateId(templateId: String) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_TEMPLATE_ID] = templateId }
    }
}
