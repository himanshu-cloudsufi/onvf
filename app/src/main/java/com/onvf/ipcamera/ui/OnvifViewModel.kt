package com.onvf.ipcamera.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.onvf.ipcamera.data.DeviceStorage
import com.onvf.ipcamera.logging.OnvifLogger
import com.onvf.ipcamera.model.DeviceConfig
import com.onvf.ipcamera.model.DeviceInfo
import com.onvf.ipcamera.model.MediaProfile
import com.onvf.ipcamera.model.OnvifError
import com.onvf.ipcamera.onvif.OnvifClient
import com.onvf.ipcamera.onvif.OnvifException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.net.URI
import java.util.concurrent.TimeUnit

enum class Screen {
    DEVICE_ENTRY,
    PROFILE_LIST,
    LIVE_VIEW,
    LOGS
}

data class UiState(
    val host: String = "",
    val port: String = "80",
    val username: String = "",
    val password: String = "",
    val isConnecting: Boolean = false,
    val deviceInfo: DeviceInfo? = null,
    val profiles: List<MediaProfile> = emptyList(),
    val selectedProfile: MediaProfile? = null,
    val streamUri: String? = null,
    val errorMessage: String? = null,
    val screen: Screen = Screen.DEVICE_ENTRY,
    val logs: List<String> = emptyList()
)

