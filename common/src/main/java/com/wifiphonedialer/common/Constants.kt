package com.wifiphonedialer.common

object Constants {
    // Network Configuration
    const val DEFAULT_SIGNALING_PORT = 5128
    const val MDNS_SERVICE_TYPE = "_wifidialer._tcp."
    const val MDNS_SERVICE_NAME = "WifiPhoneDialer"

    // WebRTC Configuration
    const val STUN_SERVER = "stun:stun.l.google.com:19302"

    // Audio Configuration
    const val AUDIO_CODEC = "opus"
    const val AUDIO_SAMPLE_RATE = 48000
    const val AUDIO_CHANNELS = 1

    // Connection Timeout
    const val CONNECTION_TIMEOUT_MS = 10000L
    const val CALL_TIMEOUT_MS = 30000L

    // IP Scanning
    const val IP_SCAN_TIMEOUT_MS = 100L
}
