package com.crispvanelabs.silldocket.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.crispvanelabs.silldocket.data.markdown.MarkdownNoteCodec
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.ui.theme.SillDocketButton
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WishlistPostDetailScreen(
    post: WishlistPost,
    onBack: () -> Unit,
    onTogglePin: () -> Unit,
    onSaveUserNotes: (String) -> Unit,
    onSaveFullMarkdown: suspend (String) -> Result<Unit>,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val scope = rememberCoroutineScope()

    var editFullMarkdownMode by remember { mutableStateOf(false) }
    var userNotesDraft by remember(post.id, post.userNotes) { mutableStateOf(post.userNotes) }
    val generatedMarkdown = remember(post) { MarkdownNoteCodec.toMarkdown(post) }
    var fullMarkdownDraft by remember(post.id, generatedMarkdown) { mutableStateOf(generatedMarkdown) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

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
                            text = "User's Notes",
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
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "note_header_and_mode") {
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
                            text = post.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor
                        )
                        Text(
                            text = "Markdown File: ${MarkdownNoteCodec.buildFileName(post)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = fgColor
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SillDocketButton(
                                label = "User's Notes",
                                isSelected = !editFullMarkdownMode,
                                onClick = {
                                    editFullMarkdownMode = false
                                    statusMessage = null
                                }
                            )
                            SillDocketButton(
                                label = "Edit Full Markdown",
                                isSelected = editFullMarkdownMode,
                                onClick = {
                                    fullMarkdownDraft = MarkdownNoteCodec.toMarkdown(post)
                                    editFullMarkdownMode = true
                                    statusMessage = null
                                }
                            )
                        }
                    }
                }
            }

            statusMessage?.let { msg ->
                item(key = "note_status") {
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

            if (!editFullMarkdownMode) {
                item(key = "user_notes_editor") {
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
                                text = "User's Notes",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                            Text(
                                text = "Populates the User's Notes section at the bottom of this product's Markdown note.",
                                style = MaterialTheme.typography.bodySmall,
                                color = fgColor
                            )
                            OutlinedTextField(
                                value = userNotesDraft,
                                onValueChange = {
                                    userNotesDraft = it
                                    statusMessage = null
                                },
                                label = { Text("Write plain-text or Markdown notes...") },
                                colors = textFieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp)
                            )
                            SillDocketButton(
                                label = "Save User's Notes",
                                isSelected = true,
                                onClick = {
                                    onSaveUserNotes(userNotesDraft)
                                    statusMessage = "Saved User's Notes to Markdown file."
                                }
                            )
                        }
                    }
                }

                item(key = "markdown_template_preview") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(1.5.dp, fgColor)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Markdown Note Template Preview",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                            Text(
                                text = generatedMarkdown,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = fgColor
                            )
                        }
                    }
                }
            } else {
                item(key = "full_markdown_editor") {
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
                                text = "Edit Full Markdown Note",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = fgColor
                            )
                            Text(
                                text = "Edit any section header directly (## Product Title, ## Product Link, ## Price, ## Tags, ## User's Notes, etc.) and save back to SillDocket.",
                                style = MaterialTheme.typography.bodySmall,
                                color = fgColor
                            )
                            OutlinedTextField(
                                value = fullMarkdownDraft,
                                onValueChange = {
                                    fullMarkdownDraft = it
                                    statusMessage = null
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                colors = textFieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 360.dp)
                            )
                            SillDocketButton(
                                label = "Save Markdown Note",
                                isSelected = true,
                                onClick = {
                                    scope.launch {
                                        val result = onSaveFullMarkdown(fullMarkdownDraft)
                                        statusMessage = result.fold(
                                            onSuccess = { "Saved full Markdown note and updated product card." },
                                            onFailure = { "Error: ${it.message}" }
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
