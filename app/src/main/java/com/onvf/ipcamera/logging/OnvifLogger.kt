package com.onvf.ipcamera.logging

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class OnvifLogger(private val maxLines: Int = 200) {
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun append(message: String): List<String> {
        val sanitized = redact(message)
        val timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now().atOffset(ZoneOffset.UTC))
        lines.addFirst("$timestamp $sanitized")
        while (lines.size > maxLines) {
            lines.removeLast()
        }
        return lines.toList()
    }

    private fun redact(message: String): String {
        val redactedPasswords = message.replace(
            Regex("<Password[^>]*>.*?</Password>", RegexOption.IGNORE_CASE),
            "<Password>***</Password>"
        )
        return redactRtspUserInfo(redactedPasswords)
    }

    private fun redactRtspUserInfo(message: String): String {
        val pattern = Regex("rtsp://([^@/]+)@")
        return pattern.replace(message) { match ->
            val userInfo = match.groupValues[1]
            val sanitized = if (userInfo.contains(":")) {
                val username = userInfo.substringBefore(":")
                "${username}:***"
            } else {
                "***"
            }
            "rtsp://$sanitized@"
        }
    }
}
