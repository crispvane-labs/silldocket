package com.crispvanelabs.silldocket.domain.search

import com.crispvanelabs.silldocket.domain.model.WishlistPost
import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

sealed interface QueryNode {
    data class And(val left: QueryNode, val right: QueryNode) : QueryNode
    data class Or(val left: QueryNode, val right: QueryNode) : QueryNode
    data class Not(val child: QueryNode) : QueryNode
    data class Term(val value: String, val isPhrase: Boolean, val isPrefix: Boolean) : QueryNode
    data class FieldOp(val field: String, val value: String) : QueryNode
}

private sealed interface Token {
    data object LParen : Token
    data object RParen : Token
    data object And : Token
    data object Or : Token
    data object Not : Token
    data object Minus : Token
    data class Atom(val raw: String, val isQuoted: Boolean, val field: String? = null) : Token
}

object SearchQueryEngine {

    fun applySearchFilterAndSort(
        posts: List<WishlistPost>,
        query: String,
        filterState: FilterState,
        sortOption: SortOption
    ): List<WishlistPost> {
        val parsedAst = parse(query)
        val filtered = posts.filter { post ->
            matchesFilter(post, filterState) && (parsedAst == null || evaluate(parsedAst, post))
        }
        return sortPinnedFirst(filtered, sortOption)
    }

    /** Bounds that keep parsing of hostile / pasted input cheap and stack-safe. */
    internal const val MAX_QUERY_CHARS = 2_000
    internal const val MAX_QUERY_TOKENS = 256
    internal const val MAX_NESTING_DEPTH = 32

    fun parse(rawQuery: String): QueryNode? {
        val tokens = tokenize(rawQuery.take(MAX_QUERY_CHARS)).take(MAX_QUERY_TOKENS)
        if (tokens.isEmpty()) return null
        val parser = RecursiveParser(tokens)
        return parser.parseExpression()
    }

    private fun tokenize(input: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        val n = input.length

        while (i < n) {
            val ch = input[i]
            when {
                ch.isWhitespace() -> i++
                ch == '(' -> {
                    tokens.add(Token.LParen)
                    i++
                }
                ch == ')' -> {
                    tokens.add(Token.RParen)
                    i++
                }
                ch == '-' && i + 1 < n && !input[i + 1].isWhitespace() -> {
                    tokens.add(Token.Minus)
                    i++
                }
                ch == '"' -> {
                    i++
                    val start = i
                    while (i < n && input[i] != '"') i++
                    val phrase = input.substring(start, i).trim()
                    if (i < n && input[i] == '"') i++
                    if (phrase.isNotEmpty()) {
                        tokens.add(Token.Atom(raw = phrase, isQuoted = true))
                    }
                }
                else -> {
                    val start = i
                    while (i < n && !input[i].isWhitespace() && input[i] != '(' && input[i] != ')') {
                        if (input[i] == ':' && i + 1 < n && input[i + 1] == '"') {
                            val fieldName = input.substring(start, i).lowercase(Locale.ROOT)
                            i += 2
                            val valStart = i
                            while (i < n && input[i] != '"') i++
                            val fieldVal = input.substring(valStart, i).trim()
                            if (i < n && input[i] == '"') i++
                            if (fieldName.isNotEmpty() && fieldVal.isNotEmpty()) {
                                tokens.add(Token.Atom(raw = fieldVal, isQuoted = true, field = fieldName))
                            }
                            i--
                            break
                        }
                        i++
                    }
                    if (tokens.lastOrNull() is Token.Atom &&
                        (tokens.last() as Token.Atom).field != null &&
                        i < n && input[i] == '"'
                    ) {
                        i++
                        continue
                    }
                    if (i > start) {
                        val word = input.substring(start, i)
                        if (word.contains(":\"")) {
                            // Already handled above
                            continue
                        }
                        when {
                            word.equals("AND", ignoreCase = true) -> tokens.add(Token.And)
                            word.equals("OR", ignoreCase = true) -> tokens.add(Token.Or)
                            word.equals("NOT", ignoreCase = true) -> tokens.add(Token.Not)
                            word.contains(':') -> {
                                val colonIdx = word.indexOf(':')
                                val field = word.substring(0, colonIdx).lowercase(Locale.ROOT)
                                val value = word.substring(colonIdx + 1)
                                if (field.isNotEmpty() && value.isNotEmpty() && isKnownField(field)) {
                                    tokens.add(Token.Atom(raw = value, isQuoted = false, field = field))
                                } else {
                                    tokens.add(Token.Atom(raw = word, isQuoted = false))
                                }
                            }
                            else -> tokens.add(Token.Atom(raw = word, isQuoted = false))
                        }
                    }
                }
            }
        }
        return tokens
    }

    private val nonWordRegex = Regex("[^\\p{L}\\p{N}]+")

