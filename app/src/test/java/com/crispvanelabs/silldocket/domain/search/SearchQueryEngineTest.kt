package com.crispvanelabs.silldocket.domain.search

import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class SearchQueryEngineTest {

    private val sony = WishlistPost(
        id = "1",
        title = "Sony WH-1000XM5 Noise Cancelling Headphones",
        productUrl = "https://www.amazon.com.au/dp/B01",
        merchantName = "Amazon",
        imageUrl = null,
        price = PriceMoney.parse("449.00", "AUD"),
        tags = listOf("audio", "travel"),
        targetBuyDate = LocalDate.of(2027, 3, 15),
        isPinned = true,
        createdAtEpochMs = 100L,
        updatedAtEpochMs = 200L,
        blocks = listOf(
            PostBlock("b1", "1", 0, PostBlockType.PARAGRAPH, "Compare battery life on flights", false, null, null, null, null)
        )
    )

    private val lamp = WishlistPost(
        id = "2",
        title = "Minimalist Desk Lamp",
        productUrl = "https://www.jbhifi.com.au/p/lamp",
        merchantName = "JB Hi-Fi",
        imageUrl = null,
        price = PriceMoney.parse("79.50", "AUD"),
        tags = listOf("desk", "home office"),
        targetBuyDate = LocalDate.of(2027, 1, 20),
        isPinned = false,
        createdAtEpochMs = 300L,
        updatedAtEpochMs = 400L,
        blocks = listOf(
            PostBlock("b2", "2", 0, PostBlockType.PDF_FILE, null, false, "media/2/spec.pdf", "application/pdf", "lamp_spec.pdf", 1024L)
        )
    )

    private val keyboard = WishlistPost(
        id = "3",
        title = "Keychron Q1 Mechanical Keyboard",
        productUrl = "https://www.keychron.com/products/q1",
        merchantName = "Keychron",
        imageUrl = null,
        price = PriceMoney.parse("199.00", "USD"),
        tags = listOf("desk", "typing"),
        targetBuyDate = null,
        isPinned = false,
        createdAtEpochMs = 500L,
        updatedAtEpochMs = 600L,
        blocks = emptyList()
    )

    private val allPosts = listOf(sony, lamp, keyboard)

    @Test
    fun supportsBooleanOperatorsParenthesesPhrasesExclusionsAndWildcards() {
        val result1 = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "(tag:audio OR tag:desk) AND NOT store:Keychron",
            FilterState(),
            SortOption.TITLE_AZ
        )
        assertEquals(listOf("1", "2"), result1.map { it.id })

        val result2 = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "\"noise cancelling\" -lamp",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("1"), result2.map { it.id })

        val result3 = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "keych*",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("3"), result3.map { it.id })
    }

    @Test
    fun supportsStructuredFieldOperatorsAndFilenotesSearch() {
        val priceRange = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "price:50..250 currency:AUD",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("2"), priceRange.map { it.id })

        val quotedStore = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "store:\"JB Hi-Fi\" has:media before:2027-02-01",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("2"), quotedStore.map { it.id })

        val filenoteMatch = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "flights has:notes pinned:true",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("1"), filenoteMatch.map { it.id })
    }

    @Test
    fun pinnedAlwaysFloatsToTopAcrossAllSortModes() {
        val az = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.TITLE_AZ
        )
        // Sony is pinned so it stays #1 even though Keychron < Minimalist < Sony alphabetically
        assertEquals(listOf("1", "3", "2"), az.map { it.id })

        val za = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.TITLE_ZA
        )
        assertEquals(listOf("1", "2", "3"), za.map { it.id })

        val lowHigh = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.PRICE_LOW_HIGH
        )
        assertEquals(listOf("1", "2", "3"), lowHigh.map { it.id })
    }

    @Test
    fun multiFacetFiltersAndMalformedQueriesHandleGracefully() {
        val filtered = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "",
            FilterState(selectedTags = setOf("desk"), selectedCurrencies = setOf("USD")),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("3"), filtered.map { it.id })

        // Unclosed quote & dangling AND should not throw
        val tolerant = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "(sony AND",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("1"), tolerant.map { it.id })
    }
}
