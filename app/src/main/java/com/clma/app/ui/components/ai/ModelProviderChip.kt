package com.clma.app.ui.components.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Compact provider tab with an independent 48 dp touch target. */
@Composable
internal fun ModelProviderChip(
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    label: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val foreground = when {
        !enabled -> colors.disabledOnSurface
        selected -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    Box(
        modifier = Modifier.heightIn(min = 48.dp).clip(shape)
            .selectable(selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(if (selected) colors.primaryContainer else colors.surface, shape)
                .border(1.dp, if (selected) colors.primary else colors.dividerLine, shape)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalContentColor provides foreground) {
                icon?.invoke()
                ProvideTextStyle(MiuixTheme.textStyles.footnote1) { label() }
            }
        }
    }
}
