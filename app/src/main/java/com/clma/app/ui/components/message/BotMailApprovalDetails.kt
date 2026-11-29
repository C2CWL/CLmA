package com.clma.app.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject

@Composable
internal fun BotMailApprovalDetails(input: JsonElement?) {
    val args = input as? JsonObject
    val recipients = (args?.get("to") as? JsonPrimitive)?.content.orEmpty()
    val subject = (args?.get("subject") as? JsonPrimitive)?.content.orEmpty()
    val body = (args?.get("body") as? JsonPrimitive)?.content.orEmpty()
    val attachments = (args?.get("attachments") as? JsonArray).orEmpty()
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.bot_mail_review_recipients, recipients), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.bot_mail_review_subject, subject), style = MaterialTheme.typography.bodySmall)
            Text(body, style = MaterialTheme.typography.bodySmall)
            if (attachments.isNotEmpty()) {
                Text(stringResource(R.string.bot_mail_attachments), style = MaterialTheme.typography.labelMedium)
                for (file in attachments) {
                    val reference = (file as? JsonPrimitive)?.content ?: file.toString()
                    Text(reference.substringAfter('/'), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
