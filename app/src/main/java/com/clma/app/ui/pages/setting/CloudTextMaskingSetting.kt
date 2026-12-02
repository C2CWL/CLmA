package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.ai.privacy.CloudTextMasker
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.DialogPrimaryButton
import top.yukonga.miuix.kmp.basic.Switch
import java.security.SecureRandom
import javax.crypto.spec.SecretKeySpec

@Composable
internal fun CloudTextMaskingSetting(
    settings: Settings,
    vm: SettingVM,
) {
    var showPreview by remember { mutableStateOf(false) }
    CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
        item(
            headlineContent = { Text(stringResource(R.string.setting_cloud_text_masking)) },
            supportingContent = { Text(stringResource(R.string.setting_cloud_text_masking_desc)) },
            trailingContent = {
                Switch(
                    checked = settings.cloudTextMasking,
                    onCheckedChange = { enabled -> vm.updateSettings { it.copy(cloudTextMasking = enabled) } },
                )
            },
        )
        item(
            onClick = { showPreview = true },
            headlineContent = { Text(stringResource(R.string.setting_cloud_text_masking_preview)) },
        )
    }
    if (showPreview) CloudTextMaskingPreview(onDismiss = { showPreview = false })
}

@Composable
private fun CloudTextMaskingPreview(onDismiss: () -> Unit) {
    // Neither the draft nor the preview key is saveable. The app's request key is not used here.
    var sample by remember { mutableStateOf("") }
    val key = remember { SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "HmacSHA256") }
    val masked = remember(sample) { CloudTextMasker("preview") { key }.mask(sample) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setting_cloud_text_masking_preview)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.setting_cloud_text_masking_preview_desc))
                OutlinedTextField(
                    value = sample,
                    onValueChange = { sample = it.take(4_096) },
                    label = { Text(stringResource(R.string.setting_cloud_text_masking_sample)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
                SelectionContainer {
                    Text(masked.ifEmpty { stringResource(R.string.setting_cloud_text_masking_preview_empty) })
                }
            }
        },
        confirmButton = { DialogPrimaryButton(onClick = onDismiss) { Text(stringResource(R.string.common_confirm)) } },
    )
}
