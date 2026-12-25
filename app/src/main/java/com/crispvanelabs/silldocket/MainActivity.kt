package com.crispvanelabs.silldocket

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope

import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.crispvanelabs.silldocket.data.db.SillDocketDatabase
import com.crispvanelabs.silldocket.data.ingest.ExtractedShareImagePayload
import com.crispvanelabs.silldocket.data.ingest.ExtractedSharePayload
import com.crispvanelabs.silldocket.data.ingest.ProductLinkFetcher
import com.crispvanelabs.silldocket.data.ingest.ScreenshotOcrExtractor
import com.crispvanelabs.silldocket.data.ingest.ShareIntentPolicy

import com.crispvanelabs.silldocket.data.ingest.SharedLinkExtractor
import com.crispvanelabs.silldocket.data.markdown.MarkdownFolderSyncEngine
import com.crispvanelabs.silldocket.data.prefs.MarkdownStorageConfig
import com.crispvanelabs.silldocket.data.prefs.MarkdownStoragePreferencesRepository
import com.crispvanelabs.silldocket.data.prefs.ShortcutAction
import com.crispvanelabs.silldocket.data.prefs.ShortcutPreferencesRepository
import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import com.crispvanelabs.silldocket.data.prefs.ThemePreferencesRepository
import com.crispvanelabs.silldocket.data.repo.WishlistRepository
import com.crispvanelabs.silldocket.ui.detail.WishlistPostDetailScreen
import com.crispvanelabs.silldocket.ui.feed.WishlistFeedScreen
import com.crispvanelabs.silldocket.ui.help.HelpScreen
import com.crispvanelabs.silldocket.ui.merchants.MerchantStoresScreen
import com.crispvanelabs.silldocket.ui.settings.SettingsScreen
import com.crispvanelabs.silldocket.ui.tags.TagsScreen
import com.crispvanelabs.silldocket.ui.theme.SillDocketTheme
import com.crispvanelabs.silldocket.ui.theme.dismissKeyboardOnOutsideInteraction
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private enum class AppDestination {
    FEED,
    DETAIL,
    TAGS,
    MERCHANTS,
    SETTINGS,
    HELP
}

class MainActivity : ComponentActivity() {
    private var incomingSharePayload by mutableStateOf<ExtractedSharePayload?>(null)
    private var incomingShareImagePayload by mutableStateOf<ExtractedShareImagePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureIncomingIntent(intent, isRestoredFromSavedState = savedInstanceState != null)

