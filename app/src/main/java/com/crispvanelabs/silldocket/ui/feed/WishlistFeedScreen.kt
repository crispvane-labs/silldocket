package com.crispvanelabs.silldocket.ui.feed

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import com.crispvanelabs.silldocket.ui.composer.WishlistPostComposerDialog
import com.crispvanelabs.silldocket.ui.composer.WishlistPostDraft
import com.crispvanelabs.silldocket.ui.theme.SillDocketButton

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WishlistFeedScreen(
    posts: List<WishlistPost>,
    currentThemeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSavePost: (WishlistPostDraft) -> Unit,
    onTogglePin: (WishlistPost) -> Unit,
    onDeletePost: (WishlistPost) -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current

    var composerOpen by remember { mutableStateOf(false) }
    var editingPost by remember { mutableStateOf<WishlistPost?>(null) }
    var deletingPost by remember { mutableStateOf<WishlistPost?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = bgColor,
        contentColor = fgColor,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = "SillDocket",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                    },
                    actions = {
                        SillDocketButton(
                            label = "+ New Post",
                            onClick = {
                                editingPost = null
                                composerOpen = true
                            },
                            modifier = Modifier.padding(end = 12.dp)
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
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "theme_switcher") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(1.5.dp, fgColor)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Switch Light/Dark modes",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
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

            if (posts.isEmpty()) {
                item(key = "empty_state") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(1.5.dp, fgColor)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Your Wishlist Docket Is Empty",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                            Text(
                                text = "Create your first structured wishlist post card with product title, merchant store, source link, price + currency country code, tags, target buy date, and pin state.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = fgColor
                            )
                            SillDocketButton(
                                label = "Create First Wishlist Post",
                                onClick = {
                                    editingPost = null
                                    composerOpen = true
                                }
                            )
                        }
                    }
                }
            } else {
                items(items = posts, key = { it.id }) { post ->
                    WishlistProductCard(
                        post = post,
                        onOpenLink = {
                            if (WishlistValidators.isSafeWebUrl(post.productUrl)) {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(post.productUrl))
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        onTogglePin = { onTogglePin(post) },
                        onEdit = {
                            editingPost = post
                            composerOpen = true
                        },
                        onDelete = { deletingPost = post }
                    )
                }
            }
        }
    }

    if (composerOpen) {
        WishlistPostComposerDialog(
            initialPost = editingPost,
            onDismiss = {
                composerOpen = false
                editingPost = null
            },
            onSave = { draft ->
                onSavePost(draft)
                composerOpen = false
                editingPost = null
            }
        )
    }

    deletingPost?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingPost = null },
            containerColor = bgColor,
            titleContentColor = fgColor,
            textContentColor = fgColor,
            shape = RoundedCornerShape(12.dp),
            title = {
                Text(
                    text = "Delete Wishlist Post?",
                    fontWeight = FontWeight.Bold,
                    color = fgColor
                )
            },
            text = {
                Text(
                    text = "Remove \"${target.title}\" permanently from your local SillDocket database?",
                    color = fgColor
                )
            },
            confirmButton = {
                SillDocketButton(
                    label = "Delete",
                    isSelected = true,
                    onClick = {
                        onDeletePost(target)
                        deletingPost = null
                    }
                )
            },
            dismissButton = {
                SillDocketButton(
                    label = "Cancel",
                    onClick = { deletingPost = null }
                )
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WishlistProductCard(
    post: WishlistPost,
    onOpenLink: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (post.isPinned) 2.5.dp else 1.5.dp, fgColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = post.merchantName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = fgColor
                )
                post.price?.let { price ->
                    Text(
                        text = price.formatDisplay(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = fgColor
                    )
                }
            }

            Text(
                text = post.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fgColor
            )

            Text(
                text = post.productUrl,
                style = MaterialTheme.typography.bodySmall,
                color = fgColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            post.targetBuyDate?.let { targetDate ->
                Text(
                    text = "Target Buy Date: ${WishlistValidators.formatTargetBuyDate(targetDate)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor
                )
            }

            if (post.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    post.tags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = bgColor,
                            border = BorderStroke(1.dp, fgColor)
                        ) {
                            Text(
                                text = "#$tag",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = fgColor
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = fgColor)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SillDocketButton(
                    label = if (post.isPinned) "Pinned" else "Pin",
                    isSelected = post.isPinned,
                    onClick = onTogglePin
                )
                SillDocketButton(
                    label = "Open Link",
                    onClick = onOpenLink
                )
                SillDocketButton(
                    label = "Edit",
                    onClick = onEdit
                )
                SillDocketButton(
                    label = "Delete",
                    onClick = onDelete
                )
            }
        }
    }
}
