package com.crispvanelabs.silldocket.data.backup

import com.crispvanelabs.silldocket.data.blogger.BloggerHtmlCodec
import com.crispvanelabs.silldocket.domain.model.PostBlock
import com.crispvanelabs.silldocket.domain.model.PostBlockType
import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object WishlistBackupCodec {
    private const val FORMAT_VERSION = 1

    fun exportToJson(posts: List<WishlistPost>): String {
        val root = JSONObject()
        root.put("app", "SillDocket")
        root.put("formatVersion", FORMAT_VERSION)

        val postsArray = JSONArray()
        posts.forEach { post ->
            val obj = JSONObject()
            obj.put("id", post.id)
            obj.put("title", post.title)
            obj.put("productUrl", post.productUrl)
            obj.put("merchantName", post.merchantName)
            obj.put("imageUrl", post.imageUrl ?: JSONObject.NULL)
            if (post.price != null) {
                obj.put("priceAmount", post.price.toBigDecimal().toPlainString())
                obj.put("currencyCode", post.price.currencyCode)
            }
            obj.put("targetBuyDate", WishlistValidators.formatTargetBuyDate(post.targetBuyDate))
            obj.put("isPinned", post.isPinned)
            obj.put("createdAtEpochMs", post.createdAtEpochMs)
            obj.put("updatedAtEpochMs", post.updatedAtEpochMs)

            val tagsArray = JSONArray()
            post.tags.forEach { tagsArray.put(it) }
            obj.put("tags", tagsArray)

            val blocksArray = JSONArray()
            post.blocks.sortedBy { it.sortOrder }.forEach { block ->
                if (block.type in PostBlockType.TEXT_TYPES) {
                    val bObj = JSONObject()
                    bObj.put("id", block.id)
                    bObj.put("sortOrder", block.sortOrder)
                    bObj.put("type", block.type.storageValue)
                    bObj.put("textContent", block.textContent.orEmpty())
                    bObj.put("isChecked", block.isChecked)
                    blocksArray.put(bObj)
                }
            }
            obj.put("blocks", blocksArray)
            postsArray.put(obj)
        }

        root.put("posts", postsArray)
        return root.toString(2)
    }

    fun importFromJson(rawJson: String): Result<List<WishlistPost>> {
        return runCatching {
            val root = JSONObject(rawJson)
            val postsArray = root.getJSONArray("posts")
            val imported = mutableListOf<WishlistPost>()

            for (i in 0 until postsArray.length()) {
                val obj = postsArray.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val productUrl = obj.optString("productUrl").trim()
                val merchantName = obj.optString("merchantName").trim().ifEmpty {
                    WishlistValidators.inferMerchantFromUrl(productUrl).ifBlank { "Online Store" }
                }
                if (title.isEmpty() || !WishlistValidators.isSafeWebUrl(productUrl)) continue

                val id = obj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
                val rawImage = obj.optString("imageUrl").trim().takeIf {
                    it.isNotEmpty() && it != "null" && WishlistValidators.isSafeWebUrl(it)
                }
                val rawPrice = obj.optString("priceAmount").trim()
                val rawCurrency = obj.optString("currencyCode").trim()
                val price = PriceMoney.parse(rawPrice, rawCurrency)
                val targetBuyDate = WishlistValidators.parseTargetBuyDate(obj.optString("targetBuyDate"))
                val isPinned = obj.optBoolean("isPinned", false)
                val now = System.currentTimeMillis()
                val createdAt = obj.optLong("createdAtEpochMs", now)
                val updatedAt = obj.optLong("updatedAtEpochMs", now)

                val tags = mutableListOf<String>()
                val tagsArray = obj.optJSONArray("tags")
                if (tagsArray != null) {
                    for (t in 0 until tagsArray.length()) {
                        val tag = tagsArray.optString(t).trim()
                        if (tag.isNotEmpty()) tags.add(tag)
                    }
                }

                val blocks = mutableListOf<PostBlock>()
                val blocksArray = obj.optJSONArray("blocks")
                if (blocksArray != null) {
                    for (b in 0 until blocksArray.length()) {
                        val bObj = blocksArray.optJSONObject(b) ?: continue
                        val type = PostBlockType.fromStorageValue(bObj.optString("type"))
                        val text = bObj.optString("textContent").trim()
                        if (type !in PostBlockType.TEXT_TYPES || text.isEmpty()) continue
                        if (type == PostBlockType.LINK && !WishlistValidators.isSafeWebUrl(text)) continue
                        blocks.add(
                            PostBlock(
                                id = bObj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() },
                                postId = id,
                                sortOrder = bObj.optInt("sortOrder", b),
                                type = type,
                                textContent = text,
                                isChecked = bObj.optBoolean("isChecked", false),
                                mediaRelativePath = null,
                                mimeType = null,
                                displayName = null,
                                fileSizeBytes = null
                            )
                        )
                    }
                }

                imported.add(
                    WishlistPost(
                        id = id,
                        title = title,
                        productUrl = productUrl,
                        merchantName = merchantName,
                        imageUrl = rawImage,
                        price = price,
                        tags = WishlistValidators.parseTagsInput(tags.joinToString(",")),
                        targetBuyDate = targetBuyDate,
                        isPinned = isPinned,
                        createdAtEpochMs = createdAt,
                        updatedAtEpochMs = updatedAt,
                        blocks = blocks
                    )
                )
            }
            imported
        }
    }

    fun exportToBloggerHtmlArchive(posts: List<WishlistPost>): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n")
        sb.append("  <meta charset=\"UTF-8\" />\n")
        sb.append("  <title>SillDocket Wishlist Export</title>\n")
        sb.append("</head>\n<body>\n")
        sb.append("  <h1>SillDocket Wishlist Export</h1>\n")
        posts.forEach { post ->
            sb.append(BloggerHtmlCodec.toBloggerHtml(post)).append("\n<hr />\n")
        }
        sb.append("</body>\n</html>")
        return sb.toString()
    }
}
