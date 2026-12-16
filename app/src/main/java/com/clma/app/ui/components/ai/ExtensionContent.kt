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
    ExtensionList(modifier, modeInjections, { it.id }, onManage) { mode ->
        ExtensionToggleRow(
            title = mode.name.ifBlank { stringResource(R.string.extension_content_unnamed) },
            checked = mode.id in selectedIds,
            onCheckedChange = { onToggle(mode.id, it) },
        )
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
    ExtensionList(modifier, lorebooks, { it.id }, onManage) { book ->
        ExtensionToggleRow(
            title = book.name.ifBlank { stringResource(R.string.extension_content_unnamed_lorebook) },
            checked = book.id in selectedIds,
            onCheckedChange = { onToggle(book.id, it) },
            description = book.description,
        )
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
    ExtensionList(modifier, skills, { it.skillDir.absolutePath }, onManage) { skill ->
        ExtensionToggleRow(
            title = skill.name,
            checked = skill.name in enabledSkills,
            onCheckedChange = { onToggle(skill.name, it) },
            description = skill.description,
        )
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
    // Quick messages have no management row.
    ExtensionList(modifier, quickMessages, { it.id }, null) { message ->
        ExtensionToggleRow(
            title = message.title.ifBlank { stringResource(R.string.extension_content_unnamed) },
            checked = message.id in selectedIds,
            onCheckedChange = { onToggle(message.id, it) },
            description = message.content,
            descriptionMaxLines = 2,
        )
    }
}

@Composable
private fun <T> ExtensionList(
    modifier: Modifier,
    entries: List<T>,
    key: (T) -> Any,
    manage: (() -> Unit)?,
    row: @Composable (T) -> Unit,
) {
    LazyColumn(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(entries, key = key) { row(it) }
        if (manage != null) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    ExtensionAction(stringResource(R.string.extension_content_manage), Lucide.ExternalLink, manage)
                }
            }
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
    val target = modifier.fillMaxWidth().heightIn(min = 52.dp)
        .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(horizontal = 16.dp, vertical = 4.dp)
    Row(
        target,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val ink = MiuixTheme.colorScheme.onSurface
            val body = MiuixTheme.textStyles.body2
            BasicText(title, style = body.copy(color = ink))
            if (description.isNotBlank()) {
                BasicText(
                    description,
                    maxLines = descriptionMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    style = body.copy(color = ink.copy(alpha = 0.72f)),
                )
            }
        }
        SettingsSwitch(checked, onCheckedChange = null)
    }
}

@Composable
fun ExtensionEmptyState(
    message: String,
    buttonText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val caption = MiuixTheme.textStyles.body2.copy(
            textAlign = TextAlign.Center,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
        )
        BasicText(message, style = caption)
        if (onAction != null && buttonText != null) ExtensionAction(buttonText, HugeIcons.Link01, onAction)
    }
}

@Composable
private fun ExtensionAction(text: String, glyph: ImageVector, invoke: () -> Unit) {
    val color = MiuixTheme.colorScheme.primary
    val button = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
        .clip(SettingsDesign.BadgeShape).clickable(role = Role.Button, onClick = invoke)
        .background(color.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 8.dp)
    Row(
        button,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Image(glyph, null, modifier = Modifier.size(16.dp), colorFilter = ColorFilter.tint(color))
        BasicText(text, style = MiuixTheme.textStyles.body2.copy(color = color))
    }
}
