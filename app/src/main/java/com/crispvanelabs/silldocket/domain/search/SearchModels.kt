package com.crispvanelabs.silldocket.domain.search

enum class SortOption(val displayLabel: String) {
    RECENCY_NEWEST("Recency (Newest)"),
    RECENCY_OLDEST("Recency (Oldest)"),
    TITLE_AZ("A–Z"),
    TITLE_ZA("Z–A"),
    TARGET_DATE_SOONEST("Target Date"),
    PRICE_LOW_HIGH("Price: Low–High"),
    PRICE_HIGH_LOW("Price: High–Low")
}

data class FilterState(
    val selectedTags: Set<String> = emptySet(),
    val selectedMerchants: Set<String> = emptySet(),
    val selectedCurrencies: Set<String> = emptySet(),
    val pinnedOnly: Boolean = false,
    val hasFilenotesOnly: Boolean = false,
    val hasMediaOnly: Boolean = false,
    val hasTargetDateOnly: Boolean = false
) {
    val activeFilterCount: Int
        get() = selectedTags.size +
            selectedMerchants.size +
            selectedCurrencies.size +
            (if (pinnedOnly) 1 else 0) +
            (if (hasFilenotesOnly) 1 else 0) +
            (if (hasMediaOnly) 1 else 0) +
            (if (hasTargetDateOnly) 1 else 0)

    val isEmpty: Boolean
        get() = activeFilterCount == 0
}
