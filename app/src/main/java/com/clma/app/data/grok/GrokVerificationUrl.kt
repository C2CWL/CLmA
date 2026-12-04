package com.clma.app.data.grok

import java.net.URI

/** Prefer the pre-filled URI, but never open anything outside xAI's known HTTPS hosts. */
internal fun grokVerificationUrl(complete: String?, manual: String?): String? =
    sequenceOf(complete, manual).filterNotNull().firstOrNull { value ->
        val uri = runCatching { URI(value) }.getOrNull()
        uri != null && uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.lowercase() in setOf("auth.x.ai", "accounts.x.ai", "grok.com", "x.ai") &&
            uri.userInfo == null && uri.port in setOf(-1, 443)
    }
