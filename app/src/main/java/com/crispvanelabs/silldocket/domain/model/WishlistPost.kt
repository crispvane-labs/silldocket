package com.crispvanelabs.silldocket.domain.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

data class PriceMoney(
    val minorUnits: Long,
    val scale: Int,
    val currencyCode: String
) {
    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(minorUnits, scale)

    fun formatDisplay(): String {
        val code = normalizeCurrencyCode(currencyCode)
        val formattedAmount = toBigDecimal().setScale(scale, RoundingMode.HALF_UP).toPlainString()
        return "$code $formattedAmount"
    }

    companion object {
        val COMMON_CURRENCIES = listOf("AUD", "USD", "GBP", "EUR", "JPY", "CAD", "NZD", "SGD")

        fun normalizeCurrencyCode(raw: String?): String {
            val cleaned = raw.orEmpty().trim().uppercase(Locale.ROOT).filter { it in 'A'..'Z' }
            return if (cleaned.length == 3) cleaned else "AUD"
        }

        fun parse(rawAmount: String?, rawCurrency: String?): PriceMoney? {
            val trimmed = rawAmount?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val normalizedNumeric = trimmed.replace(",", "")
            val parsed = normalizedNumeric.toBigDecimalOrNull() ?: return null
            if (parsed < BigDecimal.ZERO) return null
            val code = normalizeCurrencyCode(rawCurrency)
            val targetScale = if (code == "JPY") 0 else 2
            val scaled = parsed.setScale(targetScale, RoundingMode.HALF_UP)
            val minor = try {
                scaled.movePointRight(targetScale).longValueExact()
            } catch (_: ArithmeticException) {
                return null
            }
            return PriceMoney(minorUnits = minor, scale = targetScale, currencyCode = code)
        }
    }
}

data class WishlistPost(
    val id: String,
    val title: String,
    val productUrl: String,
    val merchantName: String,
    val price: PriceMoney?,
    val tags: List<String>,
    val targetBuyDate: LocalDate?,
    val isPinned: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val userNotes: String = "",
    val markdownFileName: String? = null
)

object WishlistValidators {
    private val isoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private val KNOWN_BRAND_CASING = mapOf(
        "ebay" to "eBay",
        "jbhifi" to "JB Hi-Fi",
        "jb-hifi" to "JB Hi-Fi",
        "bigw" to "BIG W",
        "aliexpress" to "AliExpress",
        "bestbuy" to "Best Buy",
        "harveynorman" to "Harvey Norman",
        "davidjones" to "David Jones",
        "officeworks" to "Officeworks",
        "bunnings" to "Bunnings",
        "kmart" to "Kmart",
        "amazon" to "Amazon",
        "myer" to "Myer",
        "apple" to "Apple",
        "etsy" to "Etsy",
        "kogan" to "Kogan",
        "catch" to "Catch",
        "theiconic" to "THE ICONIC",
        "pbtech" to "PB Tech",
        "pccasegear" to "PC Case Gear",
        "scorptec" to "Scorptec",
        "umart" to "Umart",
        "centrecom" to "Centre Com"
    )

    private val TRACKING_QUERY_KEYS = setOf(
        "mkevt", "mkcid", "mkrid", "sssrc", "ssuid", "ssspo", "stype",
        "widget_ver", "media", "fbclid", "gclid", "gbraid", "wbraid",
        "dclid", "msclkid", "yclid", "mc_cid", "mc_eid", "igshid", "si",
        "ref", "ref_", "qid", "sr", "sprefix", "crid", "dib", "dib_tag",
        "psc", "th", "tag", "linkcode", "camp", "creative", "creativeasin",
        "ad_id", "campid", "customid", "toolid"
    )

    private val TRACKING_QUERY_PREFIXES = listOf("utm_", "pf_rd_", "pd_rd_", "hsa_", "_trk")

    /** Upper bound for any URL accepted from untrusted input (share intents, notes, backups). */
    const val MAX_URL_CHARS = 4096

