package com.crispvanelabs.silldocket

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.crispvanelabs.silldocket.data.db.SillDocketDatabase
import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import com.crispvanelabs.silldocket.data.prefs.ThemePreferencesRepository
import com.crispvanelabs.silldocket.data.repo.WishlistRepository
import com.crispvanelabs.silldocket.ui.feed.WishlistFeedScreen
import com.crispvanelabs.silldocket.ui.theme.SillDocketTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val prefsRepo = remember { ThemePreferencesRepository(applicationContext) }
            val wishlistRepo = remember {
                WishlistRepository(SillDocketDatabase.getInstance(applicationContext).wishlistDao())
            }
            val themeMode by prefsRepo.themeMode.collectAsState(initial = ThemeMode.AUTO)
            val posts by wishlistRepo.posts.collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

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
                WishlistFeedScreen(
                    posts = posts,
                    currentThemeMode = themeMode,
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
