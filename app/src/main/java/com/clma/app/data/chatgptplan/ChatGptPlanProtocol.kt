package com.clma.app.data.chatgptplan

import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

internal const val PLAN_ISSUER = "https://auth.openai.com"
internal const val PLAN_RESOURCE = "https://api.openai.com/v1"
internal const val PLAN_SCOPE = "chatgpt.tokens.use.direct"
internal const val PLAN_DYNAMIC_CLIENT = "dynamic_agent_client"
internal const val PLAN_CALLBACK = "/auth/callback"
internal const val PLAN_TOKEN = "$PLAN_ISSUER/api/accounts/oauth/token"

private val random = SecureRandom()
private fun b64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
private fun unb64(text: String): ByteArray = Base64.getUrlDecoder().decode(text)
internal fun randomProof(): String = b64(ByteArray(32).also(random::nextBytes))
internal fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonObject.obj(key: String) = get(key) as? JsonObject

internal class PlanAttempt(
    port: Int,
    private val hostId: String,
    private val clientId: String? = null,
    private val idHint: String? = null,
    private val emailHint: String? = null,
    internal val state: String = randomProof(),
    internal val nonce: String = randomProof(),
    internal val verifier: String = randomProof(),
) {
    val redirect = "http://127.0.0.1:$port$PLAN_CALLBACK"

    fun url() = "$PLAN_ISSUER/api/accounts/authorize".toHttpUrl().newBuilder().apply {
        addQueryParameter("client_id", clientId ?: PLAN_DYNAMIC_CLIENT)
        if (clientId == null) addQueryParameter("agent_name_hint", "CLmA")
        addQueryParameter("ext_agent_host_id", hostId)
        idHint?.let { addQueryParameter("id_token_hint", it) }
        emailHint?.let { addQueryParameter("login_hint", it) }
        addQueryParameter("response_type", "code")
        addQueryParameter("redirect_uri", redirect)
        addQueryParameter("scope", "openid profile email offline_access resource.invoke $PLAN_SCOPE")
        addQueryParameter("resource", PLAN_RESOURCE)
        addQueryParameter("state", state)
        addQueryParameter("nonce", nonce)
        addQueryParameter("code_challenge_method", "S256")
        addQueryParameter("code_challenge", b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())))
    }.build()

    fun callback(target: String): PlanCallback? {
        if (!target.startsWith("$PLAN_CALLBACK?") || target.length > 8192) return null
        val url = runCatching { ("http://127.0.0.1" + target).toHttpUrl() }.getOrNull() ?: return null
        if (url.encodedPath != PLAN_CALLBACK || url.fragment != null) return null
        if (listOf("state", "code", "error", "client_id").any { url.queryParameterValues(it).size > 1 }) return null
        val received = url.queryParameter("state") ?: return null
        if (!MessageDigest.isEqual(received.toByteArray(), state.toByteArray())) return null
        if (url.queryParameter("error") != null) return PlanCallback.Denied
        val issued = url.queryParameter("client_id") ?: clientId ?: return PlanCallback.Invalid
        if (!Regex("oaiapp_[A-Za-z0-9_-]{1,180}").matches(issued) ||
            (clientId != null && issued != clientId)
        ) return PlanCallback.Invalid
        val code = url.queryParameter("code")?.takeIf { it.isNotBlank() }
            ?: return PlanCallback.Invalid
        return PlanCallback.Code(issued, code)
    }
}

internal sealed interface PlanCallback {
    data object Denied : PlanCallback
    data object Invalid : PlanCallback
    class Code(val clientId: String, val code: String) : PlanCallback
}

internal class PlanIdentity(val subject: String, val email: String?)

/** Pin to the OpenAI issuer and RS256; never follow URLs or key material from the JWT. */
internal fun validatePlanIdToken(
    token: String,
    jwks: JsonObject,
    clientId: String,
    nonce: String,
    nowSeconds: Long,
): PlanIdentity {
    require(token.length <= 65_536)
    val parts = token.split('.')
    require(parts.size == 3 && parts.all { it.isNotEmpty() })
    val header = Json.parseToJsonElement(unb64(parts[0]).decodeToString()).jsonObject
    require(header.string("alg") == "RS256" && header["crit"] == null)
    val kid = requireNotNull(header.string("kid")).also { require(it.isNotBlank()) }
    val jwk = jwks["keys"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }
        .single { it.string("kid") == kid }
    require(jwk.string("kty") == "RSA" &&
        (jwk["use"] == null || jwk.string("use") == "sig") &&
        (jwk["alg"] == null || jwk.string("alg") == "RS256") &&
        (jwk["key_ops"] == null || jwk["key_ops"]?.jsonArray.orEmpty().any { it == JsonPrimitive("verify") }))
    val modulo = BigInteger(1, unb64(requireNotNull(jwk.string("n"))))
    val exponent = BigInteger(1, unb64(requireNotNull(jwk.string("e"))))
    require(modulo.bitLength() in 2048..8192)
    val key = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulo, exponent))
    require(Signature.getInstance("SHA256withRSA").run {
        initVerify(key)
        update("${parts[0]}.${parts[1]}".toByteArray(Charsets.US_ASCII))
        verify(unb64(parts[2]))
    })
    val claims = Json.parseToJsonElement(unb64(parts[1]).decodeToString()).jsonObject
    require(claims.string("iss") == PLAN_ISSUER && claims.string("nonce") == nonce)
    val audience = claims["aud"]
    require(audience == JsonPrimitive(clientId) ||
        (audience is JsonArray && audience.singleOrNull() == JsonPrimitive(clientId)))
    require(claims["azp"] == null || claims.string("azp") == clientId)
    val exp = (claims["exp"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
    require(exp != null && exp > nowSeconds)
    claims["nbf"]?.let {
        val nbf = (it as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
        require(nbf != null && nbf <= nowSeconds)
    }
    val subject = requireNotNull(claims.string("sub")).also { require(it.isNotBlank()) }
    val email = claims.string("email")?.takeIf {
        claims["email_verified"] == JsonPrimitive(true) && it.isNotBlank()
    }
    return PlanIdentity(subject, email)
}

internal fun terminalPlanGrantError(grantType: String, status: Int, code: String?): Boolean = when (grantType) {
    "authorization_code" -> status == 400 && code == "invalid_grant"
    "refresh_token" -> status in setOf(400, 401) && code in setOf(
        "invalid_grant", "invalid_refresh_token", "token_expired", "refresh_token_expired",
        "refresh_token_invalidated", "refresh_token_reused",
    )
    else -> false
}
