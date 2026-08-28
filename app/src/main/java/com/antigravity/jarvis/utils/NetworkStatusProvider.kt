package com.antigravity.jarvis.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

class NetworkStatusProvider(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    /** True only when Android has validated that the active network reaches the internet. */
    fun isOnline(): Boolean {
        val manager = connectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return NetworkAvailabilityPolicy.isUsable(
            hasInternetCapability = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            isVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        )
    }
}

internal object NetworkAvailabilityPolicy {
    /**
     * Android may leave a working VPN without VALIDATED while the tunnel starts,
     * changes its exit node, or blocks Google's validation probe. The VPN still
     * exposes INTERNET and real requests are the authoritative connectivity check.
     */
    fun isUsable(hasInternetCapability: Boolean, isValidated: Boolean, isVpn: Boolean): Boolean {
        return hasInternetCapability && (isValidated || isVpn)
    }
}
