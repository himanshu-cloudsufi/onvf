package com.onvf.ipcamera.onvif

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64

object WsSecurity {
    data class WsseParts(
        val username: String,
        val createdIso: String,
        val nonceB64: String,
        val digestB64: String
    )

    fun createDigest(
        username: String,
        password: String,
        createdAtMillis: Long,
        nonceBytes: ByteArray = randomNonce()
    ): WsseParts {
        val createdIso = DateTimeFormatter.ISO_INSTANT.format(
            Instant.ofEpochMilli(createdAtMillis).atOffset(ZoneOffset.UTC)
        )
        val nonceB64 = Base64.getEncoder().encodeToString(nonceBytes)
        val digestInput = nonceBytes + createdIso.toByteArray(Charsets.UTF_8) + password.toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-1").digest(digestInput)
        val digestB64 = Base64.getEncoder().encodeToString(digest)
        return WsseParts(username, createdIso, nonceB64, digestB64)
    }

    fun buildUsernameToken(username: String, parts: WsseParts): String {
        return """
            <wsse:Security xmlns:wsse=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd\"
                xmlns:wsu=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd\">
                <wsse:UsernameToken>
                    <wsse:Username>${username}</wsse:Username>
                    <wsse:Password Type=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest\">
                        ${parts.digestB64}
                    </wsse:Password>
                    <wsse:Nonce EncodingType=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary\">
                        ${parts.nonceB64}
                    </wsse:Nonce>
                    <wsu:Created>${parts.createdIso}</wsu:Created>
                </wsse:UsernameToken>
            </wsse:Security>
        """.trimIndent()
    }

    private fun randomNonce(): ByteArray {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes
    }
}
