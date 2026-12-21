package com.orderafk.sadetv.ui.touch

import android.content.ComponentName
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.settings.ThemeMode
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.data.settings.VideoQuality
import com.orderafk.sadetv.player.FailureReason
import com.orderafk.sadetv.player.PlaybackAction
import com.orderafk.sadetv.player.PlaybackState
import com.orderafk.sadetv.ui.CategoryUi
import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.HomeUiState
import com.orderafk.sadetv.ui.PlayerUiState
import com.orderafk.sadetv.ui.RefreshStatus
import com.orderafk.sadetv.ui.SettingsUiState
import com.orderafk.sadetv.ui.theme.SadeTvTheme
import com.orderafk.sadetv.ui.theme.SadeTvTvTheme
import com.orderafk.sadetv.ui.tv.TvPlaceholder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Renders the stateless screens with fixed state and records what they ask for. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-land-mdpi")
class TouchScreensTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    /** An empty host activity, without adding one to the app's manifest. */
    private val registerActivity = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager)
                .addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(registerActivity).around(compose)

    private val events = mutableListOf<String>()
    private val channels = List(6) {
        ChannelUi("c$it", "Kanal $it", null, now = "Program $it".takeIf { _ -> it != 1 }, "Sonraki $it", it == 0)
    }

    // ---------------------------------------------------------------- Home

    @Test
    fun home_landscapeTablet_showsFourColumnsAndProgramLine() {
        showHome(HomeUiState(false, CATEGORIES, "ulusal", channels))
        assertEquals(4, columnsOnScreen())
        compose.onNodeWithText("Şu an: Program 0").assertIsDisplayed()
        compose.onNodeWithText("Şu an: Program 1").assertDoesNotExist()
        compose.onNodeWithText("Ulusal").assertIsSelected().assertHeightIsAtLeast(56.dp)

        compose.onNodeWithText("Kanal 2").performClick()
        compose.onNodeWithText("Favoriler").performClick()
        compose.onNodeWithContentDescription("Koyu görünüme geç").assertHeightIsAtLeast(56.dp).performClick()
        compose.onNodeWithContentDescription("Ayarlar").assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(listOf("open c2", "category favoriler", "theme", "settings"), events)
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-mdpi")
    fun home_portraitTablet_showsThreeColumns() {
        showHome(HomeUiState(false, CATEGORIES, "ulusal", channels))
        assertEquals(3, columnsOnScreen())
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp-port-xxhdpi")
    fun home_phone_showsTwoColumns() {
        showHome(HomeUiState(false, CATEGORIES, "ulusal", channels))
        assertEquals(2, columnsOnScreen())
    }

    @Test
    fun home_withoutFavorites_explainsHowToAddOne() {
        showHome(HomeUiState(false, CATEGORIES, "favoriler", emptyList()))
        compose.onNodeWithText("Henüz favori kanalınız yok.", substring = true).assertIsDisplayed()
    }

    // -------------------------------------------------------------- Player

    @Test
    fun player_overlayHidesAfterFourSecondsAndReturnsOnTap() {
        compose.mainClock.autoAdvance = false
        showPlayer(PlaybackState.Playing(CHANNEL))
        compose.mainClock.advanceTimeBy(3_500)
        controls("Önceki").assertIsDisplayed()

        controls("Sonraki").performClick() // Restarts the four seconds.
        nextFrame()
        compose.mainClock.advanceTimeBy(3_500)
        controls("Önceki").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_000)
        controls("Önceki").assertDoesNotExist()

        tapVideo()
        controls("Önceki").assertIsDisplayed()
        tapVideo()
        controls("Önceki").assertDoesNotExist()
        assertEquals(listOf("next"), events)
    }

    @Test
    fun player_controlsReachTheirActions() {
        showPlayer(PlaybackState.Playing(CHANNEL))
        controls("Önceki").assertHeightIsAtLeast(56.dp).performClick()
        controls("Favorilerden çıkar").performClick()

        controls("Kanal Listesi").performClick()
        compose.onNodeWithText("Kanal 3").performClick()
        compose.onNodeWithText("Kapat").assertDoesNotExist()

        controls("Kalite").performClick()
        compose.onNodeWithText("1080p", substring = true).assertDoesNotExist()
        compose.onNodeWithText("480p", substring = true).performClick()

        compose.onNodeWithText("Geri").assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(listOf("previous", "favorite c0", "zap c3", "quality P480", "exit"), events)
    }

    @Test
    fun player_backClosesThePanelFirst() {
        showPlayer(PlaybackState.Playing(CHANNEL))
        controls("Kanal Listesi").performClick()
        pressBack()
        compose.onNodeWithText("Kapat").assertDoesNotExist()
        assertTrue(events.isEmpty())
        pressBack()
        assertEquals(listOf("exit"), events)
    }

    @Test
    fun player_pausedAndFailed_keepButtonsOnScreen() {
        showPlayer(PlaybackState.Paused(CHANNEL))
        compose.mainClock.advanceTimeBy(30_000)
        controls("Önceki").assertIsDisplayed()
        compose.onNodeWithText("Devam Et").assertHeightIsAtLeast(56.dp).performClick()

        playback = PlaybackState.Failed(
            CHANNEL,
            FailureReason.ALL_STREAMS_FAILED,
            listOf(PlaybackAction.RETRY, PlaybackAction.NEXT_CHANNEL),
        )
        compose.onNodeWithText("Tekrar Dene").assertIsDisplayed().performClick()
        compose.onNodeWithText("Sonraki Kanal").assertIsDisplayed().performClick()
        assertEquals(listOf("RESUME", "RETRY", "NEXT_CHANNEL"), events)
    }

    @Test
    fun player_keepsScreenOnOnlyWhileThereIsSomethingToWatch() {
        showPlayer(PlaybackState.Playing(CHANNEL))
        compose.waitForIdle()
        assertTrue(keepsScreenOn())
        playback = PlaybackState.Paused(CHANNEL)
        compose.waitForIdle()
        assertEquals(false, keepsScreenOn())
        playback = PlaybackState.Retrying(CHANNEL)
        compose.waitForIdle()
        assertTrue(keepsScreenOn())
    }

    // ------------------------------------------------------------ Settings

    @Test
    fun settings_reportChoicesAndConfirmReset() {
        showSettings(SettingsUiState(remoteConfigUrl = "https://a.example/channels.json"))
        compose.onNodeWithText("Sistem").assertIsSelected()
        compose.onNodeWithText("Koyu").assertHeightIsAtLeast(56.dp).performClick()
        compose.onNodeWithText("TV Box").performScrollTo().performClick()
        compose.onNodeWithText("https://a.example/channels.json").performScrollTo()
            .performTextReplacement("https://b.example/x.json")
        compose.onNodeWithText("Kaydet").performScrollTo().performClick()
        compose.onNodeWithText("Listeyi Şimdi Yenile").performScrollTo().performClick()
        compose.onNodeWithText("Harici listeyi kullan").performScrollTo().performClick()
        val before = listOf("theme DARK", "mode TV", "remote https://b.example/x.json", "refresh", "external true")
        assertEquals(before, events)

        val reset = hasText("Varsayılanlara Sıfırla") and hasClickAction()
        compose.onNode(reset).performScrollTo().performClick()
        compose.onNodeWithText("Vazgeç").performClick()
        assertEquals(before, events)
        compose.onNode(reset).performClick()
        compose.onNodeWithText("Evet, sıfırla").performClick()
        assertEquals(before + "reset", events)
    }

    @Test
    fun settings_showPlainTurkishFeedback() {
        showSettings(
            SettingsUiState(
                remoteUrlRejected = true,
                refreshStatus = RefreshStatus.RUNNING,
                externalM3uEnabled = true,
                externalUrlRejected = true,
            ),
        )
        compose.onNodeWithText("Adres geçersiz. https:// ile başlamalı.").assertExists()
        compose.onNodeWithText("Listeyi Şimdi Yenile").assertIsNotEnabled()
        compose.onNodeWithText("Liste yenileniyor…").assertExists()
        compose.onNodeWithText("Adres geçersiz. http:// veya https:// ile başlamalı.").assertExists()
    }

    // ------------------------------------------------------------- TV stub

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun tvStub_canBeLeftByTouchAndByRemote() {
        compose.setContent { SadeTvTvTheme(ThemeMode.DARK) { TvPlaceholder { events += "touch mode" } } }
        val button = compose.onNodeWithText("Tablet Görünümünü Kullan")
        button.assertIsFocused().performClick()
        assertEquals(1, events.size)
        button.performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(2, events.size)
    }

    // ------------------------------------------------------------- Helpers

    private var playback by mutableStateOf<PlaybackState>(PlaybackState.Idle)

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { SadeTvTheme(ThemeMode.LIGHT, content = content) }

    private fun showHome(state: HomeUiState) = show {
        HomeScreen(
            state = state,
            isDarkTheme = false,
            onSelectCategory = { events += "category $it" },
            onOpenChannel = { events += "open $it" },
            onToggleTheme = { events += "theme" },
            onOpenSettings = { events += "settings" },
        )
    }

    private fun showPlayer(initial: PlaybackState) {
        playback = initial
        val actions = object : PlayerActions {
            override fun onPrevious() { events += "previous" }
            override fun onNext() { events += "next" }
            override fun onZap(channelId: String) { events += "zap $channelId" }
            override fun onSelectQuality(quality: VideoQuality) { events += "quality $quality" }
            override fun onToggleFavorite(channelId: String) { events += "favorite $channelId" }
            override fun onPlaybackAction(action: PlaybackAction) { events += action.name }
            override fun onExit() { events += "exit" }
        }
        show { PlayerScreen(PlayerUiState(playback, channels[0], channels), actions) { } }
    }

    private fun showSettings(state: SettingsUiState) = show {
        SettingsScreen(
            state,
            object : SettingsActions {
                override fun onThemeMode(mode: ThemeMode) { events += "theme $mode" }
                override fun onUiMode(mode: UiMode) { events += "mode $mode" }
                override fun onSaveRemoteUrl(url: String) { events += "remote $url" }
                override fun onRefresh() { events += "refresh" }
                override fun onExternalEnabled(enabled: Boolean) { events += "external $enabled" }
                override fun onSaveExternalUrl(url: String) { events += "m3u $url" }
                override fun onReset() { events += "reset" }
                override fun onExit() { events += "exit" }
            },
        )
    }

    /** How many cards share the first card's row. */
    private fun columnsOnScreen(): Int {
        val tops = channels.map { compose.onNodeWithText(it.name).getUnclippedBoundsInRoot().top }
        return tops.count { it == tops.first() }
    }

    private fun controls(description: String) = compose.onNodeWithContentDescription(description)

    private fun tapVideo() {
        compose.onNode(clickLabel("Düğmeleri göster veya gizle")).performClick()
        nextFrame()
    }

    /** With the clock stopped, state changes made by a click still have to be composed. */
    private fun nextFrame() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun clickLabel(label: String) = SemanticsMatcher("click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    private fun pressBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun keepsScreenOn() = compose.activity.window.attributes.flags and
        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0

    private companion object {
        val CHANNEL = Channel("c0", "Kanal 0", "ulusal")
        val CATEGORIES = listOf(CategoryUi("favoriler", null), CategoryUi("ulusal", "Ulusal"))
    }
}
