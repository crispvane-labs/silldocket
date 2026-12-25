package com.crispvanelabs.silldocket.data.repo

import com.crispvanelabs.silldocket.data.db.PostTagEntity
import com.crispvanelabs.silldocket.data.db.WishlistDao
import com.crispvanelabs.silldocket.data.db.WishlistPostEntity
import com.crispvanelabs.silldocket.data.db.WishlistPostWithTags
import com.crispvanelabs.silldocket.data.markdown.MarkdownFolderSyncEngine
import com.crispvanelabs.silldocket.data.markdown.MarkdownNoteCodec
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

class WishlistRepository(
    private val dao: WishlistDao,
    private val markdownSync: MarkdownFolderSyncEngine
) {

    val posts: Flow<List<WishlistPost>> = dao.observeAllPosts().map { rows ->
        rows.map { it.toDomain() }
    }

    suspend fun savePost(
        existingId: String?,
        existingCreatedAtEpochMs: Long?,
        title: String,
        productUrl: String,
        merchantName: String,
        price: PriceMoney?,
        tags: List<String>,
        targetBuyDate: LocalDate?,
        isPinned: Boolean
    ): String {
        val now = System.currentTimeMillis()
        val id = existingId ?: UUID.randomUUID().toString()
        val existingEntity = existingId?.let { dao.getPostEntityById(it) }
        val entity = WishlistPostEntity(
            id = id,
            title = title.trim(),
            productUrl = WishlistValidators.sanitizeTrackingParams(productUrl.trim()),
            merchantName = merchantName.trim(),
            priceMinorUnits = price?.minorUnits,
            priceScale = price?.scale,
            currencyCode = price?.currencyCode,
            targetBuyDateEpochDay = targetBuyDate?.toEpochDay(),
            isPinned = isPinned,
            createdAtEpochMs = existingCreatedAtEpochMs ?: now,
            updatedAtEpochMs = now,
            userNotes = existingEntity?.userNotes.orEmpty(),
            markdownFileName = existingEntity?.markdownFileName
        )
        val tagEntities = tags.map { label ->
            PostTagEntity(
                slug = label.trim().lowercase(Locale.ROOT),
                displayName = label.trim()
            )
        }
        dao.upsertPostWithTags(entity, tagEntities)
        markdownSync.clearDeletion(id)
        writePostToMarkdown(id)
        return id
    }

    /** Current database state (not a UI snapshot); used by sync while it holds its lock. */
    suspend fun currentPosts(): List<WishlistPost> = posts.first()

    suspend fun togglePinned(postId: String, currentlyPinned: Boolean) {
        dao.setPinned(
            postId = postId,
            isPinned = !currentlyPinned,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        writePostToMarkdown(postId)
    }

    suspend fun updateUserNotes(postId: String, userNotes: String) {
        dao.setUserNotes(
            postId = postId,
            userNotes = userNotes.trimEnd(),
            updatedAtEpochMs = System.currentTimeMillis()
        )
        writePostToMarkdown(postId)
    }

    suspend fun saveEditedMarkdown(existingPost: WishlistPost, rawMarkdown: String): Result<Unit> {
        val fileName = MarkdownNoteCodec.buildFileName(existingPost)
        val parsed = MarkdownNoteCodec.fromMarkdown(
            rawMarkdown = rawMarkdown,
            fileName = fileName,
            fileLastModifiedEpochMs = System.currentTimeMillis()
        ) ?: return Result.failure(
            IllegalArgumentException("Markdown note must keep a non-empty ## Product Title and a valid public https:// ## Product Link.")
        )

        val updated = parsed.copy(
            id = existingPost.id,
            createdAtEpochMs = existingPost.createdAtEpochMs,
            updatedAtEpochMs = System.currentTimeMillis(),
            markdownFileName = fileName
        )
        upsertFromMarkdownSync(updated)
        writePostToMarkdown(updated.id)
        return Result.success(Unit)
    }

    suspend fun deletePost(postId: String) {
        val existing = dao.getPostEntityById(postId)
        // Tombstone first: a sync pass racing with this delete must not resurrect the post.
        markdownSync.recordDeletion(postId, existing?.markdownFileName)
        dao.deletePostById(postId)
        markdownSync.deleteSinglePostMarkdown(existing?.markdownFileName)
    }

    suspend fun renameTag(oldDisplayName: String, newDisplayName: String) {
        val cleanNew = newDisplayName.trim().replace(Regex("\\s+"), " ")
        if (cleanNew.isEmpty()) return
        val oldSlug = oldDisplayName.trim().lowercase(Locale.ROOT)
        val newSlug = cleanNew.lowercase(Locale.ROOT)
        val affectedPostIds = dao.renameTag(
            oldSlug = oldSlug,
            newSlug = newSlug,
            newDisplayName = cleanNew,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        affectedPostIds.forEach { writePostToMarkdown(it) }
    }

    suspend fun deleteTag(displayName: String) {
        val slug = displayName.trim().lowercase(Locale.ROOT)
        val affectedPostIds = dao.getPostIdsForTag(slug)
        dao.deleteTagBySlug(slug)
        val now = System.currentTimeMillis()
        affectedPostIds.forEach { postId ->
            dao.touchPost(postId, now)
            writePostToMarkdown(postId)
        }
    }

    suspend fun upsertFromMarkdownSync(post: WishlistPost) {
        val entity = WishlistPostEntity(
            id = post.id,
            title = post.title,
            productUrl = post.productUrl,
            merchantName = post.merchantName,
            priceMinorUnits = post.price?.minorUnits,
            priceScale = post.price?.scale,
            currencyCode = post.price?.currencyCode,
            targetBuyDateEpochDay = post.targetBuyDate?.toEpochDay(),
            isPinned = post.isPinned,
            createdAtEpochMs = post.createdAtEpochMs,
            updatedAtEpochMs = post.updatedAtEpochMs,
            userNotes = post.userNotes,
            markdownFileName = MarkdownNoteCodec.buildFileName(post)

        )
        val tagEntities = post.tags.map { label ->
            PostTagEntity(
                slug = label.trim().lowercase(Locale.ROOT),
                displayName = label.trim()
            )
        }
        dao.upsertPostWithTags(entity, tagEntities)
    }

    suspend fun recordMarkdownFileName(postId: String, fileName: String) {
        dao.setMarkdownFileName(postId, fileName)
    }

    suspend fun importBackupPosts(importedPosts: List<WishlistPost>): Int {
        var count = 0
        importedPosts.forEach { post ->
            upsertFromMarkdownSync(post)
            markdownSync.clearDeletion(post.id)
            writePostToMarkdown(post.id)
            count++
        }
        return count
    }

    private suspend fun writePostToMarkdown(postId: String) {
        val latest = posts.first().firstOrNull { it.id == postId } ?: return
        markdownSync.writeSinglePostMarkdown(latest).onSuccess { fileName ->
            if (latest.markdownFileName != fileName) {
                dao.setMarkdownFileName(postId, fileName)
            }
        }
    }

    private fun WishlistPostWithTags.toDomain(): WishlistPost {
        val price = if (
            post.priceMinorUnits != null &&
            post.priceScale != null &&
            !post.currencyCode.isNullOrBlank()
        ) {
            PriceMoney(
                minorUnits = post.priceMinorUnits,
                scale = post.priceScale,
                currencyCode = post.currencyCode
            )
        } else {
            null
        }
        return WishlistPost(
            id = post.id,
            title = post.title,
            productUrl = post.productUrl,
            merchantName = post.merchantName,
            price = price,
            tags = tags.map { it.displayName }.sortedBy { it.lowercase(Locale.ROOT) },
            targetBuyDate = post.targetBuyDateEpochDay?.let { LocalDate.ofEpochDay(it) },
            isPinned = post.isPinned,
            createdAtEpochMs = post.createdAtEpochMs,
            updatedAtEpochMs = post.updatedAtEpochMs,
            userNotes = post.userNotes,
            markdownFileName = post.markdownFileName
        )
    }
}
