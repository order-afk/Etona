package com.orderafk.sadetv.ui.touch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.channels.FAVORITES_CATEGORY_ID
import com.orderafk.sadetv.ui.CardShape
import com.orderafk.sadetv.ui.CategoryUi
import com.orderafk.sadetv.ui.ChannelLogo
import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.HomeUiState
import com.orderafk.sadetv.ui.searchChannels
import com.orderafk.sadetv.ui.theme.SadeTvDimens

/**
 * Smallest width of a tablet. Below the usual 600dp on purpose: the 800px wide
 * MatePad T8 drops to about 533dp when its display size is set to "large".
 */
private const val TABLET_MIN_WIDTH_DP = 520

internal fun isTablet(smallestWidthDp: Int) = smallestWidthDp >= TABLET_MIN_WIDTH_DP

/** SPEC §4.1: 2 columns on phones, 3 portrait / 4 landscape on tablets. */
internal fun gridColumns(smallestWidthDp: Int, isLandscape: Boolean): Int = when {
    !isTablet(smallestWidthDp) -> 2
    isLandscape -> 4
    else -> 3
}

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    isDarkTheme: Boolean,
    onSelectCategory: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    // Null while the search is closed.
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    // Outlives a search, so that the tab comes back exactly as it was.
    val tabGrid = rememberLazyGridState()
    var shownCategory by rememberSaveable { mutableStateOf(state.selectedCategoryId) }
    LaunchedEffect(state.selectedCategoryId) {
        if (shownCategory != state.selectedCategoryId) tabGrid.scrollToItem(0)
        shownCategory = state.selectedCategoryId
    }
    BackHandler(enabled = query != null) { query = null }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(
            isDarkTheme = isDarkTheme,
            searching = query != null,
            onToggleSearch = { query = if (query == null) "" else null },
            onToggleTheme = onToggleTheme,
            onOpenSettings = onOpenSettings,
        )
        query?.let { text -> SearchBar(text) { query = it } }
        if (state.isLoading) {
            CenteredMessage(stringResource(R.string.loading))
            return@Column
        }
        val search = query.orEmpty()
        if (search.isNotBlank()) {
            SearchResults(state.allChannels, search, onOpenChannel)
            return@Column
        }
        CategoryChips(state.categories, state.selectedCategoryId, onSelectCategory)
        if (state.channels.isEmpty()) {
            val favorites = state.selectedCategoryId == FAVORITES_CATEGORY_ID
            CenteredMessage(stringResource(if (favorites) R.string.favorites_empty else R.string.category_empty))
        } else {
            ChannelGrid(
                channels = state.channels,
                gridState = tabGrid,
                // Every card is a favorite in that tab, so the star would say nothing.
                showStars = state.selectedCategoryId != FAVORITES_CATEGORY_ID,
                onOpenChannel = onOpenChannel,
            )
        }
    }
}

/** The channels of every tab that match [query]. */
@Composable
private fun SearchResults(channels: List<ChannelUi>, query: String, onOpenChannel: (String) -> Unit) {
    val results = remember(channels, query) { searchChannels(channels, query) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(query) { gridState.scrollToItem(0) }
    if (results.isEmpty()) {
        CenteredMessage(stringResource(R.string.search_empty))
    } else {
        ChannelGrid(results, gridState, showStars = true, onOpenChannel = onOpenChannel)
    }
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .heightIn(min = 64.dp)
            .focusRequester(focus),
        textStyle = MaterialTheme.typography.titleLarge,
        placeholder = { Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.titleMedium) },
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(28.dp))
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                LargeIconButton(R.drawable.ic_close, stringResource(R.string.search_clear), { onQueryChange("") })
            }
        },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Search,
        ),
        // The list is filtered already; the key only gets the keyboard out of the way.
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        singleLine = true,
        shape = CardShape,
    )
}

@Composable
private fun TopBar(
    isDarkTheme: Boolean,
    searching: Boolean,
    onToggleSearch: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        LargeIconButton(
            icon = R.drawable.ic_search,
            description = stringResource(if (searching) R.string.search_close else R.string.search_open),
            onClick = onToggleSearch,
            highlighted = searching,
        )
        LargeIconButton(
            icon = if (isDarkTheme) R.drawable.ic_light_mode else R.drawable.ic_dark_mode,
            description = stringResource(if (isDarkTheme) R.string.use_light_theme else R.string.use_dark_theme),
            onClick = onToggleTheme,
        )
        LargeIconButton(R.drawable.ic_settings, stringResource(R.string.settings), onOpenSettings)
    }
}

/** Tablets wrap the chips so none is ever hidden; phones scroll to save height. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChips(categories: List<CategoryUi>, selectedId: String, onSelect: (String) -> Unit) {
    val spacing = Arrangement.spacedBy(8.dp)
    val chips = @Composable {
        for (category in categories) {
            CategoryChip(
                label = category.name ?: stringResource(R.string.category_favorites),
                selected = category.id == selectedId,
                onClick = { onSelect(category.id) },
            )
        }
    }
    if (isTablet(LocalConfiguration.current.smallestScreenWidthDp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).selectableGroup(),
            horizontalArrangement = spacing,
            verticalArrangement = spacing,
        ) { chips() }
    } else {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .selectableGroup(),
            horizontalArrangement = spacing,
        ) { chips() }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.selectable(selected = selected, role = Role.Tab, onClick = onClick),
        shape = RoundedCornerShape(28.dp),
        color = if (selected) colors.primary else colors.surface,
        contentColor = if (selected) colors.onPrimary else colors.onSurface,
        border = BorderStroke(2.dp, if (selected) colors.primary else colors.outline),
    ) {
        Box(
            modifier = Modifier.heightIn(min = SadeTvDimens.MinTouchTarget).padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun ChannelGrid(
    channels: List<ChannelUi>,
    gridState: LazyGridState,
    showStars: Boolean,
    onOpenChannel: (String) -> Unit,
) {
    val window = LocalWindowInfo.current.containerSize
    val columns = gridColumns(
        smallestWidthDp = LocalConfiguration.current.smallestScreenWidthDp,
        isLandscape = window.width > window.height,
    )
    // Without any program data the line disappears; with some, rows stay aligned.
    val hasPrograms = remember(channels) { channels.any { it.now != null } }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(channels, key = { it.id }, contentType = { "channel" }) { channel ->
            ChannelCard(
                channel = channel,
                reserveProgramLine = hasPrograms,
                showStar = showStars && channel.isFavorite,
                onOpen = onOpenChannel,
            )
        }
    }
}

@Composable
private fun ChannelCard(
    channel: ChannelUi,
    reserveProgramLine: Boolean,
    showStar: Boolean,
    onOpen: (String) -> Unit,
) {
    val openLabel = stringResource(R.string.open_channel)
    Surface(
        onClick = { onOpen(channel.id) },
        modifier = Modifier.fillMaxWidth().semantics { onClick(label = openLabel, action = null) },
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(10.dp)) {
            ChannelLogo(
                name = channel.name,
                logo = channel.logo,
                monogramStyle = MaterialTheme.typography.displaySmall,
                modifier = Modifier.fillMaxWidth().height(84.dp),
            )
            Row(
                // The minimum keeps cards with and without a star equally high.
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = channel.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall, // 18sp bold
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showStar) {
                    Icon(
                        painter = painterResource(R.drawable.ic_star),
                        contentDescription = stringResource(R.string.is_favorite),
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (reserveProgramLine) {
                Text(
                    text = channel.now?.let { stringResource(R.string.now_playing, it) }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CenteredMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
}
