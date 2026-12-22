package com.orderafk.sadetv.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.channels.FAVORITES_CATEGORY_ID
import com.orderafk.sadetv.ui.CategoryUi
import com.orderafk.sadetv.ui.ChannelLogo
import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.HomeUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val DrawerWidth = 460.dp

/** Room for the enlarged focused row, which must not be cut off at the edges. */
private val EdgePadding = 16.dp

/** Long enough for the list of a newly selected tab to arrive. */
private const val LIST_TIMEOUT_MS = 1_000L

/**
 * Channel list over the running picture, or the search in its place. Choosing a
 * channel in either is left to the caller, who closes both.
 */
@Composable
internal fun ChannelDrawer(
    state: HomeUiState,
    currentId: String?,
    refocus: Int,
    onSelectCategory: (String) -> Unit,
    onSelectChannel: (String) -> Unit,
    onClose: () -> Unit,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    // The way back from the search leads to the button that opened it.
    var startOnSearch by remember { mutableStateOf(false) }
    if (searching) {
        TvSearchPanel(
            channels = state.allChannels,
            currentId = currentId,
            refocus = refocus,
            onSelectChannel = onSelectChannel,
            onClose = {
                startOnSearch = true
                searching = false
            },
        )
    } else {
        ChannelBrowser(
            state = state,
            currentId = currentId,
            refocus = refocus,
            startOnSearch = startOnSearch,
            onOpenSearch = { searching = true },
            onSelectCategory = onSelectCategory,
            onSelectChannel = onSelectChannel,
            onClose = onClose,
        )
    }
}

/**
 * Opens on the channel that is playing. Focus moves: up from the first row or
 * left from any row goes to the selected tab, down from the tabs goes to the
 * row that was focused last, up from the tabs goes to the search. Moving along
 * the tabs switches the list at once.
 */
