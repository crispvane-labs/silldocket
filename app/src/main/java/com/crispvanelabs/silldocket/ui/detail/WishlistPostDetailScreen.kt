package com.crispvanelabs.silldocket.ui.detail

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.crispvanelabs.silldocket.data.markdown.MarkdownNoteCodec
import com.crispvanelabs.silldocket.data.media.SillDocketImageLoader
import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import com.crispvanelabs.silldocket.ui.theme.SillDocketButton

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WishlistPostDetailScreen(
    post: WishlistPost,
    onBack: () -> Unit,
    onTogglePin: () -> Unit,
    onAddTextBlock: (PostBlockType, String) -> Unit,
    onToggleChecklist: (PostBlock) -> Unit,
    onDeleteBlock: (PostBlock) -> Unit,
    onSwapBlocks: (PostBlock, PostBlock) -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val imageLoader = remember(context) { SillDocketImageLoader.get(context) }

    var selectedType by remember { mutableStateOf(PostBlockType.PARAGRAPH) }
    var blockInput by remember { mutableStateOf("") }
    var blockError by remember { mutableStateOf<String?>(null) }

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
                            text = "Filenotes & Note",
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
                    actions = {
                        SillDocketButton(
                            label = if (post.isPinned) "Pinned" else "Pin",
                            isSelected = post.isPinned,
                            onClick = onTogglePin,
                            modifier = Modifier.padding(end = 10.dp)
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
            item(key = "post_header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(1.5.dp, fgColor)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        post.imageUrl?.takeIf { WishlistValidators.isSafeWebUrl(it) }?.let { safeImg ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = bgColor,
                                border = BorderStroke(1.dp, fgColor)
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(safeImg)
                                        .crossfade(false)
                                        .build(),
                                    imageLoader = imageLoader,
                                    contentDescription = "${post.title} product image",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(190.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                        }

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
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )

                        post.targetBuyDate?.let { date ->
                            Text(
                                text = "Target Buy Date: ${WishlistValidators.formatTargetBuyDate(date)}",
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

                        Text(
                            text = "Markdown Note: ${MarkdownNoteCodec.buildFileName(post)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = fgColor
                        )

                        SillDocketButton(
                            label = "Open Product Link",
                            onClick = {
                                if (WishlistValidators.isSafeWebUrl(post.productUrl)) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(post.productUrl))
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }

            item(key = "add_block_composer") {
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
                            text = "Add Markdown Filenote",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PostBlockType.TEXT_TYPES.forEach { type ->
                                SillDocketButton(
                                    label = type.displayLabel,
                                    isSelected = selectedType == type,
                                    onClick = {
                                        selectedType = type
                                        blockError = null
                                    }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = blockInput,
                            onValueChange = {
                                blockInput = it
                                blockError = null
                            },
                            label = {
                                Text(
                                    when (selectedType) {
                                        PostBlockType.HEADING -> "Section heading..."
                                        PostBlockType.PARAGRAPH -> "Write a plain-text filenote..."
                                        PostBlockType.BULLET -> "Bullet item..."
                                        PostBlockType.CHECKLIST -> "Checklist task..."
                                        PostBlockType.LINK -> "Reference URL (https://...)..."
                                    }
                                )
                            },
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        blockError?.let { err ->
                            Text(
                                text = "Error: $err",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                        }

                        SillDocketButton(
                            label = "Add ${selectedType.displayLabel}",
                            isSelected = true,
                            onClick = {
                                val clean = blockInput.trim()
                                when {
                                    clean.isEmpty() -> {
                                        blockError = "Enter text before adding a filenote block."
                                    }
                                    selectedType == PostBlockType.LINK && !WishlistValidators.isSafeWebUrl(clean) -> {
                                        blockError = "Reference link must be a valid public http:// or https:// URL."
                                    }
                                    else -> {
                                        onAddTextBlock(selectedType, clean)
                                        blockInput = ""
                                        blockError = null
                                    }
                                }
                            }
                        )
                    }
                }
            }

            if (post.blocks.isEmpty()) {
                item(key = "no_blocks") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, fgColor)
                    ) {
                        Text(
                            text = "No filenotes yet. Add headings, plain-text notes, bullets, checklists, or reference links above—all saved directly inside your Markdown (.md) note.",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor
                        )
                    }
                }
            } else {
                itemsIndexed(items = post.blocks, key = { _, block -> block.id }) { index, block ->
                    PostBlockCard(
                        block = block,
                        canMoveUp = index > 0,
                        canMoveDown = index < post.blocks.lastIndex,
                        onToggleChecklist = { onToggleChecklist(block) },
                        onMoveUp = { onSwapBlocks(block, post.blocks[index - 1]) },
                        onMoveDown = { onSwapBlocks(block, post.blocks[index + 1]) },
                        onDelete = { onDeleteBlock(block) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostBlockCard(
    block: PostBlock,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleChecklist: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current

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
            when (block.type) {
                PostBlockType.HEADING -> {
                    Text(
                        text = block.textContent.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = fgColor
                    )
                }
                PostBlockType.PARAGRAPH -> {
                    Text(
                        text = block.textContent.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = fgColor
                    )
                }
                PostBlockType.BULLET -> {
                    Text(
                        text = "• ${block.textContent.orEmpty()}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = fgColor
                    )
                }
                PostBlockType.CHECKLIST -> {
                    SillDocketButton(
                        label = block.textContent.orEmpty(),
                        isSelected = block.isChecked,
                        onClick = onToggleChecklist,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                PostBlockType.LINK -> {
                    val url = block.textContent.orEmpty()
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = fgColor
                    )
                    SillDocketButton(
                        label = "Open Reference Link",
                        onClick = {
                            if (WishlistValidators.isSafeWebUrl(url)) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            }
                        }
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = fgColor)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canMoveUp) {
                    SillDocketButton(label = "Up", onClick = onMoveUp)
                }
                if (canMoveDown) {
                    SillDocketButton(label = "Down", onClick = onMoveDown)
                }
                SillDocketButton(label = "Remove", onClick = onDelete)
            }
        }
    }
}
