package com.crispvanelabs.silldocket.data.markdown

import com.crispvanelabs.silldocket.domain.model.WishlistPost

/** One `.md` file found in the active notes folder. */
data class ExternalNote(
    val fileName: String,
    val content: String,
    val lastModifiedMs: Long
)

/** A post the user deleted in the app; prevents its note from being re-imported by live sync. */
data class DeletedPostTombstone(
    val postId: String,
    val deletedAtEpochMs: Long,
    val fileName: String?
)

sealed interface SyncAction {
    /** Folder -> app: create or update the Room row from this parsed note. */
    data class ImportNote(val post: WishlistPost) : SyncAction

    /** App -> folder: (re)write the note for this post under [fileName]. */
    data class WriteNote(val post: WishlistPost, val fileName: String) : SyncAction

    /** The note for [postId] lives under a different file name than Room has recorded. */
    data class RecordFileName(val postId: String, val fileName: String) : SyncAction

    /** A leftover note of a deleted post whose file delete did not complete earlier. */
    data class DeleteNoteFile(val postId: String, val fileName: String) : SyncAction

    /** The user re-created / restored a note AFTER deleting the post: honour it again. */
    data class ClearTombstone(val postId: String) : SyncAction
}

data class SyncPlan(
    val actions: List<SyncAction>,
    val readableNoteCount: Int,
    val ignoredNoteCount: Int
) {
    val importedCount: Int get() = actions.count { it is SyncAction.ImportNote }
    val writtenCount: Int get() = actions.count { it is SyncAction.WriteNote }
}

/**
 * Pure decision logic for bi-directional Markdown sync. It performs no I/O, so every rule is
 * covered by JVM unit tests:
 *
 * 1. Identity is stable. A note without usable `id:` front matter is bound to the local post that
 *    already owns that file name, otherwise to an ID derived from the file name. (Previously a
 *    random ID was generated on every pass, importing the same note again every 1.5 seconds.)
 * 2. Two files claiming the same ID never fight: one stays canonical, the copy becomes its own post.
 * 3. A post deleted in the app is never resurrected by a note that is older than the deletion.
 * 4. Nothing is imported or rewritten when note and post already hold the same content, so a
 *    file's modification time alone cannot cause write/import ping-pong.
 */
object MarkdownSyncPlanner {

    const val CLOCK_SKEW_TOLERANCE_MS = 1_000L

    private data class ParsedNote(val note: ExternalNote, val post: WishlistPost)

    fun plan(
        localPosts: List<WishlistPost>,
        externalNotes: List<ExternalNote>,
        tombstones: Map<String, DeletedPostTombstone> = emptyMap()
    ): SyncPlan {
        val localById = localPosts.associateBy { it.id }
        val localByFileName = localPosts
            .filter { !it.markdownFileName.isNullOrBlank() }
            .associateBy { it.markdownFileName!! }

        var ignored = 0
        val parsedNotes = externalNotes
            .sortedBy { it.fileName }
            .mapNotNull { note ->
                val post = if (MarkdownNoteCodec.isSafeNoteFileName(note.fileName)) {
                    MarkdownNoteCodec.fromMarkdown(
                        rawMarkdown = note.content,
                        fileName = note.fileName,
                        fileLastModifiedEpochMs = note.lastModifiedMs
                    )
                } else {
                    null
                }
                if (post == null) {
                    ignored++
                    null
                } else {
                    ParsedNote(note, post)
                }
            }

        // Rule 1: a note that lost its front matter keeps the identity of the post that owns the file.
        val claimedIds = parsedNotes.map { it.post.id }.toSet()
        val rebound = parsedNotes.map { parsed ->
            val owner = localByFileName[parsed.note.fileName]
            if (parsed.post.id !in localById && owner != null && owner.id !in claimedIds) {
                parsed.copy(post = parsed.post.copy(id = owner.id))
            } else {
                parsed
            }
        }

        // Rule 2: de-duplicate IDs claimed by more than one file.
        val resolved = rebound.groupBy { it.post.id }.flatMap { (id, group) ->
            if (group.size == 1) return@flatMap group
            val recordedName = localById[id]?.markdownFileName
            val canonical = group.firstOrNull { it.note.fileName == recordedName }
                ?: group.sortedWith(
                    compareByDescending<ParsedNote> { it.post.updatedAtEpochMs }.thenBy { it.note.fileName }
                ).first()
            group.map { parsed ->
                if (parsed === canonical) {
                    parsed
                } else {
                    parsed.copy(
                        post = parsed.post.copy(
                            id = MarkdownNoteCodec.deterministicIdForFileName(parsed.note.fileName)
                        )
                    )
                }
            }
        }.sortedBy { it.note.fileName }

        val actions = mutableListOf<SyncAction>()
        val seenPostIds = mutableSetOf<String>()

        resolved.forEach { parsed ->
            val post = parsed.post
            if (!seenPostIds.add(post.id)) return@forEach
            val local = localById[post.id]

            val tombstone = tombstones[post.id]
            if (tombstone != null) {
                val restoredAfterDelete =
                    post.updatedAtEpochMs > tombstone.deletedAtEpochMs + CLOCK_SKEW_TOLERANCE_MS
                if (!restoredAfterDelete) {
                    // Rule 3: only remove the exact file the deleted post owned; never touch others.
                    if (tombstone.fileName != null && tombstone.fileName == parsed.note.fileName) {
                        actions += SyncAction.DeleteNoteFile(post.id, parsed.note.fileName)
                    }
                    return@forEach
                }
                actions += SyncAction.ClearTombstone(post.id)
            }

            when {
                local == null -> actions += SyncAction.ImportNote(post)
                hasSameContent(local, post) -> {
                    if (local.markdownFileName != parsed.note.fileName) {
                        actions += SyncAction.RecordFileName(local.id, parsed.note.fileName)
                    }
                }
                post.updatedAtEpochMs > local.updatedAtEpochMs + CLOCK_SKEW_TOLERANCE_MS ->
                    actions += SyncAction.ImportNote(post)
                local.updatedAtEpochMs > post.updatedAtEpochMs + CLOCK_SKEW_TOLERANCE_MS -> {
                    actions += SyncAction.WriteNote(local, parsed.note.fileName)
                    if (local.markdownFileName != parsed.note.fileName) {
                        actions += SyncAction.RecordFileName(local.id, parsed.note.fileName)
                    }
                }
                else -> {
                    // Both sides changed within the clock-skew window. Do nothing: the app's own
                    // write-through for the in-flight edit lands next and settles the order, and an
                    // import here could silently revert an edit the user made a moment ago.
                }

            }
        }

        // App -> folder: every live post must have its note (but never re-create a deleted one).
        localPosts.forEach { local ->
            if (local.id in seenPostIds || local.id in tombstones) return@forEach
            val fileName = MarkdownNoteCodec.buildFileName(local)
            actions += SyncAction.WriteNote(local, fileName)
            if (local.markdownFileName != fileName) {
                actions += SyncAction.RecordFileName(local.id, fileName)
            }
        }

        return SyncPlan(
            actions = actions,
            readableNoteCount = resolved.size,
            ignoredNoteCount = ignored
        )
    }

