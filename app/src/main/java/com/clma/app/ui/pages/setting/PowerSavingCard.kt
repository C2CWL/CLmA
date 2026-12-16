package com.clma.app.ui.pages.setting

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.clma.app.R
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.CardGroupScope
import com.clma.app.ui.theme.SettingsSwitch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Zap

@Composable
internal fun PowerSavingCard(
    enabled: Boolean,
    followSystem: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onFollowSystemChange: (Boolean) -> Unit,
) {
    CardGroup {
        powerOption(
            R.string.power_saving_title,
            R.string.power_saving_desc,
            enabled,
            onEnabledChange,
            badge = { SettingsLinkBadge(HugeIcons.Zap, 0) },
        )
        powerOption(
            R.string.power_saving_follow_system_title,
            R.string.power_saving_follow_system_desc,
            followSystem,
            onFollowSystemChange,
        )
    }
}

private fun CardGroupScope.powerOption(
    title: Int,
    description: Int,
    checked: Boolean,
    change: (Boolean) -> Unit,
    badge: (@Composable () -> Unit)? = null,
) {
    item(
        leadingContent = badge,
        trailingContent = { SettingsSwitch(checked = checked, onCheckedChange = change) },
        supportingContent = {
            Text(
                text = stringResource(description),
                style = MaterialTheme.typography.bodySmall,
                color = settingsSecondaryTextColor(),
            )
        },
        headlineContent = {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = settingsPrimaryTextColor(),
            )
        },
    )
}
