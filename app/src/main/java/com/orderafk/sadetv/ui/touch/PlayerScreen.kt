package com.orderafk.sadetv.ui.touch

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.VideoQuality
import com.orderafk.sadetv.player.PlaybackAction
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.PlayerUiState
import com.orderafk.sadetv.ui.theme.SadeTvDimens
import kotlinx.coroutines.delay

private val OverlayColor = Color(0xD9000000)
private val WideLayoutMinWidth = 520.dp

private enum class Panel { CHANNELS, QUALITY }

/** What the player screen can ask for; implemented by the view model. */
internal interface PlayerActions {
    fun onPrevious()
    fun onNext()
    fun onZap(channelId: String)
    fun onSelectQuality(quality: VideoQuality)
    fun onToggleFavorite(channelId: String)
    fun onPlaybackAction(action: PlaybackAction)
    fun onExit()
}

/** @param video the video surface, drawn below everything else. */
@Composable
internal fun PlayerScreen(state: PlayerUiState, actions: PlayerActions, video: @Composable () -> Unit) {
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    var interactions by remember { mutableIntStateOf(0) }

    val playback = state.playback
    // Nothing to watch: keep "Geri" and the channel list in reach.
    val pinned = playback is PlaybackState.Failed || playback is PlaybackState.Paused

    FullscreenEffect(keepScreenOn = !pinned && playback != PlaybackState.Idle)
    AutoHideEffect(controlsVisible && !pinned && panel == null, interactions) { controlsVisible = false }
    BackHandler { if (panel != null) panel = null else actions.onExit() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        video()
        // Sits above the video view, which would otherwise swallow the taps.
        Box(
            Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.toggle_controls),
            ) { controlsVisible = !controlsVisible },
        )

        if (controlsVisible || pinned) {
            TopOverlay(state.channel, onBack = actions::onExit)
            BottomOverlay(
                isFavorite = state.channel?.isFavorite == true,
                onPrevious = { interactions++; actions.onPrevious() },
                onNext = { interactions++; actions.onNext() },
                onOpenChannels = { interactions++; panel = Panel.CHANNELS },
                onOpenQuality = { interactions++; panel = Panel.QUALITY },
                onToggleFavorite = {
                    interactions++
                    state.channel?.let { actions.onToggleFavorite(it.id) }
                },
            )
        }

        StatusMessage(playback, actions::onPlaybackAction)

        when (panel) {
            Panel.CHANNELS -> SidePanel(stringResource(R.string.channel_list), onClose = { panel = null }) {
                ChannelList(state.playlist, state.channel?.id) { id ->
                    panel = null
                    actions.onZap(id)
                }
            }
            Panel.QUALITY -> SidePanel(stringResource(R.string.quality), onClose = { panel = null }) {
                Column {
                    for (option in state.mode.qualityOptions) {
                        PanelRow(selected = option == state.quality, onClick = {
                            panel = null
                            actions.onSelectQuality(option)
                        }) {
                            Text(
                                stringResource(state.mode.labelFor(option)),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }
            }
            null -> Unit
        }
    }
}

// ----------------------------------------------------------------- Effects

/** Hides the system bars while shown, and keeps the screen on while [keepScreenOn]. */
@Composable
private fun FullscreenEffect(keepScreenOn: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(window, keepScreenOn) {
        if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/** Every change of [interactions] starts the wait again. */
@Composable
private fun AutoHideEffect(active: Boolean, interactions: Int, onHide: () -> Unit) {
    // Longer for people who use accessibility services or asked for more time.
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = SadeTvDimens.OVERLAY_AUTO_HIDE_MS,
        containsIcons = true,
        containsText = true,
        containsControls = true,
    ) ?: SadeTvDimens.OVERLAY_AUTO_HIDE_MS
    LaunchedEffect(active, interactions) {
        if (active) {
            delay(timeout)
            onHide()
        }
    }
}

// ---------------------------------------------------------------- Controls

@Composable
private fun BoxScope.TopOverlay(channel: ChannelUi?, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .background(OverlayColor)
            .safeDrawingPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onBack,
            shape = CardShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = Color.White,
        ) {
            Row(
                modifier = Modifier.heightIn(min = SadeTvDimens.MinTouchTarget).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = null, Modifier.size(28.dp))
                Text(stringResource(R.string.back), style = MaterialTheme.typography.titleMedium)
            }
        }
        if (channel != null) {
            Column(Modifier.weight(1f)) {
                OverlayLine(channel.name, MaterialTheme.typography.titleLarge)
                channel.now?.let {
                    OverlayLine(stringResource(R.string.now_playing, it), MaterialTheme.typography.bodyMedium)
                }
                channel.next?.let {
                    OverlayLine(stringResource(R.string.next_playing, it), MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun OverlayLine(text: String, style: androidx.compose.ui.text.TextStyle) {
    Text(text, color = Color.White, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun BoxScope.BottomOverlay(
    isFavorite: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenQuality: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val previous = @Composable { row: RowScope ->
        row.ControlButton(R.drawable.ic_previous, stringResource(R.string.previous_channel), onPrevious)
    }
    val next = @Composable { row: RowScope ->
        row.ControlButton(R.drawable.ic_next, stringResource(R.string.next_channel), onNext)
    }
    val others = @Composable { row: RowScope ->
        row.ControlButton(R.drawable.ic_list, stringResource(R.string.channel_list), onOpenChannels)
        row.ControlButton(R.drawable.ic_quality, stringResource(R.string.quality), onOpenQuality)
        row.ControlButton(
            icon = if (isFavorite) R.drawable.ic_star else R.drawable.ic_star_outline,
            label = stringResource(R.string.favorite),
            onClick = onToggleFavorite,
            description = stringResource(if (isFavorite) R.string.remove_favorite else R.string.add_favorite),
            tint = if (isFavorite) MaterialTheme.colorScheme.primary else Color.White,
        )
    }
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(OverlayColor)
            .safeDrawingPadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val spacing = Arrangement.spacedBy(12.dp)
        val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
        if (width >= WideLayoutMinWidth) {
            Row(horizontalArrangement = spacing) {
                previous(this)
                others(this)
                next(this)
            }
        } else {
            // Five buttons side by side would be too small on a phone.
            Row(horizontalArrangement = spacing) {
                previous(this)
                next(this)
            }
            Row(horizontalArrangement = spacing) { others(this) }
        }
    }
}

@Composable
private fun RowScope.ControlButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    description: String = label,
    tint: Color = Color.White,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.weight(1f).semantics { contentDescription = description },
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.heightIn(min = 72.dp).padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(32.dp), tint = tint)
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ------------------------------------------------------------------ Status

/** A slim banner while the app helps itself; a card with buttons when the user must act. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.StatusMessage(playback: PlaybackState, onAction: (PlaybackAction) -> Unit) {
    val message = playback.message ?: return
    Surface(
        modifier = Modifier
            .align(Alignment.Center)
            .padding(24.dp)
            .widthIn(max = 560.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = Color.White,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(message),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (playback.actions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    playback.actions.forEachIndexed { index, action ->
                        val label = stringResource(action.label)
                        if (index == 0) {
                            PrimaryButton(label, onClick = { onAction(action) })
                        } else {
                            SecondaryButton(label, onClick = { onAction(action) })
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Panels

/** Right-hand panel over the running video; a tap outside closes it. */
@Composable
private fun BoxScope.SidePanel(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClickLabel = stringResource(R.string.close),
            onClick = onClose,
        ),
    )
    Surface(
        // Consumes taps between the rows, which would otherwise close the panel.
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .widthIn(max = 400.dp)
            .fillMaxWidth(0.88f)
            .clickable(remember { MutableInteractionSource() }, indication = null) { },
        color = MaterialTheme.colorScheme.surface,
        contentColor = Color.White,
    ) {
        Column(Modifier.safeDrawingPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                SecondaryButton(stringResource(R.string.close), onClose)
            }
            Box(Modifier.padding(top = 12.dp)) { content() }
        }
    }
}

@Composable
private fun ChannelList(channels: List<ChannelUi>, currentId: String?, onSelect: (String) -> Unit) {
    val current = remember { channels.indexOfFirst { it.id == currentId } }
    // Opens with the current channel in view, one row of context above it.
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
    LazyColumn(state = listState) {
        items(channels, key = { it.id }, contentType = { "channel" }) { channel ->
            PanelRow(selected = channel.id == currentId, onClick = { onSelect(channel.id) }) {
                ChannelLogo(
                    name = channel.name,
                    logo = channel.logo,
                    monogramStyle = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.size(width = 72.dp, height = 52.dp),
                )
                Column(Modifier.padding(start = 12.dp)) {
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    channel.now?.let {
                        Text(
                            stringResource(R.string.now_playing, it),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelRow(selected: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = CardShape,
        color = if (selected) colors.primaryContainer else colors.surfaceVariant,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = if (selected) BorderStroke(3.dp, colors.primary) else null,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
