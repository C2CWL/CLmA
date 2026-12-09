package com.clma.app.data.ai.tools.local

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.NetworkSetting
import com.clma.app.data.network.jschProxy
import com.clma.app.data.network.toProxyOrNull
import com.clma.app.data.repository.SshHostRepository
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val Direct = "device_direct"
private const val AppProxy = "clma_proxy"
private const val ConnectTimeoutMs = 3_000

/** Only one configured destination per call; no arbitrary hosts, ports, authentication or commands. */
internal fun probeSavedSshHostTool(
    context: Context,
    repository: SshHostRepository,
    allowedNames: Set<String>,
): Tool = Tool(
    name = "ssh_probe_saved",
    description = "Check the TCP port of one SSH host already enabled for this assistant, directly from this phone or through CLmA's configured proxy or assigned VPN. No SSH login, credentials, command, or fallback to a different route. Use list_ssh_hosts to find the saved name.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("name", buildJsonObject {
                    put("type", "string")
                    put("description", "Exact saved host name enabled for this assistant")
                })
                put("route", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray { add(Direct); add(AppProxy) })
                    put("description", "device_direct uses the phone's non-VPN network; clma_proxy uses CLmA's explicit proxy or the VPN assigned to CLmA. A VPN assigned only to Termux cannot be used here.")
                })
            },
            required = listOf("name", "route"),
        )
    },
    execute = { input ->
        val name = input.jsonObject["name"]?.jsonPrimitive?.contentOrNull
        val route = input.jsonObject["route"]?.jsonPrimitive?.contentOrNull
            ?: return@Tool reachabilityResult(null, "invalid_route")
        if (route != Direct && route != AppProxy) return@Tool reachabilityResult(null, "invalid_route")
        if (name == null || name !in allowedNames) return@Tool reachabilityResult(route, "host_not_enabled_for_assistant")
        val saved = repository.getEndpoint(name) ?: return@Tool reachabilityResult(route, "saved_host_not_found")
        val host = saved.host.removeSurrounding("[", "]")
        if (host.isBlank() || saved.port !in 1..65535) return@Tool reachabilityResult(route, "invalid_saved_host")
        val start = SystemClock.elapsedRealtime()
        val outcome = withTimeoutOrNull(5_000L) {
            runInterruptible(Dispatchers.IO) {
                probeSavedPort(context, host, saved.port, route, currentNetworkSetting())
            }
        } ?: "timeout"
        reachabilityResult(route, outcome, SystemClock.elapsedRealtime() - start)
    },
)

private fun reachabilityResult(route: String?, outcome: String, elapsedMs: Long? = null) = listOf(
    UIMessagePart.Text(buildJsonObject {
        put("reachable", outcome == "reachable")
        put("status", outcome)
        if (route != null) put("route", route)
        if (elapsedMs != null) put("elapsed_ms", elapsedMs)
    }.toString()),
)

private fun probeSavedPort(
    context: Context,
    host: String,
    port: Int,
    route: String,
    settings: NetworkSetting?,
): String = try {
    when {
        route == AppProxy && !settings?.proxyUrl.isNullOrBlank() -> {
            val configured = requireNotNull(settings)
            if (configured.proxyUrl.toProxyOrNull() == null) {
                "invalid_clma_proxy"
            } else {
                val proxy = configured.jschProxy(host, port, systemProxySelector = null)?.proxy
                if (proxy == null) "invalid_clma_proxy" else {
                    try {
                        proxy.connect(null, host, port, ConnectTimeoutMs)
                        "reachable"
                    } finally {
                        proxy.close()
                    }
                }
            }
        }
        else -> {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val network = if (route == Direct) cm?.directNetworkForProbe()
                else cm?.activeNetwork?.takeIf { cm?.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
            if (network == null) {
                if (route == Direct) "no_direct_network"
                else "no_clma_proxy_or_vpn"
            } else {
                val destination = network.getAllByName(host).firstOrNull() ?: throw UnknownHostException()
                network.socketFactory.createSocket().use {
                    it.connect(InetSocketAddress(destination, port), ConnectTimeoutMs)
                }
                "reachable"
            }
        }
    }
} catch (_: SecurityException) {
    "route_not_permitted"
} catch (_: SocketTimeoutException) {
    "timeout"
} catch (_: UnknownHostException) {
    "dns_failed"
} catch (_: ConnectException) {
    "connection_failed"
} catch (_: Exception) {
    // Proxy handshake exceptions may include connection details. Do not expose raw messages.
    "connection_failed_on_selected_route"
}

@Suppress("DEPRECATION")
private fun ConnectivityManager.directNetworkForProbe(): Network? {
    fun eligible(network: Network): NetworkCapabilities? = getNetworkCapabilities(network)?.takeIf {
        !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
    activeNetwork?.let { if (eligible(it) != null) return it }
    return allNetworks.mapNotNull { network -> eligible(network)?.let { network to it } }
        .maxByOrNull { (_, caps) ->
            (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) 2 else 0) +
                (if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) 1 else 0)
        }?.first
}
