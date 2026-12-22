package com.orderafk.sadetv.ui.touch

import androidx.activity.compose.ReportDrawnWhen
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
import com.orderafk.sadetv.player.PlayerHost
import com.orderafk.sadetv.player.SadePlayerController
import com.orderafk.sadetv.ui.MainViewModel
import com.orderafk.sadetv.ui.ViewModelPlayerActions
import com.orderafk.sadetv.ui.ViewModelSettingsActions
import com.orderafk.sadetv.ui.theme.SadeTvTheme

private enum class Screen { HOME, PLAYER, SETTINGS }

/** Phone and tablet UI: channel grid, fullscreen player and settings. */
@Composable
fun TouchApp(viewModel: MainViewModel, controller: SadePlayerController, isDarkTheme: Boolean) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }

    LaunchedEffect(Unit) {
        when {
            // Coming from the TV UI, where a channel is always on.
            screen != Screen.PLAYER -> viewModel.stopPlayback()
            // Restored after process death: nothing is playing any more.
            controller.state.value.channel == null -> screen = Screen.HOME
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (screen) {
            Screen.HOME -> {
                val state by viewModel.home.collectAsStateWithLifecycle()
                ReportDrawnWhen { !state.isLoading }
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
                    PlayerScreen(state, actions) { PlayerHost(controller, Modifier.fillMaxSize(), state.aspectMode) }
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
