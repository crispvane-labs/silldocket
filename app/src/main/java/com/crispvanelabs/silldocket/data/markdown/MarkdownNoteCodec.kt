package com.crispvanelabs.silldocket.data.markdown

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Pure-Kotlin codec for SillDocket's single editable Markdown (.md) note per product.
 * Every section from "New Wishlist Post" / "Edit Wishlist Post" is rendered as an explicit
 * Markdown header (`## ...`) that always exists in the template even if the field is empty,
 * ending with `## User's Notes` at the bottom.
 */
object MarkdownNoteCodec {

    private val datePrefixFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

    const val HEADER_TITLE = "Product Title"
    const val HEADER_LINK = "Product Link"
    const val HEADER_MERCHANT = "Merchant Store Name"
    const val HEADER_IMAGE_URL = "Product Image URL"
    const val HEADER_PRICE = "Price"
    const val HEADER_CURRENCY = "Currency Code"
    const val HEADER_TAGS = "Tags"
    const val HEADER_TARGET_DATE = "Target Buy Date"
    const val HEADER_PINNED = "Pinned"
    const val HEADER_USER_NOTES = "User's Notes"

    fun buildFileName(post: WishlistPost): String {
        val existing = post.markdownFileName?.trim()
        if (!existing.isNullOrBlank() && existing.endsWith(".md", ignoreCase = true)) {
            return existing
        }
        val datePrefix = Instant.ofEpochMilli(post.createdAtEpochMs)
            .atZone(ZoneOffset.UTC)
            .toLocalDate()
            .format(datePrefixFormatter)
        val slug = post.title
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(42)
            .ifBlank { "wishlist-item" }
        val shortId = post.id.replace("-", "").take(8).ifBlank { "note" }
        return "$datePrefix-$slug-$shortId.md"
    }

    fun toMarkdown(post: WishlistPost): String {
        val sb = StringBuilder()
        sb.append("---\n")
        sb.append("id: ").append(yamlQuote(post.id)).append('\n')
        sb.append("created_at: ").append(post.createdAtEpochMs).append('\n')
        sb.append("updated_at: ").append(post.updatedAtEpochMs).append('\n')
        sb.append("---\n\n")

        appendSection(sb, HEADER_TITLE, post.title.trim())
        appendSection(sb, HEADER_LINK, post.productUrl.trim())
        appendSection(sb, HEADER_MERCHANT, post.merchantName.trim())
        appendSection(sb, HEADER_IMAGE_URL, post.imageUrl?.trim().orEmpty())
        appendSection(sb, HEADER_PRICE, post.price?.toBigDecimal()?.toPlainString().orEmpty())
        appendSection(sb, HEADER_CURRENCY, post.price?.currencyCode.orEmpty())
        appendSection(sb, HEADER_TAGS, post.tags.joinToString(", "))
        appendSection(sb, HEADER_TARGET_DATE, WishlistValidators.formatTargetBuyDate(post.targetBuyDate))
        appendSection(sb, HEADER_PINNED, if (post.isPinned) "true" else "false")
        appendSection(sb, HEADER_USER_NOTES, post.userNotes.trimEnd(), isLast = true)

        return sb.toString()
    }

    private fun appendSection(
        sb: StringBuilder,
        header: String,
        value: String,
        isLast: Boolean = false
    ) {
        sb.append("## ").append(header).append('\n')
        if (value.isNotEmpty()) {
            sb.append(value).append('\n')
        }
        if (!isLast) {
            sb.append('\n')
        }
    }

