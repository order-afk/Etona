package com.orderafk.sadetv.ui.tv

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.orderafk.sadetv.ui.CardShape
import com.orderafk.sadetv.ui.theme.SadeTvDimens

/** Panels let a hint of the picture through, but never at the cost of readable text. */
internal const val PANEL_ALPHA = 0.92f

private const val PRESSED_ALPHA = 0.16f

/** Kept free around the focused item when scrolling to it: its border and a hint of what follows. */
private val ScrollMargin = 24.dp

/**
 * Every button, tab and row of the TV UI. The focused one has a 3dp border and
 * is slightly larger. There is no ripple: it also tints the focused item, which
 * would make its text harder to read than all others.
 *
 * Deliberately not a tv-material Button or Surface: those react to the remote
 * only. This one also reacts to a finger or mouse, so that nobody who picks
 * "TV Box" on a tablet gets stuck.
 *
 * @param selected null for plain buttons, otherwise whether this option is active.
 */
@Composable
internal fun TvItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    enabled: Boolean = true,
    role: Role = Role.Button,
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: Color = MaterialTheme.colorScheme.onSurface,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(12.dp),
    minHeight: Dp = SadeTvDimens.MinTouchTarget,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    body: @Composable RowScope.() -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val active = selected == true
    val pressed by interactions.collectIsPressedAsState()
    val textColor = if (active) colors.onPrimaryContainer else content
    val fill = if (active) colors.primaryContainer else container
    Row(
        modifier = modifier
            .graphicsLayer {
                val scale = if (focused) SadeTvDimens.TV_FOCUS_SCALE else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(CardShape)
            .background(if (pressed) textColor.copy(alpha = PRESSED_ALPHA).compositeOver(fill) else fill)
            .then(
                if (focused) {
                    Modifier.border(SadeTvDimens.TvFocusBorder, colors.border, CardShape)
                } else {
                    // The fill alone hardly differs from a panel over a dark picture.
                    Modifier.border(1.dp, colors.borderVariant, CardShape)
                },
            )
            .semantics { if (selected != null) this.selected = selected }
            .clickable(interactions, null, enabled, role = role, onClick = onClick)
            .heightIn(min = minHeight)
            .padding(contentPadding),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides textColor) { body() }
    }
}

/** Filled for the recommended choice, plain otherwise. */
@Composable
internal fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    TvItem(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        // Not the yellow or blue of the focus border, which would vanish on it.
        container = if (primary) colors.secondaryContainer else colors.surfaceVariant,
        content = if (primary) colors.onSecondaryContainer else colors.onSurface,
        horizontalArrangement = Arrangement.Center,
    ) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

/** One line that is cut off with an ellipsis. */
@Composable
internal fun TvLine(text: String, style: TextStyle, modifier: Modifier = Modifier) =
    Text(text, modifier, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** Text color and scrolling for everything placed directly on a panel. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvPanelContent(content: @Composable () -> Unit) {
    val margin = with(LocalDensity.current) { ScrollMargin.toPx() }
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        LocalBringIntoViewSpec provides remember(margin) { MarginBringIntoViewSpec(margin) },
        content = content,
    )
}

/** Scrolls no further than needed to show the whole item and [margin] pixels around it. */
@OptIn(ExperimentalFoundationApi::class)
private class MarginBringIntoViewSpec(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val before = offset - margin
        val after = offset + size + margin - containerSize
        return when {
            before < 0 && after > 0 -> 0f // Larger than the screen.
            before < 0 -> before
            after > 0 -> after
            else -> 0f
        }
    }
}

/** Reacts to a finger only; the remote has its own keys for the same actions. */
internal fun Modifier.onTap(onTap: (xFraction: Float) -> Unit): Modifier = pointerInput(onTap) {
    detectTapGestures { onTap(it.x / size.width.coerceAtLeast(1)) }
}

/** Swallows taps so that they do not reach what lies behind a panel. */
internal fun Modifier.blockTaps(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/**
 * Focuses the target if it is on screen. Returns false otherwise, where
 * [FocusRequester.requestFocus] would crash the app.
 */
internal fun FocusRequester.tryRequestFocus(): Boolean = try {
    requestFocus(FocusDirection.Enter)
} catch (_: IllegalStateException) {
    false
}

/** Frames to wait for an item to appear after scrolling to it. */
private const val FOCUS_ATTEMPTS = 5

/** As [tryRequestFocus], for a target that may only appear with one of the next frames. */
internal suspend fun FocusRequester.awaitFocus(): Boolean {
    repeat(FOCUS_ATTEMPTS) {
        if (tryRequestFocus()) return true
        withFrameNanos { }
    }
    return false
}

/** The pressed key, or null for key releases. */
internal val KeyEvent.pressedKey: Key?
    get() = key.takeIf { type == KeyEventType.KeyDown }

/** True while a held-down key repeats. */
internal val KeyEvent.isRepeat: Boolean
    get() = nativeKeyEvent.repeatCount > 0
