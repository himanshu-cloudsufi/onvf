package com.onvf.ipcamera.onvif

import com.onvf.ipcamera.model.CameraTime
import com.onvf.ipcamera.model.Capabilities
import com.onvf.ipcamera.model.DeviceConfig
import com.onvf.ipcamera.model.DeviceInfo
import com.onvf.ipcamera.model.MediaProfile
import com.onvf.ipcamera.model.OnvifError
import com.onvf.ipcamera.model.StreamUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant

class OnvifClient(
    private val http: OkHttpClient,
    private val logger: (String) -> Unit
) {
    suspend fun getSystemDateAndTime(baseUrl: HttpUrl, device: DeviceConfig? = null): CameraTime {
        val body = """
            <GetSystemDateAndTime xmlns=\"http://www.onvif.org/ver10/device/wsdl\"/>
        """.trimIndent()

        return try {
            val xml = postSoap(baseUrl, body, null)
            parseOrThrow { SoapParsers.parseSystemDateAndTime(xml) }
        } catch (e: OnvifException) {
            if (e.error is OnvifError.Http && (e.error.code == 401 || e.error.code == 403) && device != null) {
                val xml = postSoap(baseUrl, body, wssePartsFor(device, 0L))
                parseOrThrow { SoapParsers.parseSystemDateAndTime(xml) }
            } else {
                throw e
            }
        }
    }

    suspend fun getDeviceInformation(device: DeviceConfig, timeOffsetMs: Long): DeviceInfo {
        val body = """
            <GetDeviceInformation xmlns=\"http://www.onvif.org/ver10/device/wsdl\"/>
        """.trimIndent()
        val xml = postSoap(device.deviceServiceUrl(), body, wssePartsFor(device, timeOffsetMs))
        return parseOrThrow { SoapParsers.parseDeviceInfo(xml) }
    }

    suspend fun getCapabilities(device: DeviceConfig, timeOffsetMs: Long): Capabilities {
        val body = """
            <GetCapabilities xmlns=\"http://www.onvif.org/ver10/device/wsdl\">
                <Category>All</Category>
            </GetCapabilities>
        """.trimIndent()
        val xml = postSoap(device.deviceServiceUrl(), body, wssePartsFor(device, timeOffsetMs))
        return parseOrThrow { SoapParsers.parseCapabilities(xml) }
    }

    suspend fun getProfiles(device: DeviceConfig, mediaXAddr: String, timeOffsetMs: Long): List<MediaProfile> {
        val body = """
            <GetProfiles xmlns=\"http://www.onvif.org/ver10/media/wsdl\"/>
        """.trimIndent()
        val xml = postSoap(mediaXAddr.toHttpUrl(), body, wssePartsFor(device, timeOffsetMs))
        return parseOrThrow { SoapParsers.parseProfiles(xml) }
    }

    suspend fun getStreamUri(
        device: DeviceConfig,
        mediaXAddr: String,
        profileToken: String,
        timeOffsetMs: Long
    ): StreamUri {
        val body = """
            <GetStreamUri xmlns=\"http://www.onvif.org/ver10/media/wsdl\">
                <StreamSetup>
                    <Stream xmlns=\"http://www.onvif.org/ver10/schema\">RTP-Unicast</Stream>
                    <Transport xmlns=\"http://www.onvif.org/ver10/schema\">
                        <Protocol>RTSP</Protocol>
                    </Transport>
                </StreamSetup>
                <ProfileToken>${profileToken.escapeXml()}</ProfileToken>
            </GetStreamUri>
        """.trimIndent()
        val xml = postSoap(mediaXAddr.toHttpUrl(), body, wssePartsFor(device, timeOffsetMs))
        return parseOrThrow { SoapParsers.parseStreamUri(xml) }
    }

    private suspend fun postSoap(url: HttpUrl, bodyXml: String, wsseParts: WsSecurity.WsseParts?): String {
        return try {
            postSoap(url, bodyXml, wsseParts, SOAP_MEDIA_TYPE_12, soap11 = false)
        } catch (e: OnvifException) {
            if (shouldFallbackToSoap11(e)) {
                logger("SOAP 1.2 rejected; retrying with SOAP 1.1")
                postSoap(url, bodyXml, wsseParts, SOAP_MEDIA_TYPE_11, soap11 = true)
            } else {
                throw e
            }
        }
    }

    private suspend fun postSoap(
        url: HttpUrl,
        bodyXml: String,
        wsseParts: WsSecurity.WsseParts?,
        mediaType: okhttp3.MediaType,
        soap11: Boolean
    ): String {
        val header = wsseParts?.let { WsSecurity.buildUsernameToken(it.username, it) }
        val envelope = SoapEnvelopeBuilder.build(bodyXml, header)
        val requestBody = envelope.toRequestBody(mediaType)
        val requestBuilder = Request.Builder()
            .url(url)
            .post(requestBody)

        if (soap11) {
            requestBuilder.header("SOAPAction", "")
        }

        val request = requestBuilder.build()

        logger("SOAP POST ${url.redacted()} ${bodyXml.firstTagName()} (${mediaType})")

        return withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw OnvifException(OnvifError.Http(response.code))
                    }
                    if (responseBody.isBlank()) {
                        throw OnvifException(OnvifError.Parse("Empty response body"))
                    }
                    responseBody
                }
            } catch (e: IOException) {
                throw OnvifException(OnvifError.Network(e.message ?: "Network error"))
            }
        }
    }

    private fun wssePartsFor(device: DeviceConfig, timeOffsetMs: Long): WsSecurity.WsseParts {
        val now = Instant.now().toEpochMilli() + timeOffsetMs
        return WsSecurity.createDigest(device.username, device.password, now)
    }

    private inline fun <T> parseOrThrow(block: () -> T): T {
        return try {
            block()
        } catch (e: IllegalArgumentException) {
            throw OnvifException(OnvifError.Parse(e.message ?: "Parse error"))
        }
    }

    private fun DeviceConfig.deviceServiceUrl(): HttpUrl {
        return HttpUrl.Builder()
            .scheme("http")
            .host(host)
            .port(onvifPort)
            .addPathSegments("onvif/device_service")
            .build()
    }

    private fun HttpUrl.redacted(): String {
        return newBuilder().username("").password("").build().toString()
    }

    private fun String.firstTagName(): String {
        val trimmed = trimStart()
        val start = trimmed.indexOf('<')
        val end = trimmed.indexOf('>', start + 1)
        if (start == -1 || end == -1) return "(unknown)"
        return trimmed.substring(start + 1, end).split(" ")[0].replace("/", "")
    }

    private fun String.escapeXml(): String {
        return replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun shouldFallbackToSoap11(e: OnvifException): Boolean {
        return (e.error as? OnvifError.Http)?.code in setOf(400, 415, 500)
    }

    private companion object {
        val SOAP_MEDIA_TYPE_12 = "application/soap+xml; charset=utf-8".toMediaType()
        val SOAP_MEDIA_TYPE_11 = "text/xml; charset=utf-8".toMediaType()
    }
}

class OnvifException(val error: OnvifError) : Exception()
