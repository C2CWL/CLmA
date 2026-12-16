package com.clma.app.ui.components.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.model.Tag
import kotlin.uuid.Uuid
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Cancel01

/**
 * Shows the tags selected by [value] as chips with a remove icon, followed by an add button that
 * opens a dialog. The dialog lists existing tags that are not selected yet, and lets the user
 * type a new tag name. A new name that matches an existing tag (ignoring case) is rejected with
 * an error. Every change is reported as (selected ids, all tags) through [onValueChange].
 */
@Composable
fun TagsInput(
    value: List<Uuid>,
    tags: List<Tag>,
    modifier: Modifier = Modifier,
    onValueChange: (value: List<Uuid>, tags: List<Tag>) -> Unit,
) {
    var dialogOpen by remember { mutableStateOf(false) }
    val selected = tags.filter { it.id in value }

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        for (tag in selected) {
            InputChip(
                onClick = {},
                selected = false,
                label = { Text(tag.name) },
                trailingIcon = {
                    Icon(
                        imageVector = HugeIcons.Cancel01,
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onValueChange(value.filterNot { it == tag.id }, tags) },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
        Surface(
            shape = CircleShape,
            tonalElevation = 2.dp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable { dialogOpen = true },
        ) {
            Icon(
                imageVector = HugeIcons.Add01,
                contentDescription = stringResource(R.string.add),
                modifier = Modifier
                    .padding(6.dp)
                    .size(16.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }

    if (dialogOpen) {
        AddTagDialog(
            value = value,
            tags = tags,
            onValueChange = onValueChange,
            onClose = { dialogOpen = false },
        )
    }
}

@Composable
private fun AddTagDialog(
    value: List<Uuid>,
    tags: List<Tag>,
    onValueChange: (value: List<Uuid>, tags: List<Tag>) -> Unit,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var duplicate by remember { mutableStateOf(false) }
    val notSelected = tags.filterNot { it.id in value }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.tag_input_dialog_title)) },
        text = {
            Column {
                if (notSelected.isNotEmpty()) {
                    DialogSectionLabel(stringResource(R.string.tag_input_dialog_existing_tags))
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (tag in notSelected) {
                            InputChip(
                                onClick = {
                                    onValueChange(value + tag.id, tags)
                                    onClose()
                                },
                                label = { Text(tag.name) },
                                selected = false,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    DialogSectionLabel(stringResource(R.string.tag_input_dialog_create_new))
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        duplicate = false
                    },
                    label = { Text(stringResource(R.string.tag_input_dialog_label)) },
                    placeholder = { Text(stringResource(R.string.tag_input_dialog_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = duplicate,
                )
                if (duplicate) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.tag_input_dialog_tag_exists),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    if (name.isBlank()) return@TextButton
                    val trimmed = name.trim()
                    if (tags.any { it.name.equals(trimmed, ignoreCase = true) }) {
                        duplicate = true
                    } else {
                        val created = Tag(id = Uuid.random(), name = trimmed)
                        onValueChange(value + created.id, tags + created)
                        onClose()
                    }
                },
            ) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun DialogSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
