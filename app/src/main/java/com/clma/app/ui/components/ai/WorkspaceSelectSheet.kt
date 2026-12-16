package com.clma.app.ui.components.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.db.entity.WorkspaceEntity
import com.clma.app.data.model.Assistant
import com.clma.app.ui.components.ui.AppBottomSheet
import com.clma.app.ui.pages.extensions.workspace.toShellStatusLabel
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Codesandbox
import me.rerere.hugeicons.stroke.Tick02

/**
 * Bottom sheet for binding a workspace to [assistant].
 * First entry unbinds (reports null), then one entry per workspace (reports its id).
 * The last row opens workspace management through [onManage].
 */
@Composable
internal fun WorkspaceSelectSheet(
    assistant: Assistant,
    workspaces: List<WorkspaceEntity>,
    onSelect: (String?) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    AppBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.workspace_select),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(vertical = 8.dp),
            )
            WorkspaceChoices(assistant, workspaces, onSelect)
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            ManageWorkspacesRow(onManage)
        }
    }
}

@Composable
private fun WorkspaceChoices(
    assistant: Assistant,
    workspaces: List<WorkspaceEntity>,
    onSelect: (String?) -> Unit,
) {
    val boundId = assistant.workspaceId?.toString()
    Column(
        modifier = Modifier
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        WorkspaceSelectRow(
            title = stringResource(R.string.workspace_no_binding),
            selected = boundId == null,
            onClick = { onSelect(null) },
        )
        for (workspace in workspaces) {
            WorkspaceSelectRow(
                title = workspace.name,
                status = workspace.shellStatus.toShellStatusLabel(),
                selected = workspace.id == boundId,
                onClick = { onSelect(workspace.id) },
            )
        }
    }
}

@Composable
private fun ManageWorkspacesRow(onManage: () -> Unit) {
    ListItem(
        leadingContent = { Icon(HugeIcons.Codesandbox, contentDescription = null) },
        headlineContent = { Text(stringResource(R.string.workspace_manage)) },
        trailingContent = {
            Icon(
                imageVector = HugeIcons.ArrowRight01,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onManage),
    )
}

@Composable
private fun WorkspaceSelectRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    status: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    ListItem(
        leadingContent = { Icon(HugeIcons.Codesandbox, contentDescription = null) },
        headlineContent = {
            Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = if (status == null) null else {
            {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingContent = if (!selected) null else {
            {
                Icon(
                    imageVector = HugeIcons.Tick02,
                    contentDescription = null,
                    tint = scheme.primary,
                )
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = if (selected) scheme.surfaceContainerHigh else Color.Transparent,
        ),
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
    )
}
