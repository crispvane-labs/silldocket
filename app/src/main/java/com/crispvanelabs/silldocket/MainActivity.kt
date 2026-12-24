package com.crispvanelabs.silldocket

import android.content.Intent
import android.net.Uri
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
import com.crispvanelabs.silldocket.data.blogger.BloggerApiV3Client
import com.crispvanelabs.silldocket.data.blogger.BloggerBlogSummary
import com.crispvanelabs.silldocket.data.blogger.BloggerDraftSyncResult
import com.crispvanelabs.silldocket.data.blogger.BloggerSyncConfig
import com.crispvanelabs.silldocket.data.blogger.BloggerSyncStore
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

private data class OAuthCallbackPayload(
    val code: String?,
    val state: String?,
    val error: String?
)

class MainActivity : ComponentActivity() {
    private var incomingSharePayload by mutableStateOf<ExtractedSharePayload?>(null)
    private var incomingOAuthCallback by mutableStateOf<OAuthCallbackPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureIncomingIntent(intent)

        setContent {
            val prefsRepo = remember { ThemePreferencesRepository(applicationContext) }
            val shortcutRepo = remember { ShortcutPreferencesRepository(applicationContext) }
            val bloggerStore = remember { BloggerSyncStore(applicationContext) }
            val bloggerClient = remember { BloggerApiV3Client() }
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
            val bloggerConfig by bloggerStore.config.collectAsState(
                initial = BloggerSyncConfig("", false, null, null)
            )
            val posts by wishlistRepo.posts.collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

            var destination by remember { mutableStateOf(AppDestination.FEED) }
            var selectedPostId by remember { mutableStateOf<String?>(null) }
            var newPostShortcutTrigger by remember { mutableIntStateOf(0) }
            var availableBlogs by remember { mutableStateOf<List<BloggerBlogSummary>>(emptyList()) }
            var bloggerStatusMessage by remember { mutableStateOf<String?>(null) }

            suspend fun resolveValidAccessToken(): Result<String> {
                val currentToken = bloggerStore.getAccessToken()
                    ?: return Result.failure(IllegalStateException("Blogger account is not connected."))
                if (!bloggerStore.isTokenExpired()) return Result.success(currentToken)
                val refreshToken = bloggerStore.getRefreshToken()
                    ?: return Result.failure(IllegalStateException("Session expired. Reconnect Blogger in Settings."))
                return bloggerClient.refreshAccessToken(bloggerConfig.oauthClientId, refreshToken)
                    .map { refreshed ->
                        bloggerStore.saveTokens(
                            accessToken = refreshed.accessToken,
                            refreshToken = refreshed.refreshToken,
                            expiresInSeconds = refreshed.expiresInSeconds
                        )
                        refreshed.accessToken
                    }
            }

            fun loadBlogs() {
                scope.launch {
                    bloggerStatusMessage = "Loading your Blogger blogs..."
                    val tokenResult = resolveValidAccessToken()
                    tokenResult.fold(
                        onSuccess = { token ->
                            bloggerClient.listUserBlogs(token).fold(
                                onSuccess = { blogs ->
                                    availableBlogs = blogs
                                    bloggerStatusMessage = if (blogs.isEmpty()) {
                                        "Connected, but no blogs were found on this Blogger account."
                                    } else {
                                        "Loaded ${blogs.size} blog(s). Select one below for private draft sync."
                                    }
                                },
                                onFailure = { err ->
                                    bloggerStatusMessage = err.message ?: "Failed to load blogs."
                                }
                            )
                        },
                        onFailure = { err ->
                            bloggerStatusMessage = err.message ?: "Authentication required."
                        }
                    )
                }
            }

            LaunchedEffect(incomingOAuthCallback) {
                val callback = incomingOAuthCallback ?: return@LaunchedEffect
                incomingOAuthCallback = null
                destination = AppDestination.SETTINGS

                if (!callback.error.isNullOrBlank()) {
                    bloggerStatusMessage = "Blogger authorization cancelled or denied (${callback.error})."
                    return@LaunchedEffect
                }
                val code = callback.code
                val pkce = bloggerStore.consumePendingPkce()
                if (code.isNullOrBlank() || pkce == null || pkce.third != callback.state) {
                    bloggerStatusMessage = "OAuth state mismatch or missing authorization code. Please retry."
                    return@LaunchedEffect
                }

                bloggerStatusMessage = "Completing Blogger OAuth 2.0 PKCE handshake..."
                bloggerClient.exchangeAuthorizationCode(
                    clientId = pkce.first,
                    authCode = code,
                    codeVerifier = pkce.second
                ).fold(
                    onSuccess = { tokenResult ->
                        bloggerStore.saveTokens(
                            accessToken = tokenResult.accessToken,
                            refreshToken = tokenResult.refreshToken,
                            expiresInSeconds = tokenResult.expiresInSeconds
                        )
                        bloggerStatusMessage = "Connected to Blogger. Loading your blogs..."
                        loadBlogs()
                    },
                    onFailure = { err ->
                        bloggerStatusMessage = err.message ?: "OAuth token exchange failed."
                    }
                )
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
                                bloggerConfig = bloggerConfig,
                                availableBlogs = availableBlogs,
                                bloggerStatusMessage = bloggerStatusMessage,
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
                                onStartBloggerConnect = { clientId ->
                                    scope.launch {
                                        bloggerStore.saveOAuthClientId(clientId)
                                        val verifier = BloggerApiV3Client.generateCodeVerifier()
                                        val challenge = BloggerApiV3Client.computeS256CodeChallenge(verifier)
                                        val state = BloggerApiV3Client.generateStateToken()
                                        bloggerStore.savePendingPkce(verifier, state)
                                        val authUrl = BloggerApiV3Client.buildAuthorizeUrl(clientId, challenge, state)
                                        runCatching {
                                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)))
                                        }.onFailure {
                                            bloggerStatusMessage = "Unable to open browser for Blogger OAuth."
                                        }
                                    }
                                },
                                onRefreshBloggerBlogs = { loadBlogs() },
                                onSelectBloggerBlog = { blog ->
                                    scope.launch {
                                        bloggerStore.selectBlog(blog.id, blog.name)
                                        bloggerStatusMessage = "Selected \"${blog.name}\" for private draft sync."
                                    }
                                },
                                onDisconnectBlogger = {
                                    scope.launch {
                                        bloggerStore.disconnectAndWipeTokens()
                                        availableBlogs = emptyList()
                                        bloggerStatusMessage = "Disconnected Blogger and wiped local encrypted tokens."
                                    }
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
                                val canSync = bloggerConfig.isConnected && !bloggerConfig.selectedBlogId.isNullOrBlank()
                                WishlistPostDetailScreen(
                                    post = selectedPost,
                                    mediaStore = mediaStore,
                                    canSyncToBlogger = canSync,
                                    onBack = {
                                        selectedPostId = null
                                        destination = AppDestination.FEED
                                    },
                                    onTogglePin = {
                                        scope.launch {
                                            wishlistRepo.togglePinned(selectedPost.id, selectedPost.isPinned)
                                        }
                                    },
                                    onSyncDraftToBlogger = {
                                        val blogId = bloggerConfig.selectedBlogId
                                            ?: return@WishlistPostDetailScreen Result.failure<BloggerDraftSyncResult>(
                                                IllegalStateException("Select a target blog in Settings first.")
                                            )
                                        resolveValidAccessToken().fold(
                                            onSuccess = { token ->
                                                bloggerClient.upsertDraftPost(token, blogId, selectedPost).onSuccess { res ->
                                                    wishlistRepo.markPostSynced(
                                                        postId = selectedPost.id,
                                                        bloggerPostId = res.bloggerPostId,
                                                        bloggerBlogId = res.bloggerBlogId
                                                    )
                                                }
                                            },
                                            onFailure = { Result.failure(it) }
                                        )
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
        captureIncomingIntent(intent)
    }

    private fun captureIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
            SharedLinkExtractor.extract(sharedText, sharedSubject)?.let { payload ->
                incomingSharePayload = payload
            }
            return
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.data
            if (data != null &&
                data.scheme == "com.crispvanelabs.silldocket" &&
                data.path == "/oauth2redirect"
            ) {
                incomingOAuthCallback = OAuthCallbackPayload(
                    code = data.getQueryParameter("code"),
                    state = data.getQueryParameter("state"),
                    error = data.getQueryParameter("error")
                )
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
