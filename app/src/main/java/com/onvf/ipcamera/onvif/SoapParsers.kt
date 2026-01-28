package com.onvf.ipcamera.onvif

import com.onvf.ipcamera.model.CameraTime
import com.onvf.ipcamera.model.Capabilities
import com.onvf.ipcamera.model.DeviceInfo
import com.onvf.ipcamera.model.MediaProfile
import com.onvf.ipcamera.model.StreamUri
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.time.LocalDateTime
import java.time.ZoneOffset

object SoapParsers {
    fun parseSystemDateAndTime(xml: String): CameraTime {
        val parser = newParser(xml)
        var inUtc = false
        var inLocal = false
        var hasUtc = false
        val utc = DateTimeParts()
        val local = DateTimeParts()
        var timeZoneText: String? = null

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "UTCDateTime" -> inUtc = true
                        "LocalDateTime" -> inLocal = true
                        "TimeZone" -> timeZoneText = parser.nextText().trim()
                        "Year" -> readValue(parser, inUtc, inLocal, utc, local) { parts, value -> parts.year = value }
                        "Month" -> readValue(parser, inUtc, inLocal, utc, local) { parts, value -> parts.month = value }
                        "Day" -> readValue(parser, inUtc, inLocal, utc, local) { parts, value -> parts.day = value }
                        "Hour" -> readValue(parser, inUtc, inLocal, utc, local) { parts, value -> parts.hour = value }
                        "Minute" -> readValue(parser, inUtc, inLocal, utc, local) { parts, value -> parts.minute = value }
                        "Second" -> readValue(parser, inUtc, inLocal, utc, local) { parts, value -> parts.second = value }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "UTCDateTime" -> {
                            inUtc = false
                            hasUtc = true
                        }
                        "LocalDateTime" -> inLocal = false
                    }
                }
            }
            parser.next()
        }

        val parts = if (hasUtc) utc else local
        if (parts.year == 0) {
            throw IllegalArgumentException("Missing DateTime in response")
        }
        val dateTime = LocalDateTime.of(
            parts.year,
            parts.month.coerceAtLeast(1),
            parts.day.coerceAtLeast(1),
            parts.hour,
            parts.minute,
            parts.second
        )
        val offset = if (hasUtc) ZoneOffset.UTC else parseZoneOffset(timeZoneText)
        val epochMillis = dateTime.toInstant(offset ?: ZoneOffset.UTC).toEpochMilli()
        return CameraTime(epochMillis)
    }

    fun parseDeviceInfo(xml: String): DeviceInfo {
        val parser = newParser(xml)
        var manufacturer = ""
        var model = ""
        var firmware = ""
        var serial = ""

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "Manufacturer" -> manufacturer = parser.nextText().trim()
                    "Model" -> model = parser.nextText().trim()
                    "FirmwareVersion" -> firmware = parser.nextText().trim()
                    "SerialNumber" -> serial = parser.nextText().trim()
                }
            }
            parser.next()
        }

        return DeviceInfo(
            manufacturer = manufacturer,
            model = model,
            firmware = firmware,
            serial = serial
        )
    }

    fun parseCapabilities(xml: String): Capabilities {
        val parser = newParser(xml)
        var inMedia = false
        var inMedia2 = false
        var mediaXAddr: String? = null
        var media2XAddr: String? = null

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "Media" -> inMedia = true
                        "Media2" -> inMedia2 = true
                        "XAddr" -> {
                            when {
                                inMedia && mediaXAddr == null -> mediaXAddr = parser.nextText().trim()
                                inMedia2 && media2XAddr == null -> media2XAddr = parser.nextText().trim()
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "Media" -> inMedia = false
                        "Media2" -> inMedia2 = false
                    }
                }
            }
            parser.next()
        }

        return Capabilities(mediaXAddr ?: media2XAddr)
    }

    fun parseProfiles(xml: String): List<MediaProfile> {
        val parser = newParser(xml)
        val profiles = mutableListOf<MediaProfile>()
        var currentToken: String? = null
        var currentName: String? = null

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "Profiles" -> {
                            currentToken = attributeValue(parser, "token")
                            currentName = null
                        }
                        "Name" -> {
                            if (currentToken != null && currentName == null) {
                                currentName = parser.nextText().trim()
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "Profiles" && currentToken != null) {
                        val name = currentName?.ifBlank { currentToken } ?: currentToken
                        profiles.add(MediaProfile(token = currentToken!!, name = name))
                        currentToken = null
                        currentName = null
                    }
                }
            }
            parser.next()
        }

        return profiles
    }

    fun parseStreamUri(xml: String): StreamUri {
        val parser = newParser(xml)
        var uri: String? = null
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "Uri") {
                uri = parser.nextText().trim()
                break
            }
            parser.next()
        }
        if (uri.isNullOrBlank()) {
            throw IllegalArgumentException("Missing stream URI")
        }
        return StreamUri(uri)
    }

    private fun newParser(xml: String): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        return factory.newPullParser().apply {
            setInput(StringReader(xml))
        }
    }

    private fun readValue(
        parser: XmlPullParser,
        inUtc: Boolean,
        inLocal: Boolean,
        utc: DateTimeParts,
        local: DateTimeParts,
        assign: (DateTimeParts, Int) -> Unit
    ) {
        if (inUtc) {
            assign(utc, parser.nextText().trim().toInt())
        } else if (inLocal) {
            assign(local, parser.nextText().trim().toInt())
        }
    }

    private fun attributeValue(parser: XmlPullParser, name: String): String? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i)
            if (attrName == name || attrName.endsWith(":$name")) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun parseZoneOffset(raw: String?): ZoneOffset? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw.trim().uppercase().removePrefix("GMT").removePrefix("UTC")
        val match = Regex("([+-])(\\d{2})(?::?(\\d{2}))").find(normalized) ?: return null
        val sign = if (match.groupValues[1] == "-") -1 else 1
        val hours = match.groupValues[2].toInt()
        val minutes = match.groupValues[3].toInt()
        return ZoneOffset.ofHoursMinutes(sign * hours, sign * minutes)
    }

    private data class DateTimeParts(
        var year: Int = 0,
        var month: Int = 0,
        var day: Int = 0,
        var hour: Int = 0,
        var minute: Int = 0,
        var second: Int = 0
    )
}
