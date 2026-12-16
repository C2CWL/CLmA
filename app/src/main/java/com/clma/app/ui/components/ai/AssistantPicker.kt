package com.clma.app.ui.components.ai

import com.clma.app.data.assistant.classicAssistants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Edit03
import me.rerere.hugeicons.stroke.LookTop
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.ui.components.ui.AssistantAvatar
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.hooks.rememberAssistantState
import kotlin.uuid.Uuid

@Composable
fun AssistantPicker(
    settings: Settings,
    onUpdateSettings: (Settings) -> Unit,
    modifier: Modifier = Modifier,
    onClickSetting: () -> Unit,
) {
    val selection = rememberAssistantState(settings, onUpdateSettings)
    val fallback = stringResource(R.string.assistant_page_default_assistant)
    var open by remember { mutableStateOf(false) }
    NavigationDrawerItem(
        modifier = modifier,
        selected = false,
        onClick = { open = true },
        icon = { Icon(HugeIcons.LookTop, null) },
        label = {
            val assistant = selection.currentAssistant
            val name = assistant.name.ifEmpty { fallback }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistantName(name)
                Spacer(Modifier.weight(1f))
                AssistantAvatar(assistant = assistant, name = name, onClick = onClickSetting)
            }
        },
    )
    if (!open) return
    AssistantPickerSheet(
        settings = settings,
        currentAssistant = selection.currentAssistant,
        onDismiss = { open = false },
        onAssistantSelected = {
            open = false
            selection.setSelectAssistant(it)
        },
    )
}

@Composable
private fun AssistantName(name: String) {
    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

internal fun matchesAssistantTags(tags: List<Uuid>, selected: Set<Uuid>): Boolean =
    selected.isEmpty() || tags.any(selected::contains)

@Composable
internal fun AssistantPickerSheet(
    settings: Settings,
    currentAssistant: Assistant,
    onAssistantSelected: (Assistant) -> Unit,
    onDismiss: () -> Unit
) {
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val fallback = stringResource(R.string.assistant_page_default_assistant)
    var closing by remember { mutableStateOf(false) }
    var tags by remember { mutableStateOf(emptySet<Uuid>()) }
    val library = settings.classicAssistants()
    val choices = remember(library, tags) {
        library.filter { matchesAssistantTags(it.tags, tags) }
    }

    fun closeThen(next: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            try {
                sheet.hide()
                next()
            } finally {
                closing = false
            }
        }
    }

    ModalBottomSheet(
        sheetState = sheet,
        sheetGesturesEnabled = !closing,
        onDismissRequest = { if (!closing) onDismiss() },
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.8f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.assistant_page_title),
                Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            AssistantFilters(settings, tags) { id ->
                tags = if (id in tags) tags - id else tags + id
            }
            val navigation = LocalNavController.current
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(choices, key = { it.id }) { choice ->
                    AssistantChoice(
                        modifier = Modifier.animateItem(),
                        assistant = choice,
                        name = choice.name.ifEmpty { fallback },
                        selected = choice.id == currentAssistant.id,
                        select = { closeThen { onAssistantSelected(choice) } },
                        edit = {
                            closeThen {
                                onDismiss()
                                navigation.navigate(Screen.AssistantDetail(choice.id.toString()))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantFilters(settings: Settings, active: Set<Uuid>, toggle: (Uuid) -> Unit) {
    if (settings.assistantTags.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(settings.assistantTags, key = { it.id }) { tag ->
            FilterChip(
                selected = tag.id in active,
                onClick = { toggle(tag.id) },
                shape = RoundedCornerShape(50),
                label = { Text(tag.name) },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun AssistantChoice(
    modifier: Modifier,
    assistant: Assistant,
    name: String,
    selected: Boolean,
    select: () -> Unit,
    edit: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    Card(
        modifier = modifier,
        onClick = select,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) palette.primaryContainer else palette.surface,
            contentColor = if (selected) palette.onPrimaryContainer else palette.onSurface,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { AssistantName(name) },
            leadingContent = {
                AssistantAvatar(assistant = assistant, name = name, modifier = Modifier.size(32.dp))
            },
            trailingContent = {
                IconButton(onClick = edit) {
                    Icon(HugeIcons.Edit03, stringResource(R.string.accessibility_edit_assistant))
                }
            },
        )
    }
}
