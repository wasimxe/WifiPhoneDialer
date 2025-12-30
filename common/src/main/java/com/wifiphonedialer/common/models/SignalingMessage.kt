package com.wifiphonedialer.common.models

import com.google.gson.Gson

sealed class SignalingMessage {
    abstract val type: String

    data class CallRequest(
        override val type: String = "CALL_REQUEST",
        val phoneNumber: String,
        val clientId: String
    ) : SignalingMessage()

    data class CallResponse(
        override val type: String = "CALL_RESPONSE",
        val accepted: Boolean,
        val reason: String? = null
    ) : SignalingMessage()

    data class CallStateUpdate(
        override val type: String = "CALL_STATE_UPDATE",
        val state: CallState,
        val message: String? = null
    ) : SignalingMessage()

    data class Offer(
        override val type: String = "OFFER",
        val sdp: String
    ) : SignalingMessage()

    data class Answer(
        override val type: String = "ANSWER",
        val sdp: String
    ) : SignalingMessage()

    data class IceCandidate(
        override val type: String = "ICE_CANDIDATE",
        val sdpMid: String?,
        val sdpMLineIndex: Int,
        val candidate: String
    ) : SignalingMessage()

    data class HangUp(
        override val type: String = "HANG_UP",
        val reason: String? = null
    ) : SignalingMessage()

    data class IncomingCall(
        override val type: String = "INCOMING_CALL",
        val phoneNumber: String
    ) : SignalingMessage()

    data class ServerStatus(
        override val type: String = "SERVER_STATUS",
        val busy: Boolean,
        val message: String
    ) : SignalingMessage()

    data class ServerInfo(
        override val type: String = "SERVER_INFO",
        val serverName: String,
        val version: String,
        val busy: Boolean
    ) : SignalingMessage()

    companion object {
        private val gson = Gson()

        fun fromJson(json: String): SignalingMessage? {
            return try {
                val base = gson.fromJson(json, Map::class.java)
                when (base["type"] as? String) {
                    "CALL_REQUEST" -> gson.fromJson(json, CallRequest::class.java)
                    "CALL_RESPONSE" -> gson.fromJson(json, CallResponse::class.java)
                    "CALL_STATE_UPDATE" -> gson.fromJson(json, CallStateUpdate::class.java)
                    "OFFER" -> gson.fromJson(json, Offer::class.java)
                    "ANSWER" -> gson.fromJson(json, Answer::class.java)
                    "ICE_CANDIDATE" -> gson.fromJson(json, IceCandidate::class.java)
                    "HANG_UP" -> gson.fromJson(json, HangUp::class.java)
                    "INCOMING_CALL" -> gson.fromJson(json, IncomingCall::class.java)
                    "SERVER_STATUS" -> gson.fromJson(json, ServerStatus::class.java)
                    "SERVER_INFO" -> gson.fromJson(json, ServerInfo::class.java)
                    else -> null
                }
            } catch (e: Exception) {
                null
            }
        }

        fun toJson(message: SignalingMessage): String {
            return gson.toJson(message)
        }
    }
}
