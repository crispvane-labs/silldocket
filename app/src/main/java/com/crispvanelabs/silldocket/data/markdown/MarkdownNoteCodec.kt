package com.crispvanelabs.silldocket.data.markdown

import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Pure-Kotlin codec for SillDocket's one-Markdown-note-per-product storage format.
 * Uses human-readable YAML frontmatter for structured product metadata and clean Markdown
 * blocks for filenotes so notes can be read/edited externally (Documents, Google Drive,
 * Obsidian, or any text editor) and bi-directionally synced back into SillDocket.
 */
object MarkdownNoteCodec {

    private val datePrefixFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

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
        sb.append("title: ").append(yamlQuote(post.title)).append('\n')
        sb.append("product_url: ").append(yamlQuote(post.productUrl)).append('\n')
        sb.append("merchant: ").append(yamlQuote(post.merchantName)).append('\n')
        if (!post.imageUrl.isNullOrBlank()) {
            sb.append("image_url: ").append(yamlQuote(post.imageUrl)).append('\n')
        }
        post.price?.let { price ->
            sb.append("price: ").append(price.toBigDecimal().toPlainString()).append('\n')
            sb.append("currency: ").append(yamlQuote(price.currencyCode)).append('\n')
        }
        if (post.tags.isNotEmpty()) {
            sb.append("tags:\n")
            post.tags.forEach { tag ->
                sb.append("  - ").append(yamlQuote(tag)).append('\n')
            }
        } else {
            sb.append("tags: []\n")
        }
        post.targetBuyDate?.let { date ->
            sb.append("target_buy_date: ").append(yamlQuote(WishlistValidators.formatTargetBuyDate(date))).append('\n')
        }
        sb.append("pinned: ").append(post.isPinned).append('\n')
        sb.append("created_at: ").append(post.createdAtEpochMs).append('\n')
        sb.append("updated_at: ").append(post.updatedAtEpochMs).append('\n')
        sb.append("---\n\n")

        sb.append("# ").append(post.title).append("\n\n")
        sb.append("- **Merchant:** ").append(post.merchantName).append('\n')
        sb.append("- **Product Link:** [").append(post.productUrl).append("](").append(post.productUrl).append(")\n")
        post.price?.let { price ->
            sb.append("- **Price:** ").append(price.formatDisplay()).append('\n')
        }
        post.targetBuyDate?.let { date ->
            sb.append("- **Target Buy Date:** ").append(WishlistValidators.formatTargetBuyDate(date)).append('\n')
        }
        if (post.tags.isNotEmpty()) {
            sb.append("- **Tags:** ").append(post.tags.joinToString(", ") { "#$it" }).append('\n')
        }
        sb.append('\n')

