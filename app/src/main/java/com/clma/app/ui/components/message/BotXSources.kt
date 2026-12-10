package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.ai.tools.RetiredChatToolIds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal data class BotXSource(val url: String, val title: String, val meta: String, val text: String)

private val xSourceUrl = Regex("""https://x\.com/(?:[A-Za-z0-9_]{1,15}(?:/status/[0-9]{1,20})?|i/web/status/[0-9]{1,20})""")

internal fun botXSources(tool: String, output: JsonElement?): List<BotXSource> {
    if (tool !in RetiredChatToolIds.xSourceNames) return emptyList()
    val entries = (output as? JsonObject)?.get("sources") as? JsonArray ?: return emptyList()
    return entries.filterIsInstance<JsonObject>().take(10).mapNotNull { entry ->
        fun field(key: String) = (entry[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val url = field("url").takeIf(xSourceUrl::matches) ?: return@mapNotNull null
        BotXSource(
            url,
            field("title"),
            listOf(field("author"), field("date")).filter { it.isNotBlank() }.joinToString(" · "),
            field("text"),
        )
    }
}

@Composable
internal fun BotXSourceCards(sources: List<BotXSource>) {
    val uriHandler = LocalUriHandler.current
    for (source in sources) {
        OutlinedCard(onClick = { uriHandler.openUri(source.url) }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(source.title.ifBlank { stringResource(R.string.bot_connections_x_source) }, style = MaterialTheme.typography.titleSmall)
                if (source.meta.isNotBlank()) Text(source.meta, style = MaterialTheme.typography.labelMedium)
                if (source.text.isNotBlank()) Text(source.text, style = MaterialTheme.typography.bodySmall)
                Text(source.url, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
