package com.crispvanelabs.silldocket.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface WishlistDao {

    @Transaction
    @Query("SELECT * FROM wishlist_posts ORDER BY isPinned DESC, createdAtEpochMs DESC, updatedAtEpochMs DESC")
    fun observeAllPosts(): Flow<List<WishlistPostWithTags>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPost(post: WishlistPostEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTags(tags: List<PostTagEntity>)

    @Query("DELETE FROM post_tag_cross_ref WHERE postId = :postId")
    suspend fun clearPostTags(postId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPostTagCrossRefs(refs: List<PostTagCrossRef>)

    @Transaction
    suspend fun upsertPostWithTags(post: WishlistPostEntity, tags: List<PostTagEntity>) {
        upsertPost(post)
        clearPostTags(post.id)
        if (tags.isNotEmpty()) {
            insertTags(tags)
            insertPostTagCrossRefs(tags.map { PostTagCrossRef(postId = post.id, tagSlug = it.slug) })
        }
    }

    @Query("UPDATE wishlist_posts SET isPinned = :isPinned, updatedAtEpochMs = :updatedAtEpochMs WHERE id = :postId")
    suspend fun setPinned(postId: String, isPinned: Boolean, updatedAtEpochMs: Long)

    @Query("UPDATE wishlist_posts SET userNotes = :userNotes, updatedAtEpochMs = :updatedAtEpochMs WHERE id = :postId")
    suspend fun setUserNotes(postId: String, userNotes: String, updatedAtEpochMs: Long)

    @Query("UPDATE wishlist_posts SET updatedAtEpochMs = :updatedAtEpochMs WHERE id = :postId")
    suspend fun touchPost(postId: String, updatedAtEpochMs: Long)

    @Query("UPDATE wishlist_posts SET markdownFileName = :fileName WHERE id = :postId")
    suspend fun setMarkdownFileName(postId: String, fileName: String)

    @Query("SELECT * FROM wishlist_posts WHERE id = :postId LIMIT 1")
    suspend fun getPostEntityById(postId: String): WishlistPostEntity?

    @Query("DELETE FROM wishlist_posts WHERE id = :postId")
    suspend fun deletePostById(postId: String)

    @Query("SELECT postId FROM post_tag_cross_ref WHERE tagSlug = :tagSlug")
    suspend fun getPostIdsForTag(tagSlug: String): List<String>

    @Query("DELETE FROM post_tags WHERE slug = :tagSlug")
    suspend fun deleteTagBySlug(tagSlug: String)

    @Transaction
    suspend fun renameTag(oldSlug: String, newSlug: String, newDisplayName: String, updatedAtEpochMs: Long): List<String> {
        val affectedPostIds = getPostIdsForTag(oldSlug)
        if (affectedPostIds.isEmpty()) {
            deleteTagBySlug(oldSlug)
            return emptyList()
        }
        insertTags(listOf(PostTagEntity(slug = newSlug, displayName = newDisplayName)))
        if (oldSlug != newSlug) {
            insertPostTagCrossRefs(affectedPostIds.map { PostTagCrossRef(postId = it, tagSlug = newSlug) })
            deleteTagBySlug(oldSlug)
        } else {
            updateTagDisplayName(oldSlug, newDisplayName)
        }
        affectedPostIds.forEach { touchPost(it, updatedAtEpochMs) }
        return affectedPostIds
    }

    @Query("UPDATE post_tags SET displayName = :displayName WHERE slug = :slug")
    suspend fun updateTagDisplayName(slug: String, displayName: String)
}
