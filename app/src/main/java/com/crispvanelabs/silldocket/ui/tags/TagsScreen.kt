package com.crispvanelabs.silldocket.ui.tags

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.ui.theme.SillDocketButton
import java.util.Locale

data class TagSummary(
    val name: String,
    val postCount: Int
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TagsScreen(
    posts: List<WishlistPost>,
    onBack: () -> Unit,
    onSelectTagToFilterFeed: (String) -> Unit,
    onRenameTag: (oldName: String, newName: String) -> Unit,
    onDeleteTag: (tagName: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground

    var tagSearchInput by remember { mutableStateOf("") }
    var renamingTag by remember { mutableStateOf<TagSummary?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deletingTag by remember { mutableStateOf<TagSummary?>(null) }

    val allTagSummaries = remember(posts) {
        val counts = linkedMapOf<String, Pair<String, Int>>()
        posts.forEach { post ->
            post.tags.forEach { tag ->
                val slug = tag.lowercase(Locale.ROOT)
                val existing = counts[slug]
                if (existing == null) {
                    counts[slug] = tag to 1
                } else {
                    counts[slug] = existing.first to (existing.second + 1)
                }
            }
        }
        counts.values
            .map { (name, count) -> TagSummary(name = name, postCount = count) }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    val visibleTags = remember(allTagSummaries, tagSearchInput) {
        val needle = tagSearchInput.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) allTagSummaries
        else allTagSummaries.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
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
                            text = "Tags (${allTagSummaries.size})",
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
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "tags_search_box") {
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
                            text = "Browse & Manage Tags",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        OutlinedTextField(
                            value = tagSearchInput,
                            onValueChange = { tagSearchInput = it },
                            label = { Text("Filter tags by name...") },
                            singleLine = true,
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (tagSearchInput.isNotBlank()) {
                            SillDocketButton(
                                label = "Clear",
                                onClick = { tagSearchInput = "" }
                            )
                        }
                    }
                }
            }

            if (allTagSummaries.isEmpty()) {
                item(key = "no_tags_yet") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(1.5.dp, fgColor)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "No Tags Created Yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                            Text(
                                text = "Add comma-separated tags when creating or editing any wishlist note. All tags will appear here with item counts, quick filtering, rename, and delete controls.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = fgColor
                            )
                        }
                    }
                }
            } else if (visibleTags.isEmpty()) {
                item(key = "no_tag_matches") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, fgColor)
                    ) {
                        Text(
                            text = "No tags matched \"$tagSearchInput\".",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor
                        )
                    }
                }
            } else {
                items(items = visibleTags, key = { it.name.lowercase(Locale.ROOT) }) { summary ->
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${summary.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = fgColor
                                )
                                Text(
                                    text = if (summary.postCount == 1) "1 item" else "${summary.postCount} items",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fgColor
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SillDocketButton(
                                    label = "View Items",
                                    isSelected = true,
                                    onClick = { onSelectTagToFilterFeed(summary.name) }
                                )
                                SillDocketButton(
                                    label = "Rename",
                                    onClick = {
                                        renamingTag = summary
                                        renameDraft = summary.name
                                    }
                                )
                                SillDocketButton(
                                    label = "Delete",
                                    onClick = { deletingTag = summary }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    renamingTag?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingTag = null },
            containerColor = bgColor,
            titleContentColor = fgColor,
            textContentColor = fgColor,
            shape = RoundedCornerShape(12.dp),
            title = {
                Text(
                    text = "Rename #${target.name}",
                    fontWeight = FontWeight.Bold,
                    color = fgColor
                )
            },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("New tag name") },
                    singleLine = true,
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                SillDocketButton(
                    label = "Save",
                    isSelected = true,
                    onClick = {
                        val clean = renameDraft.trim()
                        if (clean.isNotEmpty()) {
                            onRenameTag(target.name, clean)
                            renamingTag = null
                        }
                    }
                )
            },
            dismissButton = {
                SillDocketButton(
                    label = "Cancel",
                    onClick = { renamingTag = null }
                )
            }
        )
    }

    deletingTag?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingTag = null },
            containerColor = bgColor,
            titleContentColor = fgColor,
            textContentColor = fgColor,
            shape = RoundedCornerShape(12.dp),
            title = {
                Text(
                    text = "Delete Tag #${target.name}?",
                    fontWeight = FontWeight.Bold,
                    color = fgColor
                )
            },
            text = {
                Text(
                    text = "Remove #${target.name} from all ${target.postCount} wishlist item(s) and update their Markdown notes?",
                    color = fgColor
                )
            },
            confirmButton = {
                SillDocketButton(
                    label = "Delete",
                    isSelected = true,
                    onClick = {
                        onDeleteTag(target.name)
                        deletingTag = null
                    }
                )
            },
            dismissButton = {
                SillDocketButton(
                    label = "Cancel",
                    onClick = { deletingTag = null }
                )
            }
        )
    }
}
