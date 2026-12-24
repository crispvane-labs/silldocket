package com.crispvanelabs.silldocket.data.ingest

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URI
import java.util.Locale

data class ParsedProductMetadata(
    val productUrl: String,
    val title: String,
    val merchantName: String,
    val imageUrl: String?,
    val price: PriceMoney?,
    val currencyCode: String,
    val isPartialFallback: Boolean,
    val noticeMessage: String?
)

object ProductHtmlParser {

    fun parseHtml(
        html: String,
        finalUrl: String,
        fallbackTitle: String? = null
    ): ParsedProductMetadata {
        val doc = Jsoup.parse(html, finalUrl)
        val inferredCurrency = inferCurrencyFromHost(finalUrl)
        val inferredMerchant = WishlistValidators.inferMerchantFromUrl(finalUrl).ifBlank { "Online Store" }

        if (looksLikeBotChallenge(doc, html)) {
            return ParsedProductMetadata(
                productUrl = finalUrl,
                title = fallbackTitle.orEmpty(),
                merchantName = inferredMerchant,
                imageUrl = null,
                price = null,
                currencyCode = inferredCurrency,
                isPartialFallback = true,
                noticeMessage = "The merchant page requested human verification or limited automated previews. Review and complete any missing fields below."
            )
        }

        val jsonLd = extractJsonLdProduct(doc, finalUrl)

        val ogTitle = metaContent(doc, "meta[property=og:title]", "meta[name=twitter:title]")
        val docTitle = doc.title().trim().ifEmpty { null }
        val resolvedTitle = listOfNotNull(jsonLd?.title, ogTitle, docTitle, fallbackTitle)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        val ogSiteName = metaContent(doc, "meta[property=og:site_name]", "meta[name=application-name]")
        val resolvedMerchant = listOfNotNull(ogSiteName, jsonLd?.merchant, inferredMerchant)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        val ogImage = metaContent(doc, "meta[property=og:image]", "meta[property=og:image:secure_url]", "meta[name=twitter:image]")
        val resolvedImage = listOfNotNull(jsonLd?.imageUrl, ogImage)
            .mapNotNull { resolveSafeAbsoluteUrl(it, finalUrl) }
            .firstOrNull()

        val metaPriceAmount = metaContent(
            doc,
            "meta[property=product:price:amount]",
            "meta[property=og:price:amount]",
            "meta[itemprop=price]"
        )
        val metaPriceCurrency = metaContent(
            doc,
            "meta[property=product:price:currency]",
            "meta[property=og:price:currency]",
            "meta[itemprop=priceCurrency]"
        )

        val resolvedCurrency = listOfNotNull(jsonLd?.currencyCode, metaPriceCurrency, inferredCurrency)
            .map { PriceMoney.normalizeCurrencyCode(it) }
            .firstOrNull()
            ?: inferredCurrency

        val resolvedPrice = jsonLd?.price
            ?: PriceMoney.parse(metaPriceAmount, resolvedCurrency)

        val missingPriceOrImage = resolvedPrice == null || resolvedImage == null
        val notice = if (missingPriceOrImage) {
            "Some product details (such as live price or image) were not exposed in static page metadata. You can confirm or edit them below."
        } else {
            null
        }

        return ParsedProductMetadata(
            productUrl = finalUrl,
            title = resolvedTitle,
            merchantName = resolvedMerchant,
            imageUrl = resolvedImage,
            price = resolvedPrice,
            currencyCode = resolvedCurrency,
            isPartialFallback = missingPriceOrImage,
            noticeMessage = notice
        )
    }

    fun buildOfflineOrErrorFallback(
        url: String,
        fallbackTitle: String?,
        reason: String
    ): ParsedProductMetadata {
        val inferredCurrency = inferCurrencyFromHost(url)
        val inferredMerchant = WishlistValidators.inferMerchantFromUrl(url).ifBlank { "Online Store" }
        return ParsedProductMetadata(
            productUrl = url,
            title = fallbackTitle.orEmpty(),
            merchantName = inferredMerchant,
            imageUrl = null,
            price = null,
            currencyCode = inferredCurrency,
            isPartialFallback = true,
            noticeMessage = reason
        )
    }

