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
import fi.iki.elonen.NanoHTTPD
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
    private lateinit var incomingCallHandler: com.wifiphonedialer.server.call.IncomingCallHandler

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val _currentCallState = MutableStateFlow(CallState.IDLE)
    val currentCallState: StateFlow<CallState> = _currentCallState.asStateFlow()

    private val _connectedClients = MutableStateFlow<Map<String, String>>(emptyMap())
    val connectedClients: StateFlow<Map<String, String>> = _connectedClients.asStateFlow()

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
        incomingCallHandler = com.wifiphonedialer.server.call.IncomingCallHandler(this)

        // Link CallManager to CallTrackingService for call state tracking
        CallTrackingService.callManager = callManager

        setupCallManager()
        setupWebRTC()
        setupWebSocket()
        setupIncomingCallHandler()

        startForeground(NOTIFICATION_ID, createNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Auto-start server when service is started
        startServer()
        // Return START_STICKY to ensure the service is restarted if killed
        return START_STICKY
    }

    private fun setupCallManager() {
        scope.launch {
            callManager.callState.collect { state ->
                android.util.Log.d("ServerService", "Call state changed to: $state")
                _currentCallState.value = state

                currentClientId?.let { clientId ->
                    android.util.Log.d("ServerService", "Sending CallStateUpdate to client $clientId: $state")
                    try {
                        webSocketServer.sendToClient(
                            clientId,
                            SignalingMessage.CallStateUpdate(state = state)
                        )
                        android.util.Log.d("ServerService", "CallStateUpdate sent successfully")
                    } catch (e: Exception) {
                        android.util.Log.e("ServerService", "Failed to send CallStateUpdate", e)
                    }
                } ?: run {
                    android.util.Log.w("ServerService", "No currentClientId, cannot send CallStateUpdate")
                }

                when (state) {
                    CallState.DIALING, CallState.RINGING, CallState.ACTIVE -> {
                        android.util.Log.d("ServerService", "Call in progress state: $state")
                        // Broadcast to all clients that server is busy
                        broadcastServerStatus(
                            busy = true,
                            message = "Server is busy with a call"
                        )

                        if (state == CallState.ACTIVE) {
                            android.util.Log.d("ServerService", "Starting audio capture and playback")
                            audioRouter.startAudioCapture()
                            audioRouter.startAudioPlayback()
                        }
                    }
                    CallState.DISCONNECTED, CallState.FAILED -> {
                        android.util.Log.d("ServerService", "Call ended state: $state")
                        audioRouter.stopAudioCapture()
                        audioRouter.stopAudioPlayback()
                        webRTCEngine.dispose()
                        currentClientId = null

                        // Broadcast to all clients that server is available
                        broadcastServerStatus(
                            busy = false,
                            message = "Server is available. You can make calls now"
                        )
                    }
                    else -> {
                        android.util.Log.d("ServerService", "Other call state: $state")
                    }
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

        webSocketServer.onClientConnected = { clientId, ipAddress ->
            _connectedClients.value = webSocketServer.getConnectedClients()
            incomingCallHandler.registerClient(clientId)
            println("Client connected: $clientId from $ipAddress")

            // Send current server status to the newly connected client
            val currentState = _currentCallState.value
            val isBusy = currentState != CallState.IDLE && currentState != CallState.DISCONNECTED
            webSocketServer.sendToClient(
                clientId,
                SignalingMessage.ServerStatus(
                    busy = isBusy,
                    message = if (isBusy) "Server is busy with a call" else "Server is available. You can make calls now"
                )
            )
        }

        webSocketServer.onClientDisconnected = { clientId ->
            _connectedClients.value = webSocketServer.getConnectedClients()
            incomingCallHandler.unregisterClient(clientId)
            if (clientId == currentClientId) {
                callManager.hangUp()
            }
        }
    }

    private fun setupIncomingCallHandler() {
        incomingCallHandler.onIncomingCall = { phoneNumber ->
            println("Incoming call from $phoneNumber - Answered on server")
        }

        incomingCallHandler.onForwardToClient = { phoneNumber, clientId ->
            webSocketServer.sendToClient(
                clientId,
                SignalingMessage.IncomingCall(phoneNumber = phoneNumber)
            )
        }
    }

    fun setForwardingMode(mode: String) {
        incomingCallHandler.forwardingMode = when (mode) {
            "SIM_FORWARD" -> com.wifiphonedialer.server.call.IncomingCallHandler.ForwardingMode.SIM_FORWARD
            "CLIENT_FORWARD" -> com.wifiphonedialer.server.call.IncomingCallHandler.ForwardingMode.CLIENT_FORWARD
            else -> com.wifiphonedialer.server.call.IncomingCallHandler.ForwardingMode.SIM_FORWARD
        }
    }

    private fun broadcastServerStatus(busy: Boolean, message: String) {
        val statusMessage = SignalingMessage.ServerStatus(
            busy = busy,
            message = message
        )
        webSocketServer.broadcastToAll(statusMessage)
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

        try {
            webSocketServer.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            mdnsService.registerService(Constants.DEFAULT_SIGNALING_PORT)
            _isServerRunning.value = true
            println("Server started on port ${Constants.DEFAULT_SIGNALING_PORT}")
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun stopServer() {
        webSocketServer.stop()
        mdnsService.unregisterService()
        _isServerRunning.value = false
        _connectedClients.value = emptyMap()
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
        callManager.release()
        scope.cancel()
    }

    private fun createNotification(): Notification {
        createNotificationChannel()

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, com.wifiphonedialer.server.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WiFi Phone Server")
            .setContentText("Server is running on port ${Constants.DEFAULT_SIGNALING_PORT}")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "WiFi Phone Server Service",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Keeps the WiFi phone server running in background"
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "ServerServiceChannel"
        private const val NOTIFICATION_ID = 1
    }
}
