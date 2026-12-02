package com.homeland.sync.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "homeland_settings")

data class AppSettings(
    val remoteEndpoint: String = DEFAULT_REMOTE_ENDPOINT,
    val uploader: String = DEFAULT_UPLOADER,
    val fakeMode: Boolean = true,
) {
    companion object {
        const val DEFAULT_REMOTE_ENDPOINT = "http://192.168.1.100:8080/"
        const val DEFAULT_UPLOADER = ""
    }
}

class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore
    private val endpointKey = stringPreferencesKey("remote_endpoint")
    private val uploaderKey = stringPreferencesKey("uploader")

    val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            AppSettings(
                remoteEndpoint = preferences[endpointKey] ?: AppSettings.DEFAULT_REMOTE_ENDPOINT,
                uploader = preferences[uploaderKey] ?: AppSettings.DEFAULT_UPLOADER,
                fakeMode = true,
            )
        }

    suspend fun updateServerConfig(endpoint: String, uploader: String) {
        dataStore.edit { preferences ->
            preferences[endpointKey] = endpoint.trim()
            preferences[uploaderKey] = uploader.trim()
        }
    }
}
