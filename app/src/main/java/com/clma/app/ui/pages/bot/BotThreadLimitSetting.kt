// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/ThreadConcurrencySettings.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.data.botmode.queue.BOT_THREAD_LIMITS

@Composable
internal fun BotThreadLimitSetting(limit: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        TextButton(onClick = { open = true }) {
            Text(stringResource(R.string.bot_queue_thread_limit, limit.coerceIn(BOT_THREAD_LIMITS)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            BOT_THREAD_LIMITS.forEach { count ->
                DropdownMenuItem(text = { Text(count.toString()) }, onClick = {
                    onChange(count)
                    open = false
                })
            }
        }
    }
}
