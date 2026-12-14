package nz.kiwivoicepad.transcription

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

class NetworkConnectivityObserver(
    context: Context,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _networkRestoredEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val networkRestoredEvents: SharedFlow<Unit> = _networkRestoredEvents.asSharedFlow()

    private var registered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateOnlineState(true)
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            updateOnlineState(hasInternet)
        }

        override fun onLost(network: Network) {
            updateOnlineState(checkCurrentlyOnline())
        }
    }

    init {
        register()
    }

    private fun register() {
        val cm = connectivityManager ?: return
        if (registered) return
        runCatching {
            cm.registerDefaultNetworkCallback(networkCallback)
            registered = true
        }
    }

    fun unregister() {
        val cm = connectivityManager ?: return
        if (!registered) return
        runCatching {
            cm.unregisterNetworkCallback(networkCallback)
        }
        registered = false
    }

    private fun updateOnlineState(nowOnline: Boolean) {
        val wasOnline = _isOnline.value
        _isOnline.value = nowOnline
        if (nowOnline && !wasOnline) {
            _networkRestoredEvents.tryEmit(Unit)
        }
    }

    private fun checkCurrentlyOnline(): Boolean {
        val cm = connectivityManager ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
