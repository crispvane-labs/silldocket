package com.crispvanelabs.silldocket.data.blogger

import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BloggerHtmlCodecTest {

    @Test
    fun rendersMixedMediaBlocksAndEscapesHtmlInjectionSafely() {
        val post = WishlistPost(
            id = "p1",
            title = "Monitor <script>alert(1)</script>",
            productUrl = "https://www.example.com.au/monitor",
            merchantName = "TechStore & Co",
            imageUrl = "https://cdn.example.com.au/m.jpg",
            price = PriceMoney.parse("599.00", "AUD"),
            tags = listOf("desk", "4k"),
            targetBuyDate = LocalDate.of(2027, 4, 1),
            isPinned = true,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L,
            blocks = listOf(
                PostBlock("b1", "p1", 0, PostBlockType.HEADING, "Specs & Notes", false, null, null, null, null),
                PostBlock("b2", "p1", 1, PostBlockType.CHECKLIST, "Verify VESA mount", true, null, null, null, null),
                PostBlock("b3", "p1", 2, PostBlockType.LINK, "javascript:alert(1)", false, null, null, null, null),
                PostBlock("b4", "p1", 3, PostBlockType.LINK, "https://reviews.example.com/r1", false, null, null, null, null),
                PostBlock("b5", "p1", 4, PostBlockType.PDF_FILE, null, false, "media/p1/spec.pdf", "application/pdf", "spec.pdf", 2048L)
            )
        )

        val html = BloggerHtmlCodec.toBloggerHtml(post)

        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assertTrue(html.contains("TechStore &amp; Co"))
        assertTrue(html.contains("AUD 599.00"))
        assertTrue(html.contains("[x] Verify VESA mount"))
        assertFalse(html.contains("javascript:alert"))
        assertTrue(html.contains("https://reviews.example.com/r1"))
        assertTrue(html.contains("spec.pdf (2.0 KB)"))
        assertFalse(html.contains("cdn.example.com.au"))
    }

    @Test
    fun formatBytesFormatsSmallAndLargeSizes() {
        assertEquals("512 B", WishlistValidators.formatBytes(512L))
        assertEquals("2.0 KB", WishlistValidators.formatBytes(2048L))
        assertEquals("1.50 MB", WishlistValidators.formatBytes(1572864L))
    }
}
