package com.crispvanelabs.silldocket.domain.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** Audit regression tests for SSRF host / IP validation (OWASP MASVS-NETWORK, MASVS-CODE-4). */
class WishlistHostSafetyTest {

    @Test
    fun publicHostnamesStartingWithFcOrFdAreNotMistakenForIpv6UniqueLocalAddresses() {
        assertFalse(WishlistValidators.isBlockedLocalHost("fcbarcelona.com"))
        assertFalse(WishlistValidators.isBlockedLocalHost("fdmgroup.com"))
        assertFalse(WishlistValidators.isBlockedLocalHost("fdroid.org"))
        assertFalse(WishlistValidators.isBlockedLocalHost("fcc.gov"))
        assertFalse(WishlistValidators.isBlockedLocalHost("fc2.com"))
        assertFalse(WishlistValidators.isBlockedLocalHost("fe80shop.example.com"))
        assertTrue(WishlistValidators.isSafeWebUrl("https://www.fcbarcelona.com/en/shop"))
        assertTrue(WishlistValidators.isSafeWebUrl("https://fdmgroup.com/item"))
        assertTrue(WishlistValidators.isSafeWebUrl("https://fdroid.org/packages/"))
        assertTrue(WishlistValidators.isSafeWebUrl("https://fcc.gov/item"))
    }

    @Test
    fun percentEncodedTrackingParametersAreStripped() {
        val cleaned = WishlistValidators.sanitizeTrackingParams(
            "https://shop.example.com/item?%75tm_source=newsletter&utm%5Fmedium=email&fbclid=123&color=black"
        )
        assertEquals("https://shop.example.com/item?color=black", cleaned)
    }

    @Test
    fun nonCanonicalIpv6LoopbackAndMappedLiteralsAreBlockedWithoutDns() {
        listOf(
            "http://[0::1]/",
            "http://[0:0:0:0:0:0:0:1]/",
            "http://[0000:0000:0000:0000:0000:0000:0000:0001]/",
            "http://[::ffff:127.0.0.1]/",
            "http://[::ffff:7f00:1]/",
            "http://[0:0:0:0:0:ffff:7f00:1]/",
            "http://[::ffff:a9fe:a9fe]/latest/meta-data/",
            "http://[::ffff:192.168.1.1]/",
            "http://[::127.0.0.1]/",
            "http://[::]/",
            "http://[64:ff9b::7f00:1]/",
            "http://[64:ff9b::10.0.0.1]/",
            "http://[2002:7f00:1::1]/",
            "http://[2002:c0a8:101::1]/",
            "http://[2001:0:1234::1]/",
            "http://[2001:db8::1]/",
            "http://[fec0::1]/",
            "http://[ff02::1]/",
            "http://[FD00::1]/",
            "http://[fe80::1%25eth0]/"
        ).forEach { url ->
            assertFalse("must be blocked: $url", WishlistValidators.isSafeWebUrl(url))
        }
    }

    @Test
    fun publicIpv6LiteralsIncludingNat64OfPublicIpv4RemainAllowed() {
        assertTrue(WishlistValidators.isSafeWebUrl("https://[2606:2800:220:1:248:1893:25c8:1946]/item"))
        assertTrue(WishlistValidators.isSafeWebUrl("https://[64:ff9b::5db8:d822]/item"))
        assertTrue(WishlistValidators.isSafeWebUrl("https://[::ffff:93.184.216.34]/item"))
    }

    @Test
    fun ambiguousOrReservedIpv4LiteralsAreBlocked() {
        listOf(
            "0177.0.0.1", "0x7f.0.0.1", "2130706433", "127.1", "1.2.3", "08.8.8.8",
            "192.0.0.8", "192.0.2.1", "198.18.0.1", "198.19.255.255", "198.51.100.7",
            "203.0.113.9", "224.0.0.1", "240.0.0.1", "255.255.255.255", "192.88.99.1",
            "169.254.169.254", "100.127.255.255", "127.0.0.1."
        ).forEach { host ->
            assertTrue("must be blocked: $host", WishlistValidators.isBlockedLocalHost(host))
        }
        listOf("8.8.8.8", "93.184.216.34", "172.32.0.1", "100.128.0.1", "198.20.0.1", "223.255.255.1")
            .forEach { host ->
                assertFalse("must be allowed: $host", WishlistValidators.isBlockedLocalHost(host))
            }
    }

