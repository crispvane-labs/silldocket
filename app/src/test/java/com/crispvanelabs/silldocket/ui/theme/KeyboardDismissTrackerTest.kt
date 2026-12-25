package com.crispvanelabs.silldocket.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit regression tests for dismissKeyboardOnOutsideInteraction(): a lower text box such as Tags
 * must never lose the keyboard because the layout moved under a resting finger, while a real
 * vertical swipe still dismisses it.
 */
class KeyboardDismissTrackerTest {

    private val slop = 24f

    @Test
    fun layoutShiftingUnderAStationaryFingerIsNotASwipe() {
        // Finger rests on the Tags box at screen (200, 1500). The keyboard opens and the dialog
        // slides up by 600 px, so the same finger is now at LOCAL y = 2100 inside the dialog.
        val tracker = OutsideSwipeTracker(slop)
        val dialogTopBefore = 300f
        val dialogTopAfter = -300f
        val fingerScreenY = 1500f

        val localBefore = fingerScreenY - dialogTopBefore
        val localAfter = fingerScreenY - dialogTopAfter
        // Local coordinates alone look like a 600 px vertical drag (the pre-fix behaviour) ...
        assertTrue(isDeliberateVerticalSwipe(0f, localAfter - localBefore, slop))

        // ... but tracked in screen space the finger has not moved, so nothing is dismissed.
        tracker.onDown(200f, localBefore + dialogTopBefore)
        assertFalse(tracker.onMove(200f, localAfter + dialogTopAfter))
        assertFalse(tracker.onMove(203f, localAfter + dialogTopAfter + 5f))
    }

    @Test
    fun deliberateVerticalSwipeDismissesExactlyOncePerGesture() {
        val tracker = OutsideSwipeTracker(slop)
        tracker.onDown(100f, 800f)
        assertFalse(tracker.onMove(102f, 810f))   // jitter
        assertFalse(tracker.onMove(100f, 836f))   // exactly 1.5x slop is not yet past the threshold
        assertTrue(tracker.onMove(100f, 837f))    // past 1.5x slop
        assertFalse(tracker.onMove(100f, 900f))   // already reported
        assertFalse(tracker.onMove(100f, 400f))

        tracker.onDown(100f, 800f)                 // next gesture reports again (upward swipe)
        assertTrue(tracker.onMove(105f, 700f))
    }

    @Test
    fun horizontalCursorDragsAndDiagonalSelectionNeverDismiss() {
        val tracker = OutsideSwipeTracker(slop)
        tracker.onDown(100f, 800f)
        assertFalse(tracker.onMove(400f, 830f))
        assertFalse(tracker.onMove(180f, 870f))    // more horizontal than vertical
    }

    @Test
    fun outsideTapOnlyTriggersWithinTouchSlop() {
        assertTrue(isOutsideTap(0f, 0f, slop))
        assertTrue(isOutsideTap(slop, slop, slop))
        assertFalse(isOutsideTap(slop + 1f, 0f, slop))
        assertFalse(isOutsideTap(0f, slop + 1f, slop))
    }

    @Test
    fun disabledButtonsStayPureMonochromeAndFullyOpaque() {
        for (isDark in listOf(false, true)) {
            for (isSelected in listOf(false, true)) {
                val tokens = resolveButtonTokens(isDark = isDark, isSelected = isSelected)
                val disabled = resolveDisabledButtonTokens(tokens)
                listOf(disabled.containerColor, disabled.contentColor).forEach { colour ->
                    assertEquals(1f, colour.alpha, 0f)
                    assertTrue(colour == PureBlack || colour == PureWhite)
                }
                assertTrue(disabled.containerColor != disabled.contentColor)
            }
        }
    }
}
