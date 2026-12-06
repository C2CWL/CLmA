package com.clma.app.data.gemini

/** Only locally defined text and numeric HTTP status make it to the UI or diagnostics. */
internal enum class GeminiStage(val label: String) {
    SIGN_IN("Google sign-in"),
    REFRESH("Google sign-in refresh"),
    ACCESS("Gemini account setup"),
    MODELS("Gemini model list"),
    STREAM("Gemini response"),
    USAGE("Gemini usage"),
}

internal fun geminiFailure(stage: GeminiStage, http: Int? = null, reauthorize: Boolean = false): String {
    val status = http?.takeIf { it in 100..599 }?.let { " (HTTP $it)" }.orEmpty()
    val action = when {
        reauthorize || http == 401 -> "Sign in to Google again."
        http == 403 -> "This Google account is not authorized for this service. Check access or use another account."
        http == 429 -> "Quota or rate limit reached. Wait and try again."
        http != null && http in 500..599 -> "Google's service is unavailable. Try again later."
        http == null -> "Check your connection and try again."
        stage == GeminiStage.STREAM && http == 404 -> "Refresh the model list and select an available model."
        stage == GeminiStage.STREAM && http == 400 -> "Check that the selected model supports the request settings."
        else -> "Try again."
    }
    return "${stage.label} failed$status. $action"
}

internal fun geminiCallbackFailure(error: String): String = when (error) {
    "access_denied" -> "Google sign-in was cancelled or permission was denied."
    "temporarily_unavailable", "server_error" -> "Google sign-in is temporarily unavailable. Try again later."
    else -> "Google sign-in failed. Start sign-in again."
}


internal class GeminiModelListFailure(message: String) : IllegalStateException(message)

internal class GeminiRefreshFailure(message: String) : IllegalStateException(message)

internal inline fun <T> geminiWithNetworkStage(stage: GeminiStage, block: () -> T): T =
    try {
        block()
    } catch (_: java.io.IOException) {
        if (stage == GeminiStage.MODELS) throw GeminiModelListFailure(geminiFailure(stage))
        error(geminiFailure(stage))
    }
