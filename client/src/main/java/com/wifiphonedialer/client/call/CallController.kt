package com.wifiphonedialer.client.call

import android.content.Context
import com.wifiphonedialer.client.network.SignalingClient
import com.wifiphonedialer.client.webrtc.WebRTCClient
import com.wifiphonedialer.common.models.CallState
import com.wifiphonedialer.common.models.ServerDiscoveryInfo
import com.wifiphonedialer.common.models.SignalingMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription
import java.util.UUID

class CallController(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val signalingClient = SignalingClient()
    private val webRTCClient = WebRTCClient(context)

    private val _callState = MutableStateFlow(CallState.IDLE)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val clientId = UUID.randomUUID().toString()
    private var currentServer: ServerDiscoveryInfo? = null

    init {
        setupSignalingClient()
        setupWebRTC()
    }

    private fun setupSignalingClient() {
        scope.launch {
            signalingClient.connectionState.collect { connected ->
                _isConnected.value = connected
            }
        }

        scope.launch {
            signalingClient.messages.collect { message ->
                handleSignalingMessage(message)
            }
        }
    }

    private fun setupWebRTC() {
        webRTCClient.onOfferCreated = { offer ->
            signalingClient.sendMessage(SignalingMessage.Offer(sdp = offer.description))
        }

        webRTCClient.onAnswerCreated = { answer ->
            signalingClient.sendMessage(SignalingMessage.Answer(sdp = answer.description))
        }

        webRTCClient.onConnectionStateChange = { state ->
            println("WebRTC connection state: $state")
        }

        scope.launch {
            webRTCClient.iceCandidates.collect { candidate ->
                signalingClient.sendMessage(
                    SignalingMessage.IceCandidate(
                        sdpMid = candidate.sdpMid,
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        candidate = candidate.sdp
                    )
                )
            }
        }

        scope.launch {
            webRTCClient.remoteAudioTrack.collect { track ->
                println("Remote audio track received")
                track.setEnabled(true)
            }
        }
    }

    fun connectToServer(server: ServerDiscoveryInfo) {
        currentServer = server
        signalingClient.connect(server.ipAddress, server.port)
    }

    fun initiateCall(phoneNumber: String) {
        if (!_isConnected.value) {
            _callState.value = CallState.FAILED
            return
        }

        _callState.value = CallState.DIALING

        webRTCClient.createPeerConnection()

        signalingClient.sendMessage(
            SignalingMessage.CallRequest(
                phoneNumber = phoneNumber,
                clientId = clientId
            )
        )

        webRTCClient.createOffer()
    }

    fun hangUp() {
        signalingClient.sendMessage(SignalingMessage.HangUp())
        _callState.value = CallState.DISCONNECTED
        webRTCClient.dispose()
    }

    fun disconnect() {
        hangUp()
        signalingClient.disconnect()
        currentServer = null
    }

    private fun handleSignalingMessage(message: SignalingMessage) {
        when (message) {
            is SignalingMessage.CallResponse -> {
                if (message.accepted) {
                    println("Call accepted by server")
                } else {
                    _callState.value = CallState.FAILED
                    println("Call rejected: ${message.reason}")
                }
            }

            is SignalingMessage.CallStateUpdate -> {
                _callState.value = message.state
            }

            is SignalingMessage.Offer -> {
                val sdp = SessionDescription(SessionDescription.Type.OFFER, message.sdp)
                webRTCClient.setRemoteDescription(sdp)
                webRTCClient.createAnswer()
            }

            is SignalingMessage.Answer -> {
                val sdp = SessionDescription(SessionDescription.Type.ANSWER, message.sdp)
                webRTCClient.setRemoteDescription(sdp)
            }

            is SignalingMessage.IceCandidate -> {
                val candidate = IceCandidate(
                    message.sdpMid,
                    message.sdpMLineIndex,
                    message.candidate
                )
                webRTCClient.addIceCandidate(candidate)
            }

            else -> {}
        }
    }
}
