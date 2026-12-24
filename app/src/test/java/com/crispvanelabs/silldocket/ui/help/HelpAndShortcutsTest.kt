package com.crispvanelabs.silldocket.ui.help

import com.crispvanelabs.silldocket.data.prefs.ShortcutAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpAndShortcutsTest {

    @Test
    fun helpTopicsAreSortedAlphabeticallyAndExcludeProhibitedSearchOperatorItems() {
        val titles = HelpCatalog.topics.map { it.title }
        assertEquals(titles.sorted(), titles)
        assertFalse(titles.any { it.contains("Insert Search Operator", ignoreCase = true) })
        assertFalse(titles.any { it.contains("Search Operator & Command Reference", ignoreCase = true) })
        assertTrue(titles.contains("About"))
        assertTrue(titles.contains("Privacy & Security"))
    }

    @Test
    fun searchHelpFiltersTopicsLive() {
        val results = HelpCatalog.filterTopics("Zero-PII")
        assertTrue(results.any { it.id == "privacy_security" })
    }

    @Test
    fun allShortcutKeysAreUnassignedByDefault() {
        val defaults = ShortcutAction.defaultMap()
        assertEquals(ShortcutAction.entries.size, defaults.size)
        defaults.values.forEach { combo ->
            assertNull(combo)
        }
    }
}
