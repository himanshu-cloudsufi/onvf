package com.onvf.ipcamera.model

sealed class OnvifError {
    data class Http(val code: Int) : OnvifError()
    data class Parse(val message: String) : OnvifError()
    data class Auth(val message: String) : OnvifError()
    data class Network(val message: String) : OnvifError()
}
