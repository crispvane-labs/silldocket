package com.crispvanelabs.silldocket.data.ingest

import com.crispvanelabs.silldocket.domain.model.PriceMoney
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import java.util.Locale

object ScreenshotTextParser {

    private val fullUrlRegex = Regex("""https?://[^\s<>"'\]\)]+""", RegexOption.IGNORE_CASE)
    private val bareDomainUrlRegex = Regex(
        """\b(?:www\.|m\.)?[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:com\.au|co\.uk|co\.nz|co\.jp|com\.sg|com|net|org|au|io)(?:/[^\s<>"'\]\)]*)?""",
        RegexOption.IGNORE_CASE
    )
    private val timeStatusRegex = Regex("""^\d{1,2}:\d{2}(?:\s*[ap]m)?$""", RegexOption.IGNORE_CASE)
    private val batteryOrSignalRegex = Regex("""^(?:\d{1,3}%|5g|4g|lte|3g|wi-?fi|volte|hd)$""", RegexOption.IGNORE_CASE)
    private val ratingLineRegex = Regex("""^(?:\d(?:\.\d)?\s*(?:out of 5|stars?)?(?:\s*\([\d,]+\))?|\d{1,3}(?:\.\d+)?%\s*positive.*)$""", RegexOption.IGNORE_CASE)
    private val trailingParentheticalCountRegex = Regex("""^.+?\s*\((\d[\d,]*)\)$""")
    private val pricePattern = Regex(
        // The grouped alternative requires at least one ",ddd" group; otherwise an un-grouped
        // amount such as "$1299.00" would be truncated to its first three digits ("129").
        """(?i)(AU\s*\$|A\$|AUD\s*\$?|US\s*\$|USD\s*\$?|NZ\s*\$|NZD\s*\$?|CA\s*\$|CAD\s*\$?|SG\s*\$|S\$|SGD\s*\$?|GBP\s*£?|EUR\s*€?|JPY\s*¥?|£|€|¥|\$)\s*(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)"""


    )

    private val SECONDARY_PRICE_HINTS = listOf(
        "postage", "shipping", "delivery", "freight", "save ", " off", "was ", "rrp",
        "per month", "/mo", "afterpay", "zip ", "klarna", "paypal pay in", "4 payments",
        "4 interest-free", "installment", "instalment", "cashback", "coupon", "voucher",
        "min spend", "from "
    )

    private val SELLER_CONTEXT_HINTS = listOf(
        "% positive", "positive feedback", "seller's other items", "other items",
        "contact seller", "save seller", "visit store", "items sold",
        "about this seller", "seller feedback", "detailed seller", "followers"
    )

    private val UI_NOISE_EXACT = setOf(
        "buy it now", "add to cart", "add to bag", "add to basket", "add to watchlist",
        "add to wishlist", "watch", "watching", "make offer", "best offer", "save", "share",
        "sign in", "log in", "register", "home", "search", "cart", "bag", "notifications",
        "my ebay", "ebay", "amazon", "shop now", "see details", "learn more", "view all",
        "sponsored", "similar items", "item specifics", "about this item", "description",
        "seller information", "feedback", "returns", "postage", "shipping", "delivery",
        "condition", "quantity", "in stock", "out of stock", "available", "back", "close",
        "menu", "more options", "free postage", "free shipping", "free delivery",
        "ebay money back guarantee", "shop with confidence", "customers also viewed",
        "compare", "specifications", "reviews", "q&a", "questions",
        "contact seller", "save seller", "visit store", "other items", "seller's other items",
        "about this seller", "seller feedback", "positive feedback", "authenticity guarantee",
        "top rated", "ebay top rated", "free returns", "money back guarantee",
        "see all", "read more", "show more", "show less", "follow"
    )