    internal fun hasSameContent(a: WishlistPost, b: WishlistPost): Boolean {
        return a.title == b.title &&
            a.productUrl == b.productUrl &&
            a.merchantName == b.merchantName &&
            a.price == b.price &&
            a.tags.map { it.lowercase() }.sorted() == b.tags.map { it.lowercase() }.sorted() &&
            a.targetBuyDate == b.targetBuyDate &&
            a.isPinned == b.isPinned &&
            a.userNotes.trimEnd() == b.userNotes.trimEnd()
    }
}

/** Compact, dependency-free persistence format for tombstones: `id|deletedAtEpochMs|fileName`. */
object TombstoneCodec {
    const val MAX_TOMBSTONES = 500
    const val MAX_AGE_MS = 90L * 24L * 60L * 60L * 1000L

    fun encode(tombstone: DeletedPostTombstone): String {
        return "${tombstone.postId}|${tombstone.deletedAtEpochMs}|${tombstone.fileName.orEmpty()}"
    }

    fun decode(raw: String): DeletedPostTombstone? {
        val parts = raw.split('|', limit = 3)
        if (parts.size < 2) return null
        val id = parts[0].takeIf { it.isNotBlank() } ?: return null
        val deletedAt = parts[1].toLongOrNull() ?: return null
        val fileName = parts.getOrNull(2)?.takeIf { MarkdownNoteCodec.isSafeNoteFileName(it) }
        return DeletedPostTombstone(id, deletedAt, fileName)
    }

    fun decodeAll(raw: Set<String>): Map<String, DeletedPostTombstone> {
        return raw.mapNotNull { decode(it) }
            .groupBy { it.postId }
            .mapValues { (_, list) -> list.maxByOrNull { it.deletedAtEpochMs }!! }
    }

    /** Adds [added], drops expired entries and caps the set at the newest [MAX_TOMBSTONES]. */
    fun addAndPrune(
        existing: Set<String>,
        added: DeletedPostTombstone,
        nowEpochMs: Long
    ): Set<String> {
        val merged = decodeAll(existing).toMutableMap()
        merged[added.postId] = added
        return merged.values
            .filter { nowEpochMs - it.deletedAtEpochMs <= MAX_AGE_MS }
            .sortedByDescending { it.deletedAtEpochMs }
            .take(MAX_TOMBSTONES)
            .map { encode(it) }
            .toSet()
    }

    fun remove(existing: Set<String>, postId: String): Set<String> {
        return existing.filter { decode(it)?.postId != postId }.toSet()
    }
}
