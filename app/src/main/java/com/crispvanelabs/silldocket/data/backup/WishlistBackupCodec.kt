package com.crispvanelabs.silldocket.data.backup

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object WishlistBackupCodec {
    private const val FORMAT_VERSION = 2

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
            obj.put("userNotes", post.userNotes)

            val tagsArray = JSONArray()
            post.tags.forEach { tagsArray.put(it) }
            obj.put("tags", tagsArray)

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

                // Support both v2 userNotes and legacy v1 blocks array
                val directNotes = obj.optString("userNotes").trimEnd()
                val legacyNotes = if (directNotes.isEmpty()) {
                    val blocksArray = obj.optJSONArray("blocks")
                    buildString {
                        if (blocksArray != null) {
                            for (b in 0 until blocksArray.length()) {
                                val text = blocksArray.optJSONObject(b)?.optString("textContent")?.trim().orEmpty()
                                if (text.isNotEmpty()) {
                                    if (isNotEmpty()) append('\n')
                                    append(text)
                                }
                            }
                        }
                    }
                } else {
                    directNotes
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
                        userNotes = legacyNotes
                    )
                )
            }
            imported
        }
    }
}
