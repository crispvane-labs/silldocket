package com.crispvanelabs.silldocket.data.markdown

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MarkdownNoteCodecTest {

    @Test
    fun emitsAllTemplateHeadersEvenWhenOptionalFieldsAreEmpty() {
        val sparse = WishlistPost(
            id = "sparse-1",
            title = "Simple Item",
            productUrl = "https://www.example.com.au/item",
            merchantName = "Example",
            price = null,
            tags = emptyList(),
            targetBuyDate = null,
            isPinned = false,
            createdAtEpochMs = 1766610000000L,
            updatedAtEpochMs = 1766610000000L,
            userNotes = ""
        )

        val md = MarkdownNoteCodec.toMarkdown(sparse)
        assertTrue(md.contains("## Product Title\nSimple Item"))
        assertTrue(md.contains("## Product Link\nhttps://www.example.com.au/item"))
        assertTrue(md.contains("## Merchant Store Name\nExample"))
        assertFalse(md.contains("## Product Image URL"))
        assertTrue(md.contains("## Price\n"))
        assertTrue(md.contains("## Currency Code\n"))
        assertTrue(md.contains("## Tags\n"))
        assertTrue(md.contains("## Target Buy Date\n"))
        assertTrue(md.contains("## Pinned\nfalse"))
        assertTrue(md.trimEnd().endsWith("## User's Notes"))
    }

    @Test
    fun roundTripsProductMetadataAndUsersNotes() {
        val original = WishlistPost(
            id = "12345678-abcd-ef00-1111-222233334444",
            title = "Redragon M910-KS Wireless Gaming Mouse",
            productUrl = "https://www.amazon.com.au/dp/B09HL67GPW",
            merchantName = "Amazon",
            price = PriceMoney.parse("49.95", "AUD"),
            tags = listOf("gaming", "mouse"),
            targetBuyDate = LocalDate.of(2027, 3, 15),
            isPinned = true,
            createdAtEpochMs = 1766610000000L,
            updatedAtEpochMs = 1766610500000L,
            userNotes = "- Wait for Boxing Day sale\n- Check USB-C charging cable"
        )

        val fileName = MarkdownNoteCodec.buildFileName(original)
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
        assertEquals(original.userNotes, parsed.userNotes)
    }

    @Test
    fun rejectsMalformedOrUnsafeMarkdownGracefully() {
        assertNull(MarkdownNoteCodec.fromMarkdown("# No valid fields", "bad.md"))
        val unsafeUrlMd = """
            ## Product Title
            Bad
            
            ## Product Link
            javascript:alert(1)
        """.trimIndent()
        assertNull(MarkdownNoteCodec.fromMarkdown(unsafeUrlMd, "unsafe.md"))
    }

    @Test
    fun importsLegacyMarkdownNotesContainingProductImageUrlGracefully() {
        val legacyMd = """
            ---
            id: "legacy-1"
            created_at: 1766610000000
            updated_at: 1766610500000
            ---

            ## Product Title
            Legacy Mouse

            ## Product Link
            https://www.amazon.com.au/dp/B09HL67GPW

            ## Merchant Store Name
            Amazon

            ## Product Image URL
            https://m.media-amazon.com/images/I/example.jpg

            ## Price
            49.95

            ## Currency Code
            AUD

            ## User's Notes
            Still imports cleanly.
        """.trimIndent()

        val parsed = MarkdownNoteCodec.fromMarkdown(legacyMd, "legacy.md", 1766610500000L)
        assertNotNull(parsed)
        assertEquals("Legacy Mouse", parsed!!.title)
        assertEquals("AUD 49.95", parsed.price?.formatDisplay())
        assertEquals("Still imports cleanly.", parsed.userNotes)
    }
}