@Composable
private fun ChannelBrowser(
    state: HomeUiState,
    currentId: String?,
    refocus: Int,
    startOnSearch: Boolean,
    onOpenSearch: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectChannel: (String) -> Unit,
    onClose: () -> Unit,
) {
    val latest by rememberUpdatedState(state)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val searchFocus = remember { FocusRequester() }
    val tabFocus = remember { FocusRequester() }
    val refocusAtStart = remember { refocus }
    // The search button had the focus last, so it is the one to get it back.
    var atSearch by remember { mutableStateOf(startOnSearch) }
    val rowFocus = remember { FocusRequester() }
    // The row that takes the focus next. It carries rowFocus.
    var targetId by remember { mutableStateOf(currentId) }

    suspend fun focusTargetRow(): Boolean {
        val channels = latest.channels
        val index = channels.indexOfFirst { it.id == targetId }.coerceAtLeast(0)
        targetId = channels.getOrNull(index)?.id ?: return false
        if (list.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            list.scrollToItem((index - 1).coerceAtLeast(0))
        }
        return rowFocus.awaitFocus()
    }

    suspend fun takeFocus() {
        if (atSearch && searchFocus.awaitFocus()) return
        if (!focusTargetRow()) tabFocus.tryRequestFocus()
    }

    LaunchedEffect(Unit) {
        // The tab may just have been switched to the one with the playing channel.
        if (!atSearch) withTimeoutOrNull(LIST_TIMEOUT_MS) {
            snapshotFlow { latest.channels }.first { channels -> channels.any { it.id == currentId } }
        }
        takeFocus()
    }
    LaunchedEffect(refocus) { if (refocus != refocusAtStart) takeFocus() }
    LaunchedEffect(state.selectedCategoryId) {
        // A new tab starts at the playing channel if it has it, otherwise at the top.
        if (latest.channels.none { it.id == targetId }) targetId = currentId
        list.scrollToItem((latest.channels.indexOfFirst { it.id == targetId } - 1).coerceAtLeast(0))
    }

    Row(Modifier.fillMaxSize()) {
        TvPanelContent {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(DrawerWidth)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = PANEL_ALPHA))
                    .blockTaps()
                    .padding(top = 20.dp),
            ) {
                TvItem(
                    onClick = onOpenSearch,
                    modifier = Modifier
                        .padding(horizontal = EdgePadding)
                        .fillMaxWidth()
                        .focusRequester(searchFocus)
                        .onFocusChanged { if (it.isFocused) atSearch = true }
                        .onKeyEvent { event ->
                            // The nearest tab would be the wrong one, and focusing it would select it.
                            (event.pressedKey == Key.DirectionDown).also {
                                if (it) atSearch = !tabFocus.tryRequestFocus()
                            }
                        },
                ) {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(28.dp))
                    Text(stringResource(R.string.search), style = MaterialTheme.typography.titleMedium)
                }
                CategoryTabs(
                    categories = state.categories,
                    selectedId = state.selectedCategoryId,
                    selectedFocus = tabFocus,
                    onSelect = onSelectCategory,
                    onUp = { searchFocus.tryRequestFocus() },
                    onDown = { scope.launch { focusTargetRow() } },
                )
                if (state.channels.isEmpty()) {
                    val favorites = state.selectedCategoryId == FAVORITES_CATEGORY_ID
                    Text(
                        text = stringResource(if (favorites) R.string.favorites_empty else R.string.category_empty),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                } else {
                    LazyColumn(
                        state = list,
                        contentPadding = PaddingValues(horizontal = EdgePadding, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(
                            state.channels,
                            key = { _, channel -> channel.id },
                            contentType = { _, _ -> "channel" },
                        ) { index, channel ->
                            ChannelRow(
                                channel = channel,
                                isPlaying = channel.id == currentId,
                                modifier = Modifier
                                    .then(if (channel.id == targetId) Modifier.focusRequester(rowFocus) else Modifier)
                                    .onFocusChanged {
                                        if (it.isFocused) {
                                            targetId = channel.id
                                            atSearch = false
                                        }
                                    }
                                    .onKeyEvent { event ->
                                        val key = event.pressedKey
                                        val toTabs = key == Key.DirectionLeft ||
                                            (key == Key.DirectionUp && index == 0)
                                        // A held button stops at the first row.
                                        if (toTabs && !event.isRepeat) tabFocus.tryRequestFocus()
                                        toTabs
                                    },
                                onClick = { onSelectChannel(channel.id) },
                            )
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().onTap { onClose() })
    }
}

@Composable
private fun CategoryTabs(
    categories: List<CategoryUi>,
    selectedId: String,
    selectedFocus: FocusRequester,
    onSelect: (String) -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onKeyEvent { event ->
                when (event.pressedKey) {
                    Key.DirectionUp -> onUp()
                    Key.DirectionDown -> onDown()
                    else -> return@onKeyEvent false
                }
                true
            }
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = EdgePadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (category in categories) {
            val selected = category.id == selectedId
            TvItem(
                onClick = { onSelect(category.id) },
                modifier = Modifier
                    .then(if (selected) Modifier.focusRequester(selectedFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused && !selected) onSelect(category.id) },
                selected = selected,
                role = Role.Tab,
            ) {
                Text(
                    text = category.name ?: stringResource(R.string.category_favorites),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun ChannelRow(
    channel: ChannelUi,
    isPlaying: Boolean,
    modifier: Modifier,
    showNext: Boolean = true,
    onClick: () -> Unit,
) {
    TvItem(onClick = onClick, modifier = modifier.fillMaxWidth(), selected = isPlaying) {
        ChannelLogo(
            name = channel.name,
            logo = channel.logo,
            monogramStyle = MaterialTheme.typography.titleSmall,
            modifier = Modifier.size(width = 76.dp, height = 56.dp),
            onHighlight = isPlaying,
        )
        Column(Modifier.weight(1f)) {
            TvLine(channel.name, MaterialTheme.typography.titleMedium) // 20sp bold
            channel.now?.let {
                TvLine(stringResource(R.string.now_playing, it), MaterialTheme.typography.bodySmall)
            }
            if (showNext) channel.next?.let {
                TvLine(stringResource(R.string.next_playing, it), MaterialTheme.typography.bodySmall)
            }
        }
        if (isPlaying) {
            Text(stringResource(R.string.tv_watching), style = MaterialTheme.typography.labelMedium)
        } else if (channel.isFavorite) {
            Icon(
                painter = painterResource(R.drawable.ic_star),
                contentDescription = stringResource(R.string.is_favorite),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