    private val UI_NOISE_PREFIXES = listOf(
        "free postage", "free shipping", "free delivery", "estimated delivery",
        "est. delivery", "located in", "ships from", "dispatched from", "sold by",
        "seller:", "condition:", "quantity:", "available:", "last one", "almost gone",
        "people are viewing", "people want this", "in people's carts", "watched by",
        "in ", "get it by", "arrives ", "returns:", "delivery:", "delivery times",
        "postage:", "pickup:", "click & collect", "collect in", "4 interest-free",
        "or 4 payments", "pay in 4", "sponsored", "item number", "ebay item number",
        "item location", "payments:", "joined ",
        "model:", "sku:", "barcode:", "plu:", "visit the ", "brand:", "shop all "
    )

    private data class MerchantRule(
        val keywords: List<String>,
        val displayName: String,
        val defaultCurrency: String?
    )

    private val MERCHANT_RULES = listOf(
        MerchantRule(listOf("ebay.com.au", "my ebay", "ebay money back", "ebay"), "eBay", null),
        MerchantRule(listOf("amazon.com.au"), "Amazon", "AUD"),
        MerchantRule(listOf("amazon.co.uk"), "Amazon", "GBP"),
        MerchantRule(listOf("amazon.com", "amazon"), "Amazon", null),
        MerchantRule(listOf("jb hi-fi", "jbhifi"), "JB Hi-Fi", "AUD"),
        MerchantRule(listOf("officeworks"), "Officeworks", "AUD"),
        MerchantRule(listOf("bunnings"), "Bunnings", "AUD"),
        MerchantRule(listOf("harvey norman", "harveynorman"), "Harvey Norman", "AUD"),
        MerchantRule(listOf("david jones", "davidjones"), "David Jones", "AUD"),
        MerchantRule(listOf("kmart"), "Kmart", "AUD"),
        MerchantRule(listOf("big w", "bigw"), "BIG W", "AUD"),
        MerchantRule(listOf("target.com.au"), "Target", "AUD"),
        MerchantRule(listOf("myer"), "Myer", "AUD"),
        MerchantRule(listOf("kogan"), "Kogan", "AUD"),
        MerchantRule(listOf("aliexpress"), "AliExpress", null),
        MerchantRule(listOf("best buy", "bestbuy"), "Best Buy", "USD"),
        MerchantRule(listOf("etsy"), "Etsy", null),
        MerchantRule(listOf("pb tech", "pbtech"), "PB Tech", "NZD"),
        MerchantRule(listOf("pc case gear", "pccasegear"), "PC Case Gear", "AUD"),
        MerchantRule(listOf("scorptec"), "Scorptec", "AUD"),
        MerchantRule(listOf("umart"), "Umart", "AUD"),
        MerchantRule(listOf("centre com", "centrecom"), "Centre Com", "AUD"),
        MerchantRule(listOf("the iconic", "theiconic"), "THE ICONIC", "AUD"),
        MerchantRule(listOf("apple store", "apple.com"), "Apple", null)
    )

    fun parseOcrLines(
        rawLines: List<String>,
        existingUrl: String? = null,
        extraSharedText: String? = null,
        extraSharedSubject: String? = null
    ): ParsedProductMetadata {
        val lines = rawLines
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }

        val sharedPayload = SharedLinkExtractor.extract(extraSharedText, extraSharedSubject)
        val extractedUrl = resolveBestUrl(
            existingUrl = existingUrl,
            sharedUrl = sharedPayload?.url,
            lines = lines
        )

        val (detectedMerchant, merchantDefaultCurrency) = detectMerchant(extractedUrl, lines)
        val defaultCurrency = when {
            extractedUrl != null -> ProductHtmlParser.inferCurrencyFromHost(extractedUrl)
            merchantDefaultCurrency != null -> merchantDefaultCurrency
            lines.any { it.contains("AU $", ignoreCase = true) || it.contains("A$", ignoreCase = true) || it.contains(".com.au", ignoreCase = true) } -> "AUD"
            else -> "AUD"
        }

        val priceResult = extractPrimaryPrice(lines, defaultCurrency)
        val resolvedCurrency = priceResult?.price?.currencyCode ?: defaultCurrency
        val resolvedTitle = extractProductTitle(
            lines = lines,
            priceLineIndex = priceResult?.lineIndex,
            sharedFallbackTitle = sharedPayload?.fallbackTitle ?: extraSharedSubject?.trim()?.takeIf { it.length >= 4 }
        )

