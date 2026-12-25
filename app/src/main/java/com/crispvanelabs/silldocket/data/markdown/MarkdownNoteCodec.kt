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
    const val HEADER_PRICE = "Price"
    const val HEADER_CURRENCY = "Currency Code"
    const val HEADER_TAGS = "Tags"
    const val HEADER_TARGET_DATE = "Target Buy Date"
    const val HEADER_PINNED = "Pinned"
    const val HEADER_USER_NOTES = "User's Notes"

    /** Largest Markdown note (in bytes) that sync will read; larger files are skipped. */
    const val MAX_NOTE_BYTES = 1_048_576L

    private const val MAX_FILE_NAME_CHARS = 120
    private val safeIdRegex = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val knownNotesHeaders = setOf("user's notes", "user’s notes", "filenotes")

    /**
     * A note file name is only trusted when it is a plain single path segment ending in `.md`.
     * Names coming from backups / notes that contain separators, `..`, control characters or a
     * leading dot are rejected so a crafted value can never escape the notes folder.
     */
    fun isSafeNoteFileName(name: String?): Boolean {
        val candidate = name ?: return false
        if (candidate.isBlank() || candidate != candidate.trim()) return false
        if (candidate.length > MAX_FILE_NAME_CHARS) return false
        if (!candidate.endsWith(".md", ignoreCase = true) || candidate.length <= 3) return false
        if (candidate.startsWith(".")) return false
        if (candidate.contains("..")) return false
        return candidate.none { ch ->
            ch == '/' || ch == '\\' || ch == ':' || ch == '\u0000' || ch.isISOControl()
        }
    }

    /** IDs are used inside file names and as primary keys, so only a conservative alphabet is kept. */
    fun isSafePostId(id: String?): Boolean = id != null && safeIdRegex.matches(id)

    /**
     * Stable identity for a note that has no (usable) `id:` front matter. Deriving it from the
     * file name means the same hand-written note maps to the same post on every sync pass
     * instead of being imported again as a brand-new post each time.
     */
    fun deterministicIdForFileName(fileName: String): String {
        return UUID.nameUUIDFromBytes("silldocket-note:$fileName".toByteArray(Charsets.UTF_8)).toString()
    }

    fun buildFileName(post: WishlistPost): String {
        val existing = post.markdownFileName
        if (isSafeNoteFileName(existing)) {
            return existing!!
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
        val shortId = post.id.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
            .take(8)
            .ifBlank { "note" }
        return "$datePrefix-$slug-$shortId.md"
    }

    /**
     * Single-line fields are written on exactly one line: embedded line breaks would otherwise
     * let a value (for example a merchant-supplied page title) start a new `## ` section and
     * overwrite other fields when the note is read back.
     */
    internal fun toSingleLine(value: String): String {
        val collapsed = value.replace(Regex("\\s+"), " ").trim()
        return if (collapsed.startsWith("#")) "\\$collapsed" else collapsed
    }

    private fun fromSingleLine(value: String): String {
        val firstLine = value.trim().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim()
        return if (firstLine.startsWith("\\#")) firstLine.substring(1) else firstLine
    }

    fun toMarkdown(post: WishlistPost): String {
        val sb = StringBuilder()
        sb.append("---\n")
        sb.append("id: ").append(yamlQuote(post.id)).append('\n')
        sb.append("created_at: ").append(post.createdAtEpochMs).append('\n')
        sb.append("updated_at: ").append(post.updatedAtEpochMs).append('\n')
        sb.append("---\n\n")

        appendSection(sb, HEADER_TITLE, toSingleLine(post.title))
        appendSection(sb, HEADER_LINK, toSingleLine(post.productUrl))
        appendSection(sb, HEADER_MERCHANT, toSingleLine(post.merchantName))
        appendSection(sb, HEADER_PRICE, post.price?.toBigDecimal()?.toPlainString().orEmpty())
        appendSection(sb, HEADER_CURRENCY, post.price?.currencyCode.orEmpty())
        appendSection(sb, HEADER_TAGS, toSingleLine(post.tags.joinToString(", ")))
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

        val title = fromSingleLine((sections[HEADER_TITLE.lowercase(Locale.ROOT)] ?: frontmatter["title"]).orEmpty())
        val productUrl = fromSingleLine((sections[HEADER_LINK.lowercase(Locale.ROOT)] ?: frontmatter["product_url"]).orEmpty())
        if (title.isEmpty() || !WishlistValidators.isSafeWebUrl(productUrl)) return null

        val id = frontmatter["id"]?.trim()?.takeIf { isSafePostId(it) }
            ?: deterministicIdForFileName(fileName)
        val merchantName = (sections[HEADER_MERCHANT.lowercase(Locale.ROOT)] ?: frontmatter["merchant"])
            ?.let { fromSingleLine(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: WishlistValidators.inferMerchantFromUrl(productUrl).ifBlank { "Online Store" }

        val rawPrice = (sections[HEADER_PRICE.lowercase(Locale.ROOT)] ?: frontmatter["price"])?.trim()
        val rawCurrency = (sections[HEADER_CURRENCY.lowercase(Locale.ROOT)] ?: frontmatter["currency"])?.trim()
        val price = PriceMoney.parse(rawPrice, rawCurrency)

        val tagsRaw = sections[HEADER_TAGS.lowercase(Locale.ROOT)]
        val tags = if (!tagsRaw.isNullOrBlank()) {
            val unescaped = tagsRaw.trimStart().let { if (it.startsWith("\\#")) it.substring(1) else it }
            WishlistValidators.parseTagsInput(unescaped)

        } else {
            WishlistValidators.parseTagsInput(legacyTags.joinToString(","))
        }

        val rawTargetDate = (sections[HEADER_TARGET_DATE.lowercase(Locale.ROOT)] ?: frontmatter["target_buy_date"])?.trim()
        val targetBuyDate = WishlistValidators.parseTargetBuyDate(rawTargetDate)

        val rawPinned = (sections[HEADER_PINNED.lowercase(Locale.ROOT)] ?: frontmatter["pinned"])?.trim()
        val isPinned = rawPinned.equals("true", ignoreCase = true) || rawPinned.equals("yes", ignoreCase = true)

        val userNotes = (
            sections[HEADER_USER_NOTES.lowercase(Locale.ROOT)]
                ?: sections["user’s notes"]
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
            // Never let a repeated header replace a value that was already read.
            if (!result.containsKey(h)) {
                result[h] = buffer.toString().trim('\n', '\r').trimEnd()
            }
            buffer.setLength(0)
        }

        // "## User's Notes" is always the LAST section: once it starts, everything up to the end
        // of the file is free-form notes, so notes may themselves contain "## " headings without
        // being truncated or overwriting the structured fields above.
        var inNotes = false
        bodyText.lines().forEach { line ->
            if (!inNotes && line.startsWith("## ")) {
                flush()
                currentHeader = line.removePrefix("## ").trim().lowercase(Locale.ROOT)
                inNotes = currentHeader in knownNotesHeaders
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
