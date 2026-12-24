package com.crispvanelabs.silldocket.data.backup

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WishlistBackupCodecTest {

    @Test
    fun jsonBackupRoundTripsPostsTagsPricesDatesAndUserNotes() {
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
                userNotes = "Check USB-C charging and warranty."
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
        assertEquals("Check USB-C charging and warranty.", post.userNotes)
    }

    @Test
    fun malformedJsonReturnsFailureGracefully() {
        val result = WishlistBackupCodec.importFromJson("{not-valid-json")
        assertTrue(result.isFailure)
    }
}
