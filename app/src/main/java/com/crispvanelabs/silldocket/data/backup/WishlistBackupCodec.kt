package com.crispvanelabs.silldocket.data.backup

import com.crispvanelabs.silldocket.data.MAX_MERCHANT_CHARS
import com.crispvanelabs.silldocket.data.MAX_TITLE_CHARS
import com.crispvanelabs.silldocket.data.cleanSingleLineText
import com.crispvanelabs.silldocket.data.markdown.MarkdownNoteCodec
import com.crispvanelabs.silldocket.data.optTextOrEmpty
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
                val title = cleanSingleLineText(obj.optTextOrEmpty("title"), MAX_TITLE_CHARS)
                val productUrl = obj.optTextOrEmpty("productUrl").trim()
                val merchantName = cleanSingleLineText(obj.optTextOrEmpty("merchantName"), MAX_MERCHANT_CHARS).ifEmpty {
                    WishlistValidators.inferMerchantFromUrl(productUrl).ifBlank { "Online Store" }
                }
                if (title.isEmpty() || !WishlistValidators.isSafeWebUrl(productUrl)) continue

                // IDs become primary keys and part of note file names: keep only a safe alphabet.
                // An unusable ID is mapped deterministically so re-importing never duplicates posts.
                val rawId = obj.optTextOrEmpty("id").trim()
                val id = when {
                    MarkdownNoteCodec.isSafePostId(rawId) -> rawId
                    rawId.isNotEmpty() ->
                        UUID.nameUUIDFromBytes("silldocket-backup:$rawId".toByteArray(Charsets.UTF_8)).toString()
                    else -> UUID.randomUUID().toString()
                }
                val rawPrice = obj.optTextOrEmpty("priceAmount").trim()
                val rawCurrency = obj.optTextOrEmpty("currencyCode").trim()
                val price = PriceMoney.parse(rawPrice, rawCurrency)
                val targetBuyDate = WishlistValidators.parseTargetBuyDate(obj.optTextOrEmpty("targetBuyDate"))
                val isPinned = obj.optBoolean("isPinned", false)
                val now = System.currentTimeMillis()
                val createdAt = obj.optLong("createdAtEpochMs", now)
                val updatedAt = obj.optLong("updatedAtEpochMs", now)

                val tags = mutableListOf<String>()
                val tagsArray = obj.optJSONArray("tags")
                if (tagsArray != null) {
                    for (t in 0 until tagsArray.length()) {
                        val tag = tagsArray.optTextOrEmpty(t).trim()
                        if (tag.isNotEmpty()) tags.add(tag)
                    }
                }

                // Support both v2 userNotes and legacy v1 blocks array
                val directNotes = obj.optTextOrEmpty("userNotes").trimEnd()
                val legacyNotes = if (directNotes.isEmpty()) {
                    val blocksArray = obj.optJSONArray("blocks")
                    buildString {
                        if (blocksArray != null) {
                            for (b in 0 until blocksArray.length()) {
                                val text = blocksArray.optJSONObject(b)?.optTextOrEmpty("textContent")?.trim().orEmpty()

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
