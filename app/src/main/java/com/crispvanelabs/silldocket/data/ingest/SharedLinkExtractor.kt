package com.crispvanelabs.silldocket.data.ingest

import android.net.Uri
import com.crispvanelabs.silldocket.domain.model.WishlistValidators

data class ExtractedSharePayload(
    val url: String,
    val fallbackTitle: String?
)

data class ExtractedShareImagePayload(
    val imageUri: Uri,
    val extraText: String? = null,
    val extraSubject: String? = null
)

object SharedLinkExtractor {
    private val urlRegex = Regex("""https?://[^\s<>"'\]\)]+""", RegexOption.IGNORE_CASE)

    fun extract(rawText: String?, rawSubject: String? = null): ExtractedSharePayload? {
        val text = rawText.orEmpty().trim()
        val match = urlRegex.find(text) ?: return null
        val candidateUrl = WishlistValidators.sanitizeTrackingParams(
            match.value.trimEnd('.', ',', ';', '!', '?')
        )
        if (!WishlistValidators.isSafeWebUrl(candidateUrl)) return null

        val remainder = text.replace(match.value, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('-', ':', '|')
            .trim()

        val subject = rawSubject?.trim().orEmpty()
        val fallbackTitle = when {
            subject.isNotBlank() && !subject.equals(candidateUrl, ignoreCase = true) -> subject
            remainder.length in 3..140 -> remainder
            else -> null
        }

        return ExtractedSharePayload(
            url = candidateUrl,
            fallbackTitle = fallbackTitle
        )
    }
}
