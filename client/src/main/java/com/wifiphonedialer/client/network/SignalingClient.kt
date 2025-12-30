package com.wifiphonedialer.client.network

import com.wifiphonedialer.common.models.SignalingMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import okhttp3.*
import okio.ByteString
import java.util.concurrent.TimeUnit

class SignalingClient {

    private var webSocket: WebSocket? = null
    private var pingJob: kotlinx.coroutines.Job? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // No timeout for reading
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(3, TimeUnit.SECONDS) // Send ping every 3 seconds to prevent server timeout
        .retryOnConnectionFailure(true)
        .build()

    private val _messages = MutableSharedFlow<SignalingMessage>()
    val messages: SharedFlow<SignalingMessage> = _messages.asSharedFlow()

    private val _connectionState = MutableStateFlow(false)
    val connectionState: StateFlow<Boolean> = _connectionState.asStateFlow()

    fun connect(serverIp: String, port: Int) {
        // Don't reconnect if already connected
        if (_connectionState.value && webSocket != null) {
            println("Already connected, skipping reconnect")
            return
        }

        // Close existing connection if any
        disconnect()

        println("Connecting to ws://$serverIp:$port/signaling")
        val request = Request.Builder()
            .url("ws://$serverIp:$port/signaling")
            .build()

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                println("✓ WebSocket CONNECTED to $serverIp:$port")
                android.util.Log.d("SignalingClient", "WebSocket connected successfully")
                _connectionState.value = true
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                println("← Message received: $text")
                android.util.Log.d("SignalingClient", "Message: $text")
                val message = SignalingMessage.fromJson(text)
                message?.let {
                    GlobalScope.launch(Dispatchers.IO) {
                        _messages.emit(it)
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                println("← Binary message received (${bytes.size} bytes)")
                onMessage(webSocket, bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                println("⚠ WebSocket CLOSING: code=$code reason=$reason")
                android.util.Log.w("SignalingClient", "WebSocket closing: $code - $reason")
                webSocket.close(1000, null)
                _connectionState.value = false
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                println("✗ WebSocket CLOSED: code=$code reason=$reason")
                android.util.Log.e("SignalingClient", "WebSocket closed: $code - $reason")
                _connectionState.value = false
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                println("✗ WebSocket FAILURE: ${t.message}")
                android.util.Log.e("SignalingClient", "WebSocket failed: ${t.message}", t)
                t.printStackTrace()
                _connectionState.value = false
            }
        }

        webSocket = client.newWebSocket(request, listener)
    }

    fun sendMessage(message: SignalingMessage) {
        val json = SignalingMessage.toJson(message)
        webSocket?.send(json)
    }

    fun disconnect() {
        try {
            webSocket?.close(1000, "Client disconnected")
        } catch (e: Exception) {
            e.printStackTrace()
        }
        webSocket = null
        _connectionState.value = false
    }

    fun isConnected(): Boolean {
        return webSocket != null && _connectionState.value
    }
}