    private fun isKnownField(field: String): Boolean {

        return field in setOf(
            "tag", "store", "merchant", "currency", "price", "before", "after", "pinned", "has"
        )
    }

    private class RecursiveParser(private val tokens: List<Token>) {
        private var pos = 0

        private var depth = 0

        /**
         * Parses the whole token list. Stray tokens that cannot start an expression (a leading
         * `OR`, an unmatched `)`, an empty `()`) are skipped instead of discarding the rest of
         * the query, which previously turned e.g. `OR kettle` into "match everything".
         */
        fun parseExpression(): QueryNode? {
            var result: QueryNode? = null
            while (pos < tokens.size) {
                val before = pos
                val node = parseOr()
                if (node != null) {
                    result = result?.let { QueryNode.And(it, node) } ?: node
                }
                if (pos == before) pos++
            }
            return result
        }

        private fun parseOr(): QueryNode? {
            var left = parseAnd() ?: return null
            while (peek() is Token.Or) {
                advance()
                val right = parseAnd() ?: break
                left = QueryNode.Or(left, right)
            }
            return left
        }

        private fun parseAnd(): QueryNode? {
            var left = parseUnary() ?: return null
            while (true) {
                val next = peek() ?: break
                if (next is Token.And) {
                    advance()
                    val right = parseUnary() ?: break
                    left = QueryNode.And(left, right)
                } else if (next !is Token.Or && next !is Token.RParen) {
                    // Implicit AND between adjacent terms
                    val right = parseUnary() ?: break
                    left = QueryNode.And(left, right)
                } else {
                    break
                }
            }
            return left
        }

        private fun parseUnary(): QueryNode? {
            val next = peek() ?: return null
            if (next is Token.Not || next is Token.Minus) {
                advance()
                if (depth >= MAX_NESTING_DEPTH) return null
                depth++
                val child = try {
                    parseUnary()
                } finally {
                    depth--
                }
                return child?.let { QueryNode.Not(it) }
            }
            return parsePrimary()
        }

        private fun parsePrimary(): QueryNode? {
            val next = peek() ?: return null
            return when (next) {
                is Token.LParen -> {
                    advance()
                    if (depth >= MAX_NESTING_DEPTH) return null
                    depth++
                    val expr = try {
                        parseOr()
                    } finally {
                        depth--
                    }
                    if (peek() is Token.RParen) advance()
                    expr
                }
                is Token.Atom -> {
                    advance()
                    if (next.field != null && isKnownField(next.field)) {
                        QueryNode.FieldOp(field = next.field, value = next.raw)
                    } else {
                        val isPrefix = !next.isQuoted && next.raw.endsWith("*") && next.raw.length > 1
                        val cleanVal = if (isPrefix) next.raw.dropLast(1) else next.raw
                        QueryNode.Term(value = cleanVal, isPhrase = next.isQuoted, isPrefix = isPrefix)
                    }
                }
                // An operator or ")" cannot start a primary: leave it for the caller to handle.
                else -> null
            }
        }

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun advance(): Token? = tokens.getOrNull(pos++)
    }

    private fun evaluate(node: QueryNode, post: WishlistPost): Boolean {
        return when (node) {
            is QueryNode.And -> evaluate(node.left, post) && evaluate(node.right, post)
            is QueryNode.Or -> evaluate(node.left, post) || evaluate(node.right, post)
            is QueryNode.Not -> !evaluate(node.child, post)
            is QueryNode.Term -> matchesTerm(node, post)
            is QueryNode.FieldOp -> matchesFieldOp(node.field, node.value, post)
        }
    }

    private fun matchesTerm(term: QueryNode.Term, post: WishlistPost): Boolean {
        val needle = term.value.lowercase(Locale.ROOT)
        if (needle.isEmpty()) return true

        val corpus = buildString {
            append(post.title).append(' ')
            append(post.merchantName).append(' ')
            append(post.productUrl).append(' ')
            post.price?.let { append(it.formatDisplay()).append(' ') }
            post.tags.forEach { append(it).append(' ') }
            if (post.userNotes.isNotBlank()) {
                append(post.userNotes).append(' ')
            }
        }.lowercase(Locale.ROOT)

        return if (term.isPrefix) {
            // Unicode-aware word split so prefix search also works for non-ASCII titles and tags.
            corpus.split(nonWordRegex).any { word -> word.startsWith(needle) }
        } else {
            corpus.contains(needle)
        }
    }

