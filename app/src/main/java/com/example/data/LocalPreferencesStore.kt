package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sportsPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "sports_athletic_prefs")

class LocalPreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.sportsPrefsDataStore

    val rememberedEmail: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_REMEMBERED_EMAIL].orEmpty()
    }

    val rememberEmailEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_REMEMBER_EMAIL_ENABLED] ?: true
    }

    suspend fun setRememberedEmail(email: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_REMEMBER_EMAIL_ENABLED] = enabled
            if (enabled && email.isNotBlank()) {
                prefs[KEY_REMEMBERED_EMAIL] = email.trim()
            } else if (!enabled) {
                prefs.remove(KEY_REMEMBERED_EMAIL)
            }
        }
    }

    private companion object {
        val KEY_REMEMBERED_EMAIL = stringPreferencesKey("remembered_email")
        val KEY_REMEMBER_EMAIL_ENABLED = booleanPreferencesKey("remember_email_enabled")
    }
}
