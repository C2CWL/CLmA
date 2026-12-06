package com.clma.app.data.grok

import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

internal enum class GrokStage(val label: String) {
    DEVICE_CODE("requesting a sign-in code"),
    DEVICE_APPROVAL("waiting for sign-in approval"),
    TOKEN_REFRESH("refreshing the sign-in token"),
    MODELS("loading the model list"),
    INFERENCE("generating a response"),
}

internal enum class GrokFailureKind {
    AUTHENTICATION, PERMISSION, TIMEOUT, NETWORK, HTTP
}

/** Do not include credentials, device codes, or untrusted server bodies in diagnostics. */
internal class GrokFailure(
    val stage: GrokStage,
    val kind: GrokFailureKind,
    val status: Int? = null,
) : IOException(messageFor(stage, kind, status)) {
    companion object {
        private fun messageFor(stage: GrokStage, kind: GrokFailureKind, status: Int?): String {
            val detail = when (kind) {
                GrokFailureKind.AUTHENTICATION -> "xAI rejected the credentials. Try signing in again."
                GrokFailureKind.PERMISSION -> "xAI denied access. Check account or model permissions."
                GrokFailureKind.TIMEOUT -> "Request timed out. Try again."
                GrokFailureKind.NETWORK -> "Network request failed. Check your connection and try again."
                GrokFailureKind.HTTP -> "xAI returned an error."
            }
            val code = status?.let { " (HTTP $it)" }.orEmpty()
            return "Grok failed while ${stage.label}$code. $detail"
        }
    }
}

internal fun grokHttpFailure(
    stage: GrokStage,
    status: Int,
    rejectedCredentials: Boolean = false,
): GrokFailure = GrokFailure(
    stage = stage,
    kind = when {
        rejectedCredentials || status == 401 -> GrokFailureKind.AUTHENTICATION
        status == 403 -> GrokFailureKind.PERMISSION
        status == 408 || status == 504 -> GrokFailureKind.TIMEOUT
        else -> GrokFailureKind.HTTP
    },
    status = status,
)

internal fun grokTransportFailure(stage: GrokStage, error: IOException): GrokFailure = GrokFailure(
    stage = stage,
    kind = if (error is SocketTimeoutException || error is InterruptedIOException &&
        error.message.equals("timeout", ignoreCase = true)
    ) GrokFailureKind.TIMEOUT else GrokFailureKind.NETWORK,
)
