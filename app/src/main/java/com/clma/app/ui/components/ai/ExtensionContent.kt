package com.clma.app.ui.components.ai

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Link01
import com.clma.app.R
import com.clma.app.data.files.SkillMetadata
import com.clma.app.data.model.Lorebook
import com.clma.app.data.model.PromptInjection
import com.clma.app.data.model.QuickMessage
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ModeInjectionsContent(
    modeInjections: List<PromptInjection.ModeInjection>,
    selectedIds: Set<kotlin.uuid.Uuid>,
    onToggle: (kotlin.uuid.Uuid, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onManage: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(modeInjections, key = { it.id }) { injection ->
            ExtensionToggleRow(
                title = injection.name.ifBlank { stringResource(R.string.extension_content_unnamed) },
                checked = selectedIds.contains(injection.id),
                onCheckedChange = { checked -> onToggle(injection.id, checked) },
            )
        }
        if (onManage != null) {
            item {
                ManageButton(onClick = onManage)
            }
        }
    }
}

@Composable
fun LorebooksContent(
    lorebooks: List<Lorebook>,
    selectedIds: Set<kotlin.uuid.Uuid>,
    onToggle: (kotlin.uuid.Uuid, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onManage: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(lorebooks, key = { it.id }) { lorebook ->
            ExtensionToggleRow(
                title = lorebook.name.ifBlank { stringResource(R.string.extension_content_unnamed_lorebook) },
                description = lorebook.description,
                checked = selectedIds.contains(lorebook.id),
                onCheckedChange = { checked -> onToggle(lorebook.id, checked) },
            )
        }
        if (onManage != null) {
            item {
                ManageButton(onClick = onManage)
            }
        }
    }
}

@Composable
fun SkillsContent(
    skills: List<SkillMetadata>,
    enabledSkills: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onManage: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(skills, key = { it.skillDir.absolutePath }) { skill ->
            ExtensionToggleRow(
                title = skill.name,
                description = skill.description,
                checked = enabledSkills.contains(skill.name),
                onCheckedChange = { checked -> onToggle(skill.name, checked) },
            )
        }
        if (onManage != null) {
            item {
                ManageButton(onClick = onManage)
            }
        }
    }
}

@Composable
fun QuickMessagesContent(
    quickMessages: List<QuickMessage>,
    selectedIds: Set<kotlin.uuid.Uuid>,
    onToggle: (kotlin.uuid.Uuid, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onManage: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(quickMessages, key = { it.id }) { quickMessage ->
            ExtensionToggleRow(
                title = quickMessage.title.ifBlank { stringResource(R.string.extension_content_unnamed) },
                description = quickMessage.content,
                descriptionMaxLines = 2,
                checked = selectedIds.contains(quickMessage.id),
                onCheckedChange = { checked -> onToggle(quickMessage.id, checked) },
            )
        }
    }
}

@Composable
internal fun ExtensionToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String = "",
    descriptionMaxLines: Int = Int.MAX_VALUE,
) {
    val colors = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    Row(
        modifier = modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            BasicText(title, style = styles.body2.copy(color = colors.onSurface))
            if (description.isNotBlank()) {
                BasicText(
                    text = description,
                    style = styles.body2.copy(color = colors.onSurface.copy(alpha = 0.72f)),
                    maxLines = descriptionMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SettingsSwitch(checked, onCheckedChange = null)
    }
}

@Composable
private fun ManageButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        ExtensionLinkButton(
            label = stringResource(R.string.extension_content_manage),
            icon = Lucide.ExternalLink,
            onClick = onClick,
        )
    }
}

@Composable
private fun ExtensionLinkButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    val accent = MiuixTheme.colorScheme.primary
    val shape = SettingsDesign.BadgeShape
    Row(
        modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            colorFilter = ColorFilter.tint(accent),
        )
        BasicText(label, style = MiuixTheme.textStyles.body2.copy(color = accent))
    }
}

@Composable
fun ExtensionEmptyState(
    message: String,
    buttonText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicText(
            text = message,
            style = MiuixTheme.textStyles.body2.copy(
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            ),
        )
        if (buttonText != null && onAction != null) {
            ExtensionLinkButton(buttonText, HugeIcons.Link01, onAction)
        }
    }
}
