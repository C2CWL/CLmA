// Adapted from the Bot mode upstream project, src/components/RoomBulletin.tsx, server/routes/groups.ts,
// Copyright 2026 Milind Soni and upstream contributors, Apache License 2.0
// (see the license and attribution in third_party/). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.app.R
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun ChannelBulletin(bulletin: String, onSave: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val title = stringResource(R.string.bot_bulletin_title)
    MiuixCard(
        onClick = {
            draft = bulletin
            editing = true
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            MiuixText(title, style = MaterialTheme.typography.titleSmall)
            MiuixText(
                bulletin.ifBlank { stringResource(R.string.bot_bulletin_add) },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (editing) {
        BotDialog(
            onDismissRequest = { editing = false },
            title = title,
            text = {
                BotTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 12_000) draft = it },
                    label = title,
                    placeholder = stringResource(R.string.bot_bulletin_hint),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 8,
                )
            },
            confirmButton = {
                BotButton(onClick = {
                    onSave(draft)
                    editing = false
                }) { MiuixText(stringResource(R.string.bot_config_save)) }
            },
            dismissButton = {
                BotButton(onClick = { editing = false }) { MiuixText(stringResource(R.string.bot_home_cancel)) }
            },
        )
    }
}
