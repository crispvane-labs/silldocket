package com.crispvanelabs.silldocket.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "wishlist_posts")
data class WishlistPostEntity(
    @PrimaryKey val id: String,
    val title: String,
    val productUrl: String,
    val merchantName: String,
    val imageUrl: String?,
    val priceMinorUnits: Long?,
    val priceScale: Int?,
    val currencyCode: String?,
    val targetBuyDateEpochDay: Long?,
    val isPinned: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val bloggerPostId: String? = null,
    val bloggerBlogId: String? = null,
    val lastSyncedAtEpochMs: Long? = null
)

@Entity(tableName = "post_tags")
data class PostTagEntity(
    @PrimaryKey val slug: String,
    val displayName: String
)

@Entity(
    tableName = "post_tag_cross_ref",
    primaryKeys = ["postId", "tagSlug"],
    foreignKeys = [
        ForeignKey(
            entity = WishlistPostEntity::class,
            parentColumns = ["id"],
            childColumns = ["postId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PostTagEntity::class,
            parentColumns = ["slug"],
            childColumns = ["tagSlug"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["postId"]),
        Index(value = ["tagSlug"])
    ]
)
data class PostTagCrossRef(
    val postId: String,
    val tagSlug: String
)

@Entity(
    tableName = "post_blocks",
    foreignKeys = [
        ForeignKey(
            entity = WishlistPostEntity::class,
            parentColumns = ["id"],
            childColumns = ["postId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["postId", "sortOrder"])
    ]
)
data class PostBlockEntity(
    @PrimaryKey val id: String,
    val postId: String,
    val sortOrder: Int,
    val blockType: String,
    val textContent: String?,
    val isChecked: Boolean,
    val mediaRelativePath: String?,
    val mimeType: String?,
    val displayName: String?,
    val fileSizeBytes: Long?
)

data class WishlistPostWithTagsAndBlocks(
    @Embedded val post: WishlistPostEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "slug",
        associateBy = Junction(
            value = PostTagCrossRef::class,
            parentColumn = "postId",
            entityColumn = "tagSlug"
        )
    )
    val tags: List<PostTagEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "postId"
    )
    val blocks: List<PostBlockEntity>
)
