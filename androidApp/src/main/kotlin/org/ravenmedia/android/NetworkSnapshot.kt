// SPDX-License-Identifier: GPL-3.0-only
package org.ravenmedia.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.InetAddresses
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

// This opt-in snapshot only lives in the export dialog. No DNS queries or public IP services.
internal object NetworkSnapshot {
    private fun local(address: InetAddress): String? {
        val private = when (address) {
            is Inet4Address -> address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress
            is Inet6Address -> address.isLoopbackAddress || address.isLinkLocalAddress ||
                (address.address.first().toInt() and 0xfe) == 0xfc
            else -> false
        }
        return if (private) address.hostAddress?.substringBefore('%') else null
    }

    fun proxyIp(host: String?): String {
        if (host == null) return "-"
        if (host.equals("localhost", ignoreCase = true)) return "127.0.0.1"
        val ip = runCatching { InetAddresses.parseNumericAddress(host) }.getOrNull()
        return ip?.let(::local) ?: "hidden"
    }

    fun capture(context: Context): String {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val active = manager.activeNetwork
        val vpn = active != null && manager.getNetworkCapabilities(active)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val activeIps = active?.let { manager.getLinkProperties(it) }?.linkAddresses.orEmpty()
            .mapNotNull { local(it.address) }.distinct()
        val deviceIps = NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.asSequence() }
            .mapNotNull(::local).distinct().take(16).toList()
        val configured = manager.defaultProxy
        val proxy = proxyIp(configured?.host)
        val link = active?.let { manager.getLinkProperties(it) }
        val caps = active?.let { manager.getNetworkCapabilities(it) }
        return listOf(
            "network_at_preview",
            "device_ip  " + deviceIps.joinToString(", ").ifEmpty { "-" },
            "active_ip  " + activeIps.joinToString(", ").ifEmpty { "-" },
            "vpn  " + if (vpn) "yes" else "no",
            "system_proxy_ip  $proxy",
            "system_proxy_port  ${configured?.port?.takeIf { it in 1..65535 } ?: "-"}",
            "wifi=${caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)} cellular=${caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)} " +
                "validated=${caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)} metered=${manager.isActiveNetworkMetered}",
            "mtu=${link?.mtu} private_dns=${link?.isPrivateDnsActive} dns_count=${link?.dnsServers?.size}",
        ).joinToString("\n")
    }
}
