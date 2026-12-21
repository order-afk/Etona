package com.orderafk.sadetv.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import com.orderafk.sadetv.data.settings.UiMode
import com.orderafk.sadetv.player.PlaybackMode

/** The manual override wins; "Otomatik" follows the device (SPEC §4). */
fun resolveMode(override: UiMode, isTelevision: Boolean): PlaybackMode = when (override) {
    UiMode.TOUCH -> PlaybackMode.TOUCH
    UiMode.TV -> PlaybackMode.TV
    UiMode.AUTO -> if (isTelevision) PlaybackMode.TV else PlaybackMode.TOUCH
}

fun Context.isTelevision(): Boolean {
    val type = getSystemService(UiModeManager::class.java)?.currentModeType
    return type == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
