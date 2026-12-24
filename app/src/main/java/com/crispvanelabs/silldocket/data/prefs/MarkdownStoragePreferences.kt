package com.crispvanelabs.silldocket.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class MarkdownStorageConfig(
    val customTreeUri: String?,
    val customFolderLabel: String?,
    val liveSyncEnabled: Boolean
) {
    val activeFolderDisplayName: String
        get() = customFolderLabel?.takeIf { it.isNotBlank() }
            ?: "Documents/SillDocket (Default)"

    val isUsingAlternateFolder: Boolean
        get() = !customTreeUri.isNullOrBlank()
}

private val Context.markdownStorageDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "silldocket_markdown_storage"
)

class MarkdownStoragePreferencesRepository(private val context: Context) {

    private val customTreeUriKey = stringPreferencesKey("custom_tree_uri")
    private val customFolderLabelKey = stringPreferencesKey("custom_folder_label")
    private val liveSyncEnabledKey = booleanPreferencesKey("live_sync_enabled")

    val config: Flow<MarkdownStorageConfig> = context.markdownStorageDataStore.data.map { prefs ->
        MarkdownStorageConfig(
            customTreeUri = prefs[customTreeUriKey]?.ifBlank { null },
            customFolderLabel = prefs[customFolderLabelKey]?.ifBlank { null },
            liveSyncEnabled = prefs[liveSyncEnabledKey] ?: true
        )
    }

    suspend fun currentConfig(): MarkdownStorageConfig = config.first()

    suspend fun setAlternateFolder(treeUri: String, displayLabel: String) {
        context.markdownStorageDataStore.edit { prefs ->
            prefs[customTreeUriKey] = treeUri
            prefs[customFolderLabelKey] = displayLabel
        }
    }

    suspend fun resetToDefaultDocumentsFolder() {
        context.markdownStorageDataStore.edit { prefs ->
            prefs.remove(customTreeUriKey)
            prefs.remove(customFolderLabelKey)
        }
    }

    suspend fun setLiveSyncEnabled(enabled: Boolean) {
        context.markdownStorageDataStore.edit { prefs ->
            prefs[liveSyncEnabledKey] = enabled
        }
    }
}
