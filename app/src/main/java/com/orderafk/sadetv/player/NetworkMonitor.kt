package com.orderafk.sadetv.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Connectivity {
    /** No network at all. */
    OFFLINE,

    /** Connected, but Android has not confirmed internet access (e.g. router up, line down). */
    UNVERIFIED,
    ONLINE,
}

/**
 * Observes the default network for the lifetime of the process. Uses a
 * callback, so no broadcast receiver is involved.
 */
class NetworkMonitor(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val _connectivity =
        MutableStateFlow(manager.getNetworkCapabilities(manager.activeNetwork).toConnectivity())
    val connectivity: StateFlow<Connectivity> = _connectivity.asStateFlow()

    /** Whether traffic may cost the user money, as mobile data does. */
    private val _metered = MutableStateFlow(manager.isActiveNetworkMetered)
    val metered: StateFlow<Boolean> = _metered.asStateFlow()

    init {
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    _connectivity.value = caps.toConnectivity()
                    _metered.value = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                }

                override fun onLost(network: Network) {
                    _connectivity.value = Connectivity.OFFLINE
                }
            },
        )
    }

    private fun NetworkCapabilities?.toConnectivity() = when {
        this == null -> Connectivity.OFFLINE
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> Connectivity.ONLINE
        else -> Connectivity.UNVERIFIED
    }
}
