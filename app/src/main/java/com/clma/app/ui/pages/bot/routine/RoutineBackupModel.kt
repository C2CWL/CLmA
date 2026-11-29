package com.clma.app.ui.pages.bot.routine

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotMenu
import com.clma.app.ui.pages.bot.BotMenuItem
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun RoutineBackupModel(models: List<Pair<String, String>>, selected: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    MiuixText(stringResource(R.string.routine2_backup_model), style = MaterialTheme.typography.labelLarge)
    Box {
        BotButton(onClick = { expanded = true }) {
            MiuixText(models.firstOrNull { it.first == selected }?.second ?: stringResource(R.string.routine2_none))
        }
        BotMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BotMenuItem(
                text = { MiuixText(stringResource(R.string.routine2_none)) },
                onClick = { onSelect(null); expanded = false },
            )
            models.forEach { (id, name) ->
                BotMenuItem(
                    text = { MiuixText(name) },
                    onClick = { onSelect(id); expanded = false },
                )
            }
        }
    }
}
