package com.crispvanelabs.silldocket

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.crispvanelabs.silldocket.data.db.SillDocketDatabase
import com.crispvanelabs.silldocket.data.ingest.ExtractedSharePayload
import com.crispvanelabs.silldocket.data.ingest.ProductLinkFetcher
import com.crispvanelabs.silldocket.data.ingest.SharedLinkExtractor
import com.crispvanelabs.silldocket.data.media.PrivateMediaStore
import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import com.crispvanelabs.silldocket.data.prefs.ThemePreferencesRepository
import com.crispvanelabs.silldocket.data.repo.WishlistRepository
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.ui.detail.WishlistPostDetailScreen
import com.crispvanelabs.silldocket.ui.feed.WishlistFeedScreen
import com.crispvanelabs.silldocket.ui.theme.SillDocketTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var incomingSharePayload by mutableStateOf<ExtractedSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureShareIntent(intent)

        setContent {
            val prefsRepo = remember { ThemePreferencesRepository(applicationContext) }
            val mediaStore = remember { PrivateMediaStore(applicationContext) }
            val wishlistRepo = remember {
                WishlistRepository(
                    dao = SillDocketDatabase.getInstance(applicationContext).wishlistDao(),
                    mediaStore = mediaStore
                )
            }
            val linkFetcher = remember { ProductLinkFetcher() }
            val themeMode by prefsRepo.themeMode.collectAsState(initial = ThemeMode.AUTO)
            val posts by wishlistRepo.posts.collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

            var selectedPostId by remember { mutableStateOf<String?>(null) }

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
                val selectedPost = selectedPostId?.let { id -> posts.firstOrNull { it.id == id } }
                if (selectedPost != null) {
                    WishlistPostDetailScreen(
                        post = selectedPost,
                        mediaStore = mediaStore,
                        onBack = { selectedPostId = null },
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
                    WishlistFeedScreen(
                        posts = posts,
                        currentThemeMode = themeMode,
                        pendingSharePayload = incomingSharePayload,
                        onConsumeSharePayload = { incomingSharePayload = null },
                        onFetchLinkMetadata = { url, fallbackTitle ->
                            linkFetcher.fetchMetadata(url, fallbackTitle)
                        },
                        onSelectThemeMode = { selectedMode ->
                            scope.launch {
                                prefsRepo.setThemeMode(selectedMode)
                            }
                        },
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
}
