// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/bot-browser-profile.ts, server/browser-sites.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.browser

import android.content.Context
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID

internal class BotBrowserIdentities(context: Context, botId: String) {
    private val bot = UUID.fromString(botId)
    private val prefs = context.applicationContext.getSharedPreferences("bot_browser_identities", Context.MODE_PRIVATE)
    private val namesPrefix = "$bot.name."
    private val selection = "$bot.selected"
    private val own = "bot-$bot"

    fun selected(): String = prefs.getString(selection, own) ?: own

    fun identities(): List<Pair<String, String?>> = listOf(own to null) + prefs.all.entries
        .filter { it.key.startsWith(namesPrefix) }
        .mapNotNull { (key, value) -> (value as? String)?.let { key.removePrefix(namesPrefix) to it } }
        .sortedBy { it.second }

    fun create(raw: String) {
        val name = raw.trim()
        require(name.length in 1..60 && identities().size < 21)
        val profile = "$own-${UUID.randomUUID()}"
        prefs.edit().putString(namesPrefix + profile, name).putString(selection, profile).apply()
    }

    fun select(profile: String) {
        require(identities().any { it.first == profile })
        prefs.edit().putString(selection, profile).apply()
    }

    fun rememberSite(profile: String, raw: String): Boolean {
        val url = raw.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
            ?: return false
        val location = url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString()
        val cookies = ProfileStore.getInstance().getProfile(profile)?.cookieManager ?: return false
        if (cookies.getCookie(location).isNullOrEmpty()) return false
        cookies.flush()
        val key = "$profile.sites"
        val records = prefs.getStringSet(key, emptySet()).orEmpty()
            .filterNot { it.toHttpUrlOrNull()?.host == url.host }
        prefs.edit().putStringSet(key, (records.take(99) + location).toSet()).apply()
        return true
    }

    fun sites(profile: String): List<String> = prefs.getStringSet("$profile.sites", emptySet()).orEmpty()
        .filter { hasCookies(profile, it) }.mapNotNull { it.toHttpUrlOrNull()?.host }.distinct().sorted()

    private fun hasCookies(profile: String, url: String): Boolean =
        supported() && !ProfileStore.getInstance().getProfile(profile)?.cookieManager?.getCookie(url).isNullOrEmpty()

    companion object {
        fun supported() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

        fun attach(view: WebView, profile: String) {
            check(supported())
            WebViewCompat.setProfile(view, profile)
        }
    }
}
