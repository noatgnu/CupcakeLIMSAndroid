package info.proteo.cupcakelims.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Connectivity-regained sync trigger (doc 03 §1 / §5): push-only replay,
 * not a full pull — mirrors `NWPathMonitor` triggering `replayOutbox()`.
 */
@Singleton
class ConnectivityObserver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncTrigger: SyncTrigger
) {
    private var started = false

    fun start() {
        if (started) return
        started = true

        val connectivityManager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                syncTrigger.enqueue(pullAll = false)
            }
        })
    }
}
