package com.orderafk.sadetv.ui.tv

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.player.PlaybackAction
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.ui.AutoHideEffect
import com.orderafk.sadetv.ui.CardShape
import com.orderafk.sadetv.ui.ChannelLogo
import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.FullscreenEffect
import com.orderafk.sadetv.ui.HomeUiState
import com.orderafk.sadetv.ui.MutedBadge
import com.orderafk.sadetv.ui.PlayerActions
import com.orderafk.sadetv.ui.PlayerUiState
import kotlinx.coroutines.delay

/** What lies over the picture. At most one at a time. */
internal enum class TvOverlay { NONE, DRAWER, MENU, SETTINGS }

/** What the TV player can ask for beyond the Touch player. */
internal interface TvPlayerActions : PlayerActions {
    fun onSelectCategory(categoryId: String)

    /** For remotes with separate keys. Each does nothing if it is already so. */
    fun onPause()
    fun onResume()

    /** The drawer is about to open: show the tab of the channel on air. */
    fun onOpenDrawer()
    fun onThemeMode(mode: ThemeMode)
}

internal const val INFO_BAR_TAG = "info_bar"
private const val EXIT_CONFIRM_MS = 2_000L

/**
 * Fullscreen TV with the G10 key map (SPEC §4.2). Without an overlay the root
 * itself holds the focus and handles the keys; every overlay takes the focus
 * and returns it when it closes.
 *
 * @param video the video surface, drawn below everything else.
 * @param settings drawn over everything; call the parameter to close it. The number
 *   changes whenever the settings must take the focus back.
 */
@Composable
internal fun TvPlayerScreen(
    state: PlayerUiState,
    home: HomeUiState,
    themeMode: ThemeMode,
    actions: TvPlayerActions,
    video: @Composable () -> Unit,
    settings: @Composable (refocus: Int, onClose: () -> Unit) -> Unit,
) {
    var overlay by rememberSaveable { mutableStateOf(TvOverlay.NONE) }
    var infoVisible by rememberSaveable { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    var exitArmed by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    var refocus by remember { mutableIntStateOf(0) }

    val playback = state.playback
    // Nothing to watch: keep the channel name and the buttons in view.
    val pinned = playback is PlaybackState.Failed || playback is PlaybackState.Paused

    fun showInfo() {
        interactions++
        infoVisible = true
    }

    fun openDrawer() {
        actions.onOpenDrawer()
        overlay = TvOverlay.DRAWER
    }

    FullscreenEffect(keepScreenOn = !pinned)
    AutoHideEffect(infoVisible && !pinned && overlay == TvOverlay.NONE, interactions) { infoVisible = false }
    LaunchedEffect(state.channel?.id) { showInfo() }
    LaunchedEffect(overlay) {
        if (overlay == TvOverlay.NONE) rootFocus.tryRequestFocus() else exitArmed = false
    }
    // Buttons lose the focus when a finger is used, and can only take it again once the remote is back.
    val inputMode = LocalInputModeManager.current.inputMode
    LaunchedEffect(inputMode, rootFocused) {
        if (inputMode == InputMode.Keyboard && rootFocused && overlay != TvOverlay.NONE) refocus++
    }
    LaunchedEffect(exitArmed) {
        if (exitArmed) {
            delay(EXIT_CONFIRM_MS)
            exitArmed = false
        }
    }
    BackHandler {
        when {
            overlay != TvOverlay.NONE -> overlay = TvOverlay.NONE
            exitArmed -> actions.onExit()
            else -> exitArmed = true
        }
    }

    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Before any overlay sees them. Android must not see them either, neither press nor
            // release: it would change the volume of the device or look for another player.
            .onPreviewKeyEvent { event ->
                val action: () -> Unit = when (event.key) {
                    Key.MediaPlayPause -> actions::onTogglePause
                    Key.MediaPlay -> actions::onResume
                    Key.MediaPause -> actions::onPause
                    Key.VolumeMute -> actions::onToggleMute
                    else -> return@onPreviewKeyEvent false
                }
                if (event.pressedKey != null && !event.isRepeat) {
                    showInfo()
                    action()
                }
                true
            }
            .onKeyEvent { event ->
                val key = event.pressedKey ?: return@onKeyEvent false
                if (key == Key.Back) {
                    // Unclaimed, Compose would use it to move the focus out of the panel
                    // instead, and no BackHandler, here or in the panel, would hear of it.
                    if (!event.isRepeat) backDispatcher?.onBackPressed()
                    return@onKeyEvent true
                }
                if (overlay != TvOverlay.NONE) {
                    // The overlay lost its focus, e.g. because the focused row is gone: give it back.
                    if (rootFocused && key in NAVIGATION_KEYS) refocus++
                    return@onKeyEvent rootFocused && key in NAVIGATION_KEYS
                }
                val action: () -> Unit = when (key) {
                    Key.DirectionUp, Key.ChannelUp -> ({ showInfo(); actions.onNext() })
                    Key.DirectionDown, Key.ChannelDown -> ({ showInfo(); actions.onPrevious() })
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionLeft -> ::openDrawer
                    Key.DirectionRight -> ({ overlay = TvOverlay.MENU })
                    else -> return@onKeyEvent false
                }
                // One press is one channel, however long the button is held.
                if (!event.isRepeat) action()
                true
            }
            .onFocusChanged { rootFocused = it.isFocused }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        video()
        // Without a remote: the left half opens the channels, the right half the menu.
        Box(Modifier.fillMaxSize().onTap { x -> if (x < 0.5f) openDrawer() else overlay = TvOverlay.MENU })

        // An open panel would cover half of it.
        if (overlay == TvOverlay.NONE && (infoVisible || pinned)) state.channel?.let { InfoBar(it) }
        if (overlay == TvOverlay.NONE && state.isMuted) {
            MutedBadge(
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.TopEnd).padding(32.dp),
            )
        }
        StatusCard(
            playback = playback,
            enabled = overlay == TvOverlay.NONE,
            rootFocused = rootFocused,
            // Centered in the part of the screen that no panel covers.
            modifier = Modifier.padding(
                start = if (overlay == TvOverlay.DRAWER) DrawerWidth else 0.dp,
                end = if (overlay == TvOverlay.MENU) QuickMenuWidth else 0.dp,
            ),
            onAction = actions::onPlaybackAction,
            onLeft = ::openDrawer,
            onRight = { overlay = TvOverlay.MENU },
            onLeaving = { rootFocus.tryRequestFocus() },
        )
        if (exitArmed) ExitHint()

        val close = { overlay = TvOverlay.NONE }
        when (overlay) {
            TvOverlay.NONE -> Unit
            TvOverlay.DRAWER -> ChannelDrawer(
                state = home,
                currentId = state.channel?.id,
                refocus = refocus,
                onSelectCategory = actions::onSelectCategory,
                onSelectChannel = { id ->
                    close()
                    showInfo()
                    actions.onZap(id)
                },
                onClose = close,
            )
            TvOverlay.MENU -> QuickMenu(
                state = state,
                themeMode = themeMode,
                refocus = refocus,
                actions = actions,
                onOpenSettings = { overlay = TvOverlay.SETTINGS },
                onClose = close,
            )
            TvOverlay.SETTINGS -> settings(refocus, close)
        }
    }
}

