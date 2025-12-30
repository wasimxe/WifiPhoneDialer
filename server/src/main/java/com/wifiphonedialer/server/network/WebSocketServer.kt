package com.wifiphonedialer.server.network

import com.wifiphonedialer.common.models.SignalingMessage
import okhttp3.*
import okhttp3.internal.ws.RealWebSocket
import okio.ByteString
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

class WebSocketServer(private val port: Int) {

    private var serverSocket: ServerSocket? = null
    private var isRunning = false

    private val clients = mutableMapOf<String, WebSocket>()
    var onMessageReceived: ((String, SignalingMessage) -> Unit)? = null
    var onClientConnected: ((String) -> Unit)? = null
    var onClientDisconnected: ((String) -> Unit)? = null

    fun start() {
        if (isRunning) return

        isRunning = true

        Thread {
            try {
                serverSocket = ServerSocket(port, 50, InetAddress.getByName("0.0.0.0"))
                println("WebSocket server started on port $port")

                while (isRunning) {
                    // This is a simplified implementation
                    // In production, use a proper WebSocket server library like NanoHTTPD
                    Thread.sleep(100)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }

    fun stop() {
        isRunning = false
        clients.values.forEach { it.close(1000, "Server stopped") }
        clients.clear()
        serverSocket?.close()
    }

    fun sendToClient(clientId: String, message: SignalingMessage) {
        val json = SignalingMessage.toJson(message)
        clients[clientId]?.send(json)
    }

    fun broadcastMessage(message: SignalingMessage) {
        val json = SignalingMessage.toJson(message)
        clients.values.forEach { it.send(json) }
    }

    fun getLocalIpAddress(): String? {
        return try {
            val interfaces = java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())
            for (intf in interfaces) {
                val addrs = java.util.Collections.list(intf.inetAddresses)
                for (addr in addrs) {
                    if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) {
                        return addr.hostAddress
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }
}
