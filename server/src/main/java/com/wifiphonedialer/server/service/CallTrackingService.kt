package com.wifiphonedialer.server.service

import android.telecom.Call
import android.telecom.InCallService
import android.util.Log

class CallTrackingService : InCallService() {

    override fun onCallAdded(call: Call?) {
        super.onCallAdded(call)
        call?.let {
            Log.d("CallTrackingService", "Call added: ${call.details?.handle}")
            // Notify CallManager about this call
            callManager?.setCall(it)
        }
    }

    override fun onCallRemoved(call: Call?) {
        super.onCallRemoved(call)
        Log.d("CallTrackingService", "Call removed")
    }

    companion object {
        var callManager: com.wifiphonedialer.server.call.CallManager? = null
    }
}
