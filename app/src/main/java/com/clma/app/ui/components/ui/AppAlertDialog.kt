package com.clma.app.ui.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Shared Miuix-inspired actions, retaining Material's dialog sizing and accessibility. */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        icon = icon,
        title = title,
        text = text,
        shape = RoundedCornerShape(20.dp),
        containerColor = MiuixTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        properties = properties,
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 2,
            ) {
                if (dismissButton != null) {
                    Box(
                        modifier = Modifier.weight(1f).widthIn(min = 112.dp),
                        propagateMinConstraints = true,
                    ) {
                        dismissButton()
                    }
                }
                if (confirmButton != null) {
                    Box(
                        modifier = Modifier.weight(1f).widthIn(min = 112.dp),
                        propagateMinConstraints = true,
                    ) {
                        confirmButton()
                    }
                }
            }
        },
    )
}

@Composable
fun DialogPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    DialogActionButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        container = if (destructive) colors.error else colors.primary,
        foreground = if (destructive) colors.onError else colors.onPrimary,
        content = content,
    )
}

@Composable
fun DialogSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    DialogActionButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        container = colors.secondaryContainer,
        foreground = colors.onSecondaryContainer,
        content = content,
    )
}

@Composable
private fun DialogActionButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    container: Color,
    foreground: Color,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (enabled) container else colors.surfaceVariant)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) foreground else colors.disabledOnSurface) {
            ProvideTextStyle(MiuixTheme.textStyles.button) { content() }
        }
    }
}
