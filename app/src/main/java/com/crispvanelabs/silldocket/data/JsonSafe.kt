package com.crispvanelabs.silldocket.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Null-safe JSON text accessors.
 *
 * On Android, `JSONObject.optString(key)` returns the literal text `"null"` for an explicit JSON
 * `null`, which would otherwise surface as a product title / merchant / tag called "null".
 */
internal fun JSONObject.optTextOrEmpty(key: String): String {
    return if (isNull(key)) "" else optString(key, "")
}

internal fun JSONArray.optTextOrEmpty(index: Int): String {
    return if (isNull(index)) "" else optString(index, "")
}

/** Collapses whitespace / control characters and bounds the length of untrusted single-line text. */
internal fun cleanSingleLineText(raw: String?, maxChars: Int): String {
    val collapsed = raw.orEmpty()
        .replace(Regex("[\\p{Cntrl}\\s]+"), " ")
        .trim()
    return if (collapsed.length > maxChars) collapsed.substring(0, maxChars).trimEnd() else collapsed
}

internal const val MAX_TITLE_CHARS = 300
internal const val MAX_MERCHANT_CHARS = 120
