package com.crispvanelabs.silldocket.data.blogger

import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators

/**
 * Deterministically renders any SillDocket wishlist post + mixed-media filenotes
 * into XSS-safe, Blogger-compatible HTML (used for local HTML export and optional
 * private Blogger API v3 draft sync; omits remote third-party merchant image re-hosting).
 */
object BloggerHtmlCodec {

    fun toBloggerHtml(post: WishlistPost): String {
        val sb = StringBuilder()
        sb.append("<article class=\"silldocket-post\">\n")
        sb.append("  <h2>").append(escapeHtml(post.title)).append("</h2>\n")
        sb.append("  <p><strong>Merchant:</strong> ").append(escapeHtml(post.merchantName))
        post.price?.let { price ->
            sb.append(" | <strong>Price:</strong> ").append(escapeHtml(price.formatDisplay()))
        }
        post.targetBuyDate?.let { date ->
            sb.append(" | <strong>Target Buy Date:</strong> ")
                .append(escapeHtml(WishlistValidators.formatTargetBuyDate(date)))
        }
        sb.append("</p>\n")

        if (WishlistValidators.isSafeWebUrl(post.productUrl)) {
            val safeHref = escapeHtml(post.productUrl)
            sb.append("  <p><a href=\"").append(safeHref)
                .append("\" rel=\"noopener noreferrer\">View Product on ")
                .append(escapeHtml(post.merchantName)).append("</a></p>\n")
        }

        if (post.tags.isNotEmpty()) {
            val joinedTags = post.tags.joinToString(", ") { "#${escapeHtml(it)}" }
            sb.append("  <p><strong>Tags:</strong> ").append(joinedTags).append("</p>\n")
        }

        if (post.blocks.isNotEmpty()) {
            sb.append("  <section class=\"silldocket-filenotes\">\n")
            sb.append("    <h3>Filenotes</h3>\n")
            post.blocks.sortedBy { it.sortOrder }.forEach { block ->
                when (block.type) {
                    PostBlockType.HEADING -> {
                        sb.append("    <h4>").append(escapeHtml(block.textContent.orEmpty())).append("</h4>\n")
                    }
                    PostBlockType.PARAGRAPH -> {
                        sb.append("    <p>").append(escapeHtml(block.textContent.orEmpty())).append("</p>\n")
                    }
                    PostBlockType.BULLET -> {
                        sb.append("    <ul><li>").append(escapeHtml(block.textContent.orEmpty())).append("</li></ul>\n")
                    }
                    PostBlockType.CHECKLIST -> {
                        val marker = if (block.isChecked) "[x]" else "[ ]"
                        sb.append("    <p>").append(marker).append(" ")
                            .append(escapeHtml(block.textContent.orEmpty())).append("</p>\n")
                    }
                    PostBlockType.LINK -> {
                        val url = block.textContent.orEmpty().trim()
                        if (WishlistValidators.isSafeWebUrl(url)) {
                            val escaped = escapeHtml(url)
                            sb.append("    <p><a href=\"").append(escaped)
                                .append("\" rel=\"noopener noreferrer\">").append(escaped).append("</a></p>\n")
                        }
                    }
                    PostBlockType.IMAGE -> {
                        val name = escapeHtml(block.displayName ?: "Local Photo")
                        sb.append("    <p>[Local Private Photo Attachment: ").append(name).append("]</p>\n")
                    }
                    PostBlockType.PDF_FILE -> {
                        val name = escapeHtml(block.displayName ?: "Document.pdf")
                        val size = WishlistValidators.formatBytes(block.fileSizeBytes)
                        sb.append("    <p>[Local Private PDF Attachment: ").append(name)
                        if (size.isNotBlank()) sb.append(" (").append(escapeHtml(size)).append(")")
                        sb.append("]</p>\n")
                    }
                }
            }
            sb.append("  </section>\n")
        }

        sb.append("</article>")
        return sb.toString()
    }

    fun escapeHtml(raw: String): String {
        return buildString(raw.length) {
            for (ch in raw) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }
    }
}
