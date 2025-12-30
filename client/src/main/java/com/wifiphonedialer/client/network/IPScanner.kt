package com.wifiphonedialer.client.network

import com.wifiphonedialer.common.Constants
import kotlinx.coroutines.*
import java.net.InetSocketAddress
import java.net.Socket

class IPScanner {

    suspend fun scanLocalNetwork(baseIp: String): List<String> = withContext(Dispatchers.IO) {
        val foundServers = mutableListOf<String>()
        val subnet = baseIp.substringBeforeLast(".")

        val jobs = (1..255).map { lastOctet ->
            async {
                val ip = "$subnet.$lastOctet"
                if (isServerRunning(ip, Constants.DEFAULT_SIGNALING_PORT)) {
                    synchronized(foundServers) {
                        foundServers.add(ip)
                    }
                }
            }
        }

        jobs.awaitAll()
        foundServers
    }

    private fun isServerRunning(ip: String, port: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(
                    InetSocketAddress(ip, port),
                    Constants.IP_SCAN_TIMEOUT_MS.toInt()
                )
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    fun getLocalIpAddress(): String? {
        return try {
            val interfaces = java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())
            for (intf in interfaces) {
                if (intf.name.lowercase().contains("wlan") || intf.name.lowercase().contains("eth")) {
                    val addrs = java.util.Collections.list(intf.inetAddresses)
                    for (addr in addrs) {
                        if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) {
                            return addr.hostAddress
                        }
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }
}
