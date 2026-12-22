package com.orderafk.sadetv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.orderafk.sadetv.data.DataContainer
import com.orderafk.sadetv.data.net.createLogoImageLoader
import com.orderafk.sadetv.player.DeviceProfile
import com.orderafk.sadetv.player.NetworkMonitor
import com.orderafk.sadetv.player.QualityPolicy
import com.orderafk.sadetv.player.SadePlayerController
import com.orderafk.sadetv.player.touchPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** Process-wide entry point; owns the lazily created singletons. */
class SadeTvApplication : Application(), SingletonImageLoader.Factory {
    val data: DataContainer by lazy { DataContainer(this) }
    val network: NetworkMonitor by lazy { NetworkMonitor(this) }
    private val scope = MainScope()

    /** Lives as long as the process, so activity recreation never interrupts playback. */
    val playerController: SadePlayerController by lazy {
        SadePlayerController(
            context = this,
            httpClient = data::httpClient,
            connectivity = network.connectivity,
            metered = network.metered,
            scope = scope,
        )
    }

    /** What the Touch UI may play here. Measured in the background, as decoder queries are slow. */
    val touchPolicy: StateFlow<QualityPolicy> by lazy {
        flow { emit(DeviceProfile.detect(this@SadeTvApplication).touchPolicy()) }
            // Some media services are broken in ways nobody can foresee; 720p works everywhere.
            .catch { emit(QualityPolicy.TOUCH_BASIC) }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, QualityPolicy.TOUCH_BASIC)
    }

    /** Called once by Coil; every `AsyncImage` shares the result. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        createLogoImageLoader(this) { data.httpClient }
}
