// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/ThreadConcurrencySettings.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.data.botmode.queue.BOT_THREAD_LIMITS
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotThreadLimitSetting(limit: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        BotButton(onClick = { open = true }) {
            MiuixText(stringResource(R.string.bot_queue_thread_limit, limit.coerceIn(BOT_THREAD_LIMITS)))
        }
        BotMenu(expanded = open, onDismissRequest = { open = false }) {
            BOT_THREAD_LIMITS.forEach { count ->
                BotMenuItem(text = { MiuixText(count.toString()) }, onClick = {
                    onChange(count)
                    open = false
                })
            }
        }
    }
}
