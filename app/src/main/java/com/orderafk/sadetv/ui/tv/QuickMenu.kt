package com.orderafk.sadetv.ui.tv

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.ui.PlayerUiState
import com.orderafk.sadetv.ui.THEME_OPTIONS
import com.orderafk.sadetv.ui.label

private enum class MenuPage { MAIN, QUALITY, THEME }

internal val QuickMenuWidth = 380.dp

/** Pause, sound, quality, picture shape, favorite, theme and settings, over the running picture. */
@Composable
internal fun QuickMenu(
    state: PlayerUiState,
    themeMode: ThemeMode,
    refocus: Int,
    actions: TvPlayerActions,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    var page by remember { mutableStateOf(MenuPage.MAIN) }
    // The entry that leads to the page shown last; it gets the focus on return. MAIN stands for the first one.
    var entry by remember { mutableStateOf(MenuPage.MAIN) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(page, refocus) { focus.tryRequestFocus() }
    BackHandler(enabled = page != MenuPage.MAIN) { page = MenuPage.MAIN }

    fun open(target: MenuPage) {
        entry = target
        page = target
    }

    fun entryFocus(target: MenuPage) = if (entry == target) Modifier.focusRequester(focus) else Modifier

    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight().onTap { onClose() })
        TvPanelContent {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(QuickMenuWidth)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = PANEL_ALPHA))
                    .blockTaps()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val title = when (page) {
                    MenuPage.MAIN -> R.string.quick_menu
                    MenuPage.QUALITY -> R.string.quality
                    MenuPage.THEME -> R.string.theme
                }
                Text(
                    text = stringResource(title),
                    modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                )
                when (page) {
                    MenuPage.MAIN -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val playing = state.playback.isActive
                            HalfEntry(
                                icon = if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                                label = stringResource(if (playing) R.string.pause else R.string.play),
                                modifier = entryFocus(MenuPage.MAIN),
                                onClick = {
                                    onClose() // Shows the picture, or the message with the button to go on.
                                    actions.onTogglePause()
                                },
                            )
                            HalfEntry(
                                icon = if (state.isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_on,
                                label = stringResource(if (state.isMuted) R.string.sound_off else R.string.sound_on),
                                onClick = actions::onToggleMute,
                            )
                        }
                        MenuEntry(
                            icon = R.drawable.ic_quality,
                            label = stringResource(R.string.quality),
                            value = state.quality.label(state.policy),
                            modifier = entryFocus(MenuPage.QUALITY),
                            onClick = { open(MenuPage.QUALITY) },
                        )
                        MenuEntry(
                            icon = R.drawable.ic_aspect,
                            label = stringResource(R.string.aspect),
                            value = stringResource(state.aspectMode.label),
                            onClick = actions::onCycleAspectMode,
                        )
                        state.channel?.let { channel ->
                            val favorite = channel.isFavorite
                            MenuEntry(
                                icon = if (favorite) R.drawable.ic_star else R.drawable.ic_star_outline,
                                label = stringResource(R.string.favorite),
                                value = stringResource(
                                    if (favorite) R.string.remove_favorite else R.string.add_favorite,
                                ),
                                onClick = { actions.onToggleFavorite(channel.id) },
                            )
                        }
                        MenuEntry(
                            icon = R.drawable.ic_dark_mode,
                            label = stringResource(R.string.theme),
                            value = stringResource(THEME_OPTIONS.first { it.first == themeMode }.second),
                            modifier = entryFocus(MenuPage.THEME),
                            onClick = { open(MenuPage.THEME) },
                        )
                        MenuEntry(
                            icon = R.drawable.ic_settings,
                            label = stringResource(R.string.settings),
                            value = null,
                            onClick = onOpenSettings,
                        )
                    }
                    MenuPage.QUALITY -> Choices(
                        options = state.policy.options.map { it to it.label(state.policy) },
                        selected = state.quality,
                        selectedFocus = focus,
                    ) {
                        actions.onSelectQuality(it)
                        page = MenuPage.MAIN
                    }
                    MenuPage.THEME -> Choices(THEME_OPTIONS.map { (mode, label) -> mode to stringResource(label) }, themeMode, focus) {
                        actions.onThemeMode(it)
                        page = MenuPage.MAIN
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuEntry(
    @DrawableRes icon: Int,
    label: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvItem(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            TvLine(label, MaterialTheme.typography.titleMedium)
            value?.let { TvLine(it, MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Two of these share a line, so that the whole menu fits on the screen. */
@Composable
private fun RowScope.HalfEntry(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvItem(
        onClick = onClick,
        modifier = modifier.weight(1f),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(28.dp))
        TvLine(label, MaterialTheme.typography.bodyMedium)
    }
}

/** The active option starts with the focus. */
@Composable
private fun <T> Choices(
    options: List<Pair<T, String>>,
    selected: T,
    selectedFocus: FocusRequester,
    onSelect: (T) -> Unit,
) {
    for ((value, label) in options) {
        val active = value == selected
        TvItem(
            onClick = { onSelect(value) },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (active) Modifier.focusRequester(selectedFocus) else Modifier),
            selected = active,
            role = Role.RadioButton,
        ) { TvLine(label, MaterialTheme.typography.titleMedium) }
    }
}
