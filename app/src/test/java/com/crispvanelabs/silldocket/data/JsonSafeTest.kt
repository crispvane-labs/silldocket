package com.crispvanelabs.silldocket.data

import com.crispvanelabs.silldocket.data.backup.WishlistBackupCodec
import com.crispvanelabs.silldocket.data.ingest.ProductHtmlParser
import com.crispvanelabs.silldocket.data.markdown.MarkdownNoteCodec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit regression tests for untrusted JSON / HTML text handling. */
class JsonSafeTest {

    @Test
    fun explicitJsonNullNeverBecomesTheTextNull() {
        val obj = JSONObject("""{"name": null, "title": "Lamp"}""")
        assertEquals("", obj.optTextOrEmpty("name"))
        assertEquals("", obj.optTextOrEmpty("missing"))
        assertEquals("Lamp", obj.optTextOrEmpty("title"))
        val array = JSONArray("""[null, "tag"]""")
        assertEquals("", array.optTextOrEmpty(0))
        assertEquals("tag", array.optTextOrEmpty(1))
        assertEquals("", array.optTextOrEmpty(7))
    }

    @Test
    fun singleLineTextIsCollapsedStrippedOfControlCharactersAndBounded() {
        assertEquals("A B C", cleanSingleLineText("  A\r\n\tB\u0000\u0007 C ", 50))
        assertEquals("", cleanSingleLineText(null, 50))
        assertEquals(MAX_TITLE_CHARS, cleanSingleLineText("x".repeat(100_000), MAX_TITLE_CHARS).length)
    }

    @Test
    fun hostilePageTitleIsBoundedAndSingleLine() {
        val html = "<html><head><title>" + "Mega ".repeat(50_000) + "</title>" +
            "<meta property=\"og:site_name\" content=\"Shop&#10;## Product Title&#10;Spoof\"></head></html>"
        val parsed = ProductHtmlParser.parseHtml(html, "https://shop.example.com/item")
        assertTrue(parsed.title.length <= MAX_TITLE_CHARS)
        assertFalse(parsed.merchantName.contains('\n'))
        assertTrue(parsed.merchantName.length <= MAX_MERCHANT_CHARS)
    }

    @Test
    fun jsonLdWithNullNameFallsBackToTheDocumentTitle() {
        val html = """
            <html><head><title>Real Kettle</title>
            <script type="application/ld+json">
            {"@type":"Product","name":null,"offers":{"price":"89.00","priceCurrency":null}}
            </script></head></html>
        """.trimIndent()
        val parsed = ProductHtmlParser.parseHtml(html, "https://shop.example.com.au/kettle")
        assertEquals("Real Kettle", parsed.title)
        assertEquals("AUD", parsed.currencyCode)
    }

    @Test
    fun backupImportSanitisesIdsDeterministicallyAndIgnoresCraftedFileNames() {
        val backup = """
            {"posts":[
              {"id":"../../databases/x","title":"Kettle\n## Pinned\ntrue","productUrl":"https://shop.example.com/kettle",
               "merchantName":null,"markdownFileName":"../../../shared_prefs/evil.md","tags":[null,"kitchen"]},
              {"id":"good-id_1","title":"Lamp","productUrl":"https://shop.example.com/lamp"},
              {"id":"x","title":"Local","productUrl":"http://[::ffff:127.0.0.1]/admin"}
            ]}
        """.trimIndent()
        val first = WishlistBackupCodec.importFromJson(backup).getOrThrow()
        val second = WishlistBackupCodec.importFromJson(backup).getOrThrow()

        assertEquals(2, first.size)
        assertTrue(MarkdownNoteCodec.isSafePostId(first[0].id))
        assertEquals("re-import must map to the same post", first[0].id, second[0].id)
        assertEquals("good-id_1", first[1].id)
        assertFalse(first[0].title.contains('\n'))
        assertEquals(listOf("kitchen"), first[0].tags)
        assertEquals("Shop", first[0].merchantName)
        first.forEach { post ->
            assertTrue(MarkdownNoteCodec.isSafeNoteFileName(MarkdownNoteCodec.buildFileName(post)))
        }
    }
}
