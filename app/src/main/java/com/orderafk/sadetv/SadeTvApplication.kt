package com.orderafk.sadetv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.orderafk.sadetv.data.DataContainer
import com.orderafk.sadetv.data.net.createLogoImageLoader
import com.orderafk.sadetv.player.NetworkMonitor
import com.orderafk.sadetv.player.SadePlayerController
import kotlinx.coroutines.MainScope

/** Process-wide entry point; owns the lazily created singletons. */
class SadeTvApplication : Application(), SingletonImageLoader.Factory {
    val data: DataContainer by lazy { DataContainer(this) }

    /** Lives as long as the process, so activity recreation never interrupts playback. */
    val playerController: SadePlayerController by lazy {
        SadePlayerController(
            context = this,
            httpClient = data.httpClient,
            connectivity = NetworkMonitor(this).connectivity,
            scope = MainScope(),
        )
    }

    /** Called once by Coil; every `AsyncImage` shares the result. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        createLogoImageLoader(this) { data.httpClient }
}
