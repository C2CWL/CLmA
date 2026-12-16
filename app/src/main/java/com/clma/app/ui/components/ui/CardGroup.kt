package com.clma.app.ui.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import com.clma.app.ui.motion.Motion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import com.clma.app.ui.theme.CustomColors
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.LocalSettingsChrome
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsDivider
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider

private val CardGroupCorner = 20.dp

@DslMarker
private annotation class GroupMarker

@GroupMarker
interface CardGroupScope {
    fun item(
        onClick: (() -> Unit)? = null,
        modifier: Modifier = Modifier,
        overlineContent: (@Composable () -> Unit)? = null,
        supportingContent: (@Composable () -> Unit)? = null,
        leadingContent: (@Composable () -> Unit)? = null,
        trailingContent: (@Composable () -> Unit)? = null,
        colors: ListItemColors? = null,
        visible: Boolean? = null,
        headlineContent: @Composable () -> Unit,
    )
}

private class Entry(
    val click: (() -> Unit)?,
    val modifier: Modifier,
    val overline: (@Composable () -> Unit)?,
    val headline: @Composable () -> Unit,
    val support: (@Composable () -> Unit)?,
    val leading: (@Composable () -> Unit)?,
    val trailing: (@Composable () -> Unit)?,
    val colors: ListItemColors?,
    val visible: Boolean?,
)

private class GroupBuilder : CardGroupScope {
    val rows = mutableListOf<Entry>()

    fun collect(content: CardGroupScope.() -> Unit) {
        rows.clear()
        content()
    }

    override fun item(
        onClick: (() -> Unit)?,
        modifier: Modifier,
        overlineContent: (@Composable () -> Unit)?,
        supportingContent: (@Composable () -> Unit)?,
        leadingContent: (@Composable () -> Unit)?,
        trailingContent: (@Composable () -> Unit)?,
        colors: ListItemColors?,
        visible: Boolean?,
        headlineContent: @Composable () -> Unit,
    ) {
        rows += Entry(
            onClick, modifier, overlineContent, headlineContent, supportingContent,
            leadingContent, trailingContent, colors, visible,
        )
    }
}

@Composable
fun CardGroup(
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    content: CardGroupScope.() -> Unit,
) {
    val builder = remember { GroupBuilder() }
    builder.collect(content)
    val settings = LocalSettingsChrome.current
    Column(modifier) {
        if (title != null) {
            val tint = if (settings) SettingsDesign.secondary() else MaterialTheme.colorScheme.primary
            GroupText(tint, MaterialTheme.typography.titleSmallEmphasized) {
                Box(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) { title() }
            }
        }
        val dark = !settings && LocalDarkMode.current
        val fill = when {
            settings -> SettingsDesign.card()
            dark -> Color(0xFF1C1C1E)
            else -> Color(0xFFFFFFFF)
        }
        val ink = when {
            settings -> SettingsDesign.primary()
            dark -> Color(0xFFE5E5EA)
            else -> Color(0xFF1C1C1E)
        }
        MiuixCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = if (settings) SettingsDesign.CardRadius else CardGroupCorner,
            colors = CardDefaults.defaultColors(color = fill, contentColor = ink),
        ) {
            var visibleCount = 0
            builder.rows.fastForEachIndexed { index, entry ->
                val divider = visibleCount > 0
                if (entry.visible != false) visibleCount++
                key(index) {
                    EntryTransition(entry.visible) {
                        Column {
                            if (divider) GroupDivider(settings, entry.leading != null)
                            GroupRow(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryTransition(visible: Boolean?, body: @Composable () -> Unit) {
    if (visible == null) {
        body()
        return
    }
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(Motion.enter(Motion.NORMAL), expandFrom = Alignment.Top) +
            fadeIn(Motion.enter(Motion.NORMAL)),
        exit = shrinkVertically(Motion.exit(Motion.NORMAL), shrinkTowards = Alignment.Top) +
            fadeOut(Motion.exit(Motion.FAST)),
    ) { body() }
}

@Composable
private fun GroupDivider(settings: Boolean, leading: Boolean) {
    if (!settings) {
        MiuixHorizontalDivider(modifier = Modifier.padding(start = 56.dp))
        return
    }
    val start = if (leading) 52.dp else SettingsDesign.RowInset
    SettingsDivider(modifier = Modifier.padding(start = start, end = SettingsDesign.RowInset))
}

@Composable
private fun GroupText(tint: Color, style: TextStyle, body: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides tint) {
        ProvideTextStyle(style) { body() }
    }
}

@Composable
private fun Entry.labels(settings: Boolean, primary: Color, secondary: Color) {
    val type = MaterialTheme.typography
    if (overline != null) {
        val style = if (settings) type.labelMedium else type.labelMedium.copy(fontSize = 12.sp)
        GroupText(secondary, style, overline)
    }
    val title = if (settings) type.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium)
    else type.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium)
    GroupText(primary, title, headline)
    if (support != null) {
        val style = if (settings) type.bodySmall.copy(lineHeight = 18.sp) else type.bodyMedium.copy(fontSize = 13.sp)
        GroupText(secondary, style, support)
    }
}

@Composable
private fun GroupRow(entry: Entry) {
    val settings = LocalSettingsChrome.current
    val verticalMargin = if (settings) 10.dp else 14.dp
    if (!settings) {
        val primary = MaterialTheme.colorScheme.onSurface
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        val end = entry.trailing
        BasicComponent(
            modifier = entry.modifier.fillMaxWidth().heightIn(min = 72.dp),
            startAction = entry.leading,
            endActions = if (end == null) null else { { end() } },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = verticalMargin),
            onClick = entry.click,
        ) { entry.labels(false, primary, secondary) }
        return
    }
    val primary = SettingsDesign.primary()
    val secondary = SettingsDesign.secondary()
    val action = entry.click?.let { Modifier.clickable(onClick = it) } ?: Modifier
    Row(
        modifier = entry.modifier.fillMaxWidth().heightIn(min = SettingsDesign.RowHeight)
            .then(action).padding(horizontal = SettingsDesign.RowInset, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (entry.leading != null) {
            CompositionLocalProvider(LocalContentColor provides secondary) { entry.leading() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            entry.labels(true, primary, secondary)
        }
        if (entry.trailing != null) {
            CompositionLocalProvider(LocalContentColor provides secondary) { entry.trailing() }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun GroupPreview() {
    Scaffold(
        topBar = { LargeFlexibleTopAppBar(title = { Text("Card Group") }, colors = CustomColors.topBarColors) },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { insets ->
        Column(Modifier.padding(insets).fillMaxSize()) {
            CardGroup(Modifier.padding(horizontal = 16.dp), title = { Text("About") }) {
                item { Text("第一项") }
                item(supportingContent = { Text("支持文本") }) { Text("第二项") }
                item(onClick = {}, trailingContent = { Text("→") }) { Text("第三项") }
            }
        }
    }
}
