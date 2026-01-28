package com.onvf.ipcamera.onvif

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64

class WsSecurityTest {
    @Test
    fun createDigest_matchesExpected() {
        val nonce = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08)
        val createdMillis = Instant.parse("2026-01-24T12:00:00Z").toEpochMilli()
        val parts = WsSecurity.createDigest("admin", "password", createdMillis, nonce)

        val expectedNonce = Base64.getEncoder().encodeToString(nonce)
        val expectedDigestInput = nonce + parts.createdIso.toByteArray(Charsets.UTF_8) + "password".toByteArray(Charsets.UTF_8)
        val expectedDigest = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1").digest(expectedDigestInput)
        )

        assertEquals(expectedNonce, parts.nonceB64)
        assertEquals(expectedDigest, parts.digestB64)
    }
}
