package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.DatabaseRestore

private const val DAY_MS = 24L * 60 * 60 * 1000

/** True when reminders are enabled and more than intervalDays whole days passed since the last backup. */
internal fun isBackupReminderDue(enabled: Boolean, lastBackupTime: Long, intervalDays: Int, now: Long): Boolean =
    enabled && (now - lastBackupTime) > intervalDays * DAY_MS

/** Whole days elapsed since [lastBackupTime]. */
internal fun daysSinceBackup(lastBackupTime: Long, now: Long): Long = (now - lastBackupTime) / DAY_MS

/**
 * Card reminding the user to back up, shown only when the reminder is due. Tapping it calls
 * [onClick]; the close button hides it until this composable is remembered again.
 */
@Composable
fun BackupReminderCard(
    settings: Settings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(),
) {
    val config = settings.backupReminderConfig
    var dismissed by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()

    if (dismissed || !isBackupReminderDue(config.enabled, config.lastBackupTime, config.intervalDays, now)) return

    Card(onClick = onClick, modifier = modifier, colors = colors) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = HugeIcons.DatabaseRestore,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.backup_page_reminder_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                val subtitle = if (config.lastBackupTime == 0L) {
                    stringResource(R.string.backup_page_reminder_never_backed_up)
                } else {
                    stringResource(R.string.backup_page_reminder_last_days, daysSinceBackup(config.lastBackupTime, now))
                }
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(
                onClick = { dismissed = true },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = HugeIcons.Cancel01,
                    contentDescription = stringResource(R.string.backup_page_reminder_dismiss),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
