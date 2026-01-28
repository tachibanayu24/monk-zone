package com.tachibanayu24.monkzone.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object PreferencesKeys {
        val RSSI_THRESHOLD = intPreferencesKey("rssi_threshold")
        val TEMP_UNLOCK_MINUTES = intPreferencesKey("temp_unlock_minutes")
        val SERVICE_ENABLED = booleanPreferencesKey("service_enabled")
        val OVERLAY_MESSAGE = stringPreferencesKey("overlay_message")
        val ESCAPE_PHRASE = stringPreferencesKey("escape_phrase")
    }

    val rssiThreshold: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.RSSI_THRESHOLD] ?: DEFAULT_RSSI_THRESHOLD
    }

    val tempUnlockMinutes: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.TEMP_UNLOCK_MINUTES] ?: DEFAULT_TEMP_UNLOCK_MINUTES
    }

    val serviceEnabled: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.SERVICE_ENABLED] ?: false
    }

    val overlayMessage: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.OVERLAY_MESSAGE] ?: DEFAULT_OVERLAY_MESSAGE
    }

    val escapePhrase: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.ESCAPE_PHRASE] ?: DEFAULT_ESCAPE_PHRASE
    }

    suspend fun setRssiThreshold(value: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.RSSI_THRESHOLD] = value
        }
    }

    suspend fun setTempUnlockMinutes(value: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.TEMP_UNLOCK_MINUTES] = value
        }
    }

    suspend fun setServiceEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SERVICE_ENABLED] = enabled
        }
    }

    suspend fun setOverlayMessage(message: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.OVERLAY_MESSAGE] = message
        }
    }

    suspend fun setEscapePhrase(phrase: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.ESCAPE_PHRASE] = phrase
        }
    }

    companion object {
        const val DEFAULT_RSSI_THRESHOLD = -70 // dBm
        const val DEFAULT_TEMP_UNLOCK_MINUTES = 5
        const val DEFAULT_OVERLAY_MESSAGE = "修行の時間です。スマホを置いて、今この瞬間に集中しましょう"
        const val DEFAULT_ESCAPE_PHRASE = "ごめんなさい"
    }
}
