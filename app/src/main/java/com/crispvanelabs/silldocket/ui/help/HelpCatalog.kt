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
            summary = "Version, Markdown-first architecture, and brand notice.",
            body = "SillDocket (v0.2.8) is a privacy-first, Markdown-first Android wishlist app. Every saved product link and its metadata, tags, target buy date, and User's Notes are stored as a single editable Markdown (.md) note in your Documents/SillDocket folder (or an alternate folder such as Google Drive with live bi-directional sync).\n\nPublic documentation & privacy pages: https://crispvanelabs.com/silldocket"
        ),
        HelpTopic(
            id = "features_usage",
            title = "Features and Usage guide",
            summary = "Saving product links, single Markdown notes, User's Notes, Tags, Merchant Stores, search, and live sync.",
            body = "• Paste or Share Product Links: Paste an Amazon or any retail URL in the top box, or share a product directly from Chrome or shopping apps to SillDocket. Metadata is fetched on-device and saved immediately as a structured Markdown (.md) note.\n\n• Share Scrolling Screenshots (RAM-Only OCR): Share a normal or scrolling screenshot directly to SillDocket—or tap Scan Screenshot (RAM OCR)—to extract product titles, prices, and store names strictly in memory without saving any image file to your device.\n\n• Single Editable Markdown Note & User's Notes: Every field from New/Edit Wishlist Post appears as a Markdown header (## Product Title, ## Product Link, ## Merchant Store Name, ## Price, ## Currency Code, ## Tags, ## Target Buy Date, ## Pinned) even when empty, followed by ## User's Notes at the bottom. Tap User's Notes on any product card to edit your notes or the full Markdown template.\n\n• Pinned, Tags & Merchant Stores: Use the equal-width Pinned, Tags, and Merchant Stores buttons below Paste Product Link to browse, search, and sort by Recency, A–Z, or Z–A.\n\n• Markdown Folder & Live Sync: In Settings, choose any alternate folder (including Google Drive via Android's folder picker) for live bi-directional Markdown sync, switch Light/Dark/Auto modes, or assign optional hardware-keyboard shortcuts."
        ),
        HelpTopic(
            id = "legal_licenses",
            title = "Legal & Licenses",
            summary = "Copyright, trademark, and Australian/international compliance.",
            body = "SillDocket respects copyright and merchant terms: it never operates a central server to scrape or publicly re-host third-party product content or images. Metadata extraction runs locally on your device.\n\nThe SillDocket name, logos, and store assets are reserved trademarks of CrispVane Labs. See LICENSE and TRADEMARK_NOTICE.md in the distribution package for full terms."
        ),
        HelpTopic(
            id = "privacy_security",
            title = "Privacy & Security",
            summary = "Zero-PII local Markdown storage and APP 1.7–1.9 disclosure.",
            body = "• Zero-PII Default: SillDocket itself collects no personal data, analytics, advertising IDs, or crash telemetry.\n\n• Google ML Kit Diagnostics: Screenshot text recognition is provided by Google Play services ML Kit. Your screenshots and recognised text stay on this device, but Google's component may send Google its own diagnostics (device model, OS version, app package and version, a per-installation identifier, performance metrics, and error codes).\n\n• Link Previews: Fetching a product link contacts that merchant's website directly from your device after tracking parameters are removed.\n\n• Plain-Text & Markdown Storage: Your wishlist data is stored strictly as plain-text Markdown (.md) notes and structured links—no hidden media uploads or server-side scraping.\n\n• Automated Decision-Making (Australian Privacy Act APP 1.7–1.9): SillDocket does not perform automated decision-making using personal information.\n\n• Deletion: Deleting items removes their local database entries and Markdown (.md) notes. A small on-device deletion record (item ID, time, note file name) is kept for up to 90 days so folder sync cannot restore a deleted item. Uninstalling SillDocket removes all app-scoped data."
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
            body = "SillDocket uses open-source and Google Play libraries including Kotlin, AndroidX Jetpack Compose, Room, DataStore, DocumentFile, OkHttp, Jsoup, and Google Play Services ML Kit Text Recognition under the Apache License 2.0 and MIT License.\n\nNetwork requests occur only when you explicitly paste or share a product URL to fetch public page metadata."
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