        setContent {
            val prefsRepo = remember { ThemePreferencesRepository(applicationContext) }
            val shortcutRepo = remember { ShortcutPreferencesRepository(applicationContext) }
            val storagePrefs = remember { MarkdownStoragePreferencesRepository(applicationContext) }
            val markdownSync = remember { MarkdownFolderSyncEngine(applicationContext, storagePrefs) }
            val wishlistRepo = remember {
                WishlistRepository(
                    dao = SillDocketDatabase.getInstance(applicationContext).wishlistDao(),
                    markdownSync = markdownSync
                )
            }
            val linkFetcher = remember { ProductLinkFetcher() }
            val screenshotOcrExtractor = remember { ScreenshotOcrExtractor(applicationContext) }

            val themeMode by prefsRepo.themeMode.collectAsState(initial = ThemeMode.AUTO)
            val shortcuts by shortcutRepo.shortcuts.collectAsState(initial = ShortcutAction.defaultMap())
            val storageConfig by storagePrefs.config.collectAsState(
                initial = MarkdownStorageConfig(null, null, true)
            )
            val posts by wishlistRepo.posts.collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

            var destination by remember { mutableStateOf(AppDestination.FEED) }
            var selectedPostId by remember { mutableStateOf<String?>(null) }
            var newPostShortcutTrigger by remember { mutableIntStateOf(0) }
            var externalTagFilter by remember { mutableStateOf<String?>(null) }
            var externalMerchantFilter by remember { mutableStateOf<String?>(null) }
            var markdownSyncStatus by remember { mutableStateOf<String?>(null) }

            suspend fun runBidirectionalSync() {
                markdownSync.syncBidirectionally(
                    loadLocalPosts = { wishlistRepo.currentPosts() },
                    onUpsertFromMarkdown = { parsed -> wishlistRepo.upsertFromMarkdownSync(parsed) },
                    onRecordMarkdownFileName = { postId, fileName ->
                        wishlistRepo.recordMarkdownFileName(postId, fileName)
                    }
                ).fold(
                    onSuccess = { report ->
                        markdownSyncStatus = "Synced (${report.totalMarkdownFiles} .md notes · +${report.writtenCount} written / +${report.importedCount} imported)"
                    },
                    onFailure = { err ->
                        markdownSyncStatus = "Sync warning: ${err.message}"
                    }
                )
            }

            // Live bi-directional folder watcher for default Documents/SillDocket folder
            DisposableEffect(storageConfig.liveSyncEnabled, storageConfig.isUsingAlternateFolder) {
                val observer = if (storageConfig.liveSyncEnabled && !storageConfig.isUsingAlternateFolder) {
                    markdownSync.createLocalFolderObserver {
                        scope.launch { runBidirectionalSync() }
                    }.also { it.startWatching() }
                } else {
                    null
                }
                onDispose {
                    observer?.stopWatching()
                }
            }

            // Near-real-time bi-directional foreground sync loop (supports Google Drive & SAF folders)
            LaunchedEffect(storageConfig.liveSyncEnabled, storageConfig.customTreeUri) {
                runBidirectionalSync()
                if (storageConfig.liveSyncEnabled) {
                    while (isActive) {
                        delay(1500L)
                        runBidirectionalSync()
                    }
                }
            }

            val isDark = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.AUTO -> isSystemInDarkTheme()
            }

