package com.wifiphonedialer.server.service

import android.app.*
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.wifiphonedialer.common.Constants
import com.wifiphonedialer.common.models.CallState
import com.wifiphonedialer.common.models.SignalingMessage
import com.wifiphonedialer.server.R
import com.wifiphonedialer.server.call.AudioRouter
import com.wifiphonedialer.server.call.CallManager
import com.wifiphonedialer.server.network.MDNSService
import com.wifiphonedialer.server.network.WebSocketServer
import com.wifiphonedialer.server.webrtc.WebRTCEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription

class ServerService : Service() {

    private val binder = LocalBinder()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private lateinit var callManager: CallManager
    private lateinit var audioRouter: AudioRouter
    private lateinit var webRTCEngine: WebRTCEngine
    private lateinit var webSocketServer: WebSocketServer
    private lateinit var mdnsService: MDNSService

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val _currentCallState = MutableStateFlow(CallState.IDLE)
    val currentCallState: StateFlow<CallState> = _currentCallState.asStateFlow()

    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    private var currentClientId: String? = null

    inner class LocalBinder : Binder() {
        fun getService(): ServerService = this@ServerService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()

        callManager = CallManager(this)
        audioRouter = AudioRouter(this)
        webRTCEngine = WebRTCEngine(this)
        webSocketServer = WebSocketServer(Constants.DEFAULT_SIGNALING_PORT)
        mdnsService = MDNSService(this)

        setupCallManager()
        setupWebRTC()
        setupWebSocket()

        startForeground(NOTIFICATION_ID, createNotification())
    }

    private fun setupCallManager() {
        scope.launch {
            callManager.callState.collect { state ->
                _currentCallState.value = state
                currentClientId?.let { clientId ->
                    webSocketServer.sendToClient(
                        clientId,
                        SignalingMessage.CallStateUpdate(state = state)
                    )
                }

                when (state) {
                    CallState.ACTIVE -> {
                        audioRouter.startAudioCapture()
                        audioRouter.startAudioPlayback()
                    }
                    CallState.DISCONNECTED, CallState.FAILED -> {
                        audioRouter.stopAudioCapture()
                        audioRouter.stopAudioPlayback()
                        webRTCEngine.dispose()
                        currentClientId = null
                    }
                    else -> {}
                }
            }
        }

        audioRouter.onAudioDataCaptured = { data ->
            // Audio from SIM call will be sent via WebRTC
            // This is handled by WebRTC's audio tracks
        }
    }

    private fun setupWebRTC() {
        webRTCEngine.onOfferCreated = { offer ->
            currentClientId?.let { clientId ->
                webSocketServer.sendToClient(
                    clientId,
                    SignalingMessage.Offer(sdp = offer.description)
                )
            }
        }

        webRTCEngine.onAnswerCreated = { answer ->
            currentClientId?.let { clientId ->
                webSocketServer.sendToClient(
                    clientId,
                    SignalingMessage.Answer(sdp = answer.description)
                )
            }
        }

        scope.launch {
            webRTCEngine.iceCandidates.collect { candidate ->
                currentClientId?.let { clientId ->
                    webSocketServer.sendToClient(
                        clientId,
                        SignalingMessage.IceCandidate(
                            sdpMid = candidate.sdpMid,
                            sdpMLineIndex = candidate.sdpMLineIndex,
                            candidate = candidate.sdp
                        )
                    )
                }
            }
        }
    }

    private fun setupWebSocket() {
        webSocketServer.onMessageReceived = { clientId, message ->
            handleSignalingMessage(clientId, message)
        }

        webSocketServer.onClientConnected = { clientId ->
            _connectedClients.value++
        }

        webSocketServer.onClientDisconnected = { clientId ->
            _connectedClients.value--
            if (clientId == currentClientId) {
                callManager.hangUp()
            }
        }
    }

    private fun handleSignalingMessage(clientId: String, message: SignalingMessage) {
        when (message) {
            is SignalingMessage.CallRequest -> {
                if (callManager.isBusy()) {
                    webSocketServer.sendToClient(
                        clientId,
                        SignalingMessage.CallResponse(accepted = false, reason = "Server is busy")
                    )
                } else {
                    currentClientId = clientId
                    webSocketServer.sendToClient(
                        clientId,
                        SignalingMessage.CallResponse(accepted = true)
                    )

                    webRTCEngine.createPeerConnection { state ->
                        println("WebRTC connection state: $state")
                    }

                    callManager.initiateCall(message.phoneNumber)
                }
            }

            is SignalingMessage.Offer -> {
                val sdp = SessionDescription(SessionDescription.Type.OFFER, message.sdp)
                webRTCEngine.setRemoteDescription(sdp)
                webRTCEngine.createAnswer()
            }

            is SignalingMessage.Answer -> {
                val sdp = SessionDescription(SessionDescription.Type.ANSWER, message.sdp)
                webRTCEngine.setRemoteDescription(sdp)
            }

            is SignalingMessage.IceCandidate -> {
                val candidate = IceCandidate(
                    message.sdpMid,
                    message.sdpMLineIndex,
                    message.candidate
                )
                webRTCEngine.addIceCandidate(candidate)
            }

            is SignalingMessage.HangUp -> {
                callManager.hangUp()
            }

            else -> {}
        }
    }

    fun startServer() {
        if (_isServerRunning.value) return

        webSocketServer.start()
        mdnsService.registerService(Constants.DEFAULT_SIGNALING_PORT)
        _isServerRunning.value = true
    }

    fun stopServer() {
        webSocketServer.stop()
        mdnsService.unregisterService()
        _isServerRunning.value = false
        callManager.hangUp()
    }

    fun getServerInfo(): String {
        val ip = webSocketServer.getLocalIpAddress() ?: "Unknown"
        return "$ip:${Constants.DEFAULT_SIGNALING_PORT}"
    }

    override fun onDestroy() {
        super.onDestroy()
        stopServer()
        audioRouter.release()
        webRTCEngine.dispose()
        scope.cancel()
    }

    private fun createNotification(): Notification {
        createNotificationChannel()

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WiFi Phone Server")
            .setContentText("Server is running")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Server Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "ServerServiceChannel"
        private const val NOTIFICATION_ID = 1
    }
}
