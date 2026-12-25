package com.crispvanelabs.silldocket.data.ingest

import java.util.Locale

/**
 * Pure (Android-free) rules for what SillDocket accepts from an incoming `ACTION_SEND` intent.
 * Kept free of framework types so every rule is covered by JVM unit tests.
 */
object ShareIntentPolicy {

    /** Upper bound for shared `EXTRA_TEXT` / `EXTRA_SUBJECT` kept in memory. */
    const val MAX_SHARED_TEXT_CHARS = 8_192

    /**
     * A share intent is processed exactly once:
     * - not when the Activity is re-created from saved state (rotation, process restore), and
     * - not when the task is re-launched from Recents (`FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`),
     * because in both cases the system re-delivers the ORIGINAL intent and the share would be
     * silently repeated (duplicate fetch / duplicate draft, possibly with a revoked URI grant).
     */
    fun shouldProcessShareIntent(
        isRestoredFromSavedState: Boolean,
        isLaunchedFromHistory: Boolean
    ): Boolean = !isRestoredFromSavedState && !isLaunchedFromHistory

    fun clampSharedText(raw: String?): String? {
        if (raw == null) return null
        return if (raw.length > MAX_SHARED_TEXT_CHARS) raw.substring(0, MAX_SHARED_TEXT_CHARS) else raw
    }

    /**
     * Only `content://` streams served by ANOTHER app are accepted for RAM-only OCR.
     * `file://` (and any other scheme) is rejected, and so is any authority that belongs to
     * SillDocket itself, so a malicious sender cannot point the app at its own private files
     * (confused-deputy read through the app's own providers).
     */
    fun isAcceptableSharedImageUri(
        scheme: String?,
        authority: String?,
        ownPackageName: String
    ): Boolean {
        if (!scheme.equals("content", ignoreCase = true)) return false
        val host = authority.orEmpty()
            .substringAfterLast('@') // drop the optional "userId@" prefix of multi-user URIs
            .trim()
            .lowercase(Locale.ROOT)
        if (host.isEmpty()) return false
        val own = ownPackageName.trim().lowercase(Locale.ROOT)
        if (own.isNotEmpty() && (host == own || host.startsWith("$own."))) return false
        return true
    }

    fun classifyShareMimeType(mimeType: String?): ShareKind {
        val normalized = mimeType.orEmpty().trim().lowercase(Locale.ROOT)
        return when {
            normalized == "text/plain" -> ShareKind.TEXT
            normalized.startsWith("image/") -> ShareKind.IMAGE
            else -> ShareKind.UNSUPPORTED
        }
    }

    enum class ShareKind { TEXT, IMAGE, UNSUPPORTED }
}
