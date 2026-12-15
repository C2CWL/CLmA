package com.clma.app.ui.pages.setting

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.clma.app.R
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.theme.SettingsSwitch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Zap

/** 设置首页最上面的「省电模式」：总开关 + 「跟随系统省电」子开关。 */
@Composable
internal fun PowerSavingCard(
    enabled: Boolean,
    followSystem: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onFollowSystemChange: (Boolean) -> Unit,
) {
    CardGroup {
        item(
            leadingContent = { SettingsLinkBadge(HugeIcons.Zap, 0) },
            headlineContent = {
                Text(
                    text = stringResource(R.string.power_saving_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = settingsPrimaryTextColor(),
                )
            },
            supportingContent = {
                Text(
                    text = stringResource(R.string.power_saving_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = settingsSecondaryTextColor(),
                )
            },
            trailingContent = {
                SettingsSwitch(checked = enabled, onCheckedChange = onEnabledChange)
            },
        )
        item(
            headlineContent = {
                Text(
                    text = stringResource(R.string.power_saving_follow_system_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = settingsPrimaryTextColor(),
                )
            },
            supportingContent = {
                Text(
                    text = stringResource(R.string.power_saving_follow_system_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = settingsSecondaryTextColor(),
                )
            },
            trailingContent = {
                SettingsSwitch(checked = followSystem, onCheckedChange = onFollowSystemChange)
            },
        )
    }
}
