package com.orderafk.sadetv.ui.touch

import androidx.activity.compose.BackHandler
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
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.AspectMode
import com.orderafk.sadetv.player.PlaybackAction
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.ui.AutoHideEffect
import com.orderafk.sadetv.ui.CardShape
import com.orderafk.sadetv.ui.ChannelLogo
import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.FullscreenEffect
import com.orderafk.sadetv.ui.MutedBadge
import com.orderafk.sadetv.ui.PlayerActions
import com.orderafk.sadetv.ui.PlayerUiState
import com.orderafk.sadetv.ui.label
import com.orderafk.sadetv.ui.theme.SadeTvDimens
import kotlinx.coroutines.delay

private val OverlayColor = Color(0xD9000000)

/** Where all eight buttons fit side by side. */
private val WideLayoutMinWidth = 760.dp

/** Where they also have room for "Kanal Listesi". */
private val FullLabelsMinWidth = 1000.dp

/** How long the name of the new picture shape stays on screen. */
private const val ASPECT_NOTICE_MS = 2_000L

private enum class Panel { CHANNELS, QUALITY }

/** @param video the video surface, drawn below everything else. */
@Composable
internal fun PlayerScreen(state: PlayerUiState, actions: PlayerActions, video: @Composable () -> Unit) {
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    var interactions by remember { mutableIntStateOf(0) }
    var aspectTapped by remember { mutableStateOf(false) }
    var aspectNotice by remember { mutableStateOf<AspectMode?>(null) }

    val playback = state.playback
    // Nothing to watch: keep "Geri" and the channel list in reach.
    val pinned = playback is PlaybackState.Failed || playback is PlaybackState.Paused

    FullscreenEffect(keepScreenOn = !pinned && playback != PlaybackState.Idle)
    AutoHideEffect(controlsVisible && !pinned && panel == null, interactions) { controlsVisible = false }
    LaunchedEffect(state.aspectMode) {
        // Not for the stored mode, which arrives without anyone asking for it.
        if (aspectTapped) {
            aspectNotice = state.aspectMode
            delay(ASPECT_NOTICE_MS)
            aspectNotice = null
        }
    }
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
                aspectMode = state.aspectMode,
                isPlaying = playback.isActive,
                isMuted = state.isMuted,
                onTogglePause = { interactions++; actions.onTogglePause() },
                onToggleMute = { interactions++; actions.onToggleMute() },
                onPrevious = { interactions++; actions.onPrevious() },
                onNext = { interactions++; actions.onNext() },
                onOpenChannels = { interactions++; panel = Panel.CHANNELS },
                onOpenQuality = { interactions++; panel = Panel.QUALITY },
                onCycleAspect = {
                    interactions++
                    aspectTapped = true
                    actions.onCycleAspectMode()
                },
                onToggleFavorite = {
                    interactions++
                    state.channel?.let { actions.onToggleFavorite(it.id) }
                },
            )
        } else if (state.isMuted) {
            MutedBadge(
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp),
            )
        }

        StatusMessage(playback, actions::onPlaybackAction)
        aspectNotice?.let { AspectNotice(it) }

        when (panel) {
            Panel.CHANNELS -> SidePanel(stringResource(R.string.channel_list), onClose = { panel = null }) {
                ChannelList(state.playlist, state.channel?.id) { id ->
                    panel = null
                    actions.onZap(id)
                }
            }
            Panel.QUALITY -> SidePanel(stringResource(R.string.quality), onClose = { panel = null }) {
                Column {
                    for (option in state.policy.options) {
                        PanelRow(selected = option == state.quality, onClick = {
                            panel = null
                            actions.onSelectQuality(option)
                        }) {
                            Text(option.label(state.policy), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            null -> Unit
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
    aspectMode: AspectMode,
    isPlaying: Boolean,
    isMuted: Boolean,
    onTogglePause: () -> Unit,
    onToggleMute: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenQuality: () -> Unit,
    onCycleAspect: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val previous = @Composable { row: RowScope ->
        row.ControlButton(R.drawable.ic_previous, stringResource(R.string.previous_channel), onPrevious)
    }
    val next = @Composable { row: RowScope ->
        row.ControlButton(R.drawable.ic_next, stringResource(R.string.next_channel), onNext)
    }
    val pauseAndMute = @Composable { row: RowScope ->
        row.ControlButton(
            icon = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
            label = stringResource(if (isPlaying) R.string.pause else R.string.play),
            onClick = onTogglePause,
        )
        row.ControlButton(
            icon = if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_on,
            label = stringResource(if (isMuted) R.string.sound_off_short else R.string.sound_on),
            onClick = onToggleMute,
            description = stringResource(if (isMuted) R.string.unmute else R.string.mute),
            tint = if (isMuted) MaterialTheme.colorScheme.primary else Color.White,
        )
    }
    val aspect = @Composable { row: RowScope ->
        row.ControlButton(
            icon = R.drawable.ic_aspect,
            label = stringResource(R.string.aspect),
            onClick = onCycleAspect,
            description = stringResource(R.string.aspect_current, stringResource(aspectMode.label)),
        )
    }
    val others = @Composable { row: RowScope ->
        row.ControlButton(
            icon = R.drawable.ic_list,
            label = stringResource(
                if (width >= FullLabelsMinWidth) R.string.channel_list else R.string.channel_list_short,
            ),
            onClick = onOpenChannels,
            description = stringResource(R.string.channel_list),
        )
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
        val spacing = Arrangement.spacedBy(if (width >= FullLabelsMinWidth) 12.dp else 8.dp)
        if (width >= WideLayoutMinWidth) {
            Row(horizontalArrangement = spacing) {
                previous(this)
                pauseAndMute(this)
                aspect(this)
                others(this)
                next(this)
            }
        } else {
            // Eight buttons side by side would be too small on a phone.
            Row(horizontalArrangement = spacing) {
                previous(this)
                pauseAndMute(this)
                next(this)
            }
            Row(horizontalArrangement = spacing) {
                aspect(this)
                others(this)
            }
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

/** Names the new picture shape for a moment, because a matching picture looks the same in all of them. */
@Composable
private fun BoxScope.AspectNotice(mode: AspectMode) {
    Surface(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .safeDrawingPadding()
            .padding(top = 104.dp) // Below the bar with the channel name.
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = Color.White,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
    ) {
        Text(
            text = stringResource(R.string.aspect_current, stringResource(mode.label)),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
            style = MaterialTheme.typography.titleLarge,
        )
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
