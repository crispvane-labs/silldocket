package com.crispvanelabs.silldocket.data.blogger

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.search.FilterState
import com.crispvanelabs.silldocket.domain.search.SearchQueryEngine
import com.crispvanelabs.silldocket.domain.search.SortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BloggerSyncClientTest {

    @Test
    fun pkceS256MatchesRfc7636Vector() {
        // RFC 7636 Appendix B test vector
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expectedChallenge, BloggerApiV3Client.computeS256CodeChallenge(verifier))
    }

    @Test
    fun authorizeUrlContainsPkceS256ScopeAndAppRedirectUri() {
        val url = BloggerApiV3Client.buildAuthorizeUrl(
            clientId = "test-client.apps.googleusercontent.com",
            codeChallenge = "challenge123",
            state = "state456"
        )
        assertTrue(url.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        assertTrue(url.contains("code_challenge=challenge123"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("com.crispvanelabs.silldocket"))
    }

    @Test
    fun draftPayloadIncludesTitleLabelsAndEscapedHtmlWithoutRemoteImageRehosting() {
        val post = WishlistPost(
            id = "p1",
            title = "Espresso Grinder",
            productUrl = "https://www.example.com.au/grinder",
            merchantName = "CoffeeLab",
            imageUrl = "https://cdn.example.com.au/grinder.jpg",
            price = PriceMoney.parse("399.00", "AUD"),
            tags = listOf("coffee", "kitchen"),
            targetBuyDate = null,
            isPinned = false,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L,
            bloggerPostId = "blog-post-99",
            bloggerBlogId = "blog-1",
            lastSyncedAtEpochMs = 3L
        )

        val payload = BloggerApiV3Client.buildDraftPostPayload(post)
        assertEquals("Espresso Grinder", payload.getString("title"))
        assertEquals(2, payload.getJSONArray("labels").length())
        val content = payload.getString("content")
        assertTrue(content.contains("AUD 399.00"))
        assertFalse(content.contains("cdn.example.com.au"))

        val syncedMatches = SearchQueryEngine.applySearchFilterAndSort(
            listOf(post), "synced:true", FilterState(), SortOption.RECENCY_NEWEST
        )
        assertEquals(1, syncedMatches.size)
        val unsyncedMatches = SearchQueryEngine.applySearchFilterAndSort(
            listOf(post), "synced:false", FilterState(), SortOption.RECENCY_NEWEST
        )
        assertEquals(0, unsyncedMatches.size)
    }
}
