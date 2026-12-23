package com.clma.app.ui.pages.backup.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.clma.app.ui.theme.SettingsChoiceMark
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.sync.BackupItem
import com.clma.app.data.sync.BackupSizeEstimator
import com.clma.app.utils.fileSizeToString

@Composable
fun BackupItemPicker(
    selected: Collection<BackupItem>,
    onToggle: (BackupItem) -> Unit,
    modifier: Modifier = Modifier,
    sizes: Map<BackupItem, Long>? = null,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BackupItem.selectable.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { item ->
                    val checked = item in selected
                    Row(
                        modifier = Modifier.weight(1f)
                            .toggleable(checked, role = Role.Checkbox) { onToggle(item) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsChoiceMark(selected = checked)
                        Column {
                            Text(stringResource(backupItemLabelRes(item)), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface)
                            sizes?.get(item)?.let { Text(it.fileSizeToString(), style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
                if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            }
        }
        if (sizes != null) {
            Text(
                text = stringResource(
                    R.string.backup_page_estimated_total_size,
                    BackupSizeEstimator.totalFor(sizes, selected).fileSizeToString(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun backupItemLabelRes(item: BackupItem): Int = when (item) {
    BackupItem.DATABASE -> R.string.backup_page_chat_records
    BackupItem.FILES -> R.string.backup_page_files
    BackupItem.SKILLS -> R.string.backup_item_skills
    BackupItem.UPLOAD -> R.string.backup_item_upload
    BackupItem.IMAGES -> R.string.backup_item_images
    BackupItem.VIDEOS -> R.string.backup_item_videos
    BackupItem.FONTS -> R.string.backup_item_fonts
    BackupItem.WORKSPACES -> R.string.backup_item_workspaces
    BackupItem.ASSISTANT_MEMORY -> R.string.backup_item_assistant_memory
    BackupItem.TOOL_OUTPUTS -> R.string.backup_item_tool_outputs
    BackupItem.CONFIG -> R.string.backup_item_config
    BackupItem.SECRETS -> R.string.backup_item_secrets
}
