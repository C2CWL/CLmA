package com.clma.app.ui.pages.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsSwitch

@Composable
internal fun ProviderFormCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = SettingsDesign.CardShape, color = SettingsDesign.card()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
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
    Row(Modifier.fillMaxWidth().heightIn(min = SettingsDesign.RowHeight),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = SettingsDesign.primary(), style = MaterialTheme.typography.bodyMedium)
            if (description != null) {
                Text(description, color = SettingsDesign.secondary(), style = MaterialTheme.typography.bodySmall)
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
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = SettingsDesign.BadgeShape,
        color = if (enabled) accent.copy(alpha = .13f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f),
        contentColor = if (enabled) accent else SettingsDesign.secondary(),
    ) {
        Text(text, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
    }
}
