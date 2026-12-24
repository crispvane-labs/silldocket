package com.crispvanelabs.silldocket.ui.help

import java.util.Locale

data class HelpTopic(
    val id: String,
    val title: String,
    val summary: String,
    val body: String
)

object HelpCatalog {
    /**
     * Strictly sorted alphabetically below the fixed "Search Help" search box.
     * Intentionally omits Search Operator Help items per app standards.
     */
    val topics: List<HelpTopic> = listOf(
        HelpTopic(
            id = "about",
            title = "About",
            summary = "Version, local-first architecture, and brand notice.",
            body = "SillDocket (v0.1.0) is a privacy-first, local-first Android wishlist app built around a Blogger-style mixed-media post architecture. All wishlist posts, tags, target buy dates, and private filenotes stay on your device by default with zero tracking, zero ads, and zero mandatory accounts.\n\nPublic documentation & privacy pages: https://crispvanelabs.com/silldocket"
        ),
        HelpTopic(
            id = "features_usage",
            title = "Features and Usage guide",
            summary = "Saving product links, mixed-media filenotes, pinning, sorting, filtering, and backups.",
            body = "• Paste or Share Product Links: Paste an Amazon or any retail URL in the top box, or share a product directly from Chrome or shopping apps to SillDocket. Metadata is fetched on-device; if a store limits automated previews, confirm or enter the price and details in the pre-filled composer.\n\n• Mixed-Media Filenotes: Open any post's Filenotes to add headings, notes, bullets, interactive checklists, reference links, EXIF-stripped local photos, and private PDF attachments.\n\n• Pinning, Sorting & Filtering: Pin priority items so they stay at the top across A–Z, Z–A, Recency, Target Date, and Price sort orders. Combine Boolean queries with multi-facet Tag, Merchant, and Currency filters.\n\n• Settings & Backups: Switch Light/Dark/Auto modes, assign optional hardware-keyboard shortcuts, or export/import local JSON and Blogger HTML backups in Settings."
        ),
        HelpTopic(
            id = "legal_licenses",
            title = "Legal & Licenses",
            summary = "Copyright, trademark, and Australian/international compliance.",
            body = "SillDocket respects copyright and merchant terms: it never operates a central server to scrape or publicly re-host third-party product images. Product previews are initiated locally on your device.\n\nThe SillDocket name, logos, and store assets are reserved trademarks of CrispVane Labs. See LICENSE and TRADEMARK_NOTICE.md in the distribution package for full terms."
        ),
        HelpTopic(
            id = "privacy_security",
            title = "Privacy & Security",
            summary = "Zero-PII local storage, EXIF stripping, and APP 1.7–1.9 disclosure.",
            body = "• Zero-PII Default: SillDocket collects no personal data, analytics, advertising IDs, or crash telemetry.\n\n• EXIF Metadata Stripping: Photos attached to your filenotes are re-encoded locally so GPS coordinates and camera metadata are stripped.\n\n• Automated Decision-Making (Australian Privacy Act APP 1.7–1.9): SillDocket does not perform automated decision-making using personal information.\n\n• Deletion: Clearing app data or uninstalling SillDocket permanently removes all local posts and attachments."
        ),
        HelpTopic(
            id = "report_concern",
            title = "Report a Concern",
            summary = "How to report security vulnerabilities or product issues.",
            body = "To report a security vulnerability, accessibility defect, or compliance concern, please use the support contact listed at https://crispvanelabs.com/silldocket or the repository's Private Vulnerability Reporting channel. Please do not include sensitive personal information in bug reports."
        ),
        HelpTopic(
            id = "third_party_notices",
            title = "Third Party Notices & Consent",
            summary = "Open-source libraries and user-initiated network consent.",
            body = "SillDocket uses open-source libraries including Kotlin, AndroidX Jetpack Compose, Room, DataStore, OkHttp, Jsoup, and Coil under the Apache License 2.0 and MIT License.\n\nNetwork requests occur only when you explicitly paste/share a product URL to fetch public metadata or when you explicitly authorize optional Blogger.com Draft Sync."
        )
    )

    fun filterTopics(query: String): List<HelpTopic> {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return topics
        return topics.filter { topic ->
            topic.title.lowercase(Locale.ROOT).contains(needle) ||
                topic.summary.lowercase(Locale.ROOT).contains(needle) ||
                topic.body.lowercase(Locale.ROOT).contains(needle)
        }
    }
}
