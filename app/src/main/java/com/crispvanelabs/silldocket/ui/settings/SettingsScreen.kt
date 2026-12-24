package com.crispvanelabs.silldocket.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.crispvanelabs.silldocket.data.backup.WishlistBackupCodec
import com.crispvanelabs.silldocket.data.prefs.MarkdownStorageConfig
import com.crispvanelabs.silldocket.data.prefs.ShortcutAction
import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.ui.theme.SillDocketButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    currentThemeMode: ThemeMode,
    shortcuts: Map<ShortcutAction, String?>,
    posts: List<WishlistPost>,
    storageConfig: MarkdownStorageConfig,
    markdownSyncStatus: String?,
    onBack: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onUpdateShortcut: (ShortcutAction, String?) -> Unit,
    onClearAllShortcuts: () -> Unit,
    onImportPosts: suspend (List<WishlistPost>) -> Int,
    onSelectAlternateFolder: (treeUri: String, label: String) -> Unit,
    onResetDefaultFolder: () -> Unit,
    onToggleLiveSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var shortcutPanelOpen by remember { mutableStateOf(false) }
    var editingAction by remember { mutableStateOf<ShortcutAction?>(null) }
    var shortcutDraft by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val label = runCatching {
                DocumentFile.fromTreeUri(context, treeUri)?.name
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: treeUri.lastPathSegment ?: "Selected Folder"
            onSelectAlternateFolder(treeUri.toString(), label)
            statusMessage = "Switched Markdown notes folder to \"$label\" and started bi-directional sync."
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val json = WishlistBackupCodec.exportToJson(posts)
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open destination file.")
                    }
                }
                statusMessage = result.fold(
                    onSuccess = { "Exported ${posts.size} wishlist notes to JSON backup." },
                    onFailure = { "Export failed: ${it.message}" }
                )
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val rawResult = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            input.bufferedReader(Charsets.UTF_8).readText()
                        } ?: error("Unable to read selected backup file.")
                    }
                }
                rawResult.fold(
                    onSuccess = { raw ->
                        WishlistBackupCodec.importFromJson(raw).fold(
                            onSuccess = { parsed ->
                                val count = onImportPosts(parsed)
                                statusMessage = "Imported $count wishlist notes and synced Markdown files."
                            },
                            onFailure = { err ->
                                statusMessage = "Import failed: invalid backup file (${err.message})."
                            }
                        )
                    },
                    onFailure = { err ->
                        statusMessage = "Import failed: ${err.message}"
                    }
                )
            }
        }
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = fgColor,
        unfocusedTextColor = fgColor,
        focusedBorderColor = fgColor,
        unfocusedBorderColor = fgColor,
        focusedLabelColor = fgColor,
        unfocusedLabelColor = fgColor,
        cursorColor = fgColor
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = bgColor,
        contentColor = fgColor,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                    },
                    navigationIcon = {
                        SillDocketButton(
                            label = "Back",
                            onClick = onBack,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = bgColor,
                        titleContentColor = fgColor
                    )
                )
                HorizontalDivider(thickness = 1.dp, color = fgColor)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            statusMessage?.let { msg ->
                item(key = "settings_status") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = bgColor,
                        border = BorderStroke(1.5.dp, fgColor)
                    ) {
                        Text(
                            text = msg,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = fgColor
                        )
                    }
                }
            }

            item(key = "appearance_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(1.5.dp, fgColor)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Switch Light/Dark modes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        Text(
                            text = "Choose Light mode, Dark mode, or Auto mode (follows Android system appearance). All app chrome stays pure high-contrast monochrome.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                SillDocketButton(
                                    label = mode.displayLabel,
                                    isSelected = currentThemeMode == mode,
                                    onClick = { onSelectThemeMode(mode) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "markdown_storage_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(1.5.dp, fgColor)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Markdown Notes Folder & Live Sync",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        Text(
                            text = "SillDocket stores one Markdown (.md) note per wishlist product link with full YAML metadata and filenotes. Defaults to Documents/SillDocket, or choose any alternate folder (such as Google Drive) for live bi-directional sync.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor
                        )
                        Text(
                            text = "Active Folder: ${storageConfig.activeFolderDisplayName}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        markdownSyncStatus?.let { syncMsg ->
                            Text(
                                text = syncMsg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SillDocketButton(
                                label = "Choose Alternate Folder",
                                onClick = { folderPickerLauncher.launch(null) }
                            )
                            if (storageConfig.isUsingAlternateFolder) {
                                SillDocketButton(
                                    label = "Use Default Documents Folder",
                                    onClick = {
                                        onResetDefaultFolder()
                                        statusMessage = "Switched back to default Documents/SillDocket folder."
                                    }
                                )
                            }
                            SillDocketButton(
                                label = if (storageConfig.liveSyncEnabled) "Live Bi-Directional Sync" else "Enable Live Sync",
                                isSelected = storageConfig.liveSyncEnabled,
                                onClick = { onToggleLiveSync(!storageConfig.liveSyncEnabled) }
                            )
                            SillDocketButton(
                                label = "Sync Now",
                                onClick = onSyncNow
                            )
                        }
                    }
                }
            }

            item(key = "shortcut_mapping_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(1.5.dp, fgColor)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Hardware Keyboard Shortcuts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        Text(
                            text = "All shortcut keys are unassigned by default. Tap Shortcut Mapping to manually assign optional keyboard combos (e.g., CTRL+N).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor
                        )
                        SillDocketButton(
                            label = "Shortcut Mapping",
                            isSelected = shortcutPanelOpen,
                            onClick = { shortcutPanelOpen = !shortcutPanelOpen }
                        )

                        if (shortcutPanelOpen) {
                            HorizontalDivider(thickness = 1.dp, color = fgColor)
                            ShortcutAction.entries.forEach { action ->
                                val assigned = shortcuts[action]
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = action.displayLabel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = fgColor
                                        )
                                        Text(
                                            text = assigned ?: "Unassigned",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = fgColor
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SillDocketButton(
                                            label = if (editingAction == action) "Editing..." else "Assign Key",
                                            isSelected = editingAction == action,
                                            onClick = {
                                                editingAction = action
                                                shortcutDraft = assigned.orEmpty()
                                            }
                                        )
                                        if (assigned != null) {
                                            SillDocketButton(
                                                label = "Unassign",
                                                onClick = {
                                                    onUpdateShortcut(action, null)
                                                    if (editingAction == action) editingAction = null
                                                }
                                            )
                                        }
                                    }
                                    if (editingAction == action) {
                                        OutlinedTextField(
                                            value = shortcutDraft,
                                            onValueChange = { shortcutDraft = it.uppercase() },
                                            label = { Text("Key combo (e.g. CTRL+N, ALT+H)") },
                                            singleLine = true,
                                            colors = textFieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SillDocketButton(
                                                label = "Save Shortcut",
                                                isSelected = true,
                                                onClick = {
                                                    onUpdateShortcut(action, shortcutDraft.ifBlank { null })
                                                    editingAction = null
                                                    statusMessage = "Updated shortcut for ${action.displayLabel}."
                                                }
                                            )
                                            SillDocketButton(
                                                label = "Cancel",
                                                onClick = { editingAction = null }
                                            )
                                        }
                                    }
                                }
                            }
                            SillDocketButton(
                                label = "Reset All to Unassigned",
                                onClick = {
                                    onClearAllShortcuts()
                                    editingAction = null
                                    statusMessage = "All shortcut keys reset to Unassigned."
                                }
                            )
                        }
                    }
                }
            }

            item(key = "local_backup_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(1.5.dp, fgColor)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Local JSON Backup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        Text(
                            text = "Export a single-file JSON snapshot of your wishlist or import a previous JSON backup.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SillDocketButton(
                                label = "Export JSON",
                                onClick = { exportJsonLauncher.launch("silldocket-backup.json") }
                            )
                            SillDocketButton(
                                label = "Import JSON",
                                onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain")) }
                            )
                        }
                    }
                }
            }
        }
    }
}
