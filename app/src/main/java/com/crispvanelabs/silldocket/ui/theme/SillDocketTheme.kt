package com.crispvanelabs.silldocket.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.crispvanelabs.silldocket.data.prefs.ThemeMode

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
            disabledContainerColor = tokens.containerColor.copy(alpha = 0.5f),
            disabledContentColor = tokens.contentColor.copy(alpha = 0.7f)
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

fun Modifier.dismissKeyboardOnOutsideInteraction(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val dismissOnScrollConnection = remember(focusManager, keyboardController) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available != Offset.Zero) {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }
                return Offset.Zero
            }
        }
    }

    this
        .nestedScroll(dismissOnScrollConnection)
        .pointerInput(focusManager, keyboardController) {
            detectTapGestures(
                onTap = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }
            )
        }
        .pointerInput(focusManager, keyboardController) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startPos = down.position
                var dismissed = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    if (!dismissed && !change.isConsumed && (change.position - startPos).getDistance() > slop) {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        dismissed = true
                    }
                }
            }
        }
}
