package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.ai.tools.local.PermissionHelper
import com.clma.app.data.notifications.NotificationEntry
import com.clma.app.service.RikkaNotificationListenerService
import com.clma.app.ui.components.ui.CardGroup
import kotlinx.coroutines.flow.MutableStateFlow

private val ListenerConnectedGreen = Color(0xFF22C55E)
private const val RECENT_LIMIT = 50
private const val RECENT_TEXT_LIMIT = 120

/** Shows whether the notification listener is connected and lists the notifications it saw lately. */
@Composable
fun SettingNotificationsPage() {
    val context = LocalContext.current

    // The listener instance is looked up once; when it is not running the page shows the
    // disconnected defaults.
    val listener = remember { RikkaNotificationListenerService.instance }
    val bound by (listener?.bound ?: remember { MutableStateFlow(false) }).collectAsStateWithLifecycle()
    val recent by (listener?.recent ?: remember { MutableStateFlow(emptyList<NotificationEntry>()) })
        .collectAsStateWithLifecycle()

    SettingSubPageScaffold(title = stringResource(R.string.setting_page_notifications)) {
        item("listener_status") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading(stringResource(R.string.setting_page_notifications_status_section))
                CardGroup {
                    item(
                        headlineContent = {
                            Text(
                                text = stringResource(
                                    if (bound) R.string.setting_page_notifications_status_connected
                                    else R.string.setting_page_notifications_status_not_connected
                                ),
                                color = if (bound) ListenerConnectedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        supportingContent = if (bound) null else ({
                            Text(stringResource(R.string.setting_page_notifications_status_help))
                        }),
                    )
                    item(
                        onClick = { context.startActivity(PermissionHelper.notificationListenerSettingsIntent()) },
                        headlineContent = { Text(stringResource(R.string.setting_page_notifications_open_settings)) },
                    )
                }
            }
        }

        item("listener_recent_activity") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading(stringResource(R.string.setting_page_notifications_recent_section))
                // Newest first, capped so a busy device does not render an unbounded list.
                val shown = recent.asReversed().take(RECENT_LIMIT)
                CardGroup {
                    if (shown.isEmpty()) {
                        item(headlineContent = { Text(stringResource(R.string.setting_page_notifications_recent_empty)) })
                    }
                    shown.forEach { entry ->
                        item(
                            headlineContent = {
                                Text("${entry.label}: ${entry.title.ifBlank { stringResource(R.string.ui_no_title) }}")
                            },
                            supportingContent = {
                                Text(
                                    text = entry.text.take(RECENT_TEXT_LIMIT).ifBlank { stringResource(R.string.ui_no_text) } + " · " +
                                        relativeTime(System.currentTimeMillis() - entry.postTimeMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = 16.dp),
    )
}

@Composable
private fun relativeTime(elapsedMs: Long): String {
    val seconds = elapsedMs / 1000
    return when {
        seconds < 60 -> stringResource(R.string.setting_page_notifications_action_ago_seconds, seconds.coerceAtLeast(0).toInt())
        seconds < 3600 -> stringResource(R.string.setting_page_notifications_action_ago_minutes, (seconds / 60).toInt())
        else -> stringResource(R.string.setting_page_notifications_action_ago_hours, (seconds / 3600).toInt())
    }
}
