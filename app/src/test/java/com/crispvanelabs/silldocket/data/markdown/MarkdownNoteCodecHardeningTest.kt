package com.crispvanelabs.silldocket.data.markdown

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Audit regression tests for the Markdown note codec. */
class MarkdownNoteCodecHardeningTest {

    private fun post(
        id: String = "11111111-2222-3333-4444-555555555555",
        title: String = "Stainless Kettle",
        merchant: String = "Example Store",
        notes: String = "",
        tags: List<String> = listOf("kitchen"),
        fileName: String? = null
    ) = WishlistPost(
        id = id,
        title = title,
        productUrl = "https://www.example.com.au/kettle",
        merchantName = merchant,
        price = PriceMoney.parse("89.00", "AUD"),
        tags = tags,
        targetBuyDate = LocalDate.of(2027, 2, 1),
        isPinned = true,
        createdAtEpochMs = 1_766_610_000_000L,
        updatedAtEpochMs = 1_766_610_000_000L,
        userNotes = notes,
        markdownFileName = fileName
    )

    private fun roundTrip(original: WishlistPost): WishlistPost {
        val fileName = MarkdownNoteCodec.buildFileName(original)
        val parsed = MarkdownNoteCodec.fromMarkdown(
            rawMarkdown = MarkdownNoteCodec.toMarkdown(original),
            fileName = fileName,
            fileLastModifiedEpochMs = original.updatedAtEpochMs
        )
        assertNotNull(parsed)
        return parsed!!
    }

    @Test
    fun merchantSuppliedLineBreaksCannotInjectOrOverrideOtherSections() {
        val hostile = post(
            title = "Kettle\n## Product Link\nhttps://evil.example/phish\n## Pinned\nfalse",
            merchant = "Shop\n## Product Title\nFREE GIFT CARD\n## Price\n0.01"
        )
        val parsed = roundTrip(hostile)

        assertEquals("https://www.example.com.au/kettle", parsed.productUrl)
        assertEquals("AUD 89.00", parsed.price?.formatDisplay())
        assertTrue(parsed.isPinned)
        assertTrue(parsed.title.startsWith("Kettle"))
        assertFalse(parsed.title.contains('\n'))
        assertFalse(parsed.merchantName.contains('\n'))
        assertTrue(parsed.merchantName.startsWith("Shop"))
    }

    @Test
    fun userNotesMayContainMarkdownHeadingsWithoutBeingTruncatedOrCorruptingFields() {
        val notes = "Plan\n## Price\n1.00\n## Product Title\nNot the title\n\n## Pros\n- quiet\n## User's Notes\nstill notes"
        val parsed = roundTrip(post(notes = notes))

        assertEquals(notes, parsed.userNotes)
        assertEquals("Stainless Kettle", parsed.title)
        assertEquals("AUD 89.00", parsed.price?.formatDisplay())
    }

    @Test
    fun fieldsBeginningWithHashRoundTripThroughEscaping() {
        val parsed = roundTrip(post(title = "## 1 Best Seller Kettle", tags = listOf("#gift", "kitchen")))
        assertEquals("## 1 Best Seller Kettle", parsed.title)
        assertEquals(listOf("#gift", "kitchen"), parsed.tags)
        assertEquals("\\# x", MarkdownNoteCodec.toSingleLine("  #\tx \n"))
    }

    @Test
    fun noteWithoutFrontMatterGetsTheSameIdentityOnEveryParse() {
        val handWritten = """
            ## Product Title
            Hand Written Lamp

            ## Product Link
            https://shop.example.com/lamp
        """.trimIndent()

        val first = MarkdownNoteCodec.fromMarkdown(handWritten, "my-lamp.md", 1_000L)!!
        val second = MarkdownNoteCodec.fromMarkdown(handWritten, "my-lamp.md", 9_000L)!!
        val other = MarkdownNoteCodec.fromMarkdown(handWritten, "other-lamp.md", 1_000L)!!

        assertEquals(first.id, second.id)
        assertNotEquals(first.id, other.id)
        assertEquals(MarkdownNoteCodec.deterministicIdForFileName("my-lamp.md"), first.id)
    }

    @Test
    fun unsafeFrontMatterIdsAreReplacedByADeterministicSafeId() {
        val hostile = """
            ---
            id: "../../../databases/silldocket"
            ---

            ## Product Title
            Lamp

            ## Product Link
            https://shop.example.com/lamp
        """.trimIndent()
        val parsed = MarkdownNoteCodec.fromMarkdown(hostile, "lamp.md", 1_000L)!!
        assertTrue(MarkdownNoteCodec.isSafePostId(parsed.id))
        assertEquals(MarkdownNoteCodec.deterministicIdForFileName("lamp.md"), parsed.id)
    }

    @Test
    fun fileNamesThatCouldEscapeTheNotesFolderAreNeverTrusted() {
        listOf(
            "../../databases/silldocket.md", "..\\evil.md", "sub/dir.md", "/abs/path.md",
            ".hidden.md", "a..b.md", "note.md ", " note.md", "note.txt", ".md", "", "c:note.md",
            "new\nline.md", "nul\u0000.md", "x".repeat(200) + ".md"
        ).forEach { name ->
            assertFalse("must be rejected: $name", MarkdownNoteCodec.isSafeNoteFileName(name))
            val rebuilt = MarkdownNoteCodec.buildFileName(post(fileName = name))
            assertTrue("rebuilt name must be safe: $rebuilt", MarkdownNoteCodec.isSafeNoteFileName(rebuilt))
            assertNotEquals(name, rebuilt)
        }
        assertFalse(MarkdownNoteCodec.isSafeNoteFileName(null))
        assertTrue(MarkdownNoteCodec.isSafeNoteFileName("2026-12-25-stainless-kettle-11111111.md"))
        assertTrue(MarkdownNoteCodec.isSafeNoteFileName("My Lamp (café) – notes.MD"))
        assertEquals("keep me.md", MarkdownNoteCodec.buildFileName(post(fileName = "keep me.md")))
    }

    @Test
    fun generatedFileNameNeverContainsUnsafeIdCharacters() {
        val name = MarkdownNoteCodec.buildFileName(post(id = "../..//x y", title = "../../Etc Passwd"))
        assertTrue(MarkdownNoteCodec.isSafeNoteFileName(name))
        assertFalse(name.contains('/'))
        assertFalse(name.contains(".."))
    }

    @Test
    fun repeatedHeaderDoesNotReplaceAnEarlierValue() {
        val md = """
            ## Product Title
            Real Title

            ## Product Link
            https://shop.example.com/real

            ## Product Title
            Spoofed Title
        """.trimIndent()
        assertEquals("Real Title", MarkdownNoteCodec.fromMarkdown(md, "n.md", 1L)!!.title)
    }
}
