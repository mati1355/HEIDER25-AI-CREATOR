package com.heider.aicreator

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "heider_ai_settings")

data class ServerSettings(
    val serverUrl: String = "http://192.168.1.100:8000",
    val apiKey: String = ""
)

class PreferencesStore(private val context: Context) {
    private val keyUrl = stringPreferencesKey("server_url")
    private val keyApi = stringPreferencesKey("api_key")

    val settingsFlow: Flow<ServerSettings> = context.dataStore.data.map { prefs ->
        ServerSettings(
            serverUrl = prefs[keyUrl] ?: "http://192.168.1.100:8000",
            apiKey = prefs[keyApi] ?: ""
        )
    }

    suspend fun save(serverUrl: String, apiKey: String) {
        context.dataStore.edit { prefs ->
            prefs[keyUrl] = serverUrl.trim()
            prefs[keyApi] = apiKey.trim()
        }
    }
}
