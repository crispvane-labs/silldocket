package com.crispvanelabs.silldocket.data.ingest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductHtmlParserTest {

    @Test
    fun extractsJsonLdProductMetadataWithPriceAndCurrency() {
        val html = """
            <html>
              <head>
                <title>Fallback Title</title>
                <meta property="og:site_name" content="AudioHouse AU" />
                <script type="application/ld+json">
                  {
                    "@context": "https://schema.org",
                    "@type": "Product",
                    "name": "Studio Monitor Headphones",
                    "image": ["https://cdn.example.com.au/img/headphones.jpg"],
                    "offers": {
                      "@type": "Offer",
                      "price": "329.50",
                      "priceCurrency": "AUD"
                    }
                  }
                </script>
              </head>
              <body></body>
            </html>
        """.trimIndent()

        val result = ProductHtmlParser.parseHtml(
            html = html,
            finalUrl = "https://www.example.com.au/p/headphones"
        )

        assertEquals("Studio Monitor Headphones", result.title)
        assertEquals("AudioHouse AU", result.merchantName)
        assertEquals("AUD 329.50", result.price?.formatDisplay())
        assertEquals("AUD", result.currencyCode)
        assertFalse(result.isPartialFallback)
        assertNull(result.noticeMessage)
    }

    @Test
    fun extractsOpenGraphMetaTagsAndIgnoresImageTags() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Mechanical Keyboard 75%" />
                <meta property="og:site_name" content="KeyShop" />
                <meta property="og:image" content="javascript:alert(1)" />
                <meta property="product:price:amount" content="189.00" />
                <meta property="product:price:currency" content="USD" />
              </head>
            </html>
        """.trimIndent()

        val result = ProductHtmlParser.parseHtml(
            html = html,
            finalUrl = "https://www.keyshop.com/kb75"
        )

        assertEquals("Mechanical Keyboard 75%", result.title)
        assertEquals("KeyShop", result.merchantName)
        assertEquals("USD 189.00", result.price?.formatDisplay())
        assertFalse(result.isPartialFallback)
        assertNull(result.noticeMessage)
    }

    @Test
    fun detectsBotChallengeAndReturnsGracefulFallbackWithHostCurrency() {
        val html = """
            <html>
              <head><title>Amazon.com.au Robot Check</title></head>
              <body>To discuss automated access contact api-services-support@amazon.com</body>
            </html>
        """.trimIndent()

        val result = ProductHtmlParser.parseHtml(
            html = html,
            finalUrl = "https://www.amazon.com.au/dp/B0EXAMPLE",
            fallbackTitle = "Sony WH-1000XM5"
        )

        assertEquals("Sony WH-1000XM5", result.title)
        assertEquals("Amazon", result.merchantName)
        assertEquals("AUD", result.currencyCode)
        assertNull(result.price)
        assertTrue(result.isPartialFallback)
        assertNotNull(result.noticeMessage)
    }

    @Test
    fun sharedLinkExtractorParsesAmazonMobileShareTextAndRejectsUnsafeUrls() {
        val extracted = SharedLinkExtractor.extract(
            rawText = "Check out Sony WH-1000XM5 Wireless Headphones https://a.co/d/example123.",
            rawSubject = null
        )
        assertNotNull(extracted)
        assertEquals("https://a.co/d/example123", extracted!!.url)
        assertEquals("Check out Sony WH-1000XM5 Wireless Headphones", extracted.fallbackTitle)

        assertNull(SharedLinkExtractor.extract("file:///etc/passwd"))
        assertNull(SharedLinkExtractor.extract("No link here at all"))
    }

    @Test
    fun detectsEbayAkamaiSoftBlockAndSanitizesTrackingParams() {
        val html = """
            <html>
              <head><title>Error Page | eBay</title></head>
              <body><p>SORRY Something went wrong on our end</p></body>
            </html>
        """.trimIndent()

        val result = ProductHtmlParser.parseHtml(
            html = html,
            finalUrl = "https://www.ebay.com.au/itm/237262829828?var=&mkevt=1&mkcid=16&ssuid=q_5a0z6drf6&media=COPY",
            fallbackTitle = "Desk Lamp"
        )

        assertEquals("https://www.ebay.com.au/itm/237262829828", result.productUrl)
        assertEquals("eBay", result.merchantName)
        assertEquals("AUD", result.currencyCode)
        assertEquals("Desk Lamp", result.title)
        assertTrue(result.isPartialFallback)
        assertTrue(result.noticeMessage.orEmpty().contains("Open Link in Browser"))
    }
}
