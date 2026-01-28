package com.onvf.ipcamera.data

import android.content.SharedPreferences
import com.onvf.ipcamera.model.DeviceConfig
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

class DeviceStorage(private val prefs: SharedPreferences) {
    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(DeviceConfig.serializer())

    fun loadDevices(): List<DeviceConfig> {
        val raw = prefs.getString(KEY_DEVICES, null) ?: return emptyList()
        return runCatching { json.decodeFromString(listSerializer, raw) }.getOrDefault(emptyList())
    }

    fun saveDevice(config: DeviceConfig) {
        val devices = loadDevices().toMutableList()
        devices.removeAll { it.id == config.id }
        devices.add(0, config)
        prefs.edit().putString(KEY_DEVICES, json.encodeToString(listSerializer, devices)).apply()
    }

    fun deleteDevice(id: String) {
        val devices = loadDevices().filterNot { it.id == id }
        prefs.edit().putString(KEY_DEVICES, json.encodeToString(listSerializer, devices)).apply()
    }

    companion object {
        private const val KEY_DEVICES = "devices_json"
    }
}
