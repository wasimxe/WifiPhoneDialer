package com.wifiphonedialer.server.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.ActivityCompat
import com.wifiphonedialer.common.models.CallState

class PhoneStateMonitor(private val context: Context) {

    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private var phoneStateListener: PhoneStateListener? = null
    private var telephonyCallback: TelephonyCallback? = null

    var onCallStateChanged: ((CallState) -> Unit)? = null

    fun startMonitoring() {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            Log.e("PhoneStateMonitor", "READ_PHONE_STATE permission not granted")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Use TelephonyCallback for API 31+
            telephonyCallback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    handleCallStateChange(state)
                }
            }
            telephonyManager.registerTelephonyCallback(context.mainExecutor, telephonyCallback!!)
            Log.d("PhoneStateMonitor", "Started monitoring with TelephonyCallback")
        } else {
            // Use PhoneStateListener for older APIs
            phoneStateListener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    handleCallStateChange(state)
                }
            }
            @Suppress("DEPRECATION")
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
            Log.d("PhoneStateMonitor", "Started monitoring with PhoneStateListener")
        }
    }

    fun stopMonitoring() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            telephonyCallback?.let {
                telephonyManager.unregisterTelephonyCallback(it)
            }
        } else {
            phoneStateListener?.let {
                @Suppress("DEPRECATION")
                telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE)
            }
        }
        Log.d("PhoneStateMonitor", "Stopped monitoring")
    }

    private fun handleCallStateChange(state: Int) {
        val callState = when (state) {
            TelephonyManager.CALL_STATE_IDLE -> {
                Log.d("PhoneStateMonitor", "Call state: IDLE")
                CallState.DISCONNECTED
            }
            TelephonyManager.CALL_STATE_RINGING -> {
                Log.d("PhoneStateMonitor", "Call state: RINGING")
                CallState.RINGING
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                Log.d("PhoneStateMonitor", "Call state: OFFHOOK (ACTIVE)")
                CallState.ACTIVE
            }
            else -> {
                Log.d("PhoneStateMonitor", "Call state: UNKNOWN ($state)")
                CallState.IDLE
            }
        }
        onCallStateChanged?.invoke(callState)
    }
}
