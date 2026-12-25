package com.crispvanelabs.silldocket.data.ingest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotTextParserTest {

    @Test
    fun parsesEbayAustraliaScrollingScreenshotLines() {
        val ocrLines = listOf(
            "9:36",
            "5G",
            "94%",
            "www.ebay.com.au/itm/237262829828?mkevt=1&ssuid=q_5a0z6drf6",
            "Logitech MX Master 3S Wireless",
            "Performance Mouse Graphite",
            "AU $129.95",
            "Postage: AU $12.00 Standard",
            "or 4 payments of AU $32.49 with Afterpay",
            "Buy It Now",
            "Add to cart",
            "eBay Money Back Guarantee"
        )

        val result = ScreenshotTextParser.parseOcrLines(ocrLines)

        assertEquals("https://www.ebay.com.au/itm/237262829828", result.productUrl)
        assertEquals("Logitech MX Master 3S Wireless Performance Mouse Graphite", result.title)
        assertEquals("eBay", result.merchantName)
        assertEquals("AUD 129.95", result.price?.formatDisplay())
        assertEquals("AUD", result.currencyCode)
        assertTrue(result.noticeMessage.orEmpty().contains("no image saved"))
    }

    @Test
    fun parsesAmazonAppScreenshotWithoutUrlAndIgnoresShippingAndInstallments() {
        val ocrLines = listOf(
            "10:15",
            "4G",
            "Visit the Sony Store",
            "Sony WH-1000XM5 Wireless Noise Cancelling Headphones",
            "4.7 (1,824)",
            "Save $50.00 with coupon",
            "A$449.00",
            "Free delivery Thu, 28 Dec",
            "or 4 interest-free payments of $112.25 with Zip",
            "Add to Cart",
            "amazon.com.au"
        )

        val result = ScreenshotTextParser.parseOcrLines(ocrLines)

        assertEquals("https://amazon.com.au", result.productUrl)
        assertEquals("Sony WH-1000XM5 Wireless Noise Cancelling Headphones", result.title)
        assertEquals("Amazon", result.merchantName)
        assertEquals("AUD 449.00", result.price?.formatDisplay())
        assertEquals("AUD", result.currencyCode)
    }

    @Test
    fun preservesExistingComposerUrlWhenFillingFromScreenshot() {
        val ocrLines = listOf(
            "JB Hi-Fi",
            "Keychron K2 Pro QMK/VIA Wireless Mechanical Keyboard",
            "$189.00",
            "In stock"
        )

        val result = ScreenshotTextParser.parseOcrLines(
            rawLines = ocrLines,
            existingUrl = "https://www.jbhifi.com.au/products/keychron-k2-pro?utm_source=share"
        )

        assertEquals("https://www.jbhifi.com.au/products/keychron-k2-pro", result.productUrl)
        assertEquals("Keychron K2 Pro QMK/VIA Wireless Mechanical Keyboard", result.title)
        assertEquals("JB Hi-Fi", result.merchantName)
        assertEquals("AUD 189.00", result.price?.formatDisplay())
    }

    @Test
    fun handlesEmptyOcrGracefully() {
        val result = ScreenshotTextParser.parseOcrLines(emptyList())

        assertEquals("", result.title)
        assertEquals("", result.productUrl)
        assertNull(result.price)
        assertEquals("AUD", result.currencyCode)
        assertNotNull(result.noticeMessage)
        assertTrue(result.noticeMessage!!.contains("no image saved"))
    }

    @Test
    fun computesCrispVerticalStripRangesAndSampleSizeForTallScrollingScreenshots() {
        val strips = ScreenshotOcrExtractor.computeVerticalStripRanges(
            totalHeight = 7301,
            stripHeight = 2400,
            overlap = 160
        )
        assertEquals(
            listOf(0 to 2400, 2240 to 4640, 4480 to 6880, 6720 to 7301),
            strips
        )

        val stripSample = ScreenshotOcrExtractor.computeSampleSize(
            rawWidth = 1080,
            rawHeight = 2400,
            maxWidth = 1440,
            maxHeight = 2400,
            maxPixels = 4_000_000L
        )
        assertEquals(1, stripSample)
    }

    @Test
    fun filtersEbaySellerFeedbackLinesLikeShopVintageAndModern1200() {
        val ocrLines = listOf(
            "10:46",
            "5G",
            "Vintage Mid Century Brass Table Lamp",
            "Shop Vintage and Modern (1200)",
            "99.8% positive",
            "Seller's other items",
            "AU $158.86",
            "Postage: AU $18.00",
            "Buy It Now",
            "eBay Money Back Guarantee"
        )

        val result = ScreenshotTextParser.parseOcrLines(
            rawLines = ocrLines,
            existingUrl = "https://ebay.io/m/WL0BDa"
        )

        assertEquals("Vintage Mid Century Brass Table Lamp", result.title)
        assertEquals("eBay", result.merchantName)
        assertEquals("AUD 158.86", result.price?.formatDisplay())
    }

    @Test
    fun preservesProductTitleEndingInModelYearParenthetical() {
        val ocrLines = listOf(
            "JB Hi-Fi",
            "Apple iPad Pro 11-inch M5 (2026)",
            "$1,699.00",
            "Add to Cart"
        )

        val result = ScreenshotTextParser.parseOcrLines(ocrLines)

        assertEquals("Apple iPad Pro 11-inch M5 (2026)", result.title)
        assertEquals("JB Hi-Fi", result.merchantName)
        assertEquals("AUD 1699.00", result.price?.formatDisplay())
    }
}