    private fun matchesFieldOp(field: String, rawValue: String, post: WishlistPost): Boolean {
        val value = rawValue.trim().lowercase(Locale.ROOT)
        return when (field) {
            "tag" -> post.tags.any { it.lowercase(Locale.ROOT).contains(value) }
            "store", "merchant" -> post.merchantName.lowercase(Locale.ROOT).contains(value)
            "currency" -> post.price?.currencyCode?.equals(value, ignoreCase = true) == true
            "pinned" -> when (value) {
                "true", "yes", "1" -> post.isPinned
                "false", "no", "0" -> !post.isPinned
                else -> false
            }
            "has" -> when (value) {
                "notes", "usernotes" -> post.userNotes.isNotBlank()
                "date", "targetdate" -> post.targetBuyDate != null
                "price" -> post.price != null
                else -> false
            }
            "before" -> {
                val threshold = WishlistValidators.parseTargetBuyDate(rawValue) ?: return false
                val target = post.targetBuyDate ?: return false
                target.isBefore(threshold) || target.isEqual(threshold)
            }
            "after" -> {
                val threshold = WishlistValidators.parseTargetBuyDate(rawValue) ?: return false
                val target = post.targetBuyDate ?: return false
                target.isAfter(threshold) || target.isEqual(threshold)
            }
            "price" -> matchesPriceOp(rawValue.trim(), post)
            else -> true
        }
    }

    private fun matchesPriceOp(expr: String, post: WishlistPost): Boolean {
        val amount = post.price?.toBigDecimal() ?: return false
        return when {
            expr.contains("..") -> {
                val parts = expr.split("..", limit = 2)
                val min = parts.getOrNull(0)?.toBigDecimalOrNull()
                val max = parts.getOrNull(1)?.toBigDecimalOrNull()
                val aboveMin = min == null || amount >= min
                val belowMax = max == null || amount <= max
                (min != null || max != null) && aboveMin && belowMax
            }
            expr.startsWith(">=") -> {
                val threshold = expr.drop(2).toBigDecimalOrNull() ?: return false
                amount >= threshold
            }
            expr.startsWith("<=") -> {
                val threshold = expr.drop(2).toBigDecimalOrNull() ?: return false
                amount <= threshold
            }
            expr.startsWith(">") -> {
                val threshold = expr.drop(1).toBigDecimalOrNull() ?: return false
                amount > threshold
            }
            expr.startsWith("<") -> {
                val threshold = expr.drop(1).toBigDecimalOrNull() ?: return false
                amount < threshold
            }
            else -> {
                val target = expr.toBigDecimalOrNull() ?: return false
                amount.compareTo(target) == 0
            }
        }
    }

    private fun matchesFilter(post: WishlistPost, filter: FilterState): Boolean {
        if (filter.pinnedOnly && !post.isPinned) return false
        if (filter.hasUserNotesOnly && post.userNotes.isBlank()) return false

        if (filter.selectedTags.isNotEmpty()) {
            val postTagsLower = post.tags.map { it.lowercase(Locale.ROOT) }.toSet()
            if (filter.selectedTags.none { it.lowercase(Locale.ROOT) in postTagsLower }) {
                return false
            }
        }
        if (filter.selectedMerchants.isNotEmpty()) {
            if (filter.selectedMerchants.none { it.equals(post.merchantName, ignoreCase = true) }) {
                return false
            }
        }
        return true
    }

    private fun sortPinnedFirst(posts: List<WishlistPost>, sortOption: SortOption): List<WishlistPost> {
        val secondaryComparator: Comparator<WishlistPost> = when (sortOption) {
            // Sort Recency by creation time so unpinning or editing an older post never hijacks newest order.
            SortOption.RECENCY_NEWEST -> compareByDescending<WishlistPost> { it.createdAtEpochMs }
                .thenByDescending { it.updatedAtEpochMs }
                .thenBy { it.id }
            SortOption.RECENCY_OLDEST -> compareBy<WishlistPost> { it.createdAtEpochMs }
                .thenBy { it.updatedAtEpochMs }
                .thenBy { it.id }
            SortOption.TITLE_AZ -> compareBy<WishlistPost> { it.title.lowercase(Locale.ROOT) }.thenBy { it.id }
            SortOption.TITLE_ZA -> compareByDescending<WishlistPost> { it.title.lowercase(Locale.ROOT) }.thenBy { it.id }
            SortOption.TARGET_DATE_NEWEST -> compareBy<WishlistPost, LocalDate?>(
                nullsLast(reverseOrder())
            ) { it.targetBuyDate }.thenBy { it.id }
            SortOption.TARGET_DATE_OLDEST -> compareBy<WishlistPost, LocalDate?>(nullsLast()) { it.targetBuyDate }.thenBy { it.id }
            SortOption.PRICE_LOW_HIGH -> compareBy<WishlistPost, BigDecimal?>(nullsLast()) { it.price?.toBigDecimal() }.thenBy { it.id }
            SortOption.PRICE_HIGH_LOW -> compareBy<WishlistPost, BigDecimal?>(
                nullsLast(reverseOrder())
            ) { it.price?.toBigDecimal() }.thenBy { it.id }
        }
        return posts.sortedWith(
            compareByDescending<WishlistPost> { it.isPinned }.then(secondaryComparator)
        )
    }
}
