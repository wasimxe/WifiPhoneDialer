package com.wifiphonedialer.client.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.wifiphonedialer.common.Constants
import com.wifiphonedialer.common.models.ServerDiscoveryInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ServerDiscovery(private val context: Context) {

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var resolveListener: NsdManager.ResolveListener? = null

    private val _discoveredServers = MutableStateFlow<List<ServerDiscoveryInfo>>(emptyList())
    val discoveredServers: StateFlow<List<ServerDiscoveryInfo>> = _discoveredServers.asStateFlow()

    private val servers = mutableListOf<ServerDiscoveryInfo>()

    fun startDiscovery() {
        nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager

        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                println("Discovery start failed: $errorCode")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                println("Discovery stop failed: $errorCode")
            }

            override fun onDiscoveryStarted(serviceType: String) {
                println("Service discovery started")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                println("Service discovery stopped")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                println("Service found: ${serviceInfo.serviceName}")
                resolveService(serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                println("Service lost: ${serviceInfo.serviceName}")
                servers.removeAll { it.serverName == serviceInfo.serviceName }
                _discoveredServers.value = servers.toList()
            }
        }

        nsdManager?.discoverServices(
            Constants.MDNS_SERVICE_TYPE,
            NsdManager.PROTOCOL_DNS_SD,
            discoveryListener
        )
    }

    private fun resolveService(serviceInfo: NsdServiceInfo) {
        resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                println("Resolve failed: $errorCode")
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                println("Service resolved: ${serviceInfo.serviceName}")

                val host = serviceInfo.host?.hostAddress ?: return
                val port = serviceInfo.port

                val serverInfo = ServerDiscoveryInfo(
                    serverName = serviceInfo.serviceName,
                    ipAddress = host,
                    port = port,
                    isLocal = true
                )

                if (!servers.any { it.ipAddress == host && it.port == port }) {
                    servers.add(serverInfo)
                    _discoveredServers.value = servers.toList()
                }
            }
        }

        nsdManager?.resolveService(serviceInfo, resolveListener)
    }

    fun stopDiscovery() {
        discoveryListener?.let {
            try {
                nsdManager?.stopServiceDiscovery(it)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        discoveryListener = null
        nsdManager = null
        servers.clear()
        _discoveredServers.value = emptyList()
    }

    fun addManualServer(ipAddress: String, port: Int = Constants.DEFAULT_SIGNALING_PORT) {
        val serverInfo = ServerDiscoveryInfo(
            serverName = "Manual Server",
            ipAddress = ipAddress,
            port = port,
            isLocal = false
        )

        if (!servers.any { it.ipAddress == ipAddress && it.port == port }) {
            servers.add(serverInfo)
            _discoveredServers.value = servers.toList()
        }
    }
}
