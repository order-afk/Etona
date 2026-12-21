package com.orderafk.sadetv.ui.tv

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.ui.MainViewModel

/**
 * Entry point of the TV UI, implemented in Phase 5. Until then it offers the
 * way back, so that picking "TV Box" on a tablet is not a dead end.
 */
@Composable
fun TvApp(viewModel: MainViewModel) = TvPlaceholder { viewModel.setUiMode(UiMode.TOUCH) }

@Composable
internal fun TvPlaceholder(onUseTouch: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Text(stringResource(R.string.tv_coming), style = MaterialTheme.typography.headlineMedium)
                Button(
                    onClick = onUseTouch,
                    modifier = Modifier
                        .focusRequester(focus)
                        // tv-material buttons react to the remote only, not to a finger.
                        .pointerInput(onUseTouch) { detectTapGestures { onUseTouch() } },
                ) {
                    Text(stringResource(R.string.tv_use_touch), style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}
