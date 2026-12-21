package com.orderafk.sadetv.ui.tv

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.orderafk.sadetv.R
import com.orderafk.sadetv.ui.CardShape
import com.orderafk.sadetv.ui.ExternalStatus
import com.orderafk.sadetv.ui.RefreshStatus
import com.orderafk.sadetv.ui.SettingsActions
import com.orderafk.sadetv.ui.SettingsUiState
import com.orderafk.sadetv.ui.THEME_OPTIONS
import com.orderafk.sadetv.ui.UI_MODE_OPTIONS
import com.orderafk.sadetv.ui.message

private enum class SettingsPage { MAIN, REMOTE_URL, EXTERNAL_URL, RESET }

/**
 * The same settings as on touch devices, for the remote. Addresses are typed on
 * a page of their own: a text field in the list would swallow the arrow keys.
 */
@Composable
internal fun TvSettingsScreen(state: SettingsUiState, actions: SettingsActions, refocus: Int) {
    var page by rememberSaveable { mutableStateOf(SettingsPage.MAIN) }
    // The entry that leads to the page shown last; it gets the focus on return.
    var entry by rememberSaveable { mutableStateOf(SettingsPage.MAIN) }
    // Kept until saved, so that a rejected address need not be typed again.
    var remoteDraft by rememberSaveable(state.remoteConfigUrl) { mutableStateOf(state.remoteConfigUrl) }
    var externalDraft by rememberSaveable(state.externalM3uUrl) { mutableStateOf(state.externalM3uUrl) }
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()

    fun open(target: SettingsPage) {
        entry = target
        page = target
    }

    val toMain = { page = SettingsPage.MAIN }

    LaunchedEffect(page, refocus) { focus.tryRequestFocus() }
    BackHandler { if (page == SettingsPage.MAIN) actions.onExit() else toMain() }

    TvPanelContent {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .blockTaps()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (page) {
                SettingsPage.MAIN -> Column(
                    modifier = Modifier
                        .verticalScroll(scroll)
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MainPage(state, actions, focus, entry, ::open)
                }
                SettingsPage.REMOTE_URL -> UrlPage(
                    title = R.string.channel_source,
                    hint = R.string.channel_source_hint,
                    draft = remoteDraft,
                    focus = focus,
                    onDraft = { remoteDraft = it },
                    onSave = { actions.onSaveRemoteUrl(remoteDraft); toMain() },
                    onCancel = { remoteDraft = state.remoteConfigUrl; toMain() },
                )
                SettingsPage.EXTERNAL_URL -> UrlPage(
                    title = R.string.external_list,
                    hint = null,
                    draft = externalDraft,
                    focus = focus,
                    onDraft = { externalDraft = it },
                    onSave = { actions.onSaveExternalUrl(externalDraft); toMain() },
                    onCancel = { externalDraft = state.externalM3uUrl; toMain() },
                )
                SettingsPage.RESET -> ResetPage(
                    focus = focus,
                    onConfirm = { actions.onReset(); toMain() },
                    onCancel = toMain,
                )
            }
        }
    }
}

@Composable
private fun MainPage(
    state: SettingsUiState,
    actions: SettingsActions,
    focus: FocusRequester,
    entry: SettingsPage,
    onOpen: (SettingsPage) -> Unit,
) {
    fun entryFocus(target: SettingsPage) = if (entry == target) Modifier.focusRequester(focus) else Modifier

    Row(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvItem(onClick = actions::onExit) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = null, modifier = Modifier.size(28.dp))
            Text(stringResource(R.string.back), style = MaterialTheme.typography.titleMedium)
        }
        Text(
            text = stringResource(R.string.settings),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
        )
    }

    SectionTitle(R.string.theme)
    ChoiceRow(THEME_OPTIONS, state.themeMode, focus.takeIf { entry == SettingsPage.MAIN }, actions::onThemeMode)

    SectionTitle(R.string.ui_mode)
    Text(stringResource(R.string.ui_mode_hint), style = MaterialTheme.typography.bodyMedium)
    ChoiceRow(UI_MODE_OPTIONS, state.uiMode, null, actions::onUiMode)

    SectionTitle(R.string.channel_source)
    AddressEntry(state.remoteConfigUrl, entryFocus(SettingsPage.REMOTE_URL)) { onOpen(SettingsPage.REMOTE_URL) }
    if (state.remoteUrlRejected) Status(stringResource(R.string.channel_source_invalid), isError = true)
    // Not disabled while running: a disabled button would drop the focus.
    TvButton(stringResource(R.string.refresh_now), actions::onRefresh, Modifier.fillMaxWidth())
    state.refreshStatus.message()?.let {
        Status(stringResource(it), isError = state.refreshStatus == RefreshStatus.FAILED)
    }

    SectionTitle(R.string.external_list)
    val enabled = state.externalM3uEnabled
    TvItem(
        onClick = { actions.onExternalEnabled(!enabled) },
        modifier = Modifier.fillMaxWidth(),
        role = Role.Switch,
    ) {
        TvLine(stringResource(R.string.external_enable), MaterialTheme.typography.titleMedium, Modifier.weight(1f))
        Text(
            text = stringResource(if (enabled) R.string.switched_on else R.string.switched_off),
            style = MaterialTheme.typography.titleMedium,
        )
        Switch(checked = enabled, onCheckedChange = null)
    }
    if (enabled) {
        AddressEntry(state.externalM3uUrl, entryFocus(SettingsPage.EXTERNAL_URL)) {
            onOpen(SettingsPage.EXTERNAL_URL)
        }
        if (state.externalUrlRejected) Status(stringResource(R.string.external_invalid), isError = true)
        Status(state.externalStatus.message(), isError = state.externalStatus == ExternalStatus.Failed)
    }

    TvButton(
        text = stringResource(R.string.reset),
        onClick = { onOpen(SettingsPage.RESET) },
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).then(entryFocus(SettingsPage.RESET)),
    )
}

