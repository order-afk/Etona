package com.orderafk.sadetv.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.orderafk.sadetv.R
import com.orderafk.sadetv.ui.CardShape
import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.searchChannels
import kotlinx.coroutines.launch

internal const val SEARCH_QUERY_TAG = "search_query"

private val PanelPadding = 24.dp

/** Lower than other buttons, so that the whole keypad fits on the screen. */
private val KeyHeight = 48.dp
private val KeySpacing = 8.dp

/**
 * Channel search with its own keypad. The system keyboard is never opened: on a
 * TV box it costs a lot of memory and takes the focus away from the app.
 *
 * Focus moves: right from the edge of the keypad goes to the first result, left
 * from any result goes back to the key that was focused last. Nothing else
 * leaves the two columns.
 *
 * @param channels every channel, whatever tab is selected.
 * @param refocus changes whenever the panel must take the focus back.
 */
@Composable
internal fun TvSearchPanel(
    channels: List<ChannelUi>,
    currentId: String?,
    refocus: Int,
    onSelectChannel: (String) -> Unit,
    onClose: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(channels, query) { searchChannels(channels, query) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val keypadFocus = remember { FocusRequester() }
    val resultFocus = remember { FocusRequester() }

    LaunchedEffect(refocus) { keypadFocus.awaitFocus() }
    LaunchedEffect(query) { list.scrollToItem(0) }
    BackHandler {
        if (query.isEmpty()) {
            onClose()
        } else {
            query = ""
            // The focused result may be about to scroll out of the list.
            keypadFocus.tryRequestFocus()
        }
    }

    TvPanelContent {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = PANEL_ALPHA))
                .blockTaps()
                .padding(start = PanelPadding, end = PanelPadding - ResultPadding),
            horizontalArrangement = Arrangement.spacedBy(PanelPadding - ResultPadding),
        ) {
            KeypadColumn(
                query = query,
                focus = keypadFocus,
                onKey = { query = query.after(it) },
                onClose = onClose,
                onRight = {
                    if (results.isNotEmpty()) {
                        scope.launch {
                            list.scrollToItem(0)
                            resultFocus.awaitFocus()
                        }
                    }
                },
                modifier = Modifier.weight(0.46f),
            )
            Box(Modifier.weight(0.54f).fillMaxHeight()) {
                if (results.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_empty),
                        modifier = Modifier
                            .padding(horizontal = ResultPadding, vertical = 40.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                LazyColumn(
                    state = list,
                    contentPadding = PaddingValues(horizontal = ResultPadding, vertical = PanelPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(results, key = { _, it -> it.id }, contentType = { _, _ -> "channel" }) { index, channel ->
                        ChannelRow(
                            channel = channel,
                            isPlaying = channel.id == currentId,
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(resultFocus) else Modifier)
                                .onKeyEvent { event ->
                                    when (event.pressedKey) {
                                        // A held button stops at the edge.
                                        Key.DirectionLeft -> if (!event.isRepeat) keypadFocus.tryRequestFocus()
                                        // Otherwise these would find a key beside the list.
                                        Key.DirectionUp -> if (index > 0) return@onKeyEvent false
                                        Key.DirectionDown -> if (index < results.lastIndex) return@onKeyEvent false
                                        Key.DirectionRight -> Unit
                                        else -> return@onKeyEvent false
                                    }
                                    true
                                },
                            showNext = false,
                            onClick = { onSelectChannel(channel.id) },
                        )
                    }
                }
            }
        }
    }
}

/** Room for the enlarged focused row, which must not be cut off at the edges. */
private val ResultPadding = 12.dp

/** @param onRight right was pressed at the edge of the keypad. */
@Composable
private fun KeypadColumn(
    query: String,
    focus: FocusRequester,
    onKey: (SearchKey) -> Unit,
    onClose: () -> Unit,
    onRight: () -> Unit,
    modifier: Modifier,
) {
    // The button that had the focus last, null for "Kapat". It carries the focus requester.
    var lastKey by remember { mutableStateOf<SearchKey?>(KEYPAD_ROWS[0][0]) }

    fun Modifier.keypadButton(key: SearchKey?, atEdge: Boolean) = this
        .then(if (key == lastKey) Modifier.focusRequester(focus) else Modifier)
        .onFocusChanged { if (it.isFocused) lastKey = key }
        .onKeyEvent { event ->
            (atEdge && event.pressedKey == Key.DirectionRight).also { if (it && !event.isRepeat) onRight() }
        }

    Column(
        // Scrolls only on screens lower than a TV's.
        modifier = modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = PanelPadding),
        verticalArrangement = Arrangement.spacedBy(KeySpacing),
    ) {
        Row(
            modifier = Modifier.padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(KeySpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QueryPreview(query, Modifier.weight(1f))
            TvButton(stringResource(R.string.close), onClose, Modifier.keypadButton(null, atEdge = true))
        }
        for (row in KEYPAD_ROWS) {
            Row(horizontalArrangement = Arrangement.spacedBy(KeySpacing)) {
                for (key in row) {
                    // Equal shares put three wide keys exactly below six narrow ones.
                    KeypadKey(key, { onKey(key) }, Modifier.weight(1f).keypadButton(key, atEdge = key == row.last()))
                }
            }
        }
    }
}

@Composable
private fun QueryPreview(query: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(CardShape)
            .background(colors.surface)
            .border(2.dp, colors.borderVariant, CardShape) // The accent color is for the focus only.
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(28.dp))
        Text(
            text = query.ifEmpty { stringResource(R.string.search_hint) },
            modifier = Modifier.testTag(SEARCH_QUERY_TAG).semantics { liveRegion = LiveRegionMode.Polite },
            style = if (query.isEmpty()) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.StartEllipsis, // What was typed last must stay visible.
        )
    }
}

@Composable
private fun KeypadKey(key: SearchKey, onClick: () -> Unit, modifier: Modifier) {
    TvItem(
        onClick = onClick,
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        minHeight = KeyHeight,
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        Text(
            text = when (key) {
                is SearchKey.Symbol -> key.char.toString()
                SearchKey.Space -> stringResource(R.string.key_space)
                SearchKey.Backspace -> stringResource(R.string.key_backspace)
                SearchKey.Clear -> stringResource(R.string.key_clear)
            },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
    }
}
