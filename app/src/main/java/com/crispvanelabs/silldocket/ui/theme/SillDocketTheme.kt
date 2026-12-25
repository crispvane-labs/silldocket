package com.crispvanelabs.silldocket.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.crispvanelabs.silldocket.data.prefs.ThemeMode
import kotlin.math.abs

val PureBlack = Color(0xFF000000)
val PureWhite = Color(0xFFFFFFFF)

private val MonochromeLightColorScheme = lightColorScheme(
    primary = PureBlack,
    onPrimary = PureWhite,
    secondary = PureBlack,
    onSecondary = PureWhite,
    tertiary = PureBlack,
    onTertiary = PureWhite,
    background = PureWhite,
    onBackground = PureBlack,
    surface = PureWhite,
    onSurface = PureBlack,
    surfaceVariant = PureWhite,
    onSurfaceVariant = PureBlack,
    outline = PureBlack,
    outlineVariant = PureBlack,
    error = PureBlack,
    onError = PureWhite
)

private val MonochromeDarkColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    secondary = PureWhite,
    onSecondary = PureBlack,
    tertiary = PureWhite,
    onTertiary = PureBlack,
    background = PureBlack,
    onBackground = PureWhite,
    surface = PureBlack,
    onSurface = PureWhite,
    surfaceVariant = PureBlack,
    onSurfaceVariant = PureWhite,
    outline = PureWhite,
    outlineVariant = PureWhite,
    error = PureWhite,
    onError = PureBlack
)

val LocalIsDarkMonochrome = staticCompositionLocalOf { false }

@Immutable
data class MonochromeButtonTokens(
    val containerColor: Color,
    val contentColor: Color,
    val borderColor: Color?
)

fun resolveButtonTokens(isDark: Boolean, isSelected: Boolean): MonochromeButtonTokens {
    return when {
        !isDark && !isSelected -> MonochromeButtonTokens(
            containerColor = PureBlack,
            contentColor = PureWhite,
            borderColor = null
        )
        !isDark && isSelected -> MonochromeButtonTokens(
            containerColor = PureWhite,
            contentColor = PureBlack,
            borderColor = PureBlack
        )
        isDark && !isSelected -> MonochromeButtonTokens(
            containerColor = PureWhite,
            contentColor = PureBlack,
            borderColor = null
        )
        else -> MonochromeButtonTokens(
            containerColor = PureBlack,
            contentColor = PureWhite,
            borderColor = PureWhite
        )
    }
}

/** Disabled state never introduces grey: colours stay fully opaque black / white. */
fun resolveDisabledButtonTokens(tokens: MonochromeButtonTokens): MonochromeButtonTokens = tokens

fun formatButtonLabel(label: String, isSelected: Boolean): String {

    val trimmed = label.trim()
    if (!isSelected) return trimmed
    return if (trimmed.startsWith("✓")) trimmed else "✓ $trimmed"
}

@Composable
fun SillDocketTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }

    val colorScheme = if (isDark) MonochromeDarkColorScheme else MonochromeLightColorScheme

    CompositionLocalProvider(LocalIsDarkMonochrome provides isDark) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}

