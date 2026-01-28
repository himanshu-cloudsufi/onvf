package com.onvf.ipcamera.onvif

import com.onvf.ipcamera.model.MediaProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class SoapParsersTest {
    @Test
    fun parseSystemDateAndTime_readsUtc() {
        val xml = """
            <s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">
                <s:Body>
                    <GetSystemDateAndTimeResponse>
                        <SystemDateAndTime>
                            <UTCDateTime>
                                <Time><Hour>12</Hour><Minute>0</Minute><Second>5</Second></Time>
                                <Date><Year>2026</Year><Month>1</Month><Day>24</Day></Date>
                            </UTCDateTime>
                        </SystemDateAndTime>
                    </GetSystemDateAndTimeResponse>
                </s:Body>
            </s:Envelope>
        """.trimIndent()

        val time = SoapParsers.parseSystemDateAndTime(xml)
        val expected = LocalDateTime.of(2026, 1, 24, 12, 0, 5).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(expected, time.epochMillis)
    }

    @Test
    fun parseCapabilities_readsMediaXAddr() {
        val xml = """
            <s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">
                <s:Body>
                    <GetCapabilitiesResponse>
                        <Capabilities>
                            <Media>
                                <XAddr>http://192.168.1.10/onvif/media_service</XAddr>
                            </Media>
                        </Capabilities>
                    </GetCapabilitiesResponse>
                </s:Body>
            </s:Envelope>
        """.trimIndent()

        val caps = SoapParsers.parseCapabilities(xml)
        assertEquals("http://192.168.1.10/onvif/media_service", caps.mediaXAddr)
    }

    @Test
    fun parseProfiles_readsTokensAndNames() {
        val xml = """
            <s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">
                <s:Body>
                    <GetProfilesResponse>
                        <Profiles token=\"Profile_1\"><Name>MainStream</Name></Profiles>
                        <Profiles token=\"Profile_2\"><Name>SubStream</Name></Profiles>
                    </GetProfilesResponse>
                </s:Body>
            </s:Envelope>
        """.trimIndent()

        val profiles = SoapParsers.parseProfiles(xml)
        assertEquals(listOf(
            MediaProfile("Profile_1", "MainStream"),
            MediaProfile("Profile_2", "SubStream")
        ), profiles)
    }

    @Test
    fun parseStreamUri_readsUri() {
        val xml = """
            <s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">
                <s:Body>
                    <GetStreamUriResponse>
                        <MediaUri>
                            <Uri>rtsp://192.168.1.10/Streaming/Channels/101</Uri>
                        </MediaUri>
                    </GetStreamUriResponse>
                </s:Body>
            </s:Envelope>
        """.trimIndent()

        val stream = SoapParsers.parseStreamUri(xml)
        assertNotNull(stream.uri)
        assertEquals("rtsp://192.168.1.10/Streaming/Channels/101", stream.uri)
    }
}
