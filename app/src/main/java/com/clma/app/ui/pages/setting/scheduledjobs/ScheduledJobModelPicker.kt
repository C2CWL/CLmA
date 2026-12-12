package com.clma.app.ui.pages.setting.scheduledjobs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.Model
import com.clma.app.R
import com.clma.app.data.ai.scheduledJobModel
import com.clma.app.data.ai.scheduledJobModelProviders
import com.clma.app.data.datastore.findProvider
import com.clma.app.ui.components.ui.AppBottomSheet
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.components.ui.ModelAIIcon
import com.clma.app.ui.context.LocalSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Cpu
import me.rerere.hugeicons.stroke.Tick02
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ScheduledJobModelEntry(modelId: String?, enabled: Boolean = true, onClick: () -> Unit) {
    val settings = LocalSettings.current
    val model = modelId?.let(settings::scheduledJobModel)
    val provider = model?.findProvider(settings.providers)?.name
    val unavailable = modelId != null && model == null
    val rowTitle = when {
        modelId == null -> stringResource(R.string.scheduled_job_model_default)
        model == null -> stringResource(R.string.scheduled_job_picker_unavailable_title)
        else -> model.displayName.ifBlank { model.modelId }
    }
    val rowSubtitle = when {
        unavailable -> stringResource(R.string.scheduled_job_picker_unavailable_hint)
        modelId == null -> stringResource(R.string.scheduled_job_picker_default_hint)
        else -> provider.orEmpty()
    }
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(shape)
            .background(colors.secondaryContainer)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        ScheduledModelBadge(model, provider)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            MiuixText(stringResource(R.string.scheduled_job_picker_title), style = MiuixTheme.textStyles.footnote1,
                color = colors.onSecondaryContainer)
            MiuixText(rowTitle, style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
                color = if (unavailable) colors.error else colors.onSecondaryContainer,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (rowSubtitle.isNotBlank()) MiuixText(rowSubtitle, style = MiuixTheme.textStyles.footnote1,
                color = colors.onSecondaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(HugeIcons.ArrowRight01, null, modifier = Modifier.size(18.dp), tint = colors.onSecondaryContainer)
    }
}

@Composable
internal fun ScheduledJobModelField(modelId: String?, enabled: Boolean, onChange: (String?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ScheduledJobModelEntry(modelId, enabled) { open = true }
    if (open) {
        ScheduledJobModelPicker(
            current = modelId,
            action = stringResource(R.string.scheduled_job_picker_use),
            save = { onChange(it); true },
            onDismiss = { open = false },
        )
    }
}

@Composable
internal fun ScheduledJobReplaceModelDialog(
    current: String?,
    save: suspend (String?) -> Boolean,
    onDismiss: () -> Unit,
) = ScheduledJobModelPicker(current, stringResource(R.string.scheduled_job_save), save, onDismiss)

private data class ScheduledModelOption(val model: Model, val provider: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduledJobModelPicker(
    current: String?,
    action: String,
    save: suspend (String?) -> Boolean,
    onDismiss: () -> Unit,
) {
    val settings = LocalSettings.current
    val colors = MiuixTheme.colorScheme
    val options = remember(settings) {
        settings.scheduledJobModelProviders().flatMap { provider ->
            provider.models.map { ScheduledModelOption(it, provider.name) }
        }.distinctBy { it.model.id }
    }
    var draft by rememberSaveable(current) { mutableStateOf(current) }
    val query = rememberTextFieldState()
    val queryText = query.text.toString()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val matches = remember(options, queryText) {
        val terms = scheduledModelQuery(queryText)
        options.filter { option -> scheduledModelMatches(terms, option.model.displayName, option.model.modelId, option.provider) }
            .groupBy { it.provider }
    }
    val valid = draft == null || options.any { it.model.id.toString() == draft }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    AppBottomSheet(onDismissRequest = { if (!saving) onDismiss() }, sheetState = sheetState, sheetGesturesEnabled = !saving) {
        Column(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.86f).imePadding()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            MiuixText(stringResource(R.string.scheduled_job_picker_title), style = MiuixTheme.textStyles.headline2,
                modifier = Modifier.semantics { heading() }, color = colors.onSurface)
            MiuixText(stringResource(R.string.scheduled_job_picker_description),
                style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary)
            TextField(
                state = query,
                textStyle = MiuixTheme.textStyles.main.copy(color = colors.onSecondaryContainer),
                inputTransformation = InputTransformation.maxLength(120),
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.scheduled_job_picker_search),
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                enabled = !saving,
            )
            LazyColumn(
                modifier = Modifier.weight(1f).selectableGroup(),
                contentPadding = PaddingValues(vertical = 3.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                item("assistant-default") {
                    ScheduledPickerRow(
                        title = stringResource(R.string.scheduled_job_model_default),
                        summary = stringResource(R.string.scheduled_job_picker_default_hint),
                        model = null, provider = null, selected = draft == null, enabled = !saving,
                        onClick = { draft = null; failed = false },
                    )
                }
                if (matches.isEmpty()) {
                    item("no-matches") {
                        MiuixText(
                            stringResource(if (options.isEmpty()) R.string.scheduled_job_picker_empty else R.string.scheduled_job_picker_no_matches),
                            modifier = Modifier.padding(vertical = 16.dp, horizontal = 6.dp),
                            style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
                matches.forEach { (provider, entries) ->
                    item("provider:$provider") {
                        MiuixText(provider.ifBlank { stringResource(R.string.scheduled_job_picker_other) },
                            modifier = Modifier.padding(start = 5.dp, top = 6.dp).semantics { heading() },
                            style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary)
                    }
                    items(entries, key = { it.model.id.toString() }) { option ->
                        val id = option.model.id.toString()
                        val name = option.model.displayName.ifBlank { option.model.modelId }
                        ScheduledPickerRow(
                            title = name, summary = option.model.modelId.takeUnless { it == name }.orEmpty(),
                            model = option.model, provider = option.provider, selected = draft == id, enabled = !saving,
                            onClick = { draft = id; failed = false },
                        )
                    }
                }
            }
            if (!valid || failed) MiuixText(
                stringResource(if (!valid) R.string.scheduled_job_picker_unavailable_hint else R.string.scheduled_job_save_failed),
                style = MiuixTheme.textStyles.footnote1, color = colors.error,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogSecondaryButton(onClick = onDismiss, modifier = Modifier.weight(1f), enabled = !saving) {
                    Text(stringResource(R.string.cancel))
                }
                DialogPrimaryButton(
                    modifier = Modifier.weight(1f),
                    enabled = valid && draft != current && !saving,
                    onClick = {
                        saving = true
                        failed = false
                        scope.launch {
                            try {
                                if (save(draft)) {
                                    sheetState.hide()
                                    onDismiss()
                                } else failed = true
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                failed = true
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) { Text(action) }
            }
        }
    }
}

@Composable
private fun ScheduledPickerRow(
    title: String, summary: String, model: Model?, provider: String?, selected: Boolean,
    enabled: Boolean, onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(13.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
            .background(if (selected) colors.secondaryContainer else colors.surfaceVariant)
            .then(if (selected) Modifier.border(1.dp, colors.primary.copy(alpha = 0.62f), shape) else Modifier)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScheduledModelBadge(model, provider)
        Column(Modifier.weight(1f)) {
            val ink = if (selected) colors.onSecondaryContainer else colors.onSurface
            MiuixText(title, style = MiuixTheme.textStyles.body2, color = ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (summary.isNotBlank()) MiuixText(summary, style = MiuixTheme.textStyles.footnote1,
                color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(HugeIcons.Tick02, null, modifier = Modifier.size(18.dp), tint = colors.primary)
    }
}

@Composable
private fun ScheduledModelBadge(model: Model?, provider: String?) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.size(34.dp).background(colors.surfaceContainerHigh, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center) {
        if (model == null) Icon(HugeIcons.Cpu, null, modifier = Modifier.size(18.dp), tint = colors.primary)
        else ModelAIIcon(model.modelId, model.displayName, provider, Modifier.size(22.dp))
    }
}
