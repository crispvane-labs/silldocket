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
import java.io.File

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
        if (fileName.isNullOrBlank()) return@withContext
        syncMutex.withLock {
            runCatching {
                val cfg = storagePrefs.currentConfig()
                if (cfg.isUsingAlternateFolder) {
                    val tree = resolveSafTree(cfg.customTreeUri!!) ?: return@runCatching
                    tree.findFile(fileName)?.delete()
                } else {
                    val file = File(getDefaultDocumentsDir(), fileName)
                    if (file.exists()) file.delete()
                }
            }
        }
    }

    /**
     * Full bi-directional sync between local Room posts and the active Markdown folder:
     * - External .md notes that are new or have a newer timestamp are imported/updated into Room.
     * - Local Room posts missing from the folder or newer than the .md file are written out immediately.
     */
    suspend fun syncBidirectionally(
        localPosts: List<WishlistPost>,
        onUpsertFromMarkdown: suspend (WishlistPost) -> Unit,
        onRecordMarkdownFileName: suspend (postId: String, fileName: String) -> Unit
    ): Result<MarkdownSyncReport> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val cfg = storagePrefs.currentConfig()
                val localById = localPosts.associateBy { it.id }
                val externalFiles = readAllMarkdownFiles(cfg)

                var importedCount = 0
                var writtenCount = 0
                val seenPostIds = mutableSetOf<String>()

                // 1. Folder -> Local (import new or newer external .md edits)
                externalFiles.forEach { ext ->
                    val parsed = MarkdownNoteCodec.fromMarkdown(
                        rawMarkdown = ext.content,
                        fileName = ext.fileName,
                        fileLastModifiedEpochMs = ext.lastModifiedMs
                    ) ?: return@forEach

                    seenPostIds.add(parsed.id)
                    val local = localById[parsed.id]
                    if (local == null || parsed.updatedAtEpochMs > local.updatedAtEpochMs + 1000L) {
                        onUpsertFromMarkdown(parsed)
                        importedCount++
                    } else if (local.updatedAtEpochMs > parsed.updatedAtEpochMs + 1000L) {
                        val fileName = MarkdownNoteCodec.buildFileName(local)
                        val md = MarkdownNoteCodec.toMarkdown(local.copy(markdownFileName = fileName))
                        writeMarkdownText(cfg, fileName, md)
                        if (local.markdownFileName != fileName) {
                            onRecordMarkdownFileName(local.id, fileName)
                        }
                        writtenCount++
                    }
                }

                // 2. Local -> Folder (ensure every local wishlist post has its .md note)
                localPosts.forEach { local ->
                    if (local.id !in seenPostIds) {
                        val fileName = MarkdownNoteCodec.buildFileName(local)
                        val md = MarkdownNoteCodec.toMarkdown(local.copy(markdownFileName = fileName))
                        writeMarkdownText(cfg, fileName, md)
                        if (local.markdownFileName != fileName) {
                            onRecordMarkdownFileName(local.id, fileName)
                        }
                        writtenCount++
                    }
                }

                val finalCount = maxOf(externalFiles.size + writtenCount, localPosts.size + importedCount)
                MarkdownSyncReport(
                    writtenCount = writtenCount,
                    importedCount = importedCount,
                    totalMarkdownFiles = finalCount,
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

    private data class ExternalMarkdownFile(
        val fileName: String,
        val content: String,
        val lastModifiedMs: Long
    )

    private fun readAllMarkdownFiles(cfg: MarkdownStorageConfig): List<ExternalMarkdownFile> {
        return if (cfg.isUsingAlternateFolder) {
            val tree = resolveSafTree(cfg.customTreeUri!!) ?: return emptyList()
            tree.listFiles()
                .filter { it.isFile && (it.name?.endsWith(".md", ignoreCase = true) == true) }
                .mapNotNull { doc ->
                    val name = doc.name ?: return@mapNotNull null
                    val content = runCatching {
                        context.contentResolver.openInputStream(doc.uri)?.use { input ->
                            input.bufferedReader(Charsets.UTF_8).readText()
                        }
                    }.getOrNull() ?: return@mapNotNull null
                    ExternalMarkdownFile(
                        fileName = name,
                        content = content,
                        lastModifiedMs = doc.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }
        } else {
            val dir = getDefaultDocumentsDir()
            dir.listFiles { file -> file.isFile && file.name.endsWith(".md", ignoreCase = true) }
                ?.mapNotNull { file ->
                    val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                        ?: return@mapNotNull null
                    ExternalMarkdownFile(
                        fileName = file.name,
                        content = content,
                        lastModifiedMs = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }
                ?: emptyList()
        }
    }

    private fun writeMarkdownText(cfg: MarkdownStorageConfig, fileName: String, markdown: String) {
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
            val dir = getDefaultDocumentsDir()
            val target = File(dir, fileName)
            target.writeText(markdown, Charsets.UTF_8)
        }
    }

    private fun resolveSafTree(rawTreeUri: String): DocumentFile? {
        return runCatching {
            val uri = Uri.parse(rawTreeUri)
            DocumentFile.fromTreeUri(context, uri)?.takeIf { it.exists() && it.canRead() }
        }.getOrNull()
    }
}
