package com.onvf.ipcamera.onvif

import org.junit.Assert.assertTrue
import org.junit.Test

class SoapEnvelopeBuilderTest {
    @Test
    fun build_includesHeaderAndBody() {
        val body = "<GetDeviceInformation/>"
        val header = "<wsse:Security/>"
        val envelope = SoapEnvelopeBuilder.build(body, header)
        assertTrue(envelope.contains("<s:Header>"))
        assertTrue(envelope.contains(header))
        assertTrue(envelope.contains(body))
        assertTrue(envelope.contains("<s:Body>"))
    }
}
