package com.clma.app.ui.components.message

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.secrets.AgentSecretsStore
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.pages.setting.authenticateForSecrets
import com.clma.app.ui.pages.setting.canAuthenticateForSecrets
import com.clma.app.ui.pages.setting.findFragmentActivity
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.hugeicons.stroke.Lock
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Value is read only after a local gesture + authentication, never saved in message state. */
@Composable
internal fun SecretResultCard(tool: UIMessagePart.Tool) {
    val name = (parseToolOutputContent(tool) as? JsonObject)
        ?.get("secret_name")?.jsonPrimitive?.contentOrNull ?: return
    val store: AgentSecretsStore = koinInject()
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    var revealed by remember(tool.toolCallId, name) { mutableStateOf<String?>(null) }
    var busy by remember(tool.toolCallId) { mutableStateOf(false) }
    val title = stringResource(R.string.setting_secrets_page_auth_title)
    val subtitle = stringResource(R.string.setting_secrets_page_auth_subtitle)
    val authUnavailable = stringResource(R.string.setting_secrets_page_auth_unavailable)
    val authFailed = stringResource(R.string.setting_secrets_page_auth_failed)
    val unavailable = stringResource(R.string.setting_secrets_page_value_unavailable)
    val copied = stringResource(R.string.setting_secrets_page_copied)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) revealed = null
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            revealed = null
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun copyValue(value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("CLmA secret", value)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        clipboard.setPrimaryClip(clip)
        toaster.show(copied, ToastType.Normal)
        // Survives card disposal; never erase unrelated clipboard content.
        Handler(Looper.getMainLooper()).postDelayed({
            if (clipboard.primaryClip?.getItemAt(0)?.text?.toString() == value) {
                clipboard.clearPrimaryClip()
            }
        }, 60_000L)
    }

    fun access(copy: Boolean) {
        if (busy) return
        val activity = context.findFragmentActivity()
        if (activity == null || !activity.canAuthenticateForSecrets()) {
            toaster.show(authUnavailable, ToastType.Error)
            return
        }
        busy = true
        scope.launch {
            try {
                if (!authenticateForSecrets(activity, title, subtitle)) {
                    toaster.show(authFailed, ToastType.Error)
                    return@launch
                }
                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
                val value = store.get(name)
                if (value == null) {
                    toaster.show(unavailable, ToastType.Error)
                } else if (copy) {
                    copyValue(value)
                } else {
                    revealed = value
                }
            } finally {
                busy = false
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Lock,
                    contentDescription = null,
                    modifier = Modifier.padding(top = 2.dp).size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                MarkdownBlock(
                    content = stringResource(R.string.secret_result_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.padding(start = 6.dp).weight(1f),
                )
            }
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.setting_secrets_page_value_hidden),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                DialogSecondaryButton(onClick = { access(false) }, enabled = !busy) {
                    Text(stringResource(R.string.setting_secrets_page_reveal))
                }
                DialogPrimaryButton(onClick = { access(true) }, enabled = !busy) {
                    Text(stringResource(R.string.setting_secrets_page_copy))
                }
            }
        }
    }
    revealed?.let { value ->
        Dialog(
            onDismissRequest = { revealed = null },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 680.dp),
                shape = RoundedCornerShape(28.dp),
                color = MiuixTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                    ) {
                        SelectionContainer {
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp)
                                    .padding(14.dp)
                                    .verticalScroll(rememberScrollState()),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        DialogSecondaryButton(onClick = { copyValue(value) }) {
                            Text(stringResource(R.string.setting_secrets_page_copy))
                        }
                        DialogPrimaryButton(onClick = { revealed = null }) {
                            Text(stringResource(R.string.setting_secrets_page_hide))
                        }
                    }
                }
            }
        }
    }
}
