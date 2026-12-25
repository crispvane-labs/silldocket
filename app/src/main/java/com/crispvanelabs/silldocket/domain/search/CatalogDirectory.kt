package com.crispvanelabs.silldocket.domain.search

import com.crispvanelabs.silldocket.domain.model.WishlistPost
import java.util.Locale

enum class DirectorySortOption(val displayLabel: String) {
    RECENCY("Recency"),
    AZ("A–Z"),
    ZA("Z–A")
}

data class DirectoryEntry(
    val name: String,
    val postCount: Int,
    val latestUpdatedAtEpochMs: Long
)

object CatalogDirectory {

    fun buildTags(
        posts: List<WishlistPost>,
        query: String,
        sortOption: DirectorySortOption
    ): List<DirectoryEntry> {
        val grouped = linkedMapOf<String, DirectoryEntry>()
        posts.forEach { post ->
            post.tags.forEach { rawTag ->
                val tag = rawTag.trim()
                if (tag.isEmpty()) return@forEach
                val slug = tag.lowercase(Locale.ROOT)
                val existing = grouped[slug]
                if (existing == null) {
                    grouped[slug] = DirectoryEntry(
                        name = tag,
                        postCount = 1,
                        latestUpdatedAtEpochMs = post.createdAtEpochMs
                    )
                } else {
                    grouped[slug] = existing.copy(
                        postCount = existing.postCount + 1,
                        latestUpdatedAtEpochMs = maxOf(existing.latestUpdatedAtEpochMs, post.createdAtEpochMs)
                    )
                }
            }
        }
        return filterAndSort(grouped.values.toList(), query, sortOption)
    }

    fun buildMerchants(
        posts: List<WishlistPost>,
        query: String,
        sortOption: DirectorySortOption
    ): List<DirectoryEntry> {
        val grouped = linkedMapOf<String, DirectoryEntry>()
        posts.forEach { post ->
            val merchant = post.merchantName.trim()
            if (merchant.isEmpty()) return@forEach
            val slug = merchant.lowercase(Locale.ROOT)
            val existing = grouped[slug]
            if (existing == null) {
                grouped[slug] = DirectoryEntry(
                    name = merchant,
                    postCount = 1,
                    latestUpdatedAtEpochMs = post.createdAtEpochMs
                )
            } else {
                grouped[slug] = existing.copy(
                    postCount = existing.postCount + 1,
                    latestUpdatedAtEpochMs = maxOf(existing.latestUpdatedAtEpochMs, post.createdAtEpochMs)
                )
            }
        }
        return filterAndSort(grouped.values.toList(), query, sortOption)
    }

    private fun filterAndSort(
        entries: List<DirectoryEntry>,
        query: String,
        sortOption: DirectorySortOption
    ): List<DirectoryEntry> {
        val needle = query.trim().lowercase(Locale.ROOT)
        val filtered = if (needle.isEmpty()) {
            entries
        } else {
            entries.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
        }
        return when (sortOption) {
            DirectorySortOption.RECENCY -> filtered.sortedWith(
                compareByDescending<DirectoryEntry> { it.latestUpdatedAtEpochMs }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
            DirectorySortOption.AZ -> filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
            DirectorySortOption.ZA -> filtered.sortedByDescending { it.name.lowercase(Locale.ROOT) }
        }
    }
}