@Composable
fun SillDocketButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    enabled: Boolean = true
) {
    val isDark = LocalIsDarkMonochrome.current
    val tokens = resolveButtonTokens(isDark = isDark, isSelected = isSelected)
    val displayText = formatButtonLabel(label = label, isSelected = isSelected)

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = tokens.borderColor?.let { BorderStroke(width = 1.5.dp, color = it) },
        colors = ButtonDefaults.buttonColors(
            containerColor = tokens.containerColor,
            contentColor = tokens.contentColor,
            // Disabled buttons keep the same pure black / white pair: blending with alpha produced
            // mid-grey (not monochrome) and dropped label contrast to roughly 2.8:1.
            disabledContainerColor = resolveDisabledButtonTokens(tokens).containerColor,
            disabledContentColor = resolveDisabledButtonTokens(tokens).contentColor
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { selected = isSelected }
    ) {
        Text(
            text = displayText,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
}

private class OutsideInteractionState {
    var isPointerDown: Boolean = false
    var hasVerticalDragPastSlop: Boolean = false
    var layoutCoordinates: LayoutCoordinates? = null
}

/**
 * Tracks one finger in SCREEN coordinates and reports (once) when it has made a deliberate
 * vertical swipe.
 *
 * Screen space matters: when the keyboard opens, the dialog / content under a finger that is
 * still resting on a lower text box (for example Tags, during a long-press to paste) is moved
 * by the system. In the layout's local coordinates that looks exactly like a vertical drag even
 * though the finger never moved, which used to hide the keyboard again immediately.
 */
internal class OutsideSwipeTracker(private val touchSlopPx: Float) {
    private var startX = 0f
    private var startY = 0f
    private var reported = false

    fun onDown(screenX: Float, screenY: Float) {
        startX = screenX
        startY = screenY
        reported = false
    }

    /** Returns true exactly once per gesture, when the swipe first becomes deliberate. */
    fun onMove(screenX: Float, screenY: Float): Boolean {
        if (reported) return false
        if (isDeliberateVerticalSwipe(screenX - startX, screenY - startY, touchSlopPx)) {
            reported = true
            return true
        }
        return false
    }
}

internal fun isDeliberateVerticalSwipe(
    deltaX: Float,
    deltaY: Float,
    touchSlopPx: Float
): Boolean {
    val verticalThreshold = touchSlopPx * 1.5f
    return abs(deltaY) > verticalThreshold && abs(deltaY) > abs(deltaX)
}

internal fun shouldDismissKeyboardOnNestedScroll(
    isPointerDown: Boolean,
    hasVerticalDragPastSlop: Boolean,
    isUserInputSource: Boolean,
    scrollDeltaY: Float
): Boolean {
    return isPointerDown && hasVerticalDragPastSlop && isUserInputSource && scrollDeltaY != 0f
}

internal fun isOutsideTap(
    deltaX: Float,
    deltaY: Float,
    touchSlopPx: Float
): Boolean {
    return abs(deltaX) <= touchSlopPx && abs(deltaY) <= touchSlopPx
}

fun Modifier.dismissKeyboardOnOutsideInteraction(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val interactionState = remember { OutsideInteractionState() }

    val dismissOnScrollConnection = remember(focusManager, keyboardController, interactionState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Ignore programmatic BringIntoView / IME-resize auto-scrolls when no finger is dragging
                if (shouldDismissKeyboardOnNestedScroll(
                        isPointerDown = interactionState.isPointerDown,
                        hasVerticalDragPastSlop = interactionState.hasVerticalDragPastSlop,
                        isUserInputSource = source == NestedScrollSource.UserInput,
                        scrollDeltaY = available.y
                    )
                ) {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }
                return Offset.Zero
            }
        }
    }

    this
        .nestedScroll(dismissOnScrollConnection)
        .onGloballyPositioned { interactionState.layoutCoordinates = it }
        .pointerInput(focusManager, keyboardController, interactionState) {
            val tracker = OutsideSwipeTracker(viewConfiguration.touchSlop)
            // Local -> screen, so a layout that shifts under a resting finger is not a "swipe".
            fun toScreen(local: Offset): Offset {
                val coordinates = interactionState.layoutCoordinates?.takeIf { it.isAttached }
                return coordinates?.localToScreen(local) ?: local
            }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                interactionState.isPointerDown = true
                interactionState.hasVerticalDragPastSlop = false
                val startPos = toScreen(down.position)
                tracker.onDown(startPos.x, startPos.y)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val screenPos = toScreen(change.position)
                        if (tracker.onMove(screenPos.x, screenPos.y)) {
                            interactionState.hasVerticalDragPastSlop = true
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    }
                } finally {
                    interactionState.isPointerDown = false
                    interactionState.hasVerticalDragPastSlop = false
                }
            }
        }
        .pointerInput(focusManager, keyboardController) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = true,
                    pass = PointerEventPass.Final
                )
                val startPos = down.position
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        val delta = change.position - startPos
                        if (!change.isConsumed && isOutsideTap(delta.x, delta.y, slop)) {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                        break
                    }
                }
            }
        }
}
