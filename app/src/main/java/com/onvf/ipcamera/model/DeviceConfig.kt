package com.onvf.ipcamera.model

import kotlinx.serialization.Serializable

@Serializable
data class DeviceConfig(
    val id: String,
    val host: String,
    val onvifPort: Int,
    val username: String,
    val password: String
)
