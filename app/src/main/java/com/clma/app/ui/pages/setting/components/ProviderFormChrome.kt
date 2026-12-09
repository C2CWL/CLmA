package com.clma.app.ui.pages.setting.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsSwitch
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProviderFormCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SettingsDesign.CardShape,
        color = SettingsDesign.card(),
        contentColor = SettingsDesign.primary(),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
internal fun ProviderSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null,
    enabled: Boolean = true,
) {
    val body = MiuixTheme.textStyles.body2
    Row(
        Modifier.fillMaxWidth().heightIn(min = SettingsDesign.RowHeight),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(title, style = body.copy(color = SettingsDesign.primary()))
            if (description != null) {
                BasicText(description, style = body.copy(
                    color = SettingsDesign.secondary(), fontSize = 13.sp, lineHeight = 18.sp,
                ))
            }
        }
        SettingsSwitch(checked, onCheckedChange, enabled = enabled)
    }
}

@Composable
internal fun ProviderFormAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val shape = SettingsDesign.BadgeShape
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = text,
            modifier = Modifier
                .background(
                    if (enabled) colors.primary.copy(alpha = .13f) else colors.surfaceVariant.copy(alpha = .65f),
                    shape,
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            style = MiuixTheme.textStyles.body2.copy(
                color = if (enabled) colors.primary else SettingsDesign.secondary(),
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}
