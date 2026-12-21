package com.orderafk.sadetv.ui.touch

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.data.settings.VideoQuality
import com.orderafk.sadetv.player.PlaybackAction
import com.orderafk.sadetv.player.PlayerHost
import com.orderafk.sadetv.player.SadePlayerController
import com.orderafk.sadetv.ui.MainViewModel
import com.orderafk.sadetv.ui.theme.SadeTvTheme

private enum class Screen { HOME, PLAYER, SETTINGS }

/** Phone and tablet UI: channel grid, fullscreen player and settings. */
@Composable
fun TouchApp(viewModel: MainViewModel, controller: SadePlayerController, isDarkTheme: Boolean) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }

    LaunchedEffect(Unit) {
        // Restored after process death: nothing is playing any more.
        if (screen == Screen.PLAYER && controller.state.value.channel == null) screen = Screen.HOME
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (screen) {
            Screen.HOME -> {
                val state by viewModel.home.collectAsStateWithLifecycle()
                HomeScreen(
                    state = state,
                    isDarkTheme = isDarkTheme,
                    onSelectCategory = viewModel::selectCategory,
                    onOpenChannel = { id ->
                        viewModel.play(id)
                        screen = Screen.PLAYER
                    },
                    onToggleTheme = {
                        viewModel.setThemeMode(if (isDarkTheme) ThemeMode.LIGHT else ThemeMode.DARK)
                    },
                    onOpenSettings = { screen = Screen.SETTINGS },
                )
            }

            Screen.PLAYER -> {
                val state by viewModel.player.collectAsStateWithLifecycle()
                val actions = remember(viewModel) {
                    ViewModelPlayerActions(viewModel) {
                        viewModel.stopPlayback()
                        screen = Screen.HOME
                    }
                }
                // Always dark: bright panels next to a moving picture are tiring.
                SadeTvTheme(ThemeMode.DARK) {
                    PlayerScreen(state, actions) { PlayerHost(controller, Modifier.fillMaxSize()) }
                }
            }

            Screen.SETTINGS -> {
                val state by viewModel.settings.collectAsStateWithLifecycle()
                val actions = remember(viewModel) {
                    ViewModelSettingsActions(viewModel) {
                        viewModel.onSettingsClosed()
                        screen = Screen.HOME
                    }
                }
                SettingsScreen(state, actions)
            }
        }
    }
}

private class ViewModelPlayerActions(
    private val viewModel: MainViewModel,
    private val exit: () -> Unit,
) : PlayerActions {
    override fun onPrevious() = viewModel.previous()
    override fun onNext() = viewModel.next()
    override fun onZap(channelId: String) = viewModel.zapTo(channelId)
    override fun onSelectQuality(quality: VideoQuality) = viewModel.setQuality(quality)
    override fun onToggleFavorite(channelId: String) = viewModel.toggleFavorite(channelId)
    override fun onPlaybackAction(action: PlaybackAction) = viewModel.perform(action)
    override fun onExit() = exit()
}

private class ViewModelSettingsActions(
    private val viewModel: MainViewModel,
    private val exit: () -> Unit,
) : SettingsActions {
    override fun onThemeMode(mode: ThemeMode) = viewModel.setThemeMode(mode)
    override fun onUiMode(mode: UiMode) = viewModel.setUiMode(mode)
    override fun onSaveRemoteUrl(url: String) = viewModel.saveRemoteConfigUrl(url)
    override fun onRefresh() = viewModel.refreshChannels()
    override fun onExternalEnabled(enabled: Boolean) = viewModel.setExternalM3uEnabled(enabled)
    override fun onSaveExternalUrl(url: String) = viewModel.saveExternalM3uUrl(url)
    override fun onReset() = viewModel.resetSettings()
    override fun onExit() = exit()
}
