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
    @Query("SELECT * FROM wishlist_posts ORDER BY isPinned DESC, updatedAtEpochMs DESC")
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

    @Query("DELETE FROM wishlist_posts WHERE id = :postId")
    suspend fun deletePostById(postId: String)
}
