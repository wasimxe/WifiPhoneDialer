package com.wifiphonedialer.server.network

import com.wifiphonedialer.common.models.SignalingMessage
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WebSocketServer(private val port: Int) : NanoWSD(port) {

    private val clients = mutableMapOf<String, NanoWSD.WebSocket>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    var onMessageReceived: ((String, SignalingMessage) -> Unit)? = null
    var onClientConnected: ((String, String) -> Unit)? = null // clientId, ipAddress
    var onClientDisconnected: ((String) -> Unit)? = null

    override fun openWebSocket(handshake: IHTTPSession): WebSocket {
        return object : WebSocket(handshake) {
            private var clientId: String? = null
            private var clientIp: String? = null

            override fun onOpen() {
                clientId = System.currentTimeMillis().toString()
                clientIp = handshake.remoteIpAddress
                clients[clientId!!] = this
                println("✓ SERVER: Client CONNECTED - ID: $clientId from $clientIp")
                android.util.Log.d("WebSocketServer", "Client connected: $clientId from $clientIp")
                onClientConnected?.invoke(clientId!!, clientIp ?: "Unknown")
            }

            override fun onClose(
                code: NanoWSD.WebSocketFrame.CloseCode,
                reason: String,
                initiatedByRemote: Boolean
            ) {
                clientId?.let {
                    clients.remove(it)
                    println("✗ SERVER: Client DISCONNECTED - ID: $it, code: $code, reason: $reason, remote: $initiatedByRemote")
                    android.util.Log.w("WebSocketServer", "Client disconnected: $it - $code - $reason")
                    onClientDisconnected?.invoke(it)
                }
            }

            override fun onMessage(message: NanoWSD.WebSocketFrame) {
                try {
                    val text = message.textPayload
                    if (text.isNullOrEmpty()) {
                        println("⚠ SERVER: Empty message received from $clientId")
                        return
                    }

                    println("← SERVER: Message from $clientId: $text")
                    android.util.Log.d("WebSocketServer", "Message from $clientId: $text")

                    val signalMessage = SignalingMessage.fromJson(text)
                    if (signalMessage != null && clientId != null) {
                        onMessageReceived?.invoke(clientId!!, signalMessage)
                    }
                } catch (e: Exception) {
                    println("✗ SERVER: Error processing message from $clientId: ${e.message}")
                    android.util.Log.e("WebSocketServer", "Error processing message", e)
                    e.printStackTrace()
                }
            }

            override fun onPong(pong: NanoWSD.WebSocketFrame) {
                println("← SERVER: Pong received from $clientId")
            }

            override fun onException(exception: IOException) {
                println("⚠ SERVER: Exception for $clientId: ${exception.message}")
                android.util.Log.w("WebSocketServer", "WebSocket exception for $clientId", exception)
                exception.printStackTrace()
            }
        }
    }

    fun sendToClient(clientId: String, message: SignalingMessage) {
        val json = SignalingMessage.toJson(message)
        scope.launch {
            try {
                clients[clientId]?.send(json)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun broadcastMessage(message: SignalingMessage) {
        val json = SignalingMessage.toJson(message)
        scope.launch {
            clients.values.forEach {
                try {
                    it.send(json)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun broadcastToAll(message: SignalingMessage) {
        broadcastMessage(message)
    }

    fun getConnectedClients(): Map<String, String> {
        return clients.keys.associateWith { clientId ->
            clients[clientId]?.handshakeRequest?.remoteIpAddress ?: "Unknown"
        }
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
