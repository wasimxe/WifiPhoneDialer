package com.wifiphonedialer.common.models

data class ServerDiscoveryInfo(
    val serverName: String,
    val ipAddress: String,
    val port: Int,
    val isLocal: Boolean
)
