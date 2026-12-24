package com.crispvanelabs.silldocket.data.backup

import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WishlistBackupCodecTest {

    @Test
    fun jsonBackupRoundTripsPostsTagsPricesDatesAndTextBlocks() {
        val original = listOf(
            WishlistPost(
                id = "post-1",
                title = "Wireless Ergonomic Mouse",
                productUrl = "https://www.example.com.au/mouse",
                merchantName = "OfficeTech",
                imageUrl = "https://cdn.example.com.au/mouse.jpg",
                price = PriceMoney.parse("129.95", "AUD"),
                tags = listOf("desk", "ergonomic"),
                targetBuyDate = LocalDate.of(2027, 5, 10),
                isPinned = true,
                createdAtEpochMs = 1000L,
                updatedAtEpochMs = 2000L,
                blocks = listOf(
                    PostBlock("b1", "post-1", 0, PostBlockType.CHECKLIST, "Check USB-C charging", true, null, null, null, null),
                    PostBlock("b2", "post-1", 1, PostBlockType.LINK, "https://reviews.example.com/mouse", false, null, null, null, null)
                )
            )
        )

        val json = WishlistBackupCodec.exportToJson(original)
        val restored = WishlistBackupCodec.importFromJson(json).getOrThrow()

        assertEquals(1, restored.size)
        val post = restored.first()
        assertEquals("Wireless Ergonomic Mouse", post.title)
        assertEquals("AUD 129.95", post.price?.formatDisplay())
        assertEquals(LocalDate.of(2027, 5, 10), post.targetBuyDate)
        assertEquals(listOf("desk", "ergonomic"), post.tags)
        assertEquals(2, post.blocks.size)
        assertTrue(post.blocks[0].isChecked)
    }

    @Test
    fun malformedJsonReturnsFailureGracefully() {
        val result = WishlistBackupCodec.importFromJson("{not-valid-json")
        assertTrue(result.isFailure)
    }

    @Test
    fun bloggerHtmlArchiveWrapsPostsInValidDocument() {
        val html = WishlistBackupCodec.exportToBloggerHtmlArchive(emptyList())
        assertTrue(html.contains("<!DOCTYPE html>"))
        assertTrue(html.contains("SillDocket Wishlist Export"))
    }
}
