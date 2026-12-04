package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.ai.privacy.CloudMaskCategory
import com.clma.app.data.ai.privacy.CloudTextMasker
import com.clma.app.data.ai.privacy.CloudTextMaskingRules
import com.clma.app.data.ai.privacy.InvalidCloudMaskPattern
import com.clma.app.data.ai.privacy.MAX_CUSTOM_PATTERN_CHARS
import com.clma.app.data.ai.privacy.compileCloudMaskPatterns
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.theme.SettingsSwitch as Switch
import java.security.SecureRandom
import javax.crypto.spec.SecretKeySpec

@Composable
internal fun CloudTextMaskingSetting(
    settings: Settings,
    vm: SettingVM,
) {
    var showPreview by remember { mutableStateOf(false) }
    var editRules by remember { mutableStateOf(false) }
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
            onClick = { editRules = true },
            headlineContent = { Text(stringResource(R.string.setting_cloud_masking_rules)) },
            supportingContent = { Text(stringResource(R.string.setting_cloud_masking_rules_desc)) },
        )
        item(
            headlineContent = { Text(stringResource(R.string.setting_cloud_masking_restore)) },
            supportingContent = { Text(stringResource(R.string.setting_cloud_masking_restore_desc)) },
            trailingContent = {
                Switch(
                    checked = settings.cloudMaskRules.showContactsInChat,
                    onCheckedChange = { enabled ->
                        vm.updateSettings { it.copy(cloudMaskRules = it.cloudMaskRules.copy(showContactsInChat = enabled)) }
                    },
                )
            },
        )
        item(
            onClick = { showPreview = true },
            headlineContent = { Text(stringResource(R.string.setting_cloud_text_masking_preview)) },
        )
    }
    if (showPreview) CloudTextMaskingPreview(settings.cloudMaskRules, onDismiss = { showPreview = false })
    if (editRules) {
        CloudMaskingRulesDialog(settings.cloudMaskRules, onDismiss = { editRules = false }) { categories, patterns ->
            vm.updateSettings { it.copy(cloudMaskRules = it.cloudMaskRules.copy(categories = categories, customPatterns = patterns)) }
            editRules = false
        }
    }
}

@Composable
private fun CloudTextMaskingPreview(
    rules: CloudTextMaskingRules,
    onDismiss: () -> Unit,
) {
    // Neither the draft nor the preview key is saveable. The app's request key is not used here.
    var sample by remember { mutableStateOf("") }
    val key = remember { SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "HmacSHA256") }
    val preview = remember(sample, rules) { runCatching { CloudTextMasker("preview", rules) { key }.mask(sample) } }
    val error = preview.exceptionOrNull() as? InvalidCloudMaskPattern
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
                    Text(
                        when {
                            error != null -> stringResource(R.string.setting_cloud_masking_pattern_error, error.line)
                            preview.isFailure -> stringResource(R.string.setting_cloud_masking_preview_error)
                            else -> preview.getOrThrow().ifEmpty { stringResource(R.string.setting_cloud_text_masking_preview_empty) }
                        },
                    )
                }
            }
        },
        confirmButton = { DialogPrimaryButton(onClick = onDismiss) { Text(stringResource(R.string.common_confirm)) } },
    )
}

@Composable
private fun CloudMaskingRulesDialog(
    rules: CloudTextMaskingRules,
    onDismiss: () -> Unit,
    onSave: (Set<CloudMaskCategory>, String) -> Unit,
) {
    var categories by remember { mutableStateOf(rules.categories) }
    var patterns by remember { mutableStateOf(rules.customPatterns) }
    val error =
        remember(patterns) {
            try {
                compileCloudMaskPatterns(patterns)
                null
            } catch (invalid: InvalidCloudMaskPattern) {
                invalid.line
            }
        }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setting_cloud_masking_rules)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (category in CloudMaskCategory.entries) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(category.labelRes), modifier = Modifier.weight(1f))
                        Switch(
                            checked = category in categories,
                            onCheckedChange = { checked -> categories = if (checked) categories + category else categories - category },
                        )
                    }
                }
                OutlinedTextField(
                    value = patterns,
                    onValueChange = { if (it.length <= MAX_CUSTOM_PATTERN_CHARS) patterns = it },
                    label = { Text(stringResource(R.string.setting_cloud_masking_patterns)) },
                    supportingText = {
                        Text(
                            if (error == null) {
                                stringResource(R.string.setting_cloud_masking_patterns_desc)
                            } else {
                                stringResource(R.string.setting_cloud_masking_pattern_error, error)
                            },
                        )
                    },
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
            }
        },
        dismissButton = { DialogSecondaryButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            DialogPrimaryButton(onClick = { onSave(categories, patterns) }, enabled = error == null) {
                Text(stringResource(R.string.common_confirm))
            }
        },
    )
}

private val CloudMaskCategory.labelRes: Int
    get() =
        when (this) {
            CloudMaskCategory.CREDENTIAL -> R.string.setting_cloud_masking_credentials
            CloudMaskCategory.EMAIL -> R.string.setting_cloud_masking_email
            CloudMaskCategory.PHONE -> R.string.setting_cloud_masking_phone
            CloudMaskCategory.ID -> R.string.setting_cloud_masking_id
            CloudMaskCategory.BANK_CARD -> R.string.setting_cloud_masking_card
            CloudMaskCategory.LANDLINE -> R.string.setting_cloud_masking_landline
            CloudMaskCategory.INTL_PHONE -> R.string.setting_cloud_masking_intl_phone
            CloudMaskCategory.US_SSN -> R.string.setting_cloud_masking_us_ssn
            CloudMaskCategory.PASSPORT -> R.string.setting_cloud_masking_passport
            CloudMaskCategory.IBAN -> R.string.setting_cloud_masking_iban
            CloudMaskCategory.IP_ADDRESS -> R.string.setting_cloud_masking_ip_address
        }
