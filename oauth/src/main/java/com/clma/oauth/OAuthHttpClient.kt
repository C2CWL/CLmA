package com.clma.oauth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Minimal OAuth 2 client: dynamic client registration (RFC 7591), PKCE (RFC 7636),
 * authorization-code exchange and refresh-token grants. Token endpoints are called with
 * form bodies; registration with JSON. Non-2xx answers become [IOException]s.
 */
class OAuthHttpClient(
    private val httpClient: OkHttpClient,
) {
    @Serializable
    data class ClientRegistrationRequest(
        @SerialName("client_name") val clientName: String,
        @SerialName("redirect_uris") val redirectUris: List<String>,
        @SerialName("grant_types") val grantTypes: List<String> =
            listOf("authorization_code", "refresh_token"),
        @SerialName("response_types") val responseTypes: List<String> = listOf("code"),
        @SerialName("token_endpoint_auth_method") val tokenEndpointAuthMethod: String = "none",
        @SerialName("scope") val scope: String? = null,
    )

    @Serializable
    data class ClientRegistrationResponse(
        @SerialName("client_id") val clientId: String,
        @SerialName("client_secret") val clientSecret: String? = null,
    )

    @Serializable
    data class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("token_type") val tokenType: String = "Bearer",
        @SerialName("expires_in") val expiresIn: Long? = null,
        @SerialName("refresh_token") val refreshToken: String? = null,
        val scope: String? = null,
    )

    data class Pkce(val verifier: String, val challenge: String)

    data class AuthorizationRequest(
        val authorizationEndpoint: String,
        val clientId: String,
        val redirectUri: String,
        val pkce: Pkce,
        val state: String,
        val scope: String? = null,
        val resources: List<String> = emptyList(),
        val additionalParameters: Map<String, String> = emptyMap(),
    )

    data class AuthorizationCodeTokenRequest(
        val tokenEndpoint: String,
        val clientId: String,
        val clientSecret: String? = null,
        val code: String,
        val codeVerifier: String,
        val redirectUri: String,
        val resources: List<String> = emptyList(),
        val additionalParameters: Map<String, String> = emptyMap(),
    )

    data class RefreshTokenRequest(
        val tokenEndpoint: String,
        val clientId: String,
        val clientSecret: String? = null,
        val refreshToken: String,
        val scope: String? = null,
        val resources: List<String> = emptyList(),
        val additionalParameters: Map<String, String> = emptyMap(),
    )

    suspend fun registerClient(
        registrationEndpoint: String,
        request: ClientRegistrationRequest,
    ): ClientRegistrationResponse {
        val payload = codec.encodeToString(ClientRegistrationRequest.serializer(), request)
        val text = post(registrationEndpoint, payload.toRequestBody(JSON))
        return codec.decodeFromString(ClientRegistrationResponse.serializer(), text)
    }

    fun generatePkce(): Pkce {
        val verifier = randomToken(byteCount = 32)
        val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Pkce(verifier = verifier, challenge = urlSafe(hash))
    }

    fun generateState(): String = randomToken(byteCount = 16)

    fun buildAuthorizationUrl(request: AuthorizationRequest): String {
        val endpoint = request.authorizationEndpoint.toHttpUrlOrNull()
            ?: error("非法的授权端点: ${request.authorizationEndpoint}")
        val params = buildList {
            add("response_type" to "code")
            add("client_id" to request.clientId)
            add("redirect_uri" to request.redirectUri)
            add("code_challenge" to request.pkce.challenge)
            add("code_challenge_method" to "S256")
            add("state" to request.state)
            addOptionalExtras(request.scope, request.resources, request.additionalParameters)
        }
        val builder = endpoint.newBuilder()
        for ((key, value) in params) builder.addQueryParameter(key, value)
        return builder.build().toString()
    }

    suspend fun exchangeAuthorizationCode(request: AuthorizationCodeTokenRequest): TokenResponse {
        val fields = buildList {
            add("grant_type" to "authorization_code")
            add("code" to request.code)
            add("redirect_uri" to request.redirectUri)
            add("client_id" to request.clientId)
            add("code_verifier" to request.codeVerifier)
            request.clientSecret?.takeIf { it.isNotBlank() }?.let { add("client_secret" to it) }
            addOptionalExtras(null, request.resources, request.additionalParameters)
        }
        return requestToken(request.tokenEndpoint, fields)
    }

    suspend fun refreshToken(request: RefreshTokenRequest): TokenResponse {
        val fields = buildList {
            add("grant_type" to "refresh_token")
            add("refresh_token" to request.refreshToken)
            add("client_id" to request.clientId)
            request.clientSecret?.takeIf { it.isNotBlank() }?.let { add("client_secret" to it) }
            addOptionalExtras(request.scope, request.resources, request.additionalParameters)
        }
        return requestToken(request.tokenEndpoint, fields)
    }

    /** Appends scope (when non-blank), every resource indicator, then caller extras, in that order. */
    private fun MutableList<Pair<String, String>>.addOptionalExtras(
        scope: String?,
        resources: List<String>,
        extras: Map<String, String>,
    ) {
        scope?.takeIf { it.isNotBlank() }?.let { add("scope" to it) }
        resources.forEach { add("resource" to it) }
        extras.forEach { (key, value) -> add(key to value) }
    }

    private suspend fun requestToken(endpoint: String, fields: List<Pair<String, String>>): TokenResponse {
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val text = post(endpoint, form)
        return codec.decodeFromString(TokenResponse.serializer(), text)
    }

    private suspend fun post(url: String, body: RequestBody): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(body)
            .build()
        httpClient.newCall(request).awaitResponse().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for ${request.url}: ${text.take(300)}")
            }
            text
        }
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }
        })
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        val random = SecureRandom()
        val codec = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
            explicitNulls = false
        }

        fun randomToken(byteCount: Int): String =
            urlSafe(ByteArray(byteCount).also(random::nextBytes))

        fun urlSafe(bytes: ByteArray): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
