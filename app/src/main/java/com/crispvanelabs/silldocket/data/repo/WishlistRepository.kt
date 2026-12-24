package com.crispvanelabs.silldocket.data.repo

import com.crispvanelabs.silldocket.data.db.PostBlockEntity
import com.crispvanelabs.silldocket.data.db.PostTagEntity
import com.crispvanelabs.silldocket.data.db.WishlistDao
import com.crispvanelabs.silldocket.data.db.WishlistPostEntity
import com.crispvanelabs.silldocket.data.db.WishlistPostWithTagsAndBlocks
import com.crispvanelabs.silldocket.data.media.ImportedMediaFile
import com.crispvanelabs.silldocket.data.media.PrivateMediaStore
import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

class WishlistRepository(
    private val dao: WishlistDao,
    private val mediaStore: PrivateMediaStore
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
        imageUrl: String?,
        price: PriceMoney?,
        tags: List<String>,
        targetBuyDate: LocalDate?,
        isPinned: Boolean
    ): String {
        val now = System.currentTimeMillis()
        val id = existingId ?: UUID.randomUUID().toString()
        val entity = WishlistPostEntity(
            id = id,
            title = title.trim(),
            productUrl = productUrl.trim(),
            merchantName = merchantName.trim(),
            imageUrl = imageUrl?.trim()?.ifEmpty { null },
            priceMinorUnits = price?.minorUnits,
            priceScale = price?.scale,
            currencyCode = price?.currencyCode,
            targetBuyDateEpochDay = targetBuyDate?.toEpochDay(),
            isPinned = isPinned,
            createdAtEpochMs = existingCreatedAtEpochMs ?: now,
            updatedAtEpochMs = now
        )
        val tagEntities = tags.map { label ->
            PostTagEntity(
                slug = label.trim().lowercase(Locale.ROOT),
                displayName = label.trim()
            )
        }
        dao.upsertPostWithTags(entity, tagEntities)
        return id
    }

    suspend fun togglePinned(postId: String, currentlyPinned: Boolean) {
        dao.setPinned(
            postId = postId,
            isPinned = !currentlyPinned,
            updatedAtEpochMs = System.currentTimeMillis()
        )
    }

    suspend fun deletePost(postId: String) {
        val mediaPaths = dao.getMediaPathsForPost(postId)
        dao.deletePostById(postId)
        mediaPaths.forEach { mediaStore.deleteRelativeFile(it) }
    }

    suspend fun addTextBlock(
        postId: String,
        type: PostBlockType,
        textContent: String
    ) {
        val nextOrder = dao.getMaxBlockSortOrder(postId) + 1
        dao.upsertBlock(
            PostBlockEntity(
                id = UUID.randomUUID().toString(),
                postId = postId,
                sortOrder = nextOrder,
                blockType = type.storageValue,
                textContent = textContent.trim(),
                isChecked = false,
                mediaRelativePath = null,
                mimeType = null,
                displayName = null,
                fileSizeBytes = null
            )
        )
        dao.touchPost(postId, System.currentTimeMillis())
    }

    suspend fun addMediaBlock(
        postId: String,
        type: PostBlockType,
        media: ImportedMediaFile
    ) {
        val nextOrder = dao.getMaxBlockSortOrder(postId) + 1
        dao.upsertBlock(
            PostBlockEntity(
                id = UUID.randomUUID().toString(),
                postId = postId,
                sortOrder = nextOrder,
                blockType = type.storageValue,
                textContent = null,
                isChecked = false,
                mediaRelativePath = media.relativePath,
                mimeType = media.mimeType,
                displayName = media.displayName,
                fileSizeBytes = media.fileSizeBytes
            )
        )
        dao.touchPost(postId, System.currentTimeMillis())
    }

    suspend fun toggleChecklistBlock(postId: String, blockId: String, currentlyChecked: Boolean) {
        dao.setBlockChecked(blockId, !currentlyChecked)
        dao.touchPost(postId, System.currentTimeMillis())
    }

    suspend fun deleteBlock(postId: String, block: PostBlock) {
        dao.deleteBlockById(block.id)
        mediaStore.deleteRelativeFile(block.mediaRelativePath)
        dao.touchPost(postId, System.currentTimeMillis())
    }

    suspend fun swapBlocks(postId: String, first: PostBlock, second: PostBlock) {
        dao.swapBlockOrders(
            firstId = first.id,
            firstNewOrder = second.sortOrder,
            secondId = second.id,
            secondNewOrder = first.sortOrder,
            postId = postId,
            updatedAtEpochMs = System.currentTimeMillis()
        )
    }

    suspend fun markPostSynced(postId: String, bloggerPostId: String, bloggerBlogId: String) {
        dao.markSynced(
            postId = postId,
            bloggerPostId = bloggerPostId,
            bloggerBlogId = bloggerBlogId,
            syncedAtEpochMs = System.currentTimeMillis()
        )
    }

    suspend fun importBackupPosts(importedPosts: List<WishlistPost>): Int {
        var count = 0
        importedPosts.forEach { post ->
            val entity = WishlistPostEntity(
                id = post.id,
                title = post.title,
                productUrl = post.productUrl,
                merchantName = post.merchantName,
                imageUrl = post.imageUrl,
                priceMinorUnits = post.price?.minorUnits,
                priceScale = post.price?.scale,
                currencyCode = post.price?.currencyCode,
                targetBuyDateEpochDay = post.targetBuyDate?.toEpochDay(),
                isPinned = post.isPinned,
                createdAtEpochMs = post.createdAtEpochMs,
                updatedAtEpochMs = post.updatedAtEpochMs
            )
            val tagEntities = post.tags.map { label ->
                PostTagEntity(
                    slug = label.trim().lowercase(Locale.ROOT),
                    displayName = label.trim()
                )
            }
            dao.upsertPostWithTags(entity, tagEntities)
            post.blocks.forEach { block ->
                dao.upsertBlock(
                    PostBlockEntity(
                        id = block.id,
                        postId = post.id,
                        sortOrder = block.sortOrder,
                        blockType = block.type.storageValue,
                        textContent = block.textContent,
                        isChecked = block.isChecked,
                        mediaRelativePath = block.mediaRelativePath,
                        mimeType = block.mimeType,
                        displayName = block.displayName,
                        fileSizeBytes = block.fileSizeBytes
                    )
                )
            }
            count++
        }
        return count
    }

    private fun WishlistPostWithTagsAndBlocks.toDomain(): WishlistPost {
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
            imageUrl = post.imageUrl,
            price = price,
            tags = tags.map { it.displayName }.sortedBy { it.lowercase(Locale.ROOT) },
            targetBuyDate = post.targetBuyDateEpochDay?.let { LocalDate.ofEpochDay(it) },
            isPinned = post.isPinned,
            createdAtEpochMs = post.createdAtEpochMs,
            updatedAtEpochMs = post.updatedAtEpochMs,
            blocks = blocks
                .sortedBy { it.sortOrder }
                .map { b ->
                    PostBlock(
                        id = b.id,
                        postId = b.postId,
                        sortOrder = b.sortOrder,
                        type = PostBlockType.fromStorageValue(b.blockType),
                        textContent = b.textContent,
                        isChecked = b.isChecked,
                        mediaRelativePath = b.mediaRelativePath,
                        mimeType = b.mimeType,
                        displayName = b.displayName,
                        fileSizeBytes = b.fileSizeBytes
                    )
                },
            bloggerPostId = post.bloggerPostId,
            bloggerBlogId = post.bloggerBlogId,
            lastSyncedAtEpochMs = post.lastSyncedAtEpochMs
        )
    }
}
