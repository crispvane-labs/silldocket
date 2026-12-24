package com.crispvanelabs.silldocket.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ShortcutAction(val keyName: String, val displayLabel: String) {
    NEW_POST("shortcut_new_post", "New Wishlist Post"),
    OPEN_SETTINGS("shortcut_open_settings", "Open Settings"),
    OPEN_HELP("shortcut_open_help", "Open Help");

    companion object {
        /**
         * All shortcut keys are intentionally unassigned by default until explicitly
         * configured by the user in Settings -> Shortcut Mapping.
         */
        fun defaultMap(): Map<ShortcutAction, String?> = entries.associateWith { null }
    }
}

private val Context.shortcutDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "silldocket_shortcuts"
)

class ShortcutPreferencesRepository(private val context: Context) {

    val shortcuts: Flow<Map<ShortcutAction, String?>> = context.shortcutDataStore.data.map { prefs ->
        ShortcutAction.entries.associateWith { action ->
            prefs[stringPreferencesKey(action.keyName)]?.trim()?.ifEmpty { null }
        }
    }

    suspend fun setShortcut(action: ShortcutAction, combo: String?) {
        val prefKey = stringPreferencesKey(action.keyName)
        val clean = combo?.trim()?.uppercase()?.ifEmpty { null }
        context.shortcutDataStore.edit { prefs ->
            if (clean == null) {
                prefs.remove(prefKey)
            } else {
                prefs[prefKey] = clean
            }
        }
    }

    suspend fun clearAllShortcuts() {
        context.shortcutDataStore.edit { prefs ->
            ShortcutAction.entries.forEach { action ->
                prefs.remove(stringPreferencesKey(action.keyName))
            }
        }
    }
}