        val notice = when {
            lines.isEmpty() ->
                "No readable product text was found in the shared screenshot (processed in memory only; no image saved). Enter details manually below."
            extractedUrl != null ->
                "Extracted details from screenshot in memory (no image saved to device). Review and confirm before saving."
            else ->
                "Extracted details from screenshot in memory (no image saved to device). Paste the Product Link below and review before saving."
        }

        return ParsedProductMetadata(
            productUrl = extractedUrl.orEmpty(),
            title = resolvedTitle,
            merchantName = detectedMerchant,
            price = priceResult?.price,
            currencyCode = resolvedCurrency,
            isPartialFallback = true,
            noticeMessage = notice
        )
    }

    private fun resolveBestUrl(
        existingUrl: String?,
        sharedUrl: String?,
        lines: List<String>
    ): String? {
        val candidates = mutableListOf<String>()
        existingUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { candidates.add(it) }
        sharedUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { candidates.add(it) }

        for (line in lines) {
            fullUrlRegex.find(line)?.value?.trimEnd('.', ',', ';', '!', '?')?.let {
                candidates.add(it)
            }
            bareDomainUrlRegex.find(line)?.value?.trimEnd('.', ',', ';', '!', '?')?.let { bare ->
                val withScheme = if (bare.startsWith("http://", ignoreCase = true) ||
                    bare.startsWith("https://", ignoreCase = true)
                ) bare else "https://$bare"
                candidates.add(withScheme)
            }
        }

        return candidates
            .firstOrNull { WishlistValidators.isSafeWebUrl(it) }
            ?.let { WishlistValidators.sanitizeTrackingParams(it) }
    }

    private fun detectMerchant(extractedUrl: String?, lines: List<String>): Pair<String, String?> {
        if (!extractedUrl.isNullOrBlank()) {
            val fromUrl = WishlistValidators.inferMerchantFromUrl(extractedUrl)
            if (fromUrl.isNotBlank()) {
                return fromUrl to ProductHtmlParser.inferCurrencyFromHost(extractedUrl)
            }
        }

        val combined = lines.joinToString("\n").lowercase(Locale.ROOT)
        for (rule in MERCHANT_RULES) {
            if (rule.keywords.any { combined.contains(it) }) {
                return rule.displayName to rule.defaultCurrency
            }
        }
        return "" to null
    }

    private data class ExtractedPrice(
        val price: PriceMoney,
        val lineIndex: Int
    )

    private fun extractPrimaryPrice(lines: List<String>, defaultCurrency: String): ExtractedPrice? {
        var fallbackPrice: ExtractedPrice? = null

        lines.forEachIndexed { index, line ->
            val lower = line.lowercase(Locale.ROOT)
            val isSecondary = SECONDARY_PRICE_HINTS.any { lower.contains(it) }
            val match = pricePattern.find(line) ?: return@forEachIndexed
            val currencyToken = match.groupValues[1]
            val amountToken = match.groupValues[2]
            val currency = mapCurrencyToken(currencyToken, defaultCurrency)
            val parsed = PriceMoney.parse(amountToken, currency) ?: return@forEachIndexed

            if (!isSecondary) {
                return ExtractedPrice(parsed, index)
            }
            if (fallbackPrice == null) {
                fallbackPrice = ExtractedPrice(parsed, index)
            }
        }
        return fallbackPrice
    }

    private fun mapCurrencyToken(rawToken: String, defaultCurrency: String): String {
        val compact = rawToken.uppercase(Locale.ROOT).replace(Regex("\\s+"), "")
        return when {
            compact.startsWith("AU") || compact == "A$" -> "AUD"
            compact.startsWith("US") -> "USD"
            compact.startsWith("NZ") -> "NZD"
            compact.startsWith("CA") -> "CAD"
            compact.startsWith("SG") || compact == "S$" -> "SGD"
            compact.startsWith("GBP") || compact == "£" -> "GBP"
            compact.startsWith("EUR") || compact == "€" -> "EUR"
            compact.startsWith("JPY") || compact == "¥" -> "JPY"
            else -> PriceMoney.normalizeCurrencyCode(defaultCurrency)
        }
    }

    private fun extractProductTitle(
        lines: List<String>,
        priceLineIndex: Int?,
        sharedFallbackTitle: String?
    ): String {
        if (!sharedFallbackTitle.isNullOrBlank() && !isNoiseLine(sharedFallbackTitle)) {
            return sharedFallbackTitle.trim()
        }

        val candidates = lines.mapIndexedNotNull { index, line ->
            if (!isTitleCandidate(lines, index)) return@mapIndexedNotNull null
            val wordCount = line.split(' ').count { it.any(Char::isLetterOrDigit) }
            var score = 0
            if (line.length in 16..140) score += 30
            else if (line.length in 10..180) score += 15
            score += minOf(line.length / 4, 20)
            if (wordCount >= 3) score += 25
            else if (wordCount == 2) score += 10
            if (priceLineIndex != null) {
                val distanceBeforePrice = priceLineIndex - index
                if (distanceBeforePrice in 1..3) score += 45
                else if (distanceBeforePrice in 4..8) score += 25
                else if (index > priceLineIndex) score -= 10
            } else if (index in 0..5) {
                score += 15
            }
            Triple(index, line, score)
        }

        val best = candidates.maxByOrNull { it.third } ?: return ""
        val bestIndex = best.first
        val bestLine = best.second

        // Join a wrapped second heading line immediately below if it sits before the price and looks like continuation text
        val nextIndex = bestIndex + 1
        val nextLine = lines.getOrNull(nextIndex)
        if (nextLine != null &&
            (priceLineIndex == null || nextIndex < priceLineIndex) &&
            isTitleCandidate(lines, nextIndex) &&
            bestLine.length + nextLine.length + 1 <= 160 &&
            !bestLine.endsWith(".")
        ) {
            return "$bestLine $nextLine"
        }

        return bestLine
    }

    private fun isTitleCandidate(lines: List<String>, index: Int): Boolean {
        val line = lines[index]
        if (line.length < 8 || line.length > 180) return false
        if (isNoiseLine(line)) return false
        if (isSellerFeedbackLine(lines, index)) return false
        if (fullUrlRegex.containsMatchIn(line) || bareDomainUrlRegex.matches(line)) return false
        if (pricePattern.matches(line)) return false
        val letterCount = line.count { it.isLetter() }
        if (letterCount < 5) return false
        // Reject lines dominated by price expressions
        if (pricePattern.containsMatchIn(line) && letterCount < 14) return false
        return true
    }

    private fun isSellerFeedbackLine(lines: List<String>, index: Int): Boolean {
        val line = lines[index]
        val lower = line.lowercase(Locale.ROOT)
        if (SELLER_CONTEXT_HINTS.any { lower.contains(it) }) return true

        val countMatch = trailingParentheticalCountRegex.matchEntire(line) ?: return false
        val countValue = countMatch.groupValues[1].replace(",", "").toLongOrNull() ?: return false

        // Always reject if adjacent lines show seller-profile chrome (even if count happens to look like a year)
        val nearbyStart = maxOf(0, index - 1)
        val nearbyEnd = minOf(lines.lastIndex, index + 2)
        val hasNearbySellerContext = (nearbyStart..nearbyEnd).any { neighborIdx ->
            if (neighborIdx == index) return@any false
            val neighborLower = lines[neighborIdx].lowercase(Locale.ROOT)
            SELLER_CONTEXT_HINTS.any { neighborLower.contains(it) }
        }
        if (hasNearbySellerContext) return true

        // Preserve plausible product model years like "(2025)" or "(2026)" unless seller context was detected
        return countValue !in 1990L..2035L
    }

    private fun isNoiseLine(line: String): Boolean {
        val lower = line.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return true
        if (timeStatusRegex.matches(lower)) return true
        if (batteryOrSignalRegex.matches(lower)) return true
        if (ratingLineRegex.matches(lower)) return true
        if (lower in UI_NOISE_EXACT) return true
        if (UI_NOISE_PREFIXES.any { lower.startsWith(it) }) return true
        return false
    }
}
