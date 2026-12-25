package com.crispvanelabs.silldocket.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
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
        assertFalse(WishlistValidators.isSafeWebUrl("http://172.16.0.1/internal"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://172.31.255.254/internal"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://100.64.0.1/cgnat"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://0.0.0.0/local"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://[::1]/loopback"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://[fe80::1]/link-local"))
        assertFalse(WishlistValidators.isSafeWebUrl("http://[fd12::1]/ula"))
        assertTrue(WishlistValidators.isSafeWebUrl("https://172.32.0.1/public"))
    }

    @Test
    fun ipAddressBlockerRejectsPrivateAndAllowsPublicAddresses() {
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("127.0.0.1")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("10.0.0.5")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("172.16.10.2")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("172.31.0.1")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("100.64.1.1")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("192.168.0.1")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("169.254.169.254")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("0.0.0.0")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("::1")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("fe80::1")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("fc00::1")))
        assertTrue(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("fd12:3456::1")))

        assertFalse(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("93.184.216.34")))
        assertFalse(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("172.32.0.1")))
        assertFalse(WishlistValidators.isBlockedIpAddress(InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946")))
    }

    @Test
    fun trackingParamSanitizerStripsTrackersWhilePreservingProductVariantParams() {
        assertEquals(
            "https://www.ebay.com.au/itm/237262829828",
            WishlistValidators.sanitizeTrackingParams(
                "https://www.ebay.com.au/itm/237262829828?var=&mkevt=1&mkcid=16&mkrid=705-154756-20017-0&sssrc=4429486&ssuid=q_5a0z6drf6&ssspo=75H-tU2cTta&stype=1&widget_ver=artemis&media=COPY"
            )
        )
        assertEquals(
            "https://www.ebay.com.au/itm/237262829828?var=5512345",
            WishlistValidators.sanitizeTrackingParams(
                "https://www.ebay.com.au/itm/237262829828?var=5512345&mkevt=1&ssuid=abc"
            )
        )
        assertEquals(
            "https://shop.example.com/item?id=42#specs",
            WishlistValidators.sanitizeTrackingParams(
                "https://shop.example.com/item?id=42&utm_source=email&fbclid=123#specs"
            )
        )
    }

    @Test
    fun merchantInferenceExtractsCleanStoreName() {
        assertEquals("Amazon", WishlistValidators.inferMerchantFromUrl("https://www.amazon.com.au/dp/B0123"))
        assertEquals("eBay", WishlistValidators.inferMerchantFromUrl("https://www.ebay.com.au/itm/237262829828"))
        assertEquals("JB Hi-Fi", WishlistValidators.inferMerchantFromUrl("https://www.jbhifi.com.au/products/headphones"))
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
