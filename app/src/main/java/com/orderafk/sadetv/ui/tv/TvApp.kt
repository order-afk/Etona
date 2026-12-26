package com.orderafk.sadetv.ui.tv

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.player.PlayerHost
import com.orderafk.sadetv.player.SadePlayerController
import com.orderafk.sadetv.ui.MainViewModel
import com.orderafk.sadetv.ui.ViewModelPlayerActions
import com.orderafk.sadetv.ui.ViewModelSettingsActions

/** TV box UI: always fullscreen TV, with everything else as an overlay. */
@Composable
fun TvApp(viewModel: MainViewModel, controller: SadePlayerController, onExit: () -> Unit) {
    val app by viewModel.app.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val home by viewModel.home.collectAsStateWithLifecycle()
    val exit by rememberUpdatedState(onExit)
    val actions = remember(viewModel) {
        ViewModelTvActions(viewModel) {
            viewModel.stopPlayback()
            exit()
        }
    }

    LaunchedEffect(viewModel) { viewModel.resumeLastChannel() }
    ReportDrawnWhen { player.playback is PlaybackState.Playing || player.playback is PlaybackState.Failed }

    TvPlayerScreen(
        state = player,
        home = home,
        themeMode = app?.themeMode ?: ThemeMode.SYSTEM,
        actions = actions,
        video = { PlayerHost(controller, Modifier.fillMaxSize(), player.aspectMode) },
        settings = { refocus, onClose ->
            val state by viewModel.settings.collectAsStateWithLifecycle()
            val close by rememberUpdatedState(onClose)
            val settingsActions = remember(viewModel) {
                ViewModelSettingsActions(viewModel) {
                    viewModel.onSettingsClosed()
                    close()
                }
            }
            TvSettingsScreen(state, settingsActions, refocus)
        },
    )
}

private class ViewModelTvActions(
    private val viewModel: MainViewModel,
    exit: () -> Unit,
) : ViewModelPlayerActions(viewModel, exit), TvPlayerActions {
    /** From the drawer: its tab becomes the list that up and down step through. */
    override fun onZap(channelId: String) = viewModel.play(channelId)
    override fun onPause() = viewModel.pause()
    override fun onResume() = viewModel.resume()
    override fun onSelectCategory(categoryId: String) = viewModel.selectCategory(categoryId)
    override fun onOpenDrawer() = viewModel.selectPlayingCategory()
    override fun onThemeMode(mode: ThemeMode) = viewModel.setThemeMode(mode)
}
