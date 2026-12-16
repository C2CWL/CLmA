package com.clma.app.ui.components.message

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.app.R
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.clma.ai.ui.UIMessagePart
import com.clma.app.browser.BrowserActivity
import java.io.File
import java.security.MessageDigest

@Composable
internal fun SkillWebviewCardOrNull(
    part: UIMessagePart.Text,
    modifier: Modifier = Modifier,
): Boolean {
    val card = remember(part.metadata) { part.metadata.readCard() } ?: return false
    val context = LocalContext.current
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, tonalElevation = 2.dp) {
        Column(Modifier.padding(12.dp)) {
            CardDescription(card, part.text)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(onClick = { card.open(context) }) {
                    Text(stringResource(R.string.skill_webview_card_open))
                }
            }
        }
    }
    return true
}

@Composable
private fun CardDescription(card: WebCard, title: String) {
    val mode = if (card.iframe) R.string.skill_webview_card_embedded else R.string.skill_webview_card_direct
    Text(stringResource(mode), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    Text(
        title.ifBlank { stringResource(R.string.skill_webview_card_default_title) },
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        card.url,
        modifier = Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

private data class WebCard(val url: String, val iframe: Boolean, val source: String?) {
    fun open(context: Context) {
        runCatching {
            val local = if (shouldWrapInIframe(url, iframe)) cachedPage(context, url) else null
            val target = local?.let { Uri.fromFile(it).toString() } ?: url
            context.startActivity(BrowserActivity.intent(context, target))
        }
    }
}

internal fun UIMessagePart.Text.hasSkillWebviewMeta(): Boolean = metadata.readCard() != null

private fun JsonObject?.readCard(): WebCard? {
    val fields = this?.get("rikkahub.webview")?.jsonObject ?: return null
    val address = fields["url"]?.jsonPrimitive?.contentOrNull
    if (address.isNullOrBlank()) return null
    return WebCard(
        address,
        fields["iframe"]?.jsonPrimitive?.booleanOrNull ?: true,
        fields["source"]?.jsonPrimitive?.contentOrNull,
    )
}

internal fun shouldWrapInIframe(url: String, iframe: Boolean): Boolean =
    iframe && when (url.substringBefore("://", "").lowercase()) {
        "http", "https" -> true
        else -> false
    }

internal fun buildIframeWrapperHtml(url: String): String {
    val escapedUrl = buildString {
        for (ch in url) {
            when (ch) {
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <style>html, body { height: 100%; margin: 0; }</style>
        </head>
        <body>
        <iframe src="$escapedUrl" style="width:100%; height:100%; border:0; display:block"></iframe>
        </body>
        </html>
    """.trimIndent()
}

private fun cachedPage(context: Context, url: String): File? = runCatching {
    val folder = File(context.cacheDir, "skill-webview")
    folder.mkdirs()
    val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    val page = File(folder, "$hash.html")
    if (page.exists()) return@runCatching page
    val staging = File(folder, "$hash.html.tmp-${System.nanoTime()}")
    try {
        staging.writeText(buildIframeWrapperHtml(url))
        if (staging.renameTo(page)) page else {
            staging.delete()
            null
        }
    } catch (failure: Throwable) {
        staging.delete()
        throw failure
    }
}.getOrNull()
