package com.crispvanelabs.silldocket.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val storageValue: String, val displayLabel: String) {
    LIGHT("light", "Light mode"),
    DARK("dark", "Dark mode"),
    AUTO("auto", "Auto mode");

    companion object {
        fun fromStorageValue(raw: String?): ThemeMode {
            return entries.firstOrNull { it.storageValue.equals(raw?.trim(), ignoreCase = true) }
                ?: AUTO
        }
    }
}

private val Context.sillDocketDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "silldocket_preferences"
)

class ThemePreferencesRepository(private val context: Context) {
    private val themeModeKey = stringPreferencesKey("theme_mode")

    val themeMode: Flow<ThemeMode> = context.sillDocketDataStore.data.map { prefs ->
        ThemeMode.fromStorageValue(prefs[themeModeKey])
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.sillDocketDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.storageValue
        }
    }
}
