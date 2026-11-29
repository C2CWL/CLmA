package com.clma.app.ui.pages.bot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.botmode.BotTimeLabelKind
import com.clma.app.data.botmode.botTimeLabel
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import java.time.Instant
import java.time.format.TextStyle
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** "07:05" / "昨天" / "周六" / a date, the same labels as the bot list. */
@Composable
fun botTimeText(at: Instant?): String {
    val locale = Locale.getDefault()
    val now = remember { Instant.now() }
    val label = remember(at, locale) {
        botTimeLabel(at, now, weekdayName = { it.getDisplayName(TextStyle.SHORT, locale) })
    }
    return when (label.kind) {
        BotTimeLabelKind.NONE -> ""
        BotTimeLabelKind.YESTERDAY -> stringResource(R.string.bot_home_time_yesterday)
        else -> label.text
    }
}

/**
 * A rounded group on the Bot info page whose body folds away under its title. The open state
 * survives rotation and coming back from a sub-page.
 */
@Composable
fun BotCollapsibleGroup(
    key: String,
    title: String,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = true,
    summary: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(key) { mutableStateOf(initiallyExpanded) }
    MiuixCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .border(
                1.dp,
                MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.12f),
                RoundedCornerShape(20.dp),
            ),
        cornerRadius = 20.dp,
    ) {
        BasicComponent(
            onClick = { expanded = !expanded },
            endActions = {
                MiuixIcon(
                    Lucide.ChevronDown,
                    contentDescription = stringResource(
                        if (expanded) R.string.bot_info_collapse else R.string.bot_info_expand,
                    ),
                    modifier = Modifier.size(18.dp).rotate(if (expanded) 180f else 0f),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
            content = {
                MiuixText(title, style = MiuixTheme.textStyles.main)
                summary?.takeIf { !expanded && it.isNotBlank() }?.let { s ->
                    MiuixText(
                        s,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            },
        )
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}
