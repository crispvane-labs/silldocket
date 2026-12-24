package com.crispvanelabs.silldocket.domain.search

import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogDirectoryTest {

    private val posts = listOf(
        WishlistPost(
            id = "1",
            title = "Item A",
            productUrl = "https://www.amazon.com.au/dp/1",
            merchantName = "Amazon",
            imageUrl = null,
            price = null,
            tags = listOf("zeta", "audio"),
            targetBuyDate = null,
            isPinned = false,
            createdAtEpochMs = 100L,
            updatedAtEpochMs = 100L
        ),
        WishlistPost(
            id = "2",
            title = "Item B",
            productUrl = "https://www.jbhifi.com.au/p/2",
            merchantName = "JB Hi-Fi",
            imageUrl = null,
            price = null,
            tags = listOf("mouse", "audio"),
            targetBuyDate = null,
            isPinned = false,
            createdAtEpochMs = 200L,
            updatedAtEpochMs = 300L
        ),
        WishlistPost(
            id = "3",
            title = "Item C",
            productUrl = "https://www.bunnings.com.au/p/3",
            merchantName = "Bunnings",
            imageUrl = null,
            price = null,
            tags = listOf("desk"),
            targetBuyDate = null,
            isPinned = false,
            createdAtEpochMs = 150L,
            updatedAtEpochMs = 200L
        )
    )

    @Test
    fun merchantsSupportSearchAndRecencyAzZaSorting() {
        assertEquals(
            listOf("JB Hi-Fi", "Bunnings", "Amazon"),
            CatalogDirectory.buildMerchants(posts, "", DirectorySortOption.RECENCY).map { it.name }
        )
        assertEquals(
            listOf("Amazon", "Bunnings", "JB Hi-Fi"),
            CatalogDirectory.buildMerchants(posts, "", DirectorySortOption.AZ).map { it.name }
        )
        assertEquals(
            listOf("JB Hi-Fi", "Bunnings", "Amazon"),
            CatalogDirectory.buildMerchants(posts, "", DirectorySortOption.ZA).map { it.name }
        )
        assertEquals(
            listOf("Bunnings"),
            CatalogDirectory.buildMerchants(posts, "bunn", DirectorySortOption.AZ).map { it.name }
        )
    }

    @Test
    fun tagsSupportSearchAndRecencyAzZaSortingWithCounts() {
        val byRecency = CatalogDirectory.buildTags(posts, "", DirectorySortOption.RECENCY)
        assertEquals(listOf("audio", "mouse", "desk", "zeta"), byRecency.map { it.name })
        assertEquals(2, byRecency.first { it.name == "audio" }.postCount)

        assertEquals(
            listOf("audio", "desk", "mouse", "zeta"),
            CatalogDirectory.buildTags(posts, "", DirectorySortOption.AZ).map { it.name }
        )
        assertEquals(
            listOf("zeta", "mouse", "desk", "audio"),
            CatalogDirectory.buildTags(posts, "", DirectorySortOption.ZA).map { it.name }
        )
        assertEquals(
            listOf("mouse"),
            CatalogDirectory.buildTags(posts, "mou", DirectorySortOption.RECENCY).map { it.name }
        )
    }
}
