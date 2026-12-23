package com.clma.app.ui.components.ui

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Delete01
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.service.ChatError
import com.clma.app.service.ChatErrorSolution
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalSettings
import com.clma.app.utils.UserFacingError
import com.clma.app.utils.ErrorAction
import com.clma.app.utils.explainForUser
import kotlin.uuid.Uuid

@Composable
fun ErrorCardsDisplay(
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
    onSwitchModel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = errors.isNotEmpty(),
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
    ) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (errors.size > 1) ClearErrors(onClearAllErrors)
            for (item in errors) ErrorCard(item, onDismiss = { onDismissError(item.id) }, onSwitchModel = onSwitchModel)
        }
    }
}

@Composable
private fun ClearErrors(clear: () -> Unit) {
    Surface(
        onClick = clear,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = MaterialTheme.colorScheme.onErrorContainer
            Icon(HugeIcons.Delete01, null, Modifier.size(14.dp), tint = ink)
            Text(stringResource(R.string.chat_page_clear_all_errors), style = MaterialTheme.typography.labelSmall, color = ink)
        }
    }
}

internal fun errorCardAction(solution: ChatErrorSolution?, inferred: ErrorAction?): ErrorAction? =
    when (solution) {
        ChatErrorSolution.CheckFastModelSettings -> ErrorAction.OpenModelSettings
        else -> inferred
    }

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun ErrorCard(
    error: ChatError,
    onSwitchModel: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboard.current
    val nav = LocalNavController.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val explanation = remember(error.error) { error.error.explainForUser() }
    val action = errorCardAction(error.solution, explanation.action)
    var open by remember(error.id) { mutableStateOf(false) }
    val timed = settings.errorCardAutoDismiss
    LaunchedEffect(error.id, timed, open) {
        if (!timed || open) return@LaunchedEffect
        delay(5000)
        onDismiss()
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shadowElevation = 4.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ErrorSummary(error.title, explanation, onDismiss)
            FlowRow(Modifier.fillMaxWidth()) {
                when (action) {
                    ErrorAction.SwitchModel -> {
                        if (onSwitchModel != null) ErrorLink(R.string.error_switch_model, onSwitchModel)
                        ErrorLink(R.string.error_action_view_logs) { nav.navigate(Screen.Log) }
                    }
                    ErrorAction.OpenModelSettings -> ErrorLink(R.string.error_action_open_model_settings) {
                        nav.navigate(Screen.SettingModels())
                    }
                    ErrorAction.OpenLogs -> ErrorLink(R.string.error_action_view_logs) { nav.navigate(Screen.Log) }
                    null -> Unit
                }
                val label = if (open) R.string.error_action_hide_details else R.string.error_action_details
                ErrorLink(label) { open = !open }
            }
            Text(
                stringResource(R.string.error_explain_disclaimer),
                Modifier.padding(bottom = 6.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.6f),
            )
            AnimatedVisibility(visible = open) {
                ErrorDetails(explanation.detail) {
                    scope.launch {
                        val clip = ClipData.newPlainText("Error details", explanation.detail)
                        clipboard.setClipEntry(ClipEntry(clipData = clip))
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorLink(label: Int, click: () -> Unit) {
    TextButton(onClick = click) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun ErrorSummary(title: String?, explanation: UserFacingError, dismiss: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onErrorContainer
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) {
                Text(
                    title,
                    style = type.labelSmall,
                    color = ink.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(stringResource(explanation.title), style = type.titleSmall, color = ink)
            Text(stringResource(explanation.reason), style = type.bodySmall, color = ink.copy(alpha = 0.85f))
        }
        IconButton(onClick = dismiss, modifier = Modifier.size(32.dp)) {
            Icon(HugeIcons.Cancel01, stringResource(R.string.chat_page_dismiss_error), Modifier.size(18.dp), tint = ink)
        }
    }
}

@Composable
private fun ErrorDetails(detail: String, copy: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = copy, modifier = Modifier.size(32.dp)) {
                Icon(
                    HugeIcons.Copy01,
                    stringResource(R.string.accessibility_copy_error_message),
                    Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        ) {
            Text(
                detail,
                Modifier.padding(10.dp),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
