package com.clma.search

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
enum class SearXNGAuthMode {
    @SerialName("none") NONE,
    @SerialName("basic") BASIC,
    @SerialName("bearer") BEARER,
}

/** The shared app transport must not capture URLs, header values or bodies for these requests. */
object PrivateSearXNGRequest

private val bearerTokenPattern = Regex("[A-Za-z0-9._~+/\\-]+=*")

internal fun searXngBaseUrl(raw: String): HttpUrl? =
    raw.trim().toHttpUrlOrNull()?.takeIf {
        it.encodedUsername.isEmpty() && it.encodedPassword.isEmpty() && it.query == null && it.fragment == null
    }

private fun HttpUrl.origin(): HttpUrl = newBuilder().encodedPath("/").build()

/** Keep credentials on path changes, but never carry them over when editing the configured origin. */
fun SearchServiceOptions.SearXNGOptions.withSearchUrl(url: String): SearchServiceOptions.SearXNGOptions {
    val previous = searXngBaseUrl(this.url)?.origin()
    val next = searXngBaseUrl(url)?.origin()
    return if (this.url.trim() == url.trim() || previous != null && previous == next) copy(url = url)
    else copy(url = url, authMode = authMode ?: effectiveAuthMode, username = "", password = "", bearerToken = "")
}

internal fun searXngSearchRequest(options: SearchServiceOptions.SearXNGOptions, query: String): Request {
    val base = requireNotNull(searXngBaseUrl(options.url)) {
        "Enter a SearXNG HTTP(S) base URL without credentials, query parameters or a fragment"
    }
    val mode = options.effectiveAuthMode
    if (mode != SearXNGAuthMode.NONE) require(base.isHttps) { "SearXNG authentication requires HTTPS" }
    val url = base.newBuilder()
        .encodedPath(base.encodedPath.trimEnd('/') + "/search")
        .addQueryParameter("q", query)
        .addQueryParameter("format", "json")
        .apply {
            options.engines.takeIf(String::isNotBlank)?.let { addQueryParameter("engines", it) }
            options.language.takeIf(String::isNotBlank)?.let { addQueryParameter("language", it) }
        }
        .build()
    return Request.Builder()
        .url(url)
        .tag(PrivateSearXNGRequest::class.java, PrivateSearXNGRequest)
        .apply {
            when (mode) {
                SearXNGAuthMode.NONE -> Unit
                SearXNGAuthMode.BASIC -> {
                    require(options.username.isNotBlank() && ':' !in options.username && options.username.none(Char::isISOControl) &&
                        options.password.isNotBlank() && options.password.none(Char::isISOControl)) {
                        "Enter a valid SearXNG Basic username and password"
                    }
                    header("Authorization", Credentials.basic(options.username, options.password))
                }
                SearXNGAuthMode.BEARER -> {
                    val token = options.bearerToken.trim()
                    require(token.length in 1..4096 && bearerTokenPattern.matches(token)) {
                        "Enter a valid SearXNG Bearer token without the Bearer prefix"
                    }
                    header("Authorization", "Bearer $token")
                }
            }
        }
        .build()
}

internal fun OkHttpClient.searXngSearchClient(request: Request): OkHttpClient =
    newBuilder()
        .cache(null)
        .authenticator(Authenticator.NONE)
        .apply {
            if (request.header("Authorization") != null) {
                // Even same-origin redirects can land outside the configured SearXNG instance.
                followRedirects(false)
                followSslRedirects(false)
            }
        }
        .build()