    fun inferCurrencyFromHost(rawUrl: String): String {
        val host = try {
            URI(rawUrl.trim()).host?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when {
            host.endsWith(".com.au") || host.endsWith(".au") -> "AUD"
            host.endsWith(".co.uk") || host.endsWith(".uk") -> "GBP"
            host.endsWith(".co.jp") || host.endsWith(".jp") -> "JPY"
            host.endsWith(".ca") -> "CAD"
            host.endsWith(".co.nz") || host.endsWith(".nz") -> "NZD"
            host.endsWith(".sg") || host.endsWith(".com.sg") -> "SGD"
            host.endsWith(".de") || host.endsWith(".fr") || host.endsWith(".es") ||
                host.endsWith(".it") || host.endsWith(".nl") || host.endsWith(".eu") -> "EUR"
            host.endsWith(".com") -> "USD"
            else -> "AUD"
        }
    }

    private fun looksLikeBotChallenge(doc: Document, rawHtml: String): Boolean {
        val title = doc.title().lowercase(Locale.ROOT)
        if (title.contains("robot check") || title.contains("captcha") || title.contains("just a moment")) {
            return true
        }
        val lowerSample = rawHtml.take(8000).lowercase(Locale.ROOT)
        return lowerSample.contains("api-services-support@amazon.com") ||
            lowerSample.contains("cf-challenge") ||
            lowerSample.contains("g-recaptcha")
    }

    private fun metaContent(doc: Document, vararg selectors: String): String? {
        for (selector in selectors) {
            val content = doc.selectFirst(selector)?.attr("content")?.trim()
            if (!content.isNullOrEmpty()) return content
        }
        return null
    }

    private fun resolveSafeAbsoluteUrl(candidate: String, baseUrl: String): String? {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return null
        val resolved = try {
            URI(baseUrl).resolve(trimmed).toString()
        } catch (_: Exception) {
            trimmed
        }
        return if (WishlistValidators.isSafeWebUrl(resolved)) resolved else null
    }

    private data class JsonLdProduct(
        val title: String?,
        val merchant: String?,
        val imageUrl: String?,
        val price: PriceMoney?,
        val currencyCode: String?
    )

    private fun extractJsonLdProduct(doc: Document, baseUrl: String): JsonLdProduct? {
        val scripts = doc.select("script[type=application/ld+json]")
        for (script in scripts) {
            val raw = script.data().trim()
            if (raw.isEmpty()) continue
            val found = parseJsonLdNode(raw, baseUrl)
            if (found != null) return found
        }
        return null
    }

    private fun parseJsonLdNode(rawJson: String, baseUrl: String): JsonLdProduct? {
        return try {
            if (rawJson.startsWith("[")) {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val match = extractProductFromJsonObject(obj, baseUrl)
                    if (match != null) return match
                }
                null
            } else {
                val obj = JSONObject(rawJson)
                extractProductFromJsonObject(obj, baseUrl)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractProductFromJsonObject(obj: JSONObject, baseUrl: String): JsonLdProduct? {
        if (isProductType(obj.opt("@type"))) {
            val title = obj.optString("name").trim().ifEmpty { null }
            val imageUrl = extractImageUrl(obj.opt("image"), baseUrl)
            val offers = obj.opt("offers")
            val (price, currency, seller) = extractOfferDetails(offers, baseUrl)
            val brand = extractNameField(obj.opt("brand"))
            return JsonLdProduct(
                title = title,
                merchant = seller ?: brand,
                imageUrl = imageUrl,
                price = price,
                currencyCode = currency
            )
        }
        val graph = obj.optJSONArray("@graph")
        if (graph != null) {
            for (i in 0 until graph.length()) {
                val child = graph.optJSONObject(i) ?: continue
                val match = extractProductFromJsonObject(child, baseUrl)
                if (match != null) return match
            }
        }
        return null
    }

    private fun isProductType(typeValue: Any?): Boolean {
        return when (typeValue) {
            is String -> typeValue.equals("Product", ignoreCase = true) ||
                typeValue.endsWith("/Product", ignoreCase = true)
            is JSONArray -> {
                for (i in 0 until typeValue.length()) {
                    if (isProductType(typeValue.opt(i))) return true
                }
                false
            }
            else -> false
        }
    }

    private fun extractImageUrl(imageNode: Any?, baseUrl: String): String? {
        return when (imageNode) {
            is String -> resolveSafeAbsoluteUrl(imageNode, baseUrl)
            is JSONObject -> resolveSafeAbsoluteUrl(imageNode.optString("url"), baseUrl)
            is JSONArray -> {
                for (i in 0 until imageNode.length()) {
                    val candidate = extractImageUrl(imageNode.opt(i), baseUrl)
                    if (candidate != null) return candidate
                }
                null
            }
            else -> null
        }
    }

    private fun extractNameField(node: Any?): String? {
        return when (node) {
            is String -> node.trim().ifEmpty { null }
            is JSONObject -> node.optString("name").trim().ifEmpty { null }
            else -> null
        }
    }

    private fun extractOfferDetails(
        offersNode: Any?,
        baseUrl: String
    ): Triple<PriceMoney?, String?, String?> {
        val offerObj: JSONObject? = when (offersNode) {
            is JSONObject -> offersNode
            is JSONArray -> offersNode.optJSONObject(0)
            else -> null
        }
        if (offerObj == null) return Triple(null, null, null)

        val currency = offerObj.optString("priceCurrency").trim().ifEmpty {
            inferCurrencyFromHost(baseUrl)
        }
        val rawPrice = offerObj.opt("price")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: offerObj.opt("lowPrice")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
        val seller = extractNameField(offerObj.opt("seller"))
        val price = PriceMoney.parse(rawPrice, currency)
        return Triple(price, currency, seller)
    }
}
