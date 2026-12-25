package com.crispvanelabs.silldocket.domain.search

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
        price = PriceMoney.parse("449.00", "AUD"),
        tags = listOf("audio", "travel"),
        targetBuyDate = LocalDate.of(2027, 3, 15),
        isPinned = true,
        createdAtEpochMs = 100L,
        updatedAtEpochMs = 200L,
        userNotes = "Compare battery life on flights"
    )

    private val lamp = WishlistPost(
        id = "2",
        title = "Minimalist Desk Lamp",
        productUrl = "https://www.jbhifi.com.au/p/lamp",
        merchantName = "JB Hi-Fi",
        price = PriceMoney.parse("79.50", "AUD"),
        tags = listOf("desk", "home office"),
        targetBuyDate = LocalDate.of(2027, 1, 20),
        isPinned = false,
        createdAtEpochMs = 300L,
        updatedAtEpochMs = 400L,
        userNotes = "Review: https://reviews.example.com/lamp"
    )

    private val keyboard = WishlistPost(
        id = "3",
        title = "Keychron Q1 Mechanical Keyboard",
        productUrl = "https://www.keychron.com/products/q1",
        merchantName = "Keychron",
        price = PriceMoney.parse("199.00", "USD"),
        tags = listOf("desk", "typing"),
        targetBuyDate = null,
        isPinned = false,
        createdAtEpochMs = 500L,
        updatedAtEpochMs = 600L,
        userNotes = ""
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
    fun supportsStructuredFieldOperatorsAndUserNotesSearch() {
        val priceRange = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "price:50..250 currency:AUD",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("2"), priceRange.map { it.id })

        val quotedStore = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "store:\"JB Hi-Fi\" has:notes before:2027-02-01",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("2"), quotedStore.map { it.id })

        val notesMatch = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "flights has:notes pinned:true",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("1"), notesMatch.map { it.id })
    }

    @Test
    fun pinnedAlwaysFloatsToTopAcrossAllSortModes() {
        val az = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.TITLE_AZ
        )
        assertEquals(listOf("1", "3", "2"), az.map { it.id })

        val za = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.TITLE_ZA
        )
        assertEquals(listOf("1", "2", "3"), za.map { it.id })

        val lowHigh = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.PRICE_LOW_HIGH
        )
        assertEquals(listOf("1", "2", "3"), lowHigh.map { it.id })

        val targetNewest = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.TARGET_DATE_NEWEST
        )
        assertEquals(listOf("1", "2", "3"), targetNewest.map { it.id })

        val targetOldest = SearchQueryEngine.applySearchFilterAndSort(
            allPosts, "", FilterState(), SortOption.TARGET_DATE_OLDEST
        )
        assertEquals(listOf("1", "2", "3"), targetOldest.map { it.id })
    }

    @Test
    fun recencySortUsesCreatedAtSoUnpinningOlderPostRestoresNewerListingToTop() {
        val olderUnpinnedMouse = WishlistPost(
            id = "mouse",
            title = "Redragon M910-KS Wireless Gaming Mouse",
            productUrl = "https://www.amazon.com.au/dp/B09HL67GPW",
            merchantName = "Amazon",
            price = null,
            tags = listOf("mouse"),
            targetBuyDate = null,
            isPinned = false,
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 9_999L // bumped when unpinned
        )
        val newerPoetryBook = WishlistPost(
            id = "book",
            title = "Rare 1928 Chinese Thread Bound Women Poetry Book",
            productUrl = "https://ebay.io/m/RB1Hnj",
            merchantName = "eBay",
            price = PriceMoney.parse("153.95", "USD"),
            tags = emptyList(),
            targetBuyDate = null,
            isPinned = false,
            createdAtEpochMs = 5_000L,
            updatedAtEpochMs = 5_000L
        )

        val oldest = SearchQueryEngine.applySearchFilterAndSort(
            listOf(olderUnpinnedMouse, newerPoetryBook),
            "",
            FilterState(),
            SortOption.RECENCY_OLDEST
        )
        assertEquals(listOf("mouse", "book"), oldest.map { it.id })

        val newest = SearchQueryEngine.applySearchFilterAndSort(
            listOf(olderUnpinnedMouse, newerPoetryBook),
            "",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("book", "mouse"), newest.map { it.id })
    }

    @Test
    fun hasUserNotesFilterAndMalformedQueriesHandleGracefully() {
        val notesOnly = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "",
            FilterState(hasUserNotesOnly = true),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("1", "2"), notesOnly.map { it.id })

        val tagAndNotes = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "",
            FilterState(selectedTags = setOf("desk"), hasUserNotesOnly = true),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("2"), tagAndNotes.map { it.id })

        val tolerant = SearchQueryEngine.applySearchFilterAndSort(
            allPosts,
            "(sony AND",
            FilterState(),
            SortOption.RECENCY_NEWEST
        )
        assertEquals(listOf("1"), tolerant.map { it.id })
    }
}
