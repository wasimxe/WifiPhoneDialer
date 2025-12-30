package com.wifiphonedialer.client

import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.wifiphonedialer.client.call.CallController
import com.wifiphonedialer.client.databinding.ActivityCallBinding
import com.wifiphonedialer.common.models.CallState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job

class CallActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCallBinding
    private var callController: CallController? = null
    private var phoneNumber: String? = null
    private var audioManager: AudioManager? = null
    private var isMuted = false
    private var isSpeakerOn = false
    private var callStartTime: Long = 0
    private var timerJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            binding = ActivityCallBinding.inflate(layoutInflater)
            setContentView(binding.root)

            phoneNumber = intent.getStringExtra("PHONE_NUMBER")
            audioManager = getSystemService(AUDIO_SERVICE) as AudioManager

            // Get CallController from MainActivity, if null then exit
            callController = MainActivity.callController
            if (callController == null) {
                android.widget.Toast.makeText(this, "Error: Call controller not initialized", android.widget.Toast.LENGTH_SHORT).show()
                finish()
                return
            }

            setupUI()
            observeCallState()

            phoneNumber?.let { number ->
                binding.tvPhoneNumber.text = number
                binding.tvCallStatus.text = "Connecting..."

                try {
                    callController?.initiateCall(number)
                } catch (e: Exception) {
                    android.util.Log.e("CallActivity", "Failed to initiate call", e)
                    android.widget.Toast.makeText(this, "Failed to start call: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("CallActivity", "Fatal error in onCreate", e)
            android.widget.Toast.makeText(this, "Call failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun setupUI() {
        binding.btnHangUp.setOnClickListener {
            callController?.hangUp()
            finish()
        }

        binding.btnMute.setOnClickListener {
            toggleMute()
        }

        binding.btnSpeaker.setOnClickListener {
            toggleSpeaker()
        }
    }

    private fun toggleMute() {
        isMuted = !isMuted
        audioManager?.isMicrophoneMute = isMuted
        binding.btnMute.text = if (isMuted) "🔇" else "🎤"
        binding.btnMute.backgroundTintList = if (isMuted) {
            android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#F44336"))
        } else {
            android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#424242"))
        }
    }

    private fun toggleSpeaker() {
        isSpeakerOn = !isSpeakerOn
        audioManager?.isSpeakerphoneOn = isSpeakerOn
        binding.btnSpeaker.text = if (isSpeakerOn) "🔊" else "🔈"
        binding.btnSpeaker.backgroundTintList = if (isSpeakerOn) {
            android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#4CAF50"))
        } else {
            android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#424242"))
        }
    }

    private fun startCallTimer() {
        callStartTime = SystemClock.elapsedRealtime()
        binding.tvCallTimer.visibility = View.VISIBLE

        timerJob?.cancel()
        timerJob = lifecycleScope.launch {
            while (true) {
                val elapsedTime = (SystemClock.elapsedRealtime() - callStartTime) / 1000
                val minutes = elapsedTime / 60
                val seconds = elapsedTime % 60
                binding.tvCallTimer.text = String.format("%02d:%02d", minutes, seconds)
                delay(1000)
            }
        }
    }

    private fun stopCallTimer() {
        timerJob?.cancel()
        binding.tvCallTimer.visibility = View.GONE
    }

    private fun observeCallState() {
        lifecycleScope.launch {
            callController?.callState?.collect { state ->
                updateCallState(state)
            }
        }
    }

    private fun updateCallState(state: CallState) {
        android.util.Log.d("CallActivity", "Call state updated to: $state")
        binding.tvCallStatus.text = when (state) {
            CallState.IDLE -> "Idle"
            CallState.DIALING -> "Dialing..."
            CallState.RINGING -> "Ringing..."
            CallState.ACTIVE -> {
                android.util.Log.d("CallActivity", "Call is now ACTIVE, starting timer")
                startCallTimer()
                "In call"
            }
            CallState.HOLDING -> {
                stopCallTimer()
                "On hold"
            }
            CallState.DISCONNECTED -> {
                android.util.Log.d("CallActivity", "Call DISCONNECTED, finishing activity")
                stopCallTimer()
                finish()
                "Disconnected"
            }
            CallState.FAILED -> {
                stopCallTimer()
                finish()
                "Call failed"
            }
        }
    }

    override fun onBackPressed() {
        super.onBackPressed()
        callController?.hangUp()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopCallTimer()

        // Restore audio settings
        audioManager?.isMicrophoneMute = false
        audioManager?.isSpeakerphoneOn = false

        if (callController?.callState?.value != CallState.DISCONNECTED) {
            callController?.hangUp()
        }
    }
}
