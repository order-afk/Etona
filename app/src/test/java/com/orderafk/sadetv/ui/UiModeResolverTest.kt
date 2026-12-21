package com.orderafk.sadetv.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.player.PlaybackMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UiModeResolverTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun override_winsOverTheDevice() {
        for (isTelevision in listOf(true, false)) {
            assertEquals(PlaybackMode.TOUCH, resolveMode(UiMode.TOUCH, isTelevision))
            assertEquals(PlaybackMode.TV, resolveMode(UiMode.TV, isTelevision))
        }
        assertEquals(PlaybackMode.TV, resolveMode(UiMode.AUTO, isTelevision = true))
        assertEquals(PlaybackMode.TOUCH, resolveMode(UiMode.AUTO, isTelevision = false))
    }

    @Test
    fun tablet_isNotTelevision() = assertFalse(context.isTelevision())

    @Test
    fun televisionUiMode_isTelevision() {
        shadowOf(context.getSystemService(UiModeManager::class.java))
            .setCurrentModeType(Configuration.UI_MODE_TYPE_TELEVISION)
        assertTrue(context.isTelevision())
    }

    @Test
    fun leanbackFeatureAlone_isTelevision() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        assertTrue(context.isTelevision())
    }
}