@Composable
private fun SectionTitle(@StringRes title: Int) = Text(
    text = stringResource(title),
    modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
    color = MaterialTheme.colorScheme.primary,
)

/** @param selectedFocus focuses the active option. */
@Composable
private fun <T> ChoiceRow(
    options: List<Pair<T, Int>>,
    selected: T,
    selectedFocus: FocusRequester?,
    onSelect: (T) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for ((value, label) in options) {
            val active = value == selected
            TvItem(
                onClick = { onSelect(value) },
                modifier = Modifier.weight(1f).then(if (active && selectedFocus != null) Modifier.focusRequester(selectedFocus) else Modifier),
                selected = active,
                role = Role.RadioButton,
                horizontalArrangement = Arrangement.Center,
            ) {
                // Not by color alone.
                Text((if (active) "✓ " else "") + stringResource(label), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun AddressEntry(url: String, modifier: Modifier, onClick: () -> Unit) {
    TvItem(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column {
            TvLine(stringResource(R.string.tv_edit_address), MaterialTheme.typography.titleMedium)
            TvLine(url.ifBlank { stringResource(R.string.tv_no_address) }, MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Status(text: String, isError: Boolean) = Text(
    text = text,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.bodyMedium,
    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
)

/** At the top of the screen, above the on-screen keyboard. */
@Composable
private fun UrlPage(
    @StringRes title: Int,
    @StringRes hint: Int?,
    draft: String,
    focus: FocusRequester,
    onDraft: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val saveFocus = remember { FocusRequester() }
    // Starts with the cursor at the end, where corrections are made.
    var field by remember { mutableStateOf(TextFieldValue(draft, TextRange(draft.length))) }
    val keyboard = LocalSoftwareKeyboardController.current
    Column(
        modifier = Modifier.widthIn(max = 760.dp).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
        hint?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
        OutlinedTextField(
            value = field,
            onValueChange = {
                field = it
                onDraft(it.text)
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                // The field would keep these keys for its cursor and never let go of the focus.
                .onPreviewKeyEvent { event ->
                    when (event.pressedKey) {
                        Key.DirectionDown -> saveFocus.tryRequestFocus()
                        Key.DirectionUp -> true
                        Key.DirectionCenter -> {
                            keyboard?.show() // Again, after it was closed with "Geri".
                            true
                        }
                        else -> false
                    }
                },
            textStyle = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = {
                keyboard?.hide()
                saveFocus.tryRequestFocus()
            }),
            singleLine = true,
            shape = CardShape,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvButton(stringResource(R.string.save), onSave, Modifier.focusRequester(saveFocus), primary = true)
            TvButton(stringResource(R.string.cancel), onCancel)
        }
    }
}

/** Starts on "Vazgeç", so that pressing OK twice by accident changes nothing. */
@Composable
private fun ResetPage(focus: FocusRequester, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = 760.dp).padding(horizontal = 32.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(stringResource(R.string.reset), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.reset_question), style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvButton(stringResource(R.string.cancel), onCancel, Modifier.focusRequester(focus), primary = true)
            TvButton(stringResource(R.string.reset_confirm), onConfirm)
        }
    }
}