    fun isSafeWebUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_CHARS) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
            // Embedded credentials ("https://shop.example@evil.example/") are a spoofing vector
            // and would be persisted in plain-text notes, so they are never accepted.
            val hasUserInfo = uri.rawUserInfo != null || uri.rawAuthority.orEmpty().contains('@')
            (scheme == "http" || scheme == "https") &&
                !hasUserInfo &&
                host.isNotBlank() &&
                !isBlockedLocalHost(host)
        } catch (_: Exception) {
            false
        }
    }

    private val LOCAL_ONLY_HOST_SUFFIXES = listOf(
        ".localhost", ".local", ".internal", ".localdomain", ".home.arpa", ".lan"
    )
    private val numericHostLabelRegex = Regex("^(?:0x[0-9a-f]*|[0-9]+)$")

    /**
     * Returns true when [host] must never be contacted: loopback / private / link-local /
     * reserved IP literals (in any textual form) and local-only DNS names.
     *
     * IP literals are parsed locally (no DNS) so that non-canonical spellings such as
     * `[0::1]`, `[::ffff:7f00:1]` or `0177.0.0.1` cannot slip past a string comparison.
     * Ordinary public hostnames that merely start with `fc`/`fd` are NOT blocked.
     */
    fun isBlockedLocalHost(host: String): Boolean {
        val normalized = host.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .trimEnd('.')
            .lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return true

        if (normalized.contains(':')) {
            val bytes = parseIpv6Literal(normalized) ?: return true
            return isBlockedIpBytes(bytes)
        }
        val lastLabel = normalized.substringAfterLast('.')
        if (numericHostLabelRegex.matches(lastLabel)) {
            // A host whose last label is numeric is an IPv4 literal (WHATWG URL rules).
            // Only a strict dotted-quad is accepted; octal/hex/short forms are rejected outright.
            val bytes = parseStrictIpv4(normalized) ?: return true
            return isBlockedIpBytes(bytes)
        }
        return normalized == "localhost" ||
            normalized == "localdomain" ||
            LOCAL_ONLY_HOST_SUFFIXES.any { normalized.endsWith(it) }
    }

    /** Strict `a.b.c.d` decimal parser (no octal, hex, or shortened forms). No DNS is performed. */
    internal fun parseStrictIpv4(text: String): ByteArray? {
        val parts = text.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for ((i, part) in parts.withIndex()) {
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return null
            if (part.length > 1 && part[0] == '0') return null
            val value = part.toInt()
            if (value > 255) return null
            out[i] = value.toByte()
        }
        return out
    }

    /** RFC 4291 textual IPv6 parser (supports `::` and an embedded IPv4 tail). No DNS is performed. */
    internal fun parseIpv6Literal(raw: String): ByteArray? {
        var text = raw.trim().removePrefix("[").removeSuffix("]").lowercase(Locale.ROOT)
        if (text.isEmpty() || text.contains('%')) return null
        var ipv4Tail: ByteArray? = null
        if (text.contains('.')) {
            val idx = text.lastIndexOf(':')
            if (idx < 0) return null
            ipv4Tail = parseStrictIpv4(text.substring(idx + 1)) ?: return null
            text = text.substring(0, idx + 1) + "0:0"
        }
        val compressAt = text.indexOf("::")
        if (compressAt != text.lastIndexOf("::")) return null
        val groups: List<String> = if (compressAt >= 0) {
            val headText = text.substring(0, compressAt)
            val tailText = text.substring(compressAt + 2)
            val head = if (headText.isEmpty()) emptyList() else headText.split(':')
            val tail = if (tailText.isEmpty()) emptyList() else tailText.split(':')
            if (head.size + tail.size > 7) return null
            head + List(8 - head.size - tail.size) { "0" } + tail
        } else {
            text.split(':')
        }
        if (groups.size != 8) return null
        val out = ByteArray(16)
        for ((i, group) in groups.withIndex()) {
            if (group.isEmpty() || group.length > 4) return null
            if (!group.all { it in '0'..'9' || it in 'a'..'f' }) return null
            val value = group.toInt(16)
            out[i * 2] = (value shr 8).toByte()
            out[i * 2 + 1] = (value and 0xFF).toByte()
        }
        if (ipv4Tail != null) {
            System.arraycopy(ipv4Tail, 0, out, 12, 4)
        }
        return out
    }

    fun isBlockedIpAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        return isBlockedIpBytes(address.address)
    }

    /** Pure range check over raw address bytes (4 = IPv4, 16 = IPv6). Unknown sizes are blocked. */
    internal fun isBlockedIpBytes(bytes: ByteArray): Boolean {
        return when (bytes.size) {
            4 -> isBlockedIpv4(
                bytes[0].toInt() and 0xFF,
                bytes[1].toInt() and 0xFF,
                bytes[2].toInt() and 0xFF
            )
            16 -> isBlockedIpv6(bytes)
            else -> true
        }
    }

    private fun isBlockedIpv4(a: Int, b: Int, c: Int): Boolean {
        if (a == 0 || a == 10 || a == 127) return true          // "this" network, RFC 1918, loopback
        if (a == 169 && b == 254) return true                    // link-local / cloud metadata
        if (a == 172 && b in 16..31) return true                 // RFC 1918
        if (a == 192 && b == 168) return true                    // RFC 1918
        if (a == 100 && b in 64..127) return true                // CGNAT RFC 6598
        if (a == 192 && b == 0 && (c == 0 || c == 2)) return true // IETF protocol / TEST-NET-1
        if (a == 192 && b == 88 && c == 99) return true          // deprecated 6to4 relay anycast
        if (a == 198 && (b == 18 || b == 19)) return true        // benchmarking RFC 2544
        if (a == 198 && b == 51 && c == 100) return true         // TEST-NET-2
        if (a == 203 && b == 0 && c == 113) return true          // TEST-NET-3
        if (a >= 224) return true                                // multicast, reserved, broadcast
        return false
    }

    private fun isBlockedIpv6(bytes: ByteArray): Boolean {
        fun u(i: Int): Int = bytes[i].toInt() and 0xFF
        fun allZero(from: Int, untilExclusive: Int): Boolean =
            (from until untilExclusive).all { bytes[it].toInt() == 0 }
        fun embeddedIpv4Blocked(offset: Int): Boolean =
            isBlockedIpv4(u(offset), u(offset + 1), u(offset + 2))

        // IPv4-mapped ::ffff:a.b.c.d -> judge by the embedded IPv4 address
        if (allZero(0, 10) && u(10) == 0xFF && u(11) == 0xFF) return embeddedIpv4Blocked(12)
        // ::, ::1 and deprecated IPv4-compatible ::a.b.c.d
        if (allZero(0, 12)) return true
        // NAT64 well-known prefix 64:ff9b::/96 -> judge by the embedded IPv4 address
        if (u(0) == 0x00 && u(1) == 0x64 && u(2) == 0xFF && u(3) == 0x9B) {
            return if (allZero(4, 12)) embeddedIpv4Blocked(12) else true // incl. local-use 64:ff9b:1::/48
        }
        // 6to4 2002:AABB:CCDD::/48 -> judge by the embedded IPv4 address
        if (u(0) == 0x20 && u(1) == 0x02) return embeddedIpv4Blocked(2)
        if (u(0) == 0x20 && u(1) == 0x01) {
            if (u(2) == 0x00 && u(3) == 0x00) return true        // Teredo 2001::/32
            if (u(2) == 0x0D && u(3) == 0xB8) return true        // documentation 2001:db8::/32
        }
        if (u(0) == 0x01 && u(1) == 0x00 && allZero(2, 8)) return true // discard-only 100::/64
        if ((u(0) and 0xFE) == 0xFC) return true                 // unique local fc00::/7
        if (u(0) == 0xFE && (u(1) and 0xC0) == 0x80) return true // link-local fe80::/10
        if (u(0) == 0xFE && (u(1) and 0xC0) == 0xC0) return true // deprecated site-local fec0::/10
        if (u(0) == 0xFF) return true                            // multicast ff00::/8
        return false
    }

    fun sanitizeTrackingParams(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (!isSafeWebUrl(trimmed)) return trimmed
        val hashIndex = trimmed.indexOf('#')
        val withoutFragment = if (hashIndex >= 0) trimmed.substring(0, hashIndex) else trimmed
        val fragment = if (hashIndex >= 0) trimmed.substring(hashIndex) else ""
        val queryIndex = withoutFragment.indexOf('?')
        if (queryIndex < 0) return trimmed

        val basePart = withoutFragment.substring(0, queryIndex)
        val rawQuery = withoutFragment.substring(queryIndex + 1)
        if (rawQuery.isEmpty()) return basePart + fragment

        val keptParams = rawQuery.split('&').filter { param ->
            if (param.isEmpty()) return@filter false
            val eqIdx = param.indexOf('=')
            val rawKey = if (eqIdx >= 0) param.substring(0, eqIdx) else param
            val key = decodeQueryKey(rawKey)
            val value = if (eqIdx >= 0) param.substring(eqIdx + 1) else ""
            if (key == "var" && value.isEmpty()) return@filter false
            if (key in TRACKING_QUERY_KEYS) return@filter false
            if (TRACKING_QUERY_PREFIXES.any { key.startsWith(it) }) return@filter false
            true
        }

        val rebuilt = if (keptParams.isEmpty()) {
            basePart + fragment
        } else {
            "$basePart?${keptParams.joinToString("&")}$fragment"
        }
        return if (isSafeWebUrl(rebuilt)) rebuilt else trimmed
    }

    private fun decodeQueryKey(rawKey: String): String {
        return try {
            URLDecoder.decode(rawKey, Charsets.UTF_8.name()).trim().lowercase(Locale.ROOT)
        } catch (_: Exception) {
            rawKey.trim().lowercase(Locale.ROOT)
        }
    }

    fun inferMerchantFromUrl(rawUrl: String): String {
        return try {
            val host = URI(rawUrl.trim()).host?.lowercase(Locale.ROOT).orEmpty()
            val stripped = host.removePrefix("www.").removePrefix("m.")
            val primary = stripped.substringBefore('.').ifBlank { stripped }
            KNOWN_BRAND_CASING[primary.lowercase(Locale.ROOT)]
                ?: primary.replaceFirstChar { it.titlecase(Locale.ROOT) }
        } catch (_: Exception) {
            ""
        }
    }

    fun parseTagsInput(raw: String): List<String> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<String>()
        raw.split(",", ";", "\n").forEach { token ->
            val cleaned = token.trim().replace(Regex("\\s+"), " ")
            if (cleaned.isNotEmpty()) {
                val slug = cleaned.lowercase(Locale.ROOT)
                if (seen.add(slug)) {
                    result.add(cleaned)
                }
            }
        }
        return result
    }

    fun parseTargetBuyDate(raw: String?): LocalDate? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return try {
            LocalDate.parse(trimmed, isoDateFormatter)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun formatTargetBuyDate(date: LocalDate?): String {
        return date?.format(isoDateFormatter).orEmpty()
    }
}
