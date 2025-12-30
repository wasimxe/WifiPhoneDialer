package com.wifiphonedialer.client.network

import com.wifiphonedialer.common.models.SignalingMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import okhttp3.*
import okio.ByteString
import java.util.concurrent.TimeUnit

class SignalingClient {

    private var webSocket: WebSocket? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val _messages = MutableSharedFlow<SignalingMessage>()
    val messages: SharedFlow<SignalingMessage> = _messages.asSharedFlow()

    private val _connectionState = MutableSharedFlow<Boolean>()
    val connectionState: SharedFlow<Boolean> = _connectionState.asSharedFlow()

    fun connect(serverIp: String, port: Int) {
        val request = Request.Builder()
            .url("ws://$serverIp:$port/signaling")
            .build()

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                println("WebSocket connected")
                GlobalScope.launch(Dispatchers.IO) {
                    _connectionState.emit(true)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                println("Message received: $text")
                val message = SignalingMessage.fromJson(text)
                message?.let {
                    GlobalScope.launch(Dispatchers.IO) {
                        _messages.emit(it)
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                onMessage(webSocket, bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                println("WebSocket closed: $code - $reason")
                GlobalScope.launch(Dispatchers.IO) {
                    _connectionState.emit(false)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                println("WebSocket error: ${t.message}")
                GlobalScope.launch(Dispatchers.IO) {
                    _connectionState.emit(false)
                }
            }
        }

        webSocket = client.newWebSocket(request, listener)
    }

    fun sendMessage(message: SignalingMessage) {
        val json = SignalingMessage.toJson(message)
        webSocket?.send(json)
    }

    fun disconnect() {
        webSocket?.close(1000, "Client disconnected")
        webSocket = null
    }

    fun isConnected(): Boolean {
        return webSocket != null
    }
}