private val NAVIGATION_KEYS = setOf(
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight,
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
)

/** Channel, current and next program at the bottom of the screen. */
@Composable
private fun BoxScope.InfoBar(channel: ChannelUi) = TvPanelContent {
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .testTag(INFO_BAR_TAG)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = PANEL_ALPHA))
            .padding(horizontal = 40.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(
            name = channel.name,
            logo = channel.logo,
            monogramStyle = MaterialTheme.typography.titleLarge,
            modifier = Modifier.size(width = 112.dp, height = 72.dp),
        )
        Column(Modifier.weight(1f)) {
            TvLine(channel.name, MaterialTheme.typography.titleMedium) // 20sp bold
            channel.now?.let {
                TvLine(stringResource(R.string.now_playing, it), MaterialTheme.typography.bodyMedium)
            }
            channel.next?.let {
                TvLine(stringResource(R.string.next_playing, it), MaterialTheme.typography.bodySmall)
            }
        }
        Text(stringResource(R.string.tv_key_hint), style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Tells what the player is doing. When the user must act, the first button has
 * the focus. Up and down still change the channel, and moving past the outer
 * buttons opens the channel list or the menu, as everywhere else.
 */
@Composable
private fun StatusCard(
    playback: PlaybackState,
    enabled: Boolean,
    rootFocused: Boolean,
    onAction: (PlaybackAction) -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onLeaving: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Idle lasts only until the channel list is read.
    val message = if (playback == PlaybackState.Idle) R.string.loading else playback.message ?: return
    val buttonFocus = remember { List(PlaybackAction.entries.size) { FocusRequester() } }
    var focusedIndex by remember { mutableIntStateOf(0) }
    var hasFocus by remember { mutableStateOf(false) }
    val actions = playback.actions

    // The last two keys take the focus back after a finger was used.
    LaunchedEffect(actions, enabled, LocalInputModeManager.current.inputMode, rootFocused) {
        when {
            !enabled -> Unit
            actions.isEmpty() -> onLeaving()
            !hasFocus -> buttonFocus[0].tryRequestFocus()
        }
    }

    CenteredPanel(modifier) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 560.dp)
                .clip(CardShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(2.dp, MaterialTheme.colorScheme.borderVariant, CardShape)
                .padding(horizontal = 32.dp, vertical = 24.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(
                text = stringResource(message),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (actions.isNotEmpty()) {
                Row(
                    modifier = Modifier.onFocusChanged { hasFocus = it.hasFocus }.onKeyEvent { event ->
                        val target = when (event.pressedKey) {
                            Key.DirectionLeft -> focusedIndex - 1
                            Key.DirectionRight -> focusedIndex + 1
                            else -> return@onKeyEvent false
                        }
                        when {
                            target in actions.indices -> buttonFocus[target].tryRequestFocus()
                            event.isRepeat -> Unit
                            target < 0 -> onLeft()
                            else -> onRight()
                        }
                        true
                    },
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    actions.forEachIndexed { index, action ->
                        TvButton(
                            text = stringResource(action.label),
                            onClick = { onAction(action) },
                            modifier = Modifier
                                .focusRequester(buttonFocus[index])
                                .onFocusChanged { if (it.isFocused) focusedIndex = index },
                            primary = index == 0,
                            enabled = enabled,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredPanel(modifier: Modifier, content: @Composable () -> Unit) = TvPanelContent {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun BoxScope.ExitHint() = TvPanelContent {
    Text(
        text = stringResource(R.string.tv_exit_hint),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 32.dp)
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(2.dp, MaterialTheme.colorScheme.borderVariant, CardShape)
            .padding(horizontal = 28.dp, vertical = 16.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        style = MaterialTheme.typography.titleLarge,
    )
}
