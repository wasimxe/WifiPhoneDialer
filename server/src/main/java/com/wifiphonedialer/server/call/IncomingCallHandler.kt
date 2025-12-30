package com.wifiphonedialer.server.call

import android.content.Context
import android.telecom.Call
import android.telecom.CallScreeningService
import com.wifiphonedialer.common.models.SignalingMessage

class IncomingCallHandler(private val context: Context) {

    var forwardingMode = ForwardingMode.SIM_FORWARD
    var onIncomingCall: ((String) -> Unit)? = null
    var onForwardToClient: ((String, String) -> Unit)? = null // phoneNumber, clientId

    private val availableClients = mutableListOf<String>()

    fun handleIncomingCall(call: Call) {
        val phoneNumber = call.details.handle?.schemeSpecificPart ?: return

        when (forwardingMode) {
            ForwardingMode.SIM_FORWARD -> {
                // Let the call come through normally
                call.answer(0)
                onIncomingCall?.invoke(phoneNumber)
            }

            ForwardingMode.CLIENT_FORWARD -> {
                if (availableClients.isNotEmpty()) {
                    val targetClient = availableClients.first()
                    onForwardToClient?.invoke(phoneNumber, targetClient)
                    call.disconnect()
                } else {
                    // No clients available, answer normally
                    call.answer(0)
                    onIncomingCall?.invoke(phoneNumber)
                }
            }
        }
    }

    fun registerClient(clientId: String) {
        if (!availableClients.contains(clientId)) {
            availableClients.add(clientId)
        }
    }

    fun unregisterClient(clientId: String) {
        availableClients.remove(clientId)
    }

    enum class ForwardingMode {
        SIM_FORWARD,    // Answer on server device
        CLIENT_FORWARD  // Forward to connected client
    }
}
