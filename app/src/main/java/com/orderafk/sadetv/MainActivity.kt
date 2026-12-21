package com.orderafk.sadetv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.player.PlayerHost
import com.orderafk.sadetv.ui.theme.SadeTvTheme

/**
 * Single activity hosting both the Touch and TV UIs. Until those arrive in
 * Phase 4 it plays the first default favorite, which connects the data and
 * playback layers end to end.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SadeTvTheme(themeMode = ThemeMode.SYSTEM) {
                PlaybackScreen(application as SadeTvApplication)
            }
        }
    }
}

@Composable
private fun PlaybackScreen(app: SadeTvApplication) {
    val controller = app.playerController
    val state by controller.state.collectAsStateWithLifecycle()

    LaunchedEffect(app) {
        if (controller.state.value != PlaybackState.Idle) return@LaunchedEffect
        val channels = app.data.channels.loadLocal().config.channels
        controller.play(channels.firstOrNull { it.isDefaultFavorite } ?: channels.first(), channels)
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        PlayerHost(controller, Modifier.fillMaxSize())
        val message = if (state == PlaybackState.Idle) R.string.loading else state.message
        if (message != null) {
            Text(
                text = stringResource(message),
                modifier = Modifier.padding(32.dp),
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        }
    }
}
