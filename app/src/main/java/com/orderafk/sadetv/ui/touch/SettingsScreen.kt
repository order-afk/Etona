package com.orderafk.sadetv.ui.touch

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.orderafk.sadetv.R
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.ui.ExternalStatus
import com.orderafk.sadetv.ui.RefreshStatus
import com.orderafk.sadetv.ui.SettingsUiState
import com.orderafk.sadetv.ui.theme.SadeTvDimens

/** What the settings screen can ask for; implemented by the view model. */
internal interface SettingsActions {
    fun onThemeMode(mode: ThemeMode)
    fun onUiMode(mode: UiMode)
    fun onSaveRemoteUrl(url: String)
    fun onRefresh()
    fun onExternalEnabled(enabled: Boolean)
    fun onSaveExternalUrl(url: String)
    fun onReset()
    fun onExit()
}

@Composable
internal fun SettingsScreen(state: SettingsUiState, actions: SettingsActions) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = actions::onExit)

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LargeIconButton(R.drawable.ic_back, stringResource(R.string.back), actions::onExit)
            Text(
                text = stringResource(R.string.settings),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 720.dp).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ChoiceSection(
                    title = R.string.theme,
                    options = THEME_OPTIONS,
                    selected = state.themeMode,
                    onSelect = actions::onThemeMode,
                )
                ChoiceSection(
                    title = R.string.ui_mode,
                    options = UI_MODE_OPTIONS,
                    selected = state.uiMode,
                    onSelect = actions::onUiMode,
                )
                ChannelSourceSection(state, actions)
                ExternalSection(state, actions)
                SecondaryButton(
                    text = stringResource(R.string.reset),
                    onClick = { confirmReset = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            confirmButton = {
                PrimaryButton(
                    text = stringResource(R.string.reset_confirm),
                    onClick = {
                        confirmReset = false
                        actions.onReset()
                    },
                )
            },
            dismissButton = { SecondaryButton(stringResource(R.string.cancel), { confirmReset = false }) },
            title = { Text(stringResource(R.string.reset), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.reset_question), style = MaterialTheme.typography.bodyLarge) },
            shape = CardShape,
        )
    }
}

private val THEME_OPTIONS = listOf(
    ThemeMode.LIGHT to R.string.theme_light,
    ThemeMode.DARK to R.string.theme_dark,
    ThemeMode.SYSTEM to R.string.theme_system,
)

private val UI_MODE_OPTIONS = listOf(
    UiMode.AUTO to R.string.ui_mode_auto,
    UiMode.TOUCH to R.string.ui_mode_touch,
    UiMode.TV to R.string.ui_mode_tv,
)

@Composable
private fun Section(@StringRes title: Int, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun <T> ChoiceSection(
    @StringRes title: Int,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) = Section(title) {
    Column(Modifier.selectableGroup()) {
        for ((value, label) in options) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SadeTvDimens.MinTouchTarget)
                    .selectable(value == selected, role = Role.RadioButton) { onSelect(value) },
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun ChannelSourceSection(state: SettingsUiState, actions: SettingsActions) =
    Section(R.string.channel_source) {
        Text(stringResource(R.string.channel_source_hint), style = MaterialTheme.typography.bodyMedium)
        UrlField(
            savedUrl = state.remoteConfigUrl,
            error = if (state.remoteUrlRejected) R.string.channel_source_invalid else null,
            onSave = actions::onSaveRemoteUrl,
        )
        PrimaryButton(
            text = stringResource(R.string.refresh_now),
            onClick = actions::onRefresh,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.refreshStatus != RefreshStatus.RUNNING,
        )
        when (state.refreshStatus) {
            RefreshStatus.NONE -> Unit
            RefreshStatus.RUNNING -> StatusText(stringResource(R.string.refresh_running))
            RefreshStatus.UPDATED -> StatusText(stringResource(R.string.refresh_updated))
            RefreshStatus.FAILED -> StatusText(stringResource(R.string.refresh_failed), isError = true)
        }
    }

@Composable
private fun ExternalSection(state: SettingsUiState, actions: SettingsActions) =
    Section(R.string.external_list) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SadeTvDimens.MinTouchTarget)
                .toggleable(
                    value = state.externalM3uEnabled,
                    role = Role.Switch,
                    onValueChange = actions::onExternalEnabled,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.external_enable),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            Switch(checked = state.externalM3uEnabled, onCheckedChange = null)
        }
        if (!state.externalM3uEnabled) return@Section
        UrlField(
            savedUrl = state.externalM3uUrl,
            label = R.string.external_address,
            error = if (state.externalUrlRejected) R.string.external_invalid else null,
            onSave = actions::onSaveExternalUrl,
        )
        when (val status = state.externalStatus) {
            ExternalStatus.Off -> StatusText(stringResource(R.string.external_missing))
            ExternalStatus.Loading -> StatusText(stringResource(R.string.external_loading))
            is ExternalStatus.Loaded ->
                StatusText(stringResource(R.string.external_loaded, status.channelCount))
            ExternalStatus.Failed -> StatusText(stringResource(R.string.external_failed), isError = true)
        }
    }

/** Edits a draft; nothing is applied until "Kaydet". */
@Composable
private fun UrlField(
    savedUrl: String,
    @StringRes error: Int?,
    onSave: (String) -> Unit,
    @StringRes label: Int = R.string.channel_source,
) {
    var draft by rememberSaveable(savedUrl) { mutableStateOf(savedUrl) }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyMedium,
        label = { Text(stringResource(label), style = MaterialTheme.typography.labelSmall) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) } },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSave(draft); defaultKeyboardAction(ImeAction.Done) }),
        singleLine = true,
        shape = CardShape,
    )
    SecondaryButton(stringResource(R.string.save), onClick = { onSave(draft) })
}

@Composable
private fun StatusText(text: String, isError: Boolean = false) {
    Text(
        text = text,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}
