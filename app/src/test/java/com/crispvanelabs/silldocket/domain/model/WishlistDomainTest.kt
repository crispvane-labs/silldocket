package com.crispvanelabs.silldocket.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WishlistDomainTest {

    @Test
    fun priceMoneyParsesAndFormatsDecimalAndZeroScaleCurrencies() {
        val aud = PriceMoney.parse("1,249.5", "aud")
        assertNotNull(aud)
        assertEquals("AUD 1249.50", aud!!.formatDisplay())

        val jpy = PriceMoney.parse("15800", "JPY")
        assertNotNull(jpy)
        assertEquals("JPY 15800", jpy!!.formatDisplay())

        assertNull(PriceMoney.parse("-10.00", "USD"))
        assertNull(PriceMoney.parse("not-a-price", "USD"))
        assertNull(PriceMoney.parse("", "AUD"))
    }

    @Test
    fun urlValidatorAcceptsPublicWebUrlsAndRejectsUnsafeSchemesOrLocalHosts() {
        assertTrue(WishlistValidators.isSafeWebUrl("https://www.amazon.com.au/dp/B0EXAMPLE"))
        assertTrue(WishlistValidators.isSafeWebUrl("http://store.example.com/item"))

        assertFalse(WishlistValidators.isSafeWebUrl(""))
        assertFalse(WishlistValidators.isSafeWebUrl("file:///etc/passwd"))
        assertFalse(WishlistValidators.isSafeWebUrl("javascript:alert(1)"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://localhost:8080/admin"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://127.0.0.1/secret"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://192.168.1.1/router"))
    }

    @Test
    fun merchantInferenceExtractsCleanStoreName() {
        assertEquals("Amazon", WishlistValidators.inferMerchantFromUrl("https://www.amazon.com.au/dp/B0123"))
        assertEquals("Example", WishlistValidators.inferMerchantFromUrl("https://m.example.co.uk/product/42"))
    }

    @Test
    fun tagsParserNormalizesAndDeduplicatesCaseInsensitively() {
        val tags = WishlistValidators.parseTagsInput("Audio, desk setup, audio; Gift\nDESK   SETUP")
        assertEquals(listOf("Audio", "desk setup", "Gift"), tags)
    }

    @Test
    fun targetBuyDateParsesIsoDatesAndRejectsMalformedDates() {
        assertEquals(LocalDate.of(2027, 6, 15), WishlistValidators.parseTargetBuyDate("2027-06-15"))
        assertNull(WishlistValidators.parseTargetBuyDate("15/06/2027"))
        assertNull(WishlistValidators.parseTargetBuyDate(""))
    }
}
