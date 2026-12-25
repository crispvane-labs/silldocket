package com.crispvanelabs.silldocket.ui.theme

import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun keyboardDismissIgnoresProgrammaticBringIntoViewScrollAndHorizontalTextDrags() {
        // Programmatic BringIntoView scroll after tapping Tags (finger already lifted) must NOT hide keyboard
        assertFalse(
            shouldDismissKeyboardOnNestedScroll(
                isPointerDown = false,
                hasVerticalDragPastSlop = false,
                isUserInputSource = true,
                scrollDeltaY = -120f
            )
        )
        // Deliberate active user vertical drag SHOULD hide keyboard
        assertTrue(
            shouldDismissKeyboardOnNestedScroll(
                isPointerDown = true,
                hasVerticalDragPastSlop = true,
                isUserInputSource = true,
                scrollDeltaY = -40f
            )
        )
        // Small tap jitter or horizontal cursor drag inside a textbox must NOT hide keyboard
        assertFalse(isDeliberateVerticalSwipe(deltaX = 4f, deltaY = 12f, touchSlopPx = 24f))
        assertFalse(isDeliberateVerticalSwipe(deltaX = 90f, deltaY = 40f, touchSlopPx = 24f))
        // Clear vertical swipe beyond 1.5x touch slop SHOULD hide keyboard
        assertTrue(isDeliberateVerticalSwipe(deltaX = 10f, deltaY = 48f, touchSlopPx = 24f))
    }
}
