package com.wifiphonedialer.server.call

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.telecom.Call
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.core.content.ContextCompat
import com.wifiphonedialer.common.models.CallState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CallManager(private val context: Context) {

    private val _callState = MutableStateFlow(CallState.IDLE)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _currentNumber = MutableStateFlow<String?>(null)
    val currentNumber: StateFlow<String?> = _currentNumber.asStateFlow()

    private var currentCall: Call? = null
    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val phoneStateMonitor: PhoneStateMonitor = PhoneStateMonitor(context)

    init {
        phoneStateMonitor.onCallStateChanged = { newState ->
            android.util.Log.d("CallManager", "Phone state changed to: $newState")
            // Only update if we have an active call
            if (_currentNumber.value != null) {
                _callState.value = newState
                if (newState == CallState.DISCONNECTED) {
                    _currentNumber.value = null
                    enableSpeaker(false)
                }
            }
        }
        phoneStateMonitor.startMonitoring()
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call?, state: Int) {
            super.onStateChanged(call, state)
            updateCallState(state)
        }
    }

    fun initiateCall(phoneNumber: String): Boolean {
        return try {
            _currentNumber.value = phoneNumber
            _callState.value = CallState.DIALING

            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val uri = Uri.fromParts("tel", phoneNumber, null)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                telecomManager.placeCall(uri, null)
            } else {
                val intent = Intent(Intent.ACTION_CALL, uri)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                context.startActivity(intent)
            }

            // Enable speaker for audio routing
            enableSpeaker(true)

            true
        } catch (e: Exception) {
            e.printStackTrace()
            _callState.value = CallState.FAILED
            false
        }
    }

    fun hangUp() {
        currentCall?.disconnect()
        currentCall = null
        _callState.value = CallState.DISCONNECTED
        _currentNumber.value = null
        enableSpeaker(false)
    }

    fun setCall(call: Call) {
        currentCall = call
        call.registerCallback(callCallback)
    }

    private fun updateCallState(state: Int) {
        _callState.value = when (state) {
            Call.STATE_DIALING -> CallState.DIALING
            Call.STATE_RINGING -> CallState.RINGING
            Call.STATE_ACTIVE -> CallState.ACTIVE
            Call.STATE_HOLDING -> CallState.HOLDING
            Call.STATE_DISCONNECTED -> {
                enableSpeaker(false)
                _currentNumber.value = null
                CallState.DISCONNECTED
            }
            else -> CallState.IDLE
        }
    }

    private fun enableSpeaker(enable: Boolean) {
        audioManager.mode = if (enable) {
            AudioManager.MODE_IN_COMMUNICATION
        } else {
            AudioManager.MODE_NORMAL
        }
        audioManager.isSpeakerphoneOn = enable
    }

    fun isBusy(): Boolean {
        return _callState.value !in listOf(CallState.IDLE, CallState.DISCONNECTED, CallState.FAILED)
    }

    fun release() {
        phoneStateMonitor.stopMonitoring()
    }
}
