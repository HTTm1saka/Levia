// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.RouteInfo
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import org.ravenmedia.core.NetworkDetail

/** The extractor may ask about a host or an already resolved benchmark address. No URL or credentials. */
internal class SystemRoute(context: Context) : (String) -> String {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val virtualAddress = Regex("""198[.](18|19)[.][0-9]{1,3}[.][0-9]{1,3}""")
    private val dnsName = Regex("""[a-z0-9][a-z0-9.-]{0,251}[a-z0-9]""")

    override fun invoke(query: String): String = try {
        when {
            query == "network" -> connectivity.activeNetwork?.let { active ->
                val caps = connectivity.getNetworkCapabilities(active)
                val link = connectivity.getLinkProperties(active)
                buildList {
                    add((link?.mtu ?: 0).toString())
                    if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) add("wifi")
                    if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) add("cellular")
                    if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) add("ethernet")
                    if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) add("validated")
                    if (connectivity.isActiveNetworkMetered) add("metered")
                    if (link?.isPrivateDnsActive == true) add("private_dns")
                }.joinToString(" ")
            } ?: "unknown"
            query == "vpn" -> connectivity.activeNetwork?.let { active ->
                connectivity.getNetworkCapabilities(active)?.let {
                    if (it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "yes" else "no"
                }
            } ?: "unknown"
            query.startsWith("address ") -> checkAddress(query.substringAfter(' '))
            query.startsWith("proxy ") -> systemProxy(query.substringAfter(' '))
            else -> "deny"
        }
    } catch (_: SecurityException) {
        if (query.startsWith("proxy ")) deny(NetworkDetail.NETWORK_ACCESS_DENIED) else "deny"
    } catch (_: Exception) {
        if (query.startsWith("proxy ")) deny(NetworkDetail.NETWORK_QUERY_FAILED) else "deny"
    }

    private fun deny(reason: NetworkDetail) = "deny " + reason.name

    private fun checkAddress(ip: String): String {
        if (!virtualAddress.matches(ip)) return "deny"
        val address = InetAddress.getByAddress(ip.split('.').map {
            val octet = it.toInt()
            require(octet in 0..255)
            octet.toByte()
        }.toByteArray())
        val active = connectivity.activeNetwork ?: return "deny"
        if (connectivity.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) != true) return "deny"
        val link = connectivity.getLinkProperties(active) ?: return "deny"
        if (!routesThroughInterface(link, address)) return "deny"
        return if (connectivity.activeNetwork == active) "vpn" else "deny"
    }

    internal fun routesThroughInterface(link: android.net.LinkProperties, address: InetAddress): Boolean {
        val name = link.interfaceName ?: return false
        val route = link.routes.filter { it.matches(address) }.maxByOrNull { it.destination.prefixLength }
            ?: return false
        if (route.`interface` != name) return false
        // RouteInfo.getType() is public starting at API 33. Android 12 VPN routes predate excludeRoute.
        return android.os.Build.VERSION.SDK_INT < 33 || route.type == RouteInfo.RTN_UNICAST
    }

    private fun systemProxy(host: String): String {
        if (!dnsName.matches(host)) return "deny"
        val configured = connectivity.defaultProxy ?: return "direct"
        // PAC and generic LAN proxy endpoints need separate policy checks.
        if (configured.pacFileUrl != android.net.Uri.EMPTY) return deny(NetworkDetail.PROXY_PAC)
        val selection = ProxySelector.getDefault()?.select(URI("https://$host/"))?.firstOrNull() ?: return deny(NetworkDetail.PROXY_SELECTION_MISSING)
        if (selection.type() == Proxy.Type.DIRECT) return "direct"
        val endpoint = selection.address() as? InetSocketAddress ?: return deny(NetworkDetail.PROXY_TYPE)
        if (selection.type() != Proxy.Type.HTTP) return deny(NetworkDetail.PROXY_TYPE)
        val reply = loopbackReply(configured.host, configured.port, endpoint)
        if (reply.startsWith("deny ")) return reply
        val active = connectivity.activeNetwork ?: return deny(NetworkDetail.NO_ACTIVE_NETWORK)
        if (connectivity.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) != true) {
            return deny(NetworkDetail.VPN_NOT_ACTIVE)
        }
        return if (connectivity.activeNetwork == active) reply else deny(NetworkDetail.PROXY_ROUTE_CHANGED)
    }

    // VPN providers may bind a different 127/8 listener on each start. Never resolve a name
    // here or redirect the connection to another listener on the same port.
    private fun loopback(host: String?): String? {
        if (host.equals("localhost", ignoreCase = true)) return "127.0.0.1"
        if (host == null || !host.startsWith("127.")) return null
        val address = runCatching { android.net.InetAddresses.parseNumericAddress(host) }.getOrNull()
        return host.takeIf { address is java.net.Inet4Address && address.isLoopbackAddress && address.hostAddress == it }
    }

    internal fun loopbackReply(host: String?, port: Int, selected: InetSocketAddress): String {
        val configured = loopback(host) ?: return deny(NetworkDetail.PROXY_NOT_LOCAL)
        val target = loopback(selected.hostString) ?: return deny(NetworkDetail.PROXY_NOT_LOCAL)
        if (target != configured || (selected.address != null && selected.address.hostAddress != target)) {
            return deny(NetworkDetail.PROXY_ROUTE_CHANGED)
        }
        if (port != selected.port || port !in 1..65535) return deny(NetworkDetail.PROXY_PORT_MISMATCH)
        return "loopback $target $port"
    }
}
