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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import com.clma.app.ui.theme.CustomColors
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.LocalSettingsChrome
import com.clma.app.ui.theme.SettingsDesign
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider

private val CardGroupCorner = 20.dp

private data class CardGroupItem(
    val onClick: (() -> Unit)?,
    val modifier: Modifier,
    val overlineContent: (@Composable () -> Unit)?,
    val headlineContent: @Composable () -> Unit,
    val supportingContent: (@Composable () -> Unit)?,
    val leadingContent: (@Composable () -> Unit)?,
    val trailingContent: (@Composable () -> Unit)?,
    val colors: ListItemColors?,
    /** null = 普通常驻项（不包动画，省开销）；true/false = 条件子项，带显隐动画。 */
    val animatedVisible: Boolean?,
) {
    val visible: Boolean get() = animatedVisible != false
}

@DslMarker
private annotation class CardGroupDsl

@CardGroupDsl
interface CardGroupScope {
    fun item(
        onClick: (() -> Unit)? = null,
        modifier: Modifier = Modifier,
        overlineContent: (@Composable () -> Unit)? = null,
        supportingContent: (@Composable () -> Unit)? = null,
        leadingContent: (@Composable () -> Unit)? = null,
        trailingContent: (@Composable () -> Unit)? = null,
        colors: ListItemColors? = null,
        /**
         * 由开关带出的子项：传条件而不是包 `if`，这样出现 / 消失时会平滑长高、收起，
         * 而不是突然冒出来。不传（null）就是普通常驻项。
         */
        visible: Boolean? = null,
        headlineContent: @Composable () -> Unit,
    )
}

private class CardGroupScopeImpl : CardGroupScope {
    val items = mutableListOf<CardGroupItem>()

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
        items.add(
            CardGroupItem(
                onClick = onClick,
                modifier = modifier,
                overlineContent = overlineContent,
                headlineContent = headlineContent,
                supportingContent = supportingContent,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                colors = colors,
                animatedVisible = visible,
            )
        )
    }
}

