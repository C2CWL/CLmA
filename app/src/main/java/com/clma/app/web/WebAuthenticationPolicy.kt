package com.clma.app.web

/** The embedded server is loopback-only. Do not accept requests for other names or origins. */
internal fun allowsWebRequest(port: Int, host: String?, origin: String?): Boolean {
    val allowedHosts = setOf("127.0.0.1:$port", "localhost:$port")
    val authority = host?.lowercase() ?: return false
    return authority in allowedHosts && (origin == null || origin == "http://$authority")
}
