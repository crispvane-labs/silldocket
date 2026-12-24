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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.crispvanelabs.silldocket.data.ingest.ExtractedSharePayload
import com.crispvanelabs.silldocket.data.ingest.ParsedProductMetadata
import com.crispvanelabs.silldocket.data.ingest.SharedLinkExtractor
import com.crispvanelabs.silldocket.data.media.SillDocketImageLoader
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import com.crispvanelabs.silldocket.domain.search.FilterState
import com.crispvanelabs.silldocket.domain.search.SearchQueryEngine
import com.crispvanelabs.silldocket.domain.search.SortOption
import com.crispvanelabs.silldocket.ui.composer.WishlistPostComposerDialog
import com.crispvanelabs.silldocket.ui.composer.WishlistPostDraft
import com.crispvanelabs.silldocket.ui.theme.SillDocketButton
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WishlistFeedScreen(
    posts: List<WishlistPost>,
    pendingSharePayload: ExtractedSharePayload?,
    externalNewPostTrigger: Int = 0,
    externalTagFilter: String? = null,
    onConsumeExternalTagFilter: () -> Unit = {},
    onConsumeSharePayload: () -> Unit,
    onFetchLinkMetadata: suspend (url: String, fallbackTitle: String?) -> ParsedProductMetadata,
    onOpenTags: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenSettings: () -> Unit,
    onSavePost: (WishlistPostDraft) -> Unit,
    onOpenPostDetail: (WishlistPost) -> Unit,
    onTogglePin: (WishlistPost) -> Unit,
    onDeletePost: (WishlistPost) -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    var pasteUrlInput by remember { mutableStateOf("") }
    var pasteError by remember { mutableStateOf<String?>(null) }
    var isFetchingLink by remember { mutableStateOf(false) }

    var searchInput by remember { mutableStateOf("") }
    var activeSearchQuery by remember { mutableStateOf("") }
    var sortOption by remember { mutableStateOf(SortOption.RECENCY_NEWEST) }
    var filterState by remember { mutableStateOf(FilterState()) }
    var sortPanelExpanded by remember { mutableStateOf(false) }
    var filterPanelExpanded by remember { mutableStateOf(false) }

    var composerOpen by remember { mutableStateOf(false) }
    var editingPost by remember { mutableStateOf<WishlistPost?>(null) }
    var prefilledMetadata by remember { mutableStateOf<ParsedProductMetadata?>(null) }
    var deletingPost by remember { mutableStateOf<WishlistPost?>(null) }

    val availableTags = remember(posts) {
        posts.flatMap { it.tags }.distinctBy { it.lowercase(Locale.ROOT) }.sortedBy { it.lowercase(Locale.ROOT) }
    }
    val availableMerchants = remember(posts) {
        posts.map { it.merchantName }.filter { it.isNotBlank() }.distinctBy { it.lowercase(Locale.ROOT) }.sortedBy { it.lowercase(Locale.ROOT) }
    }
    val availableCurrencies = remember(posts) {
        posts.mapNotNull { it.price?.currencyCode }.distinct().sorted()
    }

    val visiblePosts = remember(posts, activeSearchQuery, filterState, sortOption) {
        SearchQueryEngine.applySearchFilterAndSort(
            posts = posts,
            query = activeSearchQuery,
            filterState = filterState,
            sortOption = sortOption
        )
    }

    LaunchedEffect(externalTagFilter) {
        if (!externalTagFilter.isNullOrBlank()) {
            filterState = filterState.copy(selectedTags = setOf(externalTagFilter))
            onConsumeExternalTagFilter()
        }
    }

    fun triggerLinkIngest(url: String, fallbackTitle: String?) {
        scope.launch {
            isFetchingLink = true
            pasteError = null
            val metadata = onFetchLinkMetadata(url, fallbackTitle)
            isFetchingLink = false
            editingPost = null
            prefilledMetadata = metadata
            composerOpen = true
            pasteUrlInput = ""
        }
    }

    LaunchedEffect(pendingSharePayload) {
        if (pendingSharePayload != null) {
            onConsumeSharePayload()
            triggerLinkIngest(pendingSharePayload.url, pendingSharePayload.fallbackTitle)
        }
    }

    LaunchedEffect(externalNewPostTrigger) {
        if (externalNewPostTrigger > 0) {
            editingPost = null
            prefilledMetadata = null
            composerOpen = true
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
                            text = "SillDocket",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                    },
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            SillDocketButton(
                                label = "Add",
                                onClick = {
                                    editingPost = null
                                    prefilledMetadata = null
                                    composerOpen = true
                                }
                            )
                            SillDocketButton(
                                label = "Help",
                                onClick = onOpenHelp
                            )
                            SillDocketButton(
                                label = "Settings",
                                onClick = onOpenSettings
                            )
                        }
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
            item(key = "quick_paste_card") {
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
                            text = "Paste Product Link (Amazon or Any Store)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        OutlinedTextField(
                            value = pasteUrlInput,
                            onValueChange = {
                                pasteUrlInput = it
                                pasteError = null
                            },
                            label = { Text("https://www.amazon.com.au/... or share to SillDocket") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        pasteError?.let { err ->
                            Text(
                                text = "Error: $err",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                        }
                        SillDocketButton(
                            label = if (isFetchingLink) "Fetching Product Details..." else "Fetch & Create Post",
                            isSelected = isFetchingLink,
                            enabled = !isFetchingLink,
                            onClick = {
                                val extracted = SharedLinkExtractor.extract(pasteUrlInput)
                                if (extracted == null) {
                                    pasteError = "Paste a valid public http:// or https:// product URL."
                                } else {
                                    triggerLinkIngest(extracted.url, extracted.fallbackTitle)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "search_filter_sort_card") {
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
                            text = "Search, Sort & Filter",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        OutlinedTextField(
                            value = searchInput,
                            onValueChange = {
                                searchInput = it
                                activeSearchQuery = it
                            },
                            label = { Text("Boolean & operators: AND, OR, NOT, \"phrase\", tag:, store:, price:, before:") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    activeSearchQuery = searchInput.trim()
                                    keyboardController?.hide()
                                }
                            ),
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SillDocketButton(
                                label = "Search",
                                isSelected = activeSearchQuery.isNotBlank(),
                                onClick = {
                                    activeSearchQuery = searchInput.trim()
                                    keyboardController?.hide()
                                }
                            )
                            SillDocketButton(
                                label = if (availableTags.isEmpty()) "Tags" else "Tags (${availableTags.size})",
                                onClick = onOpenTags
                            )
                            SillDocketButton(
                                label = "Sort: ${sortOption.displayLabel}",
                                isSelected = sortPanelExpanded,
                                onClick = {
                                    sortPanelExpanded = !sortPanelExpanded
                                    if (sortPanelExpanded) filterPanelExpanded = false
                                }
                            )
                            SillDocketButton(
                                label = if (filterState.isEmpty) "Filters" else "Filters (${filterState.activeFilterCount})",
                                isSelected = filterPanelExpanded || !filterState.isEmpty,
                                onClick = {
                                    filterPanelExpanded = !filterPanelExpanded
                                    if (filterPanelExpanded) sortPanelExpanded = false
                                }
                            )
                            if (searchInput.isNotBlank() || activeSearchQuery.isNotBlank() || !filterState.isEmpty) {
                                SillDocketButton(
                                    label = "Clear All",
                                    onClick = {
                                        searchInput = ""
                                        activeSearchQuery = ""
                                        filterState = FilterState()
                                    }
                                )
                            }
                        }

                        if (sortPanelExpanded) {
                            HorizontalDivider(thickness = 1.dp, color = fgColor)
                            Text(
                                text = "Sort Order (Pinned posts always stay on top)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SortOption.entries.forEach { option ->
                                    SillDocketButton(
                                        label = option.displayLabel,
                                        isSelected = sortOption == option,
                                        onClick = { sortOption = option }
                                    )
                                }
                            }
                        }

                        if (filterPanelExpanded) {
                            HorizontalDivider(thickness = 1.dp, color = fgColor)
                            Text(
                                text = "Quick Filters",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SillDocketButton(
                                    label = "Pinned only",
                                    isSelected = filterState.pinnedOnly,
                                    onClick = { filterState = filterState.copy(pinnedOnly = !filterState.pinnedOnly) }
                                )
                                SillDocketButton(
                                    label = "Has filenotes",
                                    isSelected = filterState.hasFilenotesOnly,
                                    onClick = { filterState = filterState.copy(hasFilenotesOnly = !filterState.hasFilenotesOnly) }
                                )
                                SillDocketButton(
                                    label = "Has media",
                                    isSelected = filterState.hasMediaOnly,
                                    onClick = { filterState = filterState.copy(hasMediaOnly = !filterState.hasMediaOnly) }
                                )
                                SillDocketButton(
                                    label = "Has target date",
                                    isSelected = filterState.hasTargetDateOnly,
                                    onClick = { filterState = filterState.copy(hasTargetDateOnly = !filterState.hasTargetDateOnly) }
                                )
                            }

                            if (availableTags.isNotEmpty()) {
                                Text(
                                    text = "Tags",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fgColor
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    availableTags.forEach { tag ->
                                        val selected = tag in filterState.selectedTags
                                        SillDocketButton(
                                            label = "#$tag",
                                            isSelected = selected,
                                            onClick = {
                                                val updated = if (selected) filterState.selectedTags - tag else filterState.selectedTags + tag
                                                filterState = filterState.copy(selectedTags = updated)
                                            }
                                        )
                                    }
                                }
                            }

                            if (availableMerchants.isNotEmpty()) {
                                Text(
                                    text = "Merchant Stores",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fgColor
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    availableMerchants.forEach { merchant ->
                                        val selected = merchant in filterState.selectedMerchants
                                        SillDocketButton(
                                            label = merchant,
                                            isSelected = selected,
                                            onClick = {
                                                val updated = if (selected) filterState.selectedMerchants - merchant else filterState.selectedMerchants + merchant
                                                filterState = filterState.copy(selectedMerchants = updated)
                                            }
                                        )
                                    }
                                }
                            }

                            if (availableCurrencies.isNotEmpty()) {
                                Text(
                                    text = "Currencies",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fgColor
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    availableCurrencies.forEach { code ->
                                        val selected = code in filterState.selectedCurrencies
                                        SillDocketButton(
                                            label = code,
                                            isSelected = selected,
                                            onClick = {
                                                val updated = if (selected) filterState.selectedCurrencies - code else filterState.selectedCurrencies + code
                                                filterState = filterState.copy(selectedCurrencies = updated)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (posts.isNotEmpty()) {
                            Text(
                                text = "Showing ${visiblePosts.size} of ${posts.size} posts",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor
                            )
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
                                text = "Paste a product link above, share a link from your browser or Amazon app to SillDocket, or tap + Manual to create a post card.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = fgColor
                            )
                        }
                    }
                }
            } else if (visiblePosts.isEmpty()) {
                item(key = "empty_search_state") {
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
                                text = "No Matching Wishlist Posts",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                            Text(
                                text = "No posts matched your current search query or active filters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = fgColor
                            )
                            SillDocketButton(
                                label = "Clear Search & Filters",
                                onClick = {
                                    searchInput = ""
                                    activeSearchQuery = ""
                                    filterState = FilterState()
                                }
                            )
                        }
                    }
                }
            } else {
                items(items = visiblePosts, key = { it.id }) { post ->
                    WishlistProductCard(
                        post = post,
                        onOpenDetail = { onOpenPostDetail(post) },
                        onOpenLink = {
                            if (WishlistValidators.isSafeWebUrl(post.productUrl)) {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(post.productUrl))
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        onTogglePin = { onTogglePin(post) },
                        onEdit = {
                            editingPost = post
                            prefilledMetadata = null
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
            prefilledMetadata = prefilledMetadata,
            onDismiss = {
                composerOpen = false
                editingPost = null
                prefilledMetadata = null
            },
            onSave = { draft ->
                onSavePost(draft)
                composerOpen = false
                editingPost = null
                prefilledMetadata = null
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
    onOpenDetail: () -> Unit,
    onOpenLink: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val context = LocalContext.current
    val imageLoader = remember(context) { SillDocketImageLoader.get(context) }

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
                            .height(180.dp)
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
                    label = if (post.blocks.isEmpty()) "Filenotes" else "Filenotes (${post.blocks.size})",
                    onClick = onOpenDetail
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
