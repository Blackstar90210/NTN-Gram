package it.ntngram.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import it.ntngram.app.tdlib.DownloadNetwork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// La rete del telefono in questo momento, per il download automatico: null se non ce n'è una.
class NetworkKind(context: Context) {
    private val _state = MutableStateFlow<DownloadNetwork?>(null)
    val state: StateFlow<DownloadNetwork?> = _state.asStateFlow()

    init {
        context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    _state.value = when {
                        // Una VPN dichiara anche la rete su cui passa.
                        !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> DownloadNetwork.WiFi
                        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) -> DownloadNetwork.Mobile
                        else -> DownloadNetwork.Roaming
                    }
                }

                override fun onLost(network: Network) {
                    _state.value = null
                }
            },
        )
    }
}
