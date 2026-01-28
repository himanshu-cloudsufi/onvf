package com.onvf.ipcamera.onvif

object SoapEnvelopeBuilder {
    fun build(bodyXml: String, wsseHeaderXml: String?): String {
        val header = wsseHeaderXml?.let { "<s:Header>$it</s:Header>" } ?: ""
        return """
            <s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">
                $header
                <s:Body>
                    $bodyXml
                </s:Body>
            </s:Envelope>
        """.trimIndent()
    }
}