        val sortedBlocks = post.blocks.sortedBy { it.sortOrder }
        if (sortedBlocks.isNotEmpty()) {
            sb.append("## Filenotes\n\n")
            sortedBlocks.forEach { block ->
                when (block.type) {
                    PostBlockType.HEADING -> {
                        sb.append("### ").append(block.textContent.orEmpty().trim()).append("\n\n")
                    }
                    PostBlockType.PARAGRAPH -> {
                        sb.append(block.textContent.orEmpty().trim()).append("\n\n")
                    }
                    PostBlockType.BULLET -> {
                        sb.append("- ").append(block.textContent.orEmpty().trim()).append('\n')
                    }
                    PostBlockType.CHECKLIST -> {
                        val check = if (block.isChecked) "x" else " "
                        sb.append("- [").append(check).append("] ")
                            .append(block.textContent.orEmpty().trim()).append('\n')
                    }
                    PostBlockType.LINK -> {
                        val url = block.textContent.orEmpty().trim()
                        if (WishlistValidators.isSafeWebUrl(url)) {
                            sb.append("- Link: [").append(url).append("](").append(url).append(")\n")
                        }
                    }
                    PostBlockType.IMAGE -> {
                        val name = block.displayName ?: "photo.jpg"
                        val path = block.mediaRelativePath.orEmpty()
                        sb.append("<!-- silldocket:image path=\"").append(path)
                            .append("\" name=\"").append(name)
                            .append("\" bytes=\"").append(block.fileSizeBytes ?: 0L)
                            .append("\" -->\n")
                        sb.append("![Private Photo: ").append(name).append("](").append(path).append(")\n\n")
                    }
                    PostBlockType.PDF_FILE -> {
                        val name = block.displayName ?: "document.pdf"
                        val path = block.mediaRelativePath.orEmpty()
                        sb.append("<!-- silldocket:pdf path=\"").append(path)
                            .append("\" name=\"").append(name)
                            .append("\" bytes=\"").append(block.fileSizeBytes ?: 0L)
                            .append("\" -->\n")
                        sb.append("- Private PDF: [").append(name).append("](").append(path).append(")\n")
                    }
                }
            }
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun fromMarkdown(
        rawMarkdown: String,
        fileName: String,
        fileLastModifiedEpochMs: Long = System.currentTimeMillis()
    ): WishlistPost? {
        val normalized = rawMarkdown.replace("\r\n", "\n")
        if (!normalized.startsWith("---\n")) return null
        val endIdx = normalized.indexOf("\n---", startIndex = 4)
        if (endIdx < 0) return null

        val frontmatterText = normalized.substring(4, endIdx)
        val bodyStart = endIdx + 4
        val bodyText = if (bodyStart < normalized.length) normalized.substring(bodyStart).trim() else ""

        val fields = mutableMapOf<String, String>()
        val tags = mutableListOf<String>()
        var inTagsList = false

        frontmatterText.lines().forEach { line ->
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

        val title = fields["title"].orEmpty().trim()
        val productUrl = fields["product_url"].orEmpty().trim()
        if (title.isEmpty() || !WishlistValidators.isSafeWebUrl(productUrl)) return null

        val id = fields["id"]?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val merchantName = fields["merchant"]?.takeIf { it.isNotBlank() }
            ?: WishlistValidators.inferMerchantFromUrl(productUrl).ifBlank { "Online Store" }
        val imageUrl = fields["image_url"]?.takeIf { WishlistValidators.isSafeWebUrl(it) }
        val price = PriceMoney.parse(fields["price"], fields["currency"])
        val targetBuyDate = WishlistValidators.parseTargetBuyDate(fields["target_buy_date"])
        val isPinned = fields["pinned"].equals("true", ignoreCase = true)
        val createdAt = fields["created_at"]?.toLongOrNull() ?: fileLastModifiedEpochMs
        val frontmatterUpdatedAt = fields["updated_at"]?.toLongOrNull() ?: fileLastModifiedEpochMs
        val effectiveUpdatedAt = maxOf(frontmatterUpdatedAt, fileLastModifiedEpochMs)

        val blocks = parseFilenotesSection(postId = id, bodyText = bodyText)

        return WishlistPost(
            id = id,
            title = title,
            productUrl = productUrl,
            merchantName = merchantName,
            imageUrl = imageUrl,
            price = price,
            tags = WishlistValidators.parseTagsInput(tags.joinToString(",")),
            targetBuyDate = targetBuyDate,
            isPinned = isPinned,
            createdAtEpochMs = createdAt,
            updatedAtEpochMs = effectiveUpdatedAt,
            blocks = blocks,
            markdownFileName = fileName
        )
    }

    private fun parseFilenotesSection(postId: String, bodyText: String): List<PostBlock> {
        val marker = "## Filenotes"
        val idx = bodyText.indexOf(marker)
        if (idx < 0) return emptyList()

        val section = bodyText.substring(idx + marker.length).trim()
        if (section.isEmpty()) return emptyList()

        val blocks = mutableListOf<PostBlock>()
        var order = 0
        val lines = section.lines()
        var i = 0
        val mediaCommentRegex = Regex("""<!--\s*silldocket:(image|pdf)\s+path="([^"]*)"\s+name="([^"]*)"\s+bytes="(\d+)"\s*-->""")
        val linkLineRegex = Regex("""^-\s*Link:\s*\[[^\]]*]\((https?://[^)]+)\)\s*$""", RegexOption.IGNORE_CASE)

        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                i++
                continue
            }

            val mediaMatch = mediaCommentRegex.matchEntire(line)
            if (mediaMatch != null) {
                val kind = mediaMatch.groupValues[1]
                val path = mediaMatch.groupValues[2]
                val name = mediaMatch.groupValues[3]
                val bytes = mediaMatch.groupValues[4].toLongOrNull() ?: 0L
                val blockType = if (kind == "image") PostBlockType.IMAGE else PostBlockType.PDF_FILE
                val mime = if (kind == "image") "image/jpeg" else "application/pdf"
                blocks.add(
                    PostBlock(
                        id = UUID.nameUUIDFromBytes("$postId:$order:$path".toByteArray()).toString(),
                        postId = postId,
                        sortOrder = order++,
                        type = blockType,
                        textContent = null,
                        isChecked = false,
                        mediaRelativePath = path,
                        mimeType = mime,
                        displayName = name,
                        fileSizeBytes = bytes
                    )
                )
                // Skip the companion markdown display line immediately following the comment
                i += 2
                continue
            }

            val linkMatch = linkLineRegex.matchEntire(line)
            if (linkMatch != null) {
                val url = linkMatch.groupValues[1].trim()
                if (WishlistValidators.isSafeWebUrl(url)) {
                    blocks.add(
                        PostBlock(
                            id = UUID.nameUUIDFromBytes("$postId:$order:link:$url".toByteArray()).toString(),
                            postId = postId,
                            sortOrder = order++,
                            type = PostBlockType.LINK,
                            textContent = url,
                            isChecked = false,
                            mediaRelativePath = null,
                            mimeType = null,
                            displayName = null,
                            fileSizeBytes = null
                        )
                    )
                }
                i++
                continue
            }

            when {
                line.startsWith("### ") -> {
                    val heading = line.removePrefix("### ").trim()
                    if (heading.isNotEmpty()) {
                        blocks.add(textBlock(postId, order++, PostBlockType.HEADING, heading, false))
                    }
                }
                line.startsWith("- [x] ", ignoreCase = true) -> {
                    val text = line.substring(6).trim()
                    if (text.isNotEmpty()) {
                        blocks.add(textBlock(postId, order++, PostBlockType.CHECKLIST, text, true))
                    }
                }
                line.startsWith("- [ ] ") -> {
                    val text = line.substring(6).trim()
                    if (text.isNotEmpty()) {
                        blocks.add(textBlock(postId, order++, PostBlockType.CHECKLIST, text, false))
                    }
                }
                line.startsWith("- ") -> {
                    val bullet = line.removePrefix("- ").trim()
                    if (bullet.isNotEmpty()) {
                        blocks.add(textBlock(postId, order++, PostBlockType.BULLET, bullet, false))
                    }
                }
                else -> {
                    blocks.add(textBlock(postId, order++, PostBlockType.PARAGRAPH, line, false))
                }
            }
            i++
        }
        return blocks
    }

    private fun textBlock(
        postId: String,
        order: Int,
        type: PostBlockType,
        text: String,
        checked: Boolean
    ): PostBlock {
        return PostBlock(
            id = UUID.nameUUIDFromBytes("$postId:$order:${type.storageValue}:$text".toByteArray()).toString(),
            postId = postId,
            sortOrder = order,
            type = type,
            textContent = text,
            isChecked = checked,
            mediaRelativePath = null,
            mimeType = null,
            displayName = null,
            fileSizeBytes = null
        )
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