@Composable
private fun CardGroupListItem(item: CardGroupItem) {
    val settingsChrome = LocalSettingsChrome.current
    val primary = if (settingsChrome) SettingsDesign.primary() else MaterialTheme.colorScheme.onSurface
    val secondary = if (settingsChrome) SettingsDesign.secondary() else MaterialTheme.colorScheme.onSurfaceVariant
    if (settingsChrome) {
        SettingsGroupRow(item, primary, secondary)
        return
    }
    val trailing = item.trailingContent
    BasicComponent(
        modifier = item.modifier
            .fillMaxWidth()
            .heightIn(min = if (settingsChrome) SettingsDesign.RowHeight else 72.dp),
        startAction = item.leadingContent,
        endActions = if (trailing != null) { { trailing() } } else null,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = if (settingsChrome) 10.dp else 14.dp),
        onClick = item.onClick,
    ) {
        // Miuix BasicComponent provides its own LocalContentColor, which does not reach the
        // Material3 Text lambdas passed in from settings pages. Pin Material3 content colors
        // and text styles explicitly so dark theme rows stay readable.
        item.overlineContent?.let { overline ->
            CompositionLocalProvider(LocalContentColor provides secondary) {
                ProvideTextStyle(MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp)) {
                    overline()
                }
            }
        }
        CompositionLocalProvider(LocalContentColor provides primary) {
            ProvideTextStyle(
                MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                ),
            ) {
                item.headlineContent()
            }
        }
        item.supportingContent?.let { supporting ->
            CompositionLocalProvider(LocalContentColor provides secondary) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)) {
                    supporting()
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupRow(item: CardGroupItem, primary: Color, secondary: Color) {
    val clickable = item.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier
    Row(
        modifier = item.modifier.fillMaxWidth().heightIn(min = SettingsDesign.RowHeight)
            .then(clickable).padding(horizontal = SettingsDesign.RowInset, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item.leadingContent?.let { leading ->
            CompositionLocalProvider(LocalContentColor provides secondary) { leading() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item.overlineContent?.let { overline ->
                CompositionLocalProvider(LocalContentColor provides secondary) {
                    ProvideTextStyle(MaterialTheme.typography.labelMedium) { overline() }
                }
            }
            CompositionLocalProvider(LocalContentColor provides primary) {
                ProvideTextStyle(MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp, fontWeight = FontWeight.Medium,
                )) { item.headlineContent() }
            }
            item.supportingContent?.let { support ->
                CompositionLocalProvider(LocalContentColor provides secondary) {
                    ProvideTextStyle(MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp)) { support() }
                }
            }
        }
        item.trailingContent?.let { trailing ->
            CompositionLocalProvider(LocalContentColor provides secondary) { trailing() }
        }
    }
}

@Composable
fun CardGroup(
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    content: CardGroupScope.() -> Unit,
) {
    // Cache the scope across recompositions instead of allocating a fresh CardGroupScopeImpl
    // + N CardGroupItem records every time the parent recomposes. On dense pages (the
    // Local Tools toggle list has 30+ rows) the per-tap allocation churn raced the
    // Switch's 150ms thumb-slide for main-thread frames and animations dropped to a
    // visible <10 fps. Reusing the scope and clearing its items in place avoids the
    // churn without changing the public DSL.
    val scope = remember { CardGroupScopeImpl() }
    scope.items.clear()
    scope.content()

    val settingsChrome = LocalSettingsChrome.current
    Column(modifier = modifier) {
        if (title != null) {
            val titleColor = if (settingsChrome) SettingsDesign.secondary() else MaterialTheme.colorScheme.primary
            CompositionLocalProvider(LocalContentColor provides titleColor) {
                ProvideTextStyle(MaterialTheme.typography.titleSmallEmphasized) {
                    Box(modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) {
                        title()
                    }
                }
            }
        }
        MiuixCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = if (settingsChrome) SettingsDesign.CardRadius else CardGroupCorner,
            colors = CardDefaults.defaultColors(
                color = if (settingsChrome) SettingsDesign.card() else if (LocalDarkMode.current) Color(0xFF1C1C1E) else Color(0xFFFFFFFF),
                contentColor = if (settingsChrome) SettingsDesign.primary() else if (LocalDarkMode.current) Color(0xFFE5E5EA) else Color(0xFF1C1C1E),
            ),
        ) {
            // 圆角 / 分隔线只按「可见」项计算；隐藏项仍留在列表里，好让它带着收起动画离场。
            val count = scope.items.count { it.visible }
            var visibleIndex = 0
            scope.items.fastForEachIndexed { index, item ->
                val itemVisibleIndex = if (item.visible) visibleIndex++ else visibleIndex
                val row: @Composable () -> Unit = {
                    Column {
                        if (itemVisibleIndex > 0) {
                            if (settingsChrome) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(
                                        start = if (item.leadingContent == null) SettingsDesign.RowInset else 52.dp,
                                        end = SettingsDesign.RowInset,
                                    ),
                                    color = SettingsDesign.divider(),
                                )
                            } else {
                                MiuixHorizontalDivider(modifier = Modifier.padding(start = 56.dp))
                            }
                        }
                        CardGroupListItem(item = item)
                    }
                }
                key(index) {
                    if (item.animatedVisible == null) {
                        row()
                    } else {
                        AnimatedVisibility(
                            visible = item.animatedVisible,
                            enter = expandVertically(Motion.enter(Motion.NORMAL), expandFrom = Alignment.Top) +
                                fadeIn(Motion.enter(Motion.NORMAL)),
                            exit = shrinkVertically(Motion.exit(Motion.NORMAL), shrinkTowards = Alignment.Top) +
                                fadeOut(Motion.exit(Motion.FAST)),
                        ) {
                            row()
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun CardGroupPreview() {
    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text("Card Group")
                },
                colors = CustomColors.topBarColors,
            )
        },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            CardGroup(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = { Text("About") },
            ) {
                item(
                    headlineContent = { Text("第一项") },
                )
                item(
                    headlineContent = { Text("第二项") },
                    supportingContent = { Text("支持文本") },
                )
                item(
                    onClick = {},
                    headlineContent = { Text("第三项") },
                    trailingContent = { Text("→") },
                )
            }
        }
    }
}
