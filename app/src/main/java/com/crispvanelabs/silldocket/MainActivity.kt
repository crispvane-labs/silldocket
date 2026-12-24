package com.crispvanelabs.silldocket

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.crispvanelabs.silldocket.data.ingest.ExtractedSharePayload
import com.crispvanelabs.silldocket.data.ingest.ProductLinkFetcher
import com.crispvanelabs.silldocket.data.ingest.SharedLinkExtractor
import com.crispvanelabs.silldocket.data.media.PrivateMediaStore
import com.crispvanelabs.silldocket.data.prefs.ShortcutAction
import com.crispvanelabs.silldocket.data.prefs.ShortcutPreferencesRepository
import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import com.crispvanelabs.silldocket.data.prefs.ThemePreferencesRepository
import com.crispvanelabs.silldocket.data.repo.WishlistRepository
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.ui.detail.WishlistPostDetailScreen
import com.crispvanelabs.silldocket.ui.feed.WishlistFeedScreen
import com.crispvanelabs.silldocket.ui.help.HelpScreen
import com.crispvanelabs.silldocket.ui.settings.SettingsScreen
import com.crispvanelabs.silldocket.ui.theme.SillDocketTheme
import kotlinx.coroutines.launch

private enum class AppDestination {
    FEED,
    DETAIL,
    SETTINGS,
    HELP
}

class MainActivity : ComponentActivity() {
    private var incomingSharePayload by mutableStateOf<ExtractedSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureShareIntent(intent)

        setContent {
            val prefsRepo = remember { ThemePreferencesRepository(applicationContext) }
            val shortcutRepo = remember { ShortcutPreferencesRepository(applicationContext) }
            val mediaStore = remember { PrivateMediaStore(applicationContext) }
            val wishlistRepo = remember {
                WishlistRepository(
                    dao = SillDocketDatabase.getInstance(applicationContext).wishlistDao(),
                    mediaStore = mediaStore
                )
            }
            val linkFetcher = remember { ProductLinkFetcher() }

            val themeMode by prefsRepo.themeMode.collectAsState(initial = ThemeMode.AUTO)
            val shortcuts by shortcutRepo.shortcuts.collectAsState(initial = ShortcutAction.defaultMap())
            val posts by wishlistRepo.posts.collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

            var destination by remember { mutableStateOf(AppDestination.FEED) }
            var selectedPostId by remember { mutableStateOf<String?>(null) }
            var newPostShortcutTrigger by remember { mutableIntStateOf(0) }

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
                        AppDestination.SETTINGS -> {
                            SettingsScreen(
                                currentThemeMode = themeMode,
                                shortcuts = shortcuts,
                                posts = posts,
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
                                    mediaStore = mediaStore,
                                    onBack = {
                                        selectedPostId = null
                                        destination = AppDestination.FEED
                                    },
                                    onTogglePin = {
                                        scope.launch {
                                            wishlistRepo.togglePinned(selectedPost.id, selectedPost.isPinned)
                                        }
                                    },
                                    onAddTextBlock = { blockType, text ->
                                        scope.launch {
                                            wishlistRepo.addTextBlock(selectedPost.id, blockType, text)
                                        }
                                    },
                                    onAttachPhoto = { uri ->
                                        runCatching {
                                            val imported = mediaStore.importExifStrippedPhoto(selectedPost.id, uri)
                                            wishlistRepo.addMediaBlock(selectedPost.id, PostBlockType.IMAGE, imported)
                                        }
                                    },
                                    onAttachPdf = { uri ->
                                        runCatching {
                                            val imported = mediaStore.importPrivatePdf(selectedPost.id, uri)
                                            wishlistRepo.addMediaBlock(selectedPost.id, PostBlockType.PDF_FILE, imported)
                                        }
                                    },
                                    onToggleChecklist = { block ->
                                        scope.launch {
                                            wishlistRepo.toggleChecklistBlock(selectedPost.id, block.id, block.isChecked)
                                        }
                                    },
                                    onDeleteBlock = { block ->
                                        scope.launch {
                                            wishlistRepo.deleteBlock(selectedPost.id, block)
                                        }
                                    },
                                    onSwapBlocks = { first, second ->
                                        scope.launch {
                                            wishlistRepo.swapBlocks(selectedPost.id, first, second)
                                        }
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
                                externalNewPostTrigger = newPostShortcutTrigger,
                                onConsumeSharePayload = { incomingSharePayload = null },
                                onFetchLinkMetadata = { url, fallbackTitle ->
                                    linkFetcher.fetchMetadata(url, fallbackTitle)
                                },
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
                                            imageUrl = draft.imageUrl,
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
        captureShareIntent(intent)
    }

    private fun captureShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
            SharedLinkExtractor.extract(sharedText, sharedSubject)?.let { payload ->
                incomingSharePayload = payload
            }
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