class OnvifViewModel(
    private val storage: DeviceStorage,
    private val logger: OnvifLogger,
    httpClient: OkHttpClient
) : ViewModel() {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private val client = OnvifClient(httpClient, ::logFromClient)

    private var lastDevice: DeviceConfig? = null
    private var lastTimeOffsetMs: Long = 0L
    private var mediaXAddr: String? = null
    private var lastNonLogScreen: Screen = Screen.DEVICE_ENTRY

    init {
        val saved = storage.loadDevices().firstOrNull()
        if (saved != null) {
            _state.update {
                it.copy(
                    host = saved.host,
                    port = saved.onvifPort.toString(),
                    username = saved.username,
                    password = saved.password
                )
            }
        }
    }

    fun updateHost(value: String) = updateState { it.copy(host = value) }
    fun updatePort(value: String) = updateState { it.copy(port = value) }
    fun updateUsername(value: String) = updateState { it.copy(username = value) }
    fun updatePassword(value: String) = updateState { it.copy(password = value) }

    fun connectAndLoadProfiles() {
        val host = sanitizeHost(state.value.host)
        val port = state.value.port.trim().toIntOrNull()
        val username = state.value.username.trim()
        val password = state.value.password

        if (host.isBlank() || port == null || username.isBlank()) {
            updateState { it.copy(errorMessage = "IP, port, and username are required.") }
            return
        }
        if (host.contains("/")) {
            updateState { it.copy(errorMessage = "Host must be an IP or hostname only (no paths).") }
            return
        }
        if (host.contains(":")) {
            updateState { it.copy(errorMessage = "Do not include port in host. Use the port field.") }
            return
        }

        val deviceId = "${host}:${port}:${username}"
        val device = DeviceConfig(
            id = deviceId,
            host = host,
            onvifPort = port,
            username = username,
            password = password
        )

        lastDevice = device
        storage.saveDevice(device)
        updateState { it.copy(isConnecting = true, errorMessage = null) }

        viewModelScope.launch {
            try {
                log("Connecting to $host:$port")
                val baseUrl = deviceServiceUrl(device)
                val cameraTime = client.getSystemDateAndTime(baseUrl, device)
                lastTimeOffsetMs = cameraTime.epochMillis - System.currentTimeMillis()
                log("Camera time offset: ${lastTimeOffsetMs}ms")

                val deviceInfo = client.getDeviceInformation(device, lastTimeOffsetMs)
                val capabilities = client.getCapabilities(device, lastTimeOffsetMs)
                val resolvedMediaXAddr = capabilities.mediaXAddr ?: fallbackMediaXAddr(device)
                mediaXAddr = resolvedMediaXAddr

                val profiles = client.getProfiles(device, resolvedMediaXAddr, lastTimeOffsetMs)
                if (profiles.isEmpty()) {
                    updateState {
                        it.copy(
                            isConnecting = false,
                            errorMessage = "No media profiles found on device.",
                            deviceInfo = deviceInfo
                        )
                    }
                    return@launch
                }

                updateState {
                    it.copy(
                        isConnecting = false,
                        deviceInfo = deviceInfo,
                        profiles = profiles,
                        screen = Screen.PROFILE_LIST
                    )
                }
                log("Loaded ${profiles.size} profiles")
            } catch (e: OnvifException) {
                handleError(e)
            } catch (e: Exception) {
                updateState { it.copy(isConnecting = false, errorMessage = e.message ?: "Unknown error") }
            }
        }
    }

    fun selectProfile(profile: MediaProfile) {
        val device = lastDevice ?: return
        val media = mediaXAddr ?: return
        updateState { it.copy(isConnecting = true, errorMessage = null, selectedProfile = profile) }

        viewModelScope.launch {
            try {
                val stream = client.getStreamUri(device, media, profile.token, lastTimeOffsetMs)
                val finalUri = addCredentialsIfMissing(stream.uri, device.username, device.password)
                updateState {
                    it.copy(
                        isConnecting = false,
                        streamUri = finalUri,
                        screen = Screen.LIVE_VIEW
                    )
                }
                log("Stream URI resolved: $finalUri")
            } catch (e: OnvifException) {
                handleError(e)
            } catch (e: Exception) {
                updateState { it.copy(isConnecting = false, errorMessage = e.message ?: "Unknown error") }
            }
        }
    }

    fun showLogs() {
        lastNonLogScreen = state.value.screen
        updateState { it.copy(screen = Screen.LOGS) }
    }

    fun closeLogs() {
        updateState { it.copy(screen = lastNonLogScreen) }
    }

    fun backToProfiles() {
        updateState { it.copy(screen = Screen.PROFILE_LIST) }
    }

    fun backToDeviceEntry() {
        updateState { it.copy(screen = Screen.DEVICE_ENTRY) }
    }

    private fun handleError(e: OnvifException) {
        val message = when (val error = e.error) {
            is OnvifError.Http -> "HTTP ${error.code} from device. Check credentials and endpoint."
            is OnvifError.Auth -> error.message
            is OnvifError.Parse -> "Failed to parse response: ${error.message}"
            is OnvifError.Network -> "Network error: ${error.message}"
        }
        updateState { it.copy(isConnecting = false, errorMessage = message) }
        log("Error: $message")
    }

    private fun logFromClient(message: String) {
        val updated = logger.append(message)
        updateState { it.copy(logs = updated) }
    }

    private fun log(message: String) {
        logFromClient(message)
    }

    private fun updateState(block: (UiState) -> UiState) {
        _state.update(block)
    }

    private fun deviceServiceUrl(device: DeviceConfig): HttpUrl {
        return "http://${device.host}:${device.onvifPort}/onvif/device_service".toHttpUrl()
    }

    private fun fallbackMediaXAddr(device: DeviceConfig): String {
        return "http://${device.host}:${device.onvifPort}/onvif/media_service"
    }

    private fun addCredentialsIfMissing(uri: String, username: String, password: String): String {
        return try {
            val parsed = URI(uri)
            if (parsed.userInfo != null || username.isBlank()) {
                uri
            } else {
                val userInfo = "${encodeUserInfo(username)}:${encodeUserInfo(password)}"
                URI(
                    parsed.scheme,
                    userInfo,
                    parsed.host,
                    parsed.port,
                    parsed.path,
                    parsed.query,
                    parsed.fragment
                ).toString()
            }
        } catch (_: Exception) {
            uri
        }
    }

    private fun encodeUserInfo(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val ch = b.toInt() and 0xFF
            val c = ch.toChar()
            if (isUnreserved(c)) {
                out.append(c)
            } else {
                out.append('%')
                out.append(HEX[(ch shr 4) and 0xF])
                out.append(HEX[ch and 0xF])
            }
        }
        return out.toString()
    }

    private fun sanitizeHost(value: String): String {
        return value.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .removeSuffix("/")
    }

    private fun isUnreserved(c: Char): Boolean {
        return c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '.' || c == '_' || c == '~'
    }

    private companion object {
        private val HEX = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F')
    }
}

class OnvifViewModelFactory(private val appContext: Context) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(OnvifViewModel::class.java)) {
            throw IllegalArgumentException("Unknown ViewModel class")
        }

        val prefs = appContext.getSharedPreferences("onvif_devices", Context.MODE_PRIVATE)
        val storage = DeviceStorage(prefs)
        val logger = OnvifLogger()
        val httpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        @Suppress("UNCHECKED_CAST")
        return OnvifViewModel(storage, logger, httpClient) as T
    }
}
