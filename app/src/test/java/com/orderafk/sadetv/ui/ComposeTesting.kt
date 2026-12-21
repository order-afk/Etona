package com.orderafk.sadetv.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Gives the test an empty host activity without adding one to the app's manifest. */
internal fun ComposeTestRule.onEmptyActivity(): RuleChain {
    val registerActivity = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager)
                .addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }
    return RuleChain.outerRule(registerActivity).around(this)
}

/** As on a TV box, where buttons can take the focus. Otherwise only a finger is assumed. */
internal fun useRemote() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