    @Test
    fun localOnlyDnsNamesAreBlockedIncludingTrailingDotForms() {
        listOf(
            "localhost", "LOCALHOST", "localhost.", "api.localhost", "printer.local",
            "db.internal", "router.lan", "nas.home.arpa", "box.localdomain", ""
        ).forEach { host ->
            assertTrue("must be blocked: $host", WishlistValidators.isBlockedLocalHost(host))
        }
        assertFalse(WishlistValidators.isBlockedLocalHost("localhost.example.com"))
        assertFalse(WishlistValidators.isBlockedLocalHost("internal.example.com"))
    }

    @Test
    fun urlsWithEmbeddedCredentialsOrExcessiveLengthAreRejected() {
        assertFalse(WishlistValidators.isSafeWebUrl("https://amazon.com.au@evil.example/dp/B0"))
        assertFalse(WishlistValidators.isSafeWebUrl("https://user:secret@shop.example.com/item"))
        val huge = "https://shop.example.com/" + "a".repeat(WishlistValidators.MAX_URL_CHARS)
        assertFalse(WishlistValidators.isSafeWebUrl(huge))
    }

    @Test
    fun ipLiteralParsersAreStrict() {
        assertArrayEquals(byteArrayOf(8, 8, 4, 4), WishlistValidators.parseStrictIpv4("8.8.4.4"))
        assertNull(WishlistValidators.parseStrictIpv4("8.8.4"))
        assertNull(WishlistValidators.parseStrictIpv4("8.8.4.256"))
        assertNull(WishlistValidators.parseStrictIpv4("8.8.4.04"))
        assertNull(WishlistValidators.parseStrictIpv4("8.8.4.x"))

        val loopback = ByteArray(16).also { it[15] = 1 }
        assertArrayEquals(loopback, WishlistValidators.parseIpv6Literal("::1"))
        assertArrayEquals(loopback, WishlistValidators.parseIpv6Literal("[0:0::1]"))
        assertNull(WishlistValidators.parseIpv6Literal("1::2::3"))
        assertNull(WishlistValidators.parseIpv6Literal(":::1"))
        assertNull(WishlistValidators.parseIpv6Literal("1:2:3:4:5:6:7"))
        assertNull(WishlistValidators.parseIpv6Literal("1:2:3:4:5:6:7:8:9"))
        assertNull(WishlistValidators.parseIpv6Literal("12345::1"))
        assertNull(WishlistValidators.parseIpv6Literal("g::1"))
        assertNull(WishlistValidators.parseIpv6Literal("fe80::1%eth0"))
        // The local parser must agree with the platform parser on a mapped address.
        assertArrayEquals(
            byteArrayOf(127, 0, 0, 1),
            WishlistValidators.parseIpv6Literal("::ffff:127.0.0.1")!!.copyOfRange(12, 16)
        )
    }

    @Test
    fun resolvedAddressBlockerCoversReservedRangesBeyondRfc1918() {
        listOf(
            "192.0.0.8", "192.0.2.1", "198.18.0.1", "198.51.100.1", "203.0.113.1",
            "240.0.0.1", "255.255.255.255", "224.0.0.251",
            "fec0::1", "2001:db8::1", "2001:0:1::1", "64:ff9b::a00:1", "2002:a00:1::1", "ff05::2"
        ).forEach { ip ->
            assertTrue("must be blocked: $ip", WishlistValidators.isBlockedIpAddress(InetAddress.getByName(ip)))
        }
        listOf("1.1.1.1", "198.20.0.1", "2a00:1450:4001:81b::200e", "64:ff9b::808:808").forEach { ip ->
            assertFalse("must be allowed: $ip", WishlistValidators.isBlockedIpAddress(InetAddress.getByName(ip)))
        }
        assertTrue(WishlistValidators.isBlockedIpBytes(ByteArray(5)))
    }
}
