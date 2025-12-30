package com.wifiphonedialer.client.webrtc

import android.content.Context
import com.wifiphonedialer.common.Constants
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import org.webrtc.*

class WebRTCClient(private val context: Context) {

    private var peerConnection: PeerConnection? = null
    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var isFactoryInitialized = false

    private val _iceCandidates = MutableSharedFlow<IceCandidate>()
    val iceCandidates: SharedFlow<IceCandidate> = _iceCandidates.asSharedFlow()

    private val _remoteAudioTrack = MutableSharedFlow<AudioTrack>()
    val remoteAudioTrack: SharedFlow<AudioTrack> = _remoteAudioTrack.asSharedFlow()

    var onOfferCreated: ((SessionDescription) -> Unit)? = null
    var onAnswerCreated: ((SessionDescription) -> Unit)? = null
    var onConnectionStateChange: ((PeerConnection.PeerConnectionState) -> Unit)? = null

    init {
        // Don't initialize here - wait until needed
    }

    private fun initializePeerConnectionFactory() {
        if (isFactoryInitialized) {
            android.util.Log.d("WebRTCClient", "PeerConnectionFactory already initialized, skipping")
            return
        }

        try {
            android.util.Log.d("WebRTCClient", "Initializing PeerConnectionFactory...")

            val options = PeerConnectionFactory.InitializationOptions.builder(context)
                .setEnableInternalTracer(false)
                .createInitializationOptions()

            PeerConnectionFactory.initialize(options)

            // Create single EglBase for both encoder and decoder
            val eglBase = EglBase.create()
            val encoderFactory = DefaultVideoEncoderFactory(
                eglBase.eglBaseContext,
                true,
                true
            )

            val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)

            peerConnectionFactory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .setOptions(PeerConnectionFactory.Options().apply {
                    disableEncryption = false
                    disableNetworkMonitor = true  // Disable network monitor
                })
                .createPeerConnectionFactory()

            isFactoryInitialized = true
            android.util.Log.d("WebRTCClient", "PeerConnectionFactory initialized successfully")
        } catch (e: Exception) {
            android.util.Log.e("WebRTCClient", "Failed to initialize PeerConnectionFactory", e)
            e.printStackTrace()
        }
    }

    fun createPeerConnection() {
        try {
            // Initialize factory if not already done
            initializePeerConnectionFactory()

            if (peerConnectionFactory == null) {
                android.util.Log.e("WebRTCClient", "PeerConnectionFactory is null after initialization, cannot create peer connection")
                return
            }

            // Dispose existing peer connection if any
            // Note: Don't call close() as it can crash if peer connection is in invalid state
            // Just set to null and let dispose() clean up
            val oldConnection = peerConnection
            peerConnection = null
            try {
                oldConnection?.dispose()
            } catch (e: Exception) {
                android.util.Log.w("WebRTCClient", "Error disposing old peer connection (safe to ignore)", e)
            }

            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun.stunprotocol.org:3478").createIceServer()
            )

            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
                iceTransportsType = PeerConnection.IceTransportsType.ALL
            }

        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {}

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}

            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate?.let {
                    GlobalScope.launch(Dispatchers.IO) {
                        _iceCandidates.emit(it)
                    }
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

            override fun onAddStream(stream: MediaStream?) {}

            override fun onRemoveStream(stream: MediaStream?) {}

            override fun onDataChannel(dataChannel: DataChannel?) {}

            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is AudioTrack) {
                    track.setEnabled(true)
                    GlobalScope.launch(Dispatchers.IO) {
                        _remoteAudioTrack.emit(track)
                    }
                }
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                newState?.let { onConnectionStateChange?.invoke(it) }
            }
        }

            peerConnection = peerConnectionFactory?.createPeerConnection(rtcConfig, observer)

            setupAudio()

            android.util.Log.d("WebRTCClient", "PeerConnection created successfully")
        } catch (e: Exception) {
            android.util.Log.e("WebRTCClient", "Failed to create peer connection", e)
            e.printStackTrace()
        }
    }

    private fun setupAudio() {
        try {
            // Only create audio source if it doesn't exist
            if (audioSource == null) {
                val audioConstraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                }

                audioSource = peerConnectionFactory?.createAudioSource(audioConstraints)
                android.util.Log.d("WebRTCClient", "Created audio source")
            }

            // Create new audio track for this peer connection
            localAudioTrack?.dispose()
            localAudioTrack = peerConnectionFactory?.createAudioTrack("audio_track_${System.currentTimeMillis()}", audioSource)

            // Use addTrack instead of addStream for Unified Plan
            localAudioTrack?.let {
                peerConnection?.addTrack(it, listOf("audio_stream"))
                android.util.Log.d("WebRTCClient", "Added audio track to peer connection")
            }

            android.util.Log.d("WebRTCClient", "Audio setup completed successfully")
        } catch (e: Exception) {
            android.util.Log.e("WebRTCClient", "Failed to setup audio", e)
            e.printStackTrace()
        }
    }

    fun createOffer() {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        }

        peerConnection?.createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                sdp?.let {
                    peerConnection?.setLocalDescription(object : SdpObserver {
                        override fun onCreateSuccess(p0: SessionDescription?) {}
                        override fun onSetSuccess() {
                            onOfferCreated?.invoke(it)
                        }
                        override fun onCreateFailure(error: String?) {}
                        override fun onSetFailure(error: String?) {}
                    }, it)
                }
            }

            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String?) {}
            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    fun createAnswer() {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        }

        peerConnection?.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                sdp?.let {
                    peerConnection?.setLocalDescription(object : SdpObserver {
                        override fun onCreateSuccess(p0: SessionDescription?) {}
                        override fun onSetSuccess() {
                            onAnswerCreated?.invoke(it)
                        }
                        override fun onCreateFailure(error: String?) {}
                        override fun onSetFailure(error: String?) {}
                    }, it)
                }
            }

            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String?) {}
            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    fun setRemoteDescription(sdp: SessionDescription) {
        peerConnection?.setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String?) {}
            override fun onSetFailure(error: String?) {}
        }, sdp)
    }

    fun addIceCandidate(candidate: IceCandidate) {
        peerConnection?.addIceCandidate(candidate)
    }

    fun dispose() {
        try {
            localAudioTrack?.dispose()
        } catch (e: Exception) {
            android.util.Log.w("WebRTCClient", "Error disposing audio track", e)
        }

        try {
            audioSource?.dispose()
        } catch (e: Exception) {
            android.util.Log.w("WebRTCClient", "Error disposing audio source", e)
        }

        try {
            // Don't call close() - it can crash if connection is in invalid state
            peerConnection?.dispose()
        } catch (e: Exception) {
            android.util.Log.w("WebRTCClient", "Error disposing peer connection", e)
        }

        try {
            peerConnectionFactory?.dispose()
        } catch (e: Exception) {
            android.util.Log.w("WebRTCClient", "Error disposing peer connection factory", e)
        }
    }
}
