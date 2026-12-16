package com.clma.oauth

import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri

/** Opens an OAuth authorization page for the user. */
fun interface OAuthAuthorizationLauncher {
    fun launch(context: Context, authorizationUrl: String)
}

/** Shows the authorization page in a Custom Tab, started as a new task so any context works. */
object CustomTabsOAuthAuthorizationLauncher : OAuthAuthorizationLauncher {
    override fun launch(context: Context, authorizationUrl: String) {
        val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
        tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tab.launchUrl(context, authorizationUrl.toUri())
    }
}
