package com.wifiphonedialer.client

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.wifiphonedialer.client.call.CallController
import com.wifiphonedialer.client.databinding.ActivityCallBinding
import com.wifiphonedialer.common.models.CallState
import kotlinx.coroutines.launch

class CallActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCallBinding
    private lateinit var callController: CallController
    private var phoneNumber: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        phoneNumber = intent.getStringExtra("PHONE_NUMBER")
        callController = MainActivity.callController ?: CallController(this)

        setupUI()
        observeCallState()

        phoneNumber?.let { number ->
            binding.tvPhoneNumber.text = number
            binding.tvCallStatus.text = "Connecting..."
            callController.initiateCall(number)
        }
    }

    private fun setupUI() {
        binding.btnHangUp.setOnClickListener {
            callController.hangUp()
            finish()
        }
    }

    private fun observeCallState() {
        lifecycleScope.launch {
            callController.callState.collect { state ->
                updateCallState(state)
            }
        }
    }

    private fun updateCallState(state: CallState) {
        binding.tvCallStatus.text = when (state) {
            CallState.IDLE -> "Idle"
            CallState.DIALING -> "Dialing..."
            CallState.RINGING -> "Ringing..."
            CallState.ACTIVE -> "In call"
            CallState.HOLDING -> "On hold"
            CallState.DISCONNECTED -> {
                finish()
                "Disconnected"
            }
            CallState.FAILED -> {
                finish()
                "Call failed"
            }
        }
    }

    override fun onBackPressed() {
        super.onBackPressed()
        callController.hangUp()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (callController.callState.value != CallState.DISCONNECTED) {
            callController.hangUp()
        }
    }
}
