package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "repo2apk_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val GITHUB_TOKEN = stringPreferencesKey("github_pat_token")
        val GITHUB_USERNAME = stringPreferencesKey("github_username")
        val DARK_THEME = booleanPreferencesKey("is_dark_theme")
    }

    val githubToken: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.GITHUB_TOKEN].orEmpty()
    }

    val githubUsername: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.GITHUB_USERNAME].orEmpty()
    }

    val isDarkTheme: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    suspend fun saveGitHubCredentials(token: String, username: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GITHUB_TOKEN] = token.trim()
            prefs[Keys.GITHUB_USERNAME] = username.trim()
        }
    }

    suspend fun clearGitHubCredentials() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.GITHUB_TOKEN)
            prefs.remove(Keys.GITHUB_USERNAME)
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = enabled
        }
    }
}
