// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/BrowserProfilesManager.tsx, src/components/SignedInSites.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.clma.app.R
import com.clma.app.browser.BotBrowserIdentities
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun BotBrowserIdentitySettings(botId: String) {
    val context = LocalContext.current
    val store = remember(context, botId) { BotBrowserIdentities(context, botId) }
    var open by remember(botId) { mutableStateOf(false) }
    var login by remember(botId) { mutableStateOf(false) }
    var selected by remember(botId) { mutableStateOf(store.selected()) }
    var identities by remember(botId) { mutableStateOf(store.identities()) }
    var name by remember(botId) { mutableStateOf("") }

    TextButton(onClick = { open = true }) { Text(stringResource(R.string.bot_browser_identities)) }
    if (!open) return
    if (login) {
        BotIdentityBrowser(store, selected) { login = false }
        return
    }
    val supported = remember { BotBrowserIdentities.supported() }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.bot_browser_identities)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!supported) {
                    Text(stringResource(R.string.bot_browser_unsupported))
                } else {
                    identities.forEach { (id, label) ->
                        TextButton(onClick = {
                            store.select(id)
                            selected = id
                        }) {
                            val title = label ?: stringResource(R.string.bot_browser_own)
                            Text(if (selected == id) stringResource(R.string.bot_browser_selected, title) else title)
                        }
                    }
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(60) },
                        label = { Text(stringResource(R.string.bot_browser_name)) }, singleLine = true,
                    )
                    TextButton(
                        enabled = name.isNotBlank() && identities.size < 21,
                        onClick = {
                            store.create(name)
                            identities = store.identities()
                            selected = store.selected()
                            name = ""
                        },
                    ) { Text(stringResource(R.string.bot_browser_create)) }
                    Text(stringResource(R.string.bot_browser_sites), style = MaterialTheme.typography.titleSmall)
                    val sites = store.sites(selected)
                    if (sites.isEmpty()) Text(stringResource(R.string.bot_browser_no_sites))
                    sites.forEach { Text(it) }
                }
            }
        },
        confirmButton = {
            if (supported) TextButton(onClick = { login = true }) { Text(stringResource(R.string.bot_browser_open)) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun BotIdentityBrowser(store: BotBrowserIdentities, profile: String, close: () -> Unit) {
    var address by remember { mutableStateOf("") }
    var view by remember { mutableStateOf<WebView?>(null) }
    var recorded by remember { mutableStateOf<Boolean?>(null) }
    var currentPage by remember { mutableStateOf<String?>(null) }
    val destination = address.trim().let { raw ->
        (if ("://" in raw) raw else "https://$raw").toHttpUrlOrNull()
            ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(12.dp)) {
                OutlinedTextField(
                    value = address, onValueChange = { address = it },
                    label = { Text(stringResource(R.string.bot_browser_url)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = destination != null, onClick = {
                        recorded = null
                        currentPage = null
                        destination?.let { view?.loadUrl(it.toString()) }
                    }) { Text(stringResource(R.string.bot_browser_open)) }
                    TextButton(enabled = currentPage != null, onClick = {
                        recorded = currentPage?.let { store.rememberSite(profile, it) } ?: false
                    }) { Text(stringResource(R.string.bot_browser_record_site)) }
                    TextButton(onClick = close) { Text(stringResource(R.string.cancel)) }
                }
                recorded?.let {
                    Text(stringResource(if (it) R.string.bot_browser_site_saved else R.string.bot_browser_no_cookie))
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { context ->
                        val browser = WebView(context)
                        BotBrowserIdentities.attach(browser, profile)
                        browser.settings.javaScriptEnabled = true
                        browser.settings.domStorageEnabled = true
                        browser.settings.allowFileAccess = false
                        browser.settings.allowContentAccess = false
                        browser.webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                request.url.scheme != "https"

                            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                currentPage = null
                                recorded = null
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                currentPage = url
                                recorded = null
                            }
                        }
                        view = browser
                        browser
                    },
                    onRelease = { browser ->
                        browser.destroy()
                    },
                )
            }
        }
    }
}
