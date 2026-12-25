package com.crispvanelabs.silldocket.data.markdown

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.FileObserver
import androidx.documentfile.provider.DocumentFile
import com.crispvanelabs.silldocket.data.prefs.MarkdownStorageConfig
import com.crispvanelabs.silldocket.data.prefs.MarkdownStoragePreferencesRepository
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

data class MarkdownSyncReport(
    val writtenCount: Int,
    val importedCount: Int,
    val totalMarkdownFiles: Int,
    val folderLabel: String,
    val syncedAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Manages one Markdown (.md) note per wishlist item in either:
 * 1. Default folder: Documents/SillDocket (app-scoped external Documents directory, zero permissions), OR
 * 2. User-selected alternate folder via Android Storage Access Framework (e.g., public Documents or Google Drive).
 *
 * Supports instant local write-through plus live bi-directional folder reconciliation.
 */
class MarkdownFolderSyncEngine(
    private val context: Context,
    private val storagePrefs: MarkdownStoragePreferencesRepository
) {
    private val syncMutex = Mutex()

    fun getDefaultDocumentsDir(): File {
        val docsRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            ?: File(context.filesDir, "Documents")
        return File(docsRoot, "SillDocket").apply {
            if (!exists()) mkdirs()
        }
    }

    suspend fun writeSinglePostMarkdown(post: WishlistPost): Result<String> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val cfg = storagePrefs.currentConfig()
                val fileName = MarkdownNoteCodec.buildFileName(post)
                val markdown = MarkdownNoteCodec.toMarkdown(post.copy(markdownFileName = fileName))
                writeMarkdownText(cfg, fileName, markdown)
                fileName
            }
        }
    }

    suspend fun deleteSinglePostMarkdown(fileName: String?) = withContext(Dispatchers.IO) {
        if (!MarkdownNoteCodec.isSafeNoteFileName(fileName)) return@withContext
        syncMutex.withLock {
            runCatching { deleteMarkdownFile(storagePrefs.currentConfig(), fileName!!) }
        }
    }

    /**
     * Records that [postId] was deleted in the app BEFORE its row and file are removed, so a
     * concurrent or later sync pass can neither re-import the note nor write it out again.
     */
    suspend fun recordDeletion(postId: String, fileName: String?) {
        storagePrefs.addTombstone(
            DeletedPostTombstone(
                postId = postId,
                deletedAtEpochMs = System.currentTimeMillis(),
                fileName = fileName?.takeIf { MarkdownNoteCodec.isSafeNoteFileName(it) }
            )
        )
    }

    /** The user explicitly saved / restored this post again: it is live, not deleted. */
    suspend fun clearDeletion(postId: String) {
        storagePrefs.clearTombstone(postId)
    }

    /**
     * Full bi-directional sync between local Room posts and the active Markdown folder.
     * All decisions are made by the pure [MarkdownSyncPlanner]; this method only performs the I/O.
     *
     * [loadLocalPosts] is invoked while the sync lock is held so the plan is always computed from
     * the current database state rather than from a snapshot captured before a delete or edit.
     */
    suspend fun syncBidirectionally(
        loadLocalPosts: suspend () -> List<WishlistPost>,
        onUpsertFromMarkdown: suspend (WishlistPost) -> Unit,
        onRecordMarkdownFileName: suspend (postId: String, fileName: String) -> Unit
    ): Result<MarkdownSyncReport> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val cfg = storagePrefs.currentConfig()
                val externalNotes = readAllMarkdownFiles(cfg)
                val tombstones = storagePrefs.currentTombstones()
                val localPosts = loadLocalPosts()
                val plan = MarkdownSyncPlanner.plan(
                    localPosts = localPosts,
                    externalNotes = externalNotes,
                    tombstones = tombstones
                )

                plan.actions.forEach { action ->
                    when (action) {
                        is SyncAction.ImportNote -> onUpsertFromMarkdown(action.post)
                        is SyncAction.WriteNote -> {
                            val md = MarkdownNoteCodec.toMarkdown(
                                action.post.copy(markdownFileName = action.fileName)
                            )
                            writeMarkdownText(cfg, action.fileName, md)
                        }
                        is SyncAction.RecordFileName ->
                            onRecordMarkdownFileName(action.postId, action.fileName)
                        is SyncAction.DeleteNoteFile ->
                            runCatching { deleteMarkdownFile(cfg, action.fileName) }
                        is SyncAction.ClearTombstone -> storagePrefs.clearTombstone(action.postId)
                    }
                }

                MarkdownSyncReport(
                    writtenCount = plan.writtenCount,
                    importedCount = plan.importedCount,
                    totalMarkdownFiles = maxOf(
                        plan.readableNoteCount + plan.writtenCount,
                        localPosts.size + plan.importedCount
                    ),
                    folderLabel = cfg.activeFolderDisplayName
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    fun createLocalFolderObserver(onFileChanged: () -> Unit): FileObserver {
        val dir = getDefaultDocumentsDir()
        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or FileObserver.CREATE or FileObserver.DELETE
        return object : FileObserver(dir.absolutePath, mask) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null && path.endsWith(".md", ignoreCase = true)) {
                    onFileChanged()
                }
            }
        }
    }

    private fun readAllMarkdownFiles(cfg: MarkdownStorageConfig): List<ExternalNote> {
        return if (cfg.isUsingAlternateFolder) {
            val tree = resolveSafTree(cfg.customTreeUri!!) ?: return emptyList()
            tree.listFiles()
                .asSequence()
                .filter { it.isFile && (it.name?.endsWith(".md", ignoreCase = true) == true) }
                .filter { it.length() <= MarkdownNoteCodec.MAX_NOTE_BYTES }
                .take(MAX_NOTES_PER_SYNC)
                .mapNotNull { doc ->
                    val name = doc.name ?: return@mapNotNull null
                    val content = runCatching {
                        context.contentResolver.openInputStream(doc.uri)?.use { input ->
                            readCappedUtf8(input)
                        }
                    }.getOrNull() ?: return@mapNotNull null
                    ExternalNote(
                        fileName = name,
                        content = content,
                        lastModifiedMs = doc.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }
                .toList()
        } else {
            val dir = getDefaultDocumentsDir()
            dir.listFiles { file ->
                file.isFile &&
                    file.name.endsWith(".md", ignoreCase = true) &&
                    file.length() <= MarkdownNoteCodec.MAX_NOTE_BYTES
            }
                ?.asSequence()
                ?.take(MAX_NOTES_PER_SYNC)
                ?.mapNotNull { file ->
                    val content = runCatching { file.inputStream().use { readCappedUtf8(it) } }.getOrNull()
                        ?: return@mapNotNull null
                    ExternalNote(
                        fileName = file.name,
                        content = content,
                        lastModifiedMs = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }
                ?.toList()
                ?: emptyList()
        }
    }

    /** Reads at most [MarkdownNoteCodec.MAX_NOTE_BYTES]; a provider reporting a wrong size cannot exhaust memory. */
    private fun readCappedUtf8(input: InputStream): String? {
        val limit = MarkdownNoteCodec.MAX_NOTE_BYTES.toInt()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > limit) return null
            out.write(buffer, 0, read)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun writeMarkdownText(cfg: MarkdownStorageConfig, fileName: String, markdown: String) {
        require(MarkdownNoteCodec.isSafeNoteFileName(fileName)) { "Unsafe Markdown note file name." }
        if (cfg.isUsingAlternateFolder) {
            val tree = resolveSafTree(cfg.customTreeUri!!)
                ?: error("Selected alternate folder is no longer accessible. Re-select it in Settings.")
            val target = tree.findFile(fileName)
                ?: tree.createFile("text/markdown", fileName)
                ?: error("Unable to create Markdown note $fileName in selected folder.")
            context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
                out.write(markdown.toByteArray(Charsets.UTF_8))
            } ?: error("Unable to write to $fileName.")
        } else {
            resolveLocalNoteFile(fileName).writeText(markdown, Charsets.UTF_8)
        }
    }

    private fun deleteMarkdownFile(cfg: MarkdownStorageConfig, fileName: String) {
        if (!MarkdownNoteCodec.isSafeNoteFileName(fileName)) return
        if (cfg.isUsingAlternateFolder) {
            val tree = resolveSafTree(cfg.customTreeUri!!) ?: return
            tree.findFile(fileName)?.delete()
        } else {
            val file = resolveLocalNoteFile(fileName)
            if (file.exists()) file.delete()
        }
    }

    /** Resolves [fileName] strictly inside the default notes folder (defence against path traversal). */
    private fun resolveLocalNoteFile(fileName: String): File {
        val dir = getDefaultDocumentsDir().canonicalFile
        val target = File(dir, fileName).canonicalFile
        check(target.parentFile == dir) { "Markdown note path escapes the notes folder." }
        return target
    }

    private fun resolveSafTree(rawTreeUri: String): DocumentFile? {
        return runCatching {
            val uri = Uri.parse(rawTreeUri)
            DocumentFile.fromTreeUri(context, uri)?.takeIf { it.exists() && it.canRead() }
        }.getOrNull()
    }

    private companion object {
        const val MAX_NOTES_PER_SYNC = 5_000
    }
}