            LaunchedEffect(isDark) {
                if (isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
                        navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(
                            android.graphics.Color.WHITE,
                            android.graphics.Color.WHITE
                        ),
                        navigationBarStyle = SystemBarStyle.light(
                            android.graphics.Color.WHITE,
                            android.graphics.Color.WHITE
                        )
                    )
                }
            }

            SillDocketTheme(themeMode = themeMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .dismissKeyboardOnOutsideInteraction()
                        .onPreviewKeyEvent { keyEvent ->
                            val combo = formatKeyEventCombo(keyEvent) ?: return@onPreviewKeyEvent false
                            val matchedAction = shortcuts.entries.firstOrNull { (_, bound) ->
                                bound != null && bound.equals(combo, ignoreCase = true)
                            }?.key ?: return@onPreviewKeyEvent false

                            when (matchedAction) {
                                ShortcutAction.NEW_POST -> {
                                    destination = AppDestination.FEED
                                    newPostShortcutTrigger++
                                    true
                                }
                                ShortcutAction.OPEN_SETTINGS -> {
                                    destination = AppDestination.SETTINGS
                                    true
                                }
                                ShortcutAction.OPEN_HELP -> {
                                    destination = AppDestination.HELP
                                    true
                                }
                            }
                        }
                ) {
                    when (destination) {
                        AppDestination.TAGS -> {
                            TagsScreen(
                                posts = posts,
                                onBack = { destination = AppDestination.FEED },
                                onSelectTagToFilterFeed = { tagName ->
                                    externalTagFilter = tagName
                                    destination = AppDestination.FEED
                                },
                                onRenameTag = { oldName, newName ->
                                    scope.launch { wishlistRepo.renameTag(oldName, newName) }
                                },
                                onDeleteTag = { tagName ->
                                    scope.launch { wishlistRepo.deleteTag(tagName) }
                                }
                            )
                        }
                        AppDestination.MERCHANTS -> {
                            MerchantStoresScreen(
                                posts = posts,
                                onBack = { destination = AppDestination.FEED },
                                onSelectMerchantToFilterFeed = { merchantName ->
                                    externalMerchantFilter = merchantName
                                    destination = AppDestination.FEED
                                }
                            )
                        }
                        AppDestination.SETTINGS -> {
                            SettingsScreen(
                                currentThemeMode = themeMode,
                                shortcuts = shortcuts,
                                posts = posts,
                                storageConfig = storageConfig,
                                markdownSyncStatus = markdownSyncStatus,
                                onBack = { destination = AppDestination.FEED },
                                onSelectThemeMode = { selectedMode ->
                                    scope.launch { prefsRepo.setThemeMode(selectedMode) }
                                },
                                onUpdateShortcut = { action, combo ->
                                    scope.launch { shortcutRepo.setShortcut(action, combo) }
                                },
                                onClearAllShortcuts = {
                                    scope.launch { shortcutRepo.clearAllShortcuts() }
                                },
                                onImportPosts = { imported ->
                                    wishlistRepo.importBackupPosts(imported)
                                },
                                onSelectAlternateFolder = { treeUri, label ->
                                    scope.launch {
                                        storagePrefs.setAlternateFolder(treeUri, label)
                                        runBidirectionalSync()
                                    }
                                },
                                onResetDefaultFolder = {
                                    scope.launch {
                                        storagePrefs.resetToDefaultDocumentsFolder()
                                        runBidirectionalSync()
                                    }
                                },
                                onToggleLiveSync = { enabled ->
                                    scope.launch {
                                        storagePrefs.setLiveSyncEnabled(enabled)
                                    }
                                },
                                onSyncNow = {
                                    scope.launch { runBidirectionalSync() }
                                }
                            )
                        }
                        AppDestination.HELP -> {
                            HelpScreen(
                                onBack = { destination = AppDestination.FEED }
                            )
                        }
                        AppDestination.DETAIL -> {
                            val selectedPost = selectedPostId?.let { id -> posts.firstOrNull { it.id == id } }
                            if (selectedPost != null) {
                                WishlistPostDetailScreen(
                                    post = selectedPost,
                                    onBack = {
                                        selectedPostId = null
                                        destination = AppDestination.FEED
                                    },
                                    onTogglePin = {
                                        scope.launch {
                                            wishlistRepo.togglePinned(selectedPost.id, selectedPost.isPinned)
                                        }
                                    },
                                    onSaveUserNotes = { notes ->
                                        scope.launch {
                                            wishlistRepo.updateUserNotes(selectedPost.id, notes)
                                        }
                                    },
                                    onSaveFullMarkdown = { rawMarkdown ->
                                        wishlistRepo.saveEditedMarkdown(selectedPost, rawMarkdown)
                                    }
                                )
                            } else {
                                destination = AppDestination.FEED
                            }
                        }
                        AppDestination.FEED -> {
                            WishlistFeedScreen(
                                posts = posts,
                                pendingSharePayload = incomingSharePayload,
                                pendingShareImagePayload = incomingShareImagePayload,
                                externalNewPostTrigger = newPostShortcutTrigger,
                                externalTagFilter = externalTagFilter,
                                externalMerchantFilter = externalMerchantFilter,
                                onConsumeExternalTagFilter = { externalTagFilter = null },
                                onConsumeExternalMerchantFilter = { externalMerchantFilter = null },
                                onConsumeSharePayload = { incomingSharePayload = null },
                                onConsumeShareImagePayload = { incomingShareImagePayload = null },
                                onFetchLinkMetadata = { url, fallbackTitle ->
                                    linkFetcher.fetchMetadata(url, fallbackTitle)
                                },
                                onExtractScreenshotMetadata = { imageUri, existingUrl, extraText, extraSubject ->
                                    screenshotOcrExtractor.extractFromImageUri(
                                        imageUri = imageUri,
                                        existingUrl = existingUrl,
                                        extraSharedText = extraText,
                                        extraSharedSubject = extraSubject
                                    )
                                },
                                onOpenTags = { destination = AppDestination.TAGS },
                                onOpenMerchants = { destination = AppDestination.MERCHANTS },
                                onOpenHelp = { destination = AppDestination.HELP },
                                onOpenSettings = { destination = AppDestination.SETTINGS },
                                onSavePost = { draft ->
                                    scope.launch {
                                        wishlistRepo.savePost(
                                            existingId = draft.existingId,
                                            existingCreatedAtEpochMs = draft.existingCreatedAtEpochMs,
                                            title = draft.title,
                                            productUrl = draft.productUrl,
                                            merchantName = draft.merchantName,
                                            price = draft.price,
                                            tags = draft.tags,
                                            targetBuyDate = draft.targetBuyDate,
                                            isPinned = draft.isPinned
                                        )
                                    }
                                },
                                onOpenPostDetail = { post ->
                                    selectedPostId = post.id
                                    destination = AppDestination.DETAIL
                                },
                                onTogglePin = { post ->
                                    scope.launch {
                                        wishlistRepo.togglePinned(post.id, post.isPinned)
                                    }
                                },
                                onDeletePost = { post ->
                                    scope.launch {
                                        wishlistRepo.deletePost(post.id)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent, isRestoredFromSavedState = false)
    }

    private fun captureIncomingIntent(intent: Intent?, isRestoredFromSavedState: Boolean) {
        if (intent?.action != Intent.ACTION_SEND) return
        val isLaunchedFromHistory =
            (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (!ShareIntentPolicy.shouldProcessShareIntent(isRestoredFromSavedState, isLaunchedFromHistory)) {
            return
        }
        val sharedText = ShareIntentPolicy.clampSharedText(readStringExtraSafely(intent, Intent.EXTRA_TEXT))
        val sharedSubject = ShareIntentPolicy.clampSharedText(readStringExtraSafely(intent, Intent.EXTRA_SUBJECT))
        when (ShareIntentPolicy.classifyShareMimeType(intent.type)) {
            ShareIntentPolicy.ShareKind.UNSUPPORTED -> Unit
            ShareIntentPolicy.ShareKind.TEXT -> {
                SharedLinkExtractor.extract(sharedText, sharedSubject)?.let { payload ->
                    incomingSharePayload = payload
                }
            }
            ShareIntentPolicy.ShareKind.IMAGE -> {
                val extraStreamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val clipUri: Uri? = intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                val imageUri: Uri? = extraStreamUri ?: clipUri ?: intent.data
                if (imageUri != null &&
                    ShareIntentPolicy.isAcceptableSharedImageUri(
                        scheme = imageUri.scheme,
                        authority = imageUri.authority,
                        ownPackageName = packageName
                    )
                ) {
                    incomingShareImagePayload = ExtractedShareImagePayload(
                        imageUri = imageUri,
                        extraText = sharedText,
                        extraSubject = sharedSubject
                    )
                }
            }
        }
    }

    /** Extras come from other apps: a malformed / hostile Bundle must never crash the launch. */
    private fun readStringExtraSafely(intent: Intent, key: String): String? {
        return try {
            intent.getCharSequenceExtra(key)?.toString()
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun formatKeyEventCombo(event: KeyEvent): String? {
        if (event.type != KeyEventType.KeyDown) return null
        val keyLabel = AndroidKeyEvent.keyCodeToString(event.nativeKeyEvent.keyCode)
            .removePrefix("KEYCODE_")
            .uppercase()
        if (keyLabel.startsWith("CTRL") || keyLabel.startsWith("ALT") ||
            keyLabel.startsWith("SHIFT") || keyLabel.startsWith("META")
        ) {
            return null
        }
        val parts = mutableListOf<String>()
        if (event.isCtrlPressed) parts.add("CTRL")
        if (event.isAltPressed) parts.add("ALT")
        if (event.isShiftPressed) parts.add("SHIFT")
        if (event.isMetaPressed) parts.add("META")
        if (parts.isEmpty()) return null
        parts.add(keyLabel)
        return parts.joinToString("+")
    }
}
