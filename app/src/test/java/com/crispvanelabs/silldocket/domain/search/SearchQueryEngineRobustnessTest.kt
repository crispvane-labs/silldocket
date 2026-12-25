package com.crispvanelabs.silldocket.domain.search

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Audit regression tests for the Boolean search parser. */
class SearchQueryEngineRobustnessTest {

    private fun post(id: String, title: String, tags: List<String> = emptyList()) = WishlistPost(
        id = id,
        title = title,
        productUrl = "https://shop.example.com/$id",
        merchantName = "Shop",
        price = PriceMoney.parse("10.00", "AUD"),
        tags = tags,
        targetBuyDate = null,
        isPinned = false,
        createdAtEpochMs = id.toLong(),
        updatedAtEpochMs = id.toLong(),
        userNotes = ""
    )

    private val kettle = post("1", "Stainless Kettle")
    private val lamp = post("2", "Desk Lamp")
    private val cafe = post("3", "Écharpe en laine", tags = listOf("Überraschung"))
    private val all = listOf(kettle, lamp, cafe)

    private fun search(query: String): List<String> =
        SearchQueryEngine.applySearchFilterAndSort(all, query, FilterState(), SortOption.RECENCY_NEWEST)
            .map { it.id }
            .sorted()

    @Test
    fun strayLeadingOperatorsOrParenthesesNoLongerTurnTheQueryIntoMatchEverything() {
        assertEquals(listOf("1"), search("OR kettle"))
        assertEquals(listOf("1"), search("AND kettle"))
        assertEquals(listOf("1"), search(") kettle"))
        assertEquals(listOf("1"), search("() kettle"))
        assertEquals(listOf("1"), search("(( )) kettle"))
        assertEquals(listOf("2"), search(")) lamp (("))
    }

    @Test
    fun termsAfterAnUnmatchedClosingParenthesisAreStillApplied() {
        assertEquals(emptyList<String>(), search("kettle ) lamp"))
        assertEquals(listOf("1"), search("stainless ) kettle"))
        assertEquals(listOf("1", "2"), search("kettle OR lamp )"))
    }

    @Test
    fun danglingOperatorsAreTolerated() {
        assertEquals(listOf("1"), search("kettle AND"))
        assertEquals(listOf("1"), search("kettle OR"))
        assertEquals(listOf("1", "2", "3"), search("NOT"))
        assertEquals(listOf("2", "3"), search("NOT kettle"))
        assertEquals(listOf("2", "3"), search("-kettle"))
        assertEquals(listOf("1", "2", "3"), search("   "))
    }

    @Test
    fun pathologicalNestingAndHugeQueriesAreBoundedAndDoNotOverflowTheStack() {
        val deep = "(".repeat(50_000) + "kettle" + ")".repeat(50_000)
        search(deep) // must return without StackOverflowError
        val negations = "NOT ".repeat(50_000) + "kettle"
        search(negations)
        val wide = (1..20_000).joinToString(" OR ") { "term$it" }
        search(wide)

        // Reasonable nesting keeps working exactly as before.
        assertEquals(listOf("1"), search("((((kettle))))"))
        assertEquals(listOf("2", "3"), search("NOT NOT NOT kettle"))
        assertNotNull(SearchQueryEngine.parse("(".repeat(SearchQueryEngine.MAX_NESTING_DEPTH) + "kettle"))
    }

    @Test
    fun prefixWildcardWorksForNonAsciiWords() {
        assertEquals(listOf("3"), search("écha*"))
        assertEquals(listOf("3"), search("über*"))
        assertEquals(listOf("3"), search("lain*"))
        assertEquals(listOf("1"), search("stain*"))
    }
}
