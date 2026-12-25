package com.crispvanelabs.silldocket.domain.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.InetAddress
import java.net.URI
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

    fun isSafeWebUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
            (scheme == "http" || scheme == "https") && host.isNotBlank() && !isBlockedLocalHost(host)
        } catch (_: Exception) {
            false
        }
    }

    fun isBlockedLocalHost(host: String): Boolean {
        val normalized = host.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return true
        if (normalized == "localhost" ||
            normalized.endsWith(".localhost") ||
            normalized.endsWith(".local") ||
            normalized.endsWith(".internal") ||
            normalized == "0.0.0.0" ||
            normalized == "::1" ||
            normalized == "::" ||
            normalized == "0:0:0:0:0:0:0:1" ||
            normalized.startsWith("127.") ||
            normalized.startsWith("10.") ||
            normalized.startsWith("192.168.") ||
            normalized.startsWith("169.254.") ||
            normalized.startsWith("0.") ||
            normalized.startsWith("fc") ||
            normalized.startsWith("fd") ||
            normalized.startsWith("::ffff:")
        ) {
            return true
        }
        // IPv6 link-local fe80::/10 (fe80..febf)
        if (normalized.length >= 4 && normalized.startsWith("fe") && normalized.contains(':')) {
            val third = normalized[2]
            if (third == '8' || third == '9' || third == 'a' || third == 'b') {
                return true
            }
        }
        // RFC 1918 172.16.0.0/12 and CGNAT 100.64.0.0/10
        val ipv4Parts = normalized.split('.')
        if (ipv4Parts.size == 4) {
            val octets = ipv4Parts.map { it.toIntOrNull() }
            if (octets.all { it != null && it in 0..255 }) {
                val a = octets[0]!!
                val b = octets[1]!!
                if (a == 172 && b in 16..31) return true
                if (a == 100 && b in 64..127) return true
            }
        }
        return false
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
        val bytes = address.address
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xFF
            val b = bytes[1].toInt() and 0xFF
            if (a == 0 || a == 10 || a == 127) return true
            if (a == 169 && b == 254) return true
            if (a == 172 && b in 16..31) return true
            if (a == 192 && b == 168) return true
            if (a == 100 && b in 64..127) return true
        } else if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            // IPv6 ULA fc00::/7
            if ((first and 0xFE) == 0xFC) return true
            // IPv6 link-local fe80::/10
            if (first == 0xFE && (second and 0xC0) == 0x80) return true
        }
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
            val key = (if (eqIdx >= 0) param.substring(0, eqIdx) else param).lowercase(Locale.ROOT)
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
