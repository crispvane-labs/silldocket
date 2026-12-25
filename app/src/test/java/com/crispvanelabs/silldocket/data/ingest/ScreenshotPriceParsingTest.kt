package com.crispvanelabs.silldocket.data.ingest

import org.junit.Assert.assertEquals
import org.junit.Test

/** Audit regression: prices of 1000 or more written without thousands separators were truncated. */
class ScreenshotPriceParsingTest {

    private fun priceOf(priceLine: String): String? {
        val result = ScreenshotTextParser.parseOcrLines(
            listOf(
                "Apple MacBook Air 13 inch M4 Laptop Computer",
                priceLine,
                "Add to Cart",
                "amazon.com.au"
            )
        )
        return result.price?.formatDisplay()
    }

    @Test
    fun ungroupedFourAndFiveDigitPricesAreNotTruncated() {
        assertEquals("AUD 1299.00", priceOf("A$1299.00"))
        assertEquals("AUD 1299.00", priceOf("$1299"))
        assertEquals("AUD 12999.95", priceOf("AU $12999.95"))
        assertEquals("USD 2499.00", priceOf("US $2499.00"))
    }

    @Test
    fun groupedAndSmallPricesStillParse() {
        assertEquals("AUD 1299.00", priceOf("A$1,299.00"))
        assertEquals("AUD 1234567.89", priceOf("$1,234,567.89"))
        assertEquals("AUD 449.00", priceOf("A$449.00"))
        assertEquals("AUD 9.50", priceOf("$9.50"))
        assertEquals("GBP 1050.00", priceOf("£1050"))
    }
}
