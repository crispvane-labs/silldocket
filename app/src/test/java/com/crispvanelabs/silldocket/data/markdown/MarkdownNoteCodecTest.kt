package com.crispvanelabs.silldocket.data.markdown

import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MarkdownNoteCodecTest {

    @Test
    fun roundTripsProductMetadataAndMixedMediaFilenotes() {
        val original = WishlistPost(
            id = "12345678-abcd-ef00-1111-222233334444",
            title = "Redragon M910-KS Wireless Gaming Mouse",
            productUrl = "https://www.amazon.com.au/dp/B09HL67GPW",
            merchantName = "Amazon",
            imageUrl = "https://m.media-amazon.com/images/I/example.jpg",
            price = PriceMoney.parse("49.95", "AUD"),
            tags = listOf("gaming", "mouse"),
            targetBuyDate = LocalDate.of(2027, 3, 15),
            isPinned = true,
            createdAtEpochMs = 1766610000000L,
            updatedAtEpochMs = 1766610500000L,
            blocks = listOf(
                PostBlock("b1", "12345678-abcd-ef00-1111-222233334444", 0, PostBlockType.HEADING, "Specs", false, null, null, null, null),
                PostBlock("b2", "12345678-abcd-ef00-1111-222233334444", 1, PostBlockType.PARAGRAPH, "8000 DPI optical sensor", false, null, null, null, null),
                PostBlock("b3", "12345678-abcd-ef00-1111-222233334444", 2, PostBlockType.BULLET, "Dual-mode wireless", false, null, null, null, null),
                PostBlock("b4", "12345678-abcd-ef00-1111-222233334444", 3, PostBlockType.CHECKLIST, "Wait for Boxing Day sale", true, null, null, null, null),
                PostBlock("b5", "12345678-abcd-ef00-1111-222233334444", 4, PostBlockType.LINK, "https://reviews.example.com/m910", false, null, null, null, null),
                PostBlock("b6", "12345678-abcd-ef00-1111-222233334444", 5, PostBlockType.PDF_FILE, null, false, "media/p1/manual.pdf", "application/pdf", "manual.pdf", 4096L)
            )
        )

        val fileName = MarkdownNoteCodec.buildFileName(original)
        assertTrue(fileName.endsWith(".md"))
        assertTrue(fileName.contains("redragon-m910-ks"))

        val markdown = MarkdownNoteCodec.toMarkdown(original)
        val parsed = MarkdownNoteCodec.fromMarkdown(markdown, fileName, original.updatedAtEpochMs)

        assertNotNull(parsed)
        assertEquals(original.id, parsed!!.id)
        assertEquals(original.title, parsed.title)
        assertEquals(original.productUrl, parsed.productUrl)
        assertEquals(original.merchantName, parsed.merchantName)
        assertEquals("AUD 49.95", parsed.price?.formatDisplay())
        assertEquals(listOf("gaming", "mouse"), parsed.tags)
        assertEquals(LocalDate.of(2027, 3, 15), parsed.targetBuyDate)
        assertTrue(parsed.isPinned)
        assertEquals(6, parsed.blocks.size)
        assertEquals(PostBlockType.HEADING, parsed.blocks[0].type)
        assertEquals(PostBlockType.CHECKLIST, parsed.blocks[3].type)
        assertTrue(parsed.blocks[3].isChecked)
        assertEquals(PostBlockType.PDF_FILE, parsed.blocks[5].type)
        assertEquals("manual.pdf", parsed.blocks[5].displayName)
    }

    @Test
    fun rejectsMalformedOrUnsafeMarkdownGracefully() {
        assertNull(MarkdownNoteCodec.fromMarkdown("# No frontmatter", "bad.md"))
        val unsafeUrlMd = """
            ---
            title: "Bad"
            product_url: "javascript:alert(1)"
            ---
        """.trimIndent()
        assertNull(MarkdownNoteCodec.fromMarkdown(unsafeUrlMd, "unsafe.md"))
    }
}
