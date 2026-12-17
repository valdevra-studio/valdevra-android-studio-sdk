package com.valdevra.vas.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

enum class VasdkNetworkTransport {
  NONE,
  WIFI,
  CELLULAR,
  ETHERNET,
  OTHER,
}

/**
 * Lightweight connectivity monitor using Android's native ConnectivityManager.
 */
class VasdkConnectivityMonitor(context: Context) {
  private val cm =
    (context.applicationContext ?: context).getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

  fun currentTransport(): VasdkNetworkTransport {
    val manager = cm ?: return VasdkNetworkTransport.NONE
    val active = manager.activeNetwork ?: return VasdkNetworkTransport.NONE
    val caps = manager.getNetworkCapabilities(active) ?: return VasdkNetworkTransport.NONE
    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
      return VasdkNetworkTransport.NONE
    }
    return when {
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> VasdkNetworkTransport.WIFI
      caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> VasdkNetworkTransport.CELLULAR
      caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> VasdkNetworkTransport.ETHERNET
      else -> VasdkNetworkTransport.OTHER
    }
  }

  fun isConnected(): Boolean = currentTransport() != VasdkNetworkTransport.NONE
}