    fun fromMarkdown(
        rawMarkdown: String,
        fileName: String,
        fileLastModifiedEpochMs: Long = System.currentTimeMillis()
    ): WishlistPost? {
        val normalized = rawMarkdown.replace("\r\n", "\n")

        // Parse optional YAML frontmatter (id, created_at, updated_at, plus legacy fields if present)
        val frontmatter = mutableMapOf<String, String>()
        val legacyTags = mutableListOf<String>()
        var bodyText = normalized

        if (normalized.startsWith("---\n")) {
            val endIdx = normalized.indexOf("\n---", startIndex = 4)
            if (endIdx >= 0) {
                val fmText = normalized.substring(4, endIdx)
                val bodyStart = endIdx + 4
                bodyText = if (bodyStart < normalized.length) normalized.substring(bodyStart).trim() else ""
                parseFrontmatter(fmText, frontmatter, legacyTags)
            }
        }

        val sections = parseMarkdownSections(bodyText)

        val title = (sections[HEADER_TITLE.lowercase(Locale.ROOT)] ?: frontmatter["title"]).orEmpty().trim()
        val productUrl = (sections[HEADER_LINK.lowercase(Locale.ROOT)] ?: frontmatter["product_url"]).orEmpty().trim()
        if (title.isEmpty() || !WishlistValidators.isSafeWebUrl(productUrl)) return null

        val id = frontmatter["id"]?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val merchantName = (sections[HEADER_MERCHANT.lowercase(Locale.ROOT)] ?: frontmatter["merchant"])
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: WishlistValidators.inferMerchantFromUrl(productUrl).ifBlank { "Online Store" }

        val rawImage = (sections[HEADER_IMAGE_URL.lowercase(Locale.ROOT)] ?: frontmatter["image_url"])?.trim()
        val imageUrl = rawImage?.takeIf { WishlistValidators.isSafeWebUrl(it) }

        val rawPrice = (sections[HEADER_PRICE.lowercase(Locale.ROOT)] ?: frontmatter["price"])?.trim()
        val rawCurrency = (sections[HEADER_CURRENCY.lowercase(Locale.ROOT)] ?: frontmatter["currency"])?.trim()
        val price = PriceMoney.parse(rawPrice, rawCurrency)

        val tagsRaw = sections[HEADER_TAGS.lowercase(Locale.ROOT)]
        val tags = if (!tagsRaw.isNullOrBlank()) {
            WishlistValidators.parseTagsInput(tagsRaw)
        } else {
            WishlistValidators.parseTagsInput(legacyTags.joinToString(","))
        }

        val rawTargetDate = (sections[HEADER_TARGET_DATE.lowercase(Locale.ROOT)] ?: frontmatter["target_buy_date"])?.trim()
        val targetBuyDate = WishlistValidators.parseTargetBuyDate(rawTargetDate)

        val rawPinned = (sections[HEADER_PINNED.lowercase(Locale.ROOT)] ?: frontmatter["pinned"])?.trim()
        val isPinned = rawPinned.equals("true", ignoreCase = true) || rawPinned.equals("yes", ignoreCase = true)

        val userNotes = (
            sections[HEADER_USER_NOTES.lowercase(Locale.ROOT)]
                ?: sections["filenotes"]
            ).orEmpty().trimEnd()

        val createdAt = frontmatter["created_at"]?.toLongOrNull() ?: fileLastModifiedEpochMs
        val frontmatterUpdatedAt = frontmatter["updated_at"]?.toLongOrNull() ?: fileLastModifiedEpochMs
        val effectiveUpdatedAt = maxOf(frontmatterUpdatedAt, fileLastModifiedEpochMs)

        return WishlistPost(
            id = id,
            title = title,
            productUrl = productUrl,
            merchantName = merchantName,
            imageUrl = imageUrl,
            price = price,
            tags = tags,
            targetBuyDate = targetBuyDate,
            isPinned = isPinned,
            createdAtEpochMs = createdAt,
            updatedAtEpochMs = effectiveUpdatedAt,
            userNotes = userNotes,
            markdownFileName = fileName
        )
    }

    private fun parseFrontmatter(
        fmText: String,
        fields: MutableMap<String, String>,
        tags: MutableList<String>
    ) {
        var inTagsList = false
        fmText.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            if (inTagsList && trimmed.startsWith("- ")) {
                val tag = yamlUnquote(trimmed.removePrefix("- ").trim())
                if (tag.isNotEmpty()) tags.add(tag)
                return@forEach
            }
            inTagsList = false
            val colonIdx = trimmed.indexOf(':')
            if (colonIdx <= 0) return@forEach
            val key = trimmed.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
            val rawVal = trimmed.substring(colonIdx + 1).trim()
            if (key == "tags") {
                if (rawVal.isEmpty()) {
                    inTagsList = true
                } else if (rawVal.startsWith("[") && rawVal.endsWith("]")) {
                    rawVal.substring(1, rawVal.length - 1).split(",").forEach { token ->
                        val tag = yamlUnquote(token.trim())
                        if (tag.isNotEmpty()) tags.add(tag)
                    }
                }
            } else {
                fields[key] = yamlUnquote(rawVal)
            }
        }
    }

    private fun parseMarkdownSections(bodyText: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        var currentHeader: String? = null
        val buffer = StringBuilder()

        fun flush() {
            val h = currentHeader ?: return
            result[h] = buffer.toString().trim()
            buffer.setLength(0)
        }

        bodyText.lines().forEach { line ->
            if (line.startsWith("## ")) {
                flush()
                currentHeader = line.removePrefix("## ").trim().lowercase(Locale.ROOT)
            } else if (currentHeader != null) {
                if (buffer.isNotEmpty()) buffer.append('\n')
                buffer.append(line)
            }
        }
        flush()
        return result
    }

    private fun yamlQuote(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
        return "\"$escaped\""
    }

    private fun yamlUnquote(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        } else {
            trimmed
        }
    }
}
