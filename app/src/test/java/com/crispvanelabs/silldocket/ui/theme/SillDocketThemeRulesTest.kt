package com.crispvanelabs.silldocket.ui.theme

import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SillDocketThemeRulesTest {

    @Test
    fun lightModeUnselectedButtonUsesBlackBgAndWhiteText() {
        val tokens = resolveButtonTokens(isDark = false, isSelected = false)
        assertEquals(PureBlack, tokens.containerColor)
        assertEquals(PureWhite, tokens.contentColor)
        assertNull(tokens.borderColor)
    }

    @Test
    fun lightModeSelectedButtonUsesWhiteBgBlackTextAndBlackOutline() {
        val tokens = resolveButtonTokens(isDark = false, isSelected = true)
        assertEquals(PureWhite, tokens.containerColor)
        assertEquals(PureBlack, tokens.contentColor)
        assertEquals(PureBlack, tokens.borderColor)
    }

    @Test
    fun darkModeUnselectedButtonUsesWhiteBgAndBlackText() {
        val tokens = resolveButtonTokens(isDark = true, isSelected = false)
        assertEquals(PureWhite, tokens.containerColor)
        assertEquals(PureBlack, tokens.contentColor)
        assertNull(tokens.borderColor)
    }

    @Test
    fun darkModeSelectedButtonUsesBlackBgWhiteTextAndWhiteOutline() {
        val tokens = resolveButtonTokens(isDark = true, isSelected = true)
        assertEquals(PureBlack, tokens.containerColor)
        assertEquals(PureWhite, tokens.contentColor)
        assertEquals(PureWhite, tokens.borderColor)
    }

    @Test
    fun formatButtonLabelAddsSingleTickOnlyWhenSelected() {
        assertEquals("Auto mode", formatButtonLabel("Auto mode", isSelected = false))
        assertEquals("✓ Auto mode", formatButtonLabel("Auto mode", isSelected = true))
        assertEquals("✓ Auto mode", formatButtonLabel("✓ Auto mode", isSelected = true))
    }

    @Test
    fun themeModeParsesValidAndUnknownValuesSafely() {
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStorageValue("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStorageValue("DARK"))
        assertEquals(ThemeMode.AUTO, ThemeMode.fromStorageValue("auto"))
        assertEquals(ThemeMode.AUTO, ThemeMode.fromStorageValue(null))
        assertEquals(ThemeMode.AUTO, ThemeMode.fromStorageValue("invalid"))
    }
}
