package com.crispvanelabs.silldocket.domain.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

enum class PostBlockType(val storageValue: String, val displayLabel: String) {
    HEADING("HEADING", "Heading"),
    PARAGRAPH("PARAGRAPH", "Note"),
    BULLET("BULLET", "Bullet"),
    CHECKLIST("CHECKLIST", "Checklist"),
    LINK("LINK", "Link"),
    IMAGE("IMAGE", "Photo"),
    PDF_FILE("PDF_FILE", "PDF");

    companion object {
        val TEXT_TYPES = listOf(HEADING, PARAGRAPH, BULLET, CHECKLIST, LINK)

        fun fromStorageValue(raw: String?): PostBlockType {
            return entries.firstOrNull { it.storageValue.equals(raw, ignoreCase = true) }
                ?: PARAGRAPH
        }
    }
}

data class PostBlock(
    val id: String,
    val postId: String,
    val sortOrder: Int,
    val type: PostBlockType,
    val textContent: String?,
    val isChecked: Boolean,
    val mediaRelativePath: String?,
    val mimeType: String?,
    val displayName: String?,
    val fileSizeBytes: Long?
)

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
    val imageUrl: String?,
    val price: PriceMoney?,
    val tags: List<String>,
    val targetBuyDate: LocalDate?,
    val isPinned: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val blocks: List<PostBlock> = emptyList(),
    val bloggerPostId: String? = null,
    val bloggerBlogId: String? = null,
    val lastSyncedAtEpochMs: Long? = null
)

object WishlistValidators {
    private val isoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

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

    private fun isBlockedLocalHost(host: String): Boolean {
        return host == "localhost" ||
            host == "127.0.0.1" ||
            host == "::1" ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            host.endsWith(".local")
    }

    fun inferMerchantFromUrl(rawUrl: String): String {
        return try {
            val host = URI(rawUrl.trim()).host?.lowercase(Locale.ROOT).orEmpty()
            val stripped = host.removePrefix("www.").removePrefix("m.")
            val primary = stripped.substringBefore('.').ifBlank { stripped }
            primary.replaceFirstChar { it.titlecase(Locale.ROOT) }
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

    fun formatBytes(bytes: Long?): String {
        val size = bytes ?: return ""
        return when {
            size < 1024L -> "$size B"
            size < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB", size / 1024.0)
            else -> String.format(Locale.ROOT, "%.2f MB", size / (1024.0 * 1024.0))
        }
    }
}
