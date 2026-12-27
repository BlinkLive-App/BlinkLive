package com.raybandiscord.stream.stream

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

  /**
   * Busca la dirección IPv4 local activa del teléfono, priorizando interfaces Wi-Fi (`wlan*`).
   */
  fun getLocalIpv4Address(): String? {
    return try {
      val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
      val candidates = mutableListOf<Pair<Int, String>>()

      for (iface in interfaces) {
        if (!iface.isUp || iface.isLoopback) continue
        val name = iface.name.lowercase()
        val priority =
            when {
              name.startsWith("wlan") -> 0
              name.startsWith("ap") || name.startsWith("swlan") -> 1
              name.startsWith("eth") -> 2
              else -> 3
            }

        for (addr in iface.inetAddresses.toList()) {
          if (!addr.isLoopbackAddress && addr is Inet4Address) {
            val ip = addr.hostAddress ?: continue
            if (addr.isSiteLocalAddress || ip.startsWith("192.168.") || ip.startsWith("10.")) {
              candidates.add(priority to ip)
            }
          }
        }
      }

      candidates.minByOrNull { it.first }?.second
    } catch (_: Exception) {
      null
    }
  }
}
