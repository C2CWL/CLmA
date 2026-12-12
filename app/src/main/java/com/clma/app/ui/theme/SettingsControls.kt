package com.clma.app.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clma.app.ui.pages.setting.settingsPageContainerColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Compact, fixed settings header. Balance both sides without reserving space for absent actions. */
@Composable
internal fun SettingsTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().background(settingsPageContainerColor())) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .heightIn(min = 52.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.widthIn(min = 48.dp), contentAlignment = Alignment.Center) { navigationIcon() }
            Box(Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides SettingsDesign.primary()) {
                    ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    )) { title() }
                }
            }
            Row(Modifier.widthIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        SettingsDivider()
    }
}

@Composable
internal fun SettingsTabBar(content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(SettingsDesign.card())) {
        SettingsDivider()
        Row(
            Modifier.fillMaxWidth().selectableGroup()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
            content = content,
        )
    }
}

@Composable
internal fun RowScope.SettingsTab(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: @Composable () -> Unit,
    showPressOverlay: Boolean = true,
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else SettingsDesign.secondary()
    Column(
        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = if (showPressOverlay) LocalIndication.current else null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        CompositionLocalProvider(LocalContentColor provides tint) {
            icon()
            ProvideTextStyle(LocalTextStyle.current.copy(fontSize = 11.sp, lineHeight = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)) { label() }
        }
    }
}

@Composable
internal fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val offset by animateDpAsState(if (checked) 18.dp else 0.dp, label = "settings switch thumb")
    val colors = MiuixTheme.colorScheme
    val track = when {
        !enabled -> colors.surfaceVariant.copy(alpha = 0.55f)
        checked -> colors.primary
        else -> colors.outline
    }
    val thumb = when {
        !enabled -> colors.disabledOnSurface
        checked -> colors.onPrimary
        else -> colors.surface
    }
    val interactive = if (onCheckedChange != null) Modifier.toggleable(
        value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange,
    ) else Modifier
    Box(modifier.then(interactive).size(width = 48.dp, height = 48.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(width = 46.dp, height = 28.dp).clip(CircleShape)
                .background(track)
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.offset(x = offset).size(22.dp).shadow(1.dp, CircleShape)
                .background(thumb, CircleShape))
        }
    }
}

/**
 * An inset selection mark, separate from the interaction. Use a full selectable row
 * where possible; standalone marks keep a 48 dp target next to unrelated row actions.
 */
@Composable
internal fun SettingsChoiceMark(
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    destructive: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val accent = if (destructive) colors.error else colors.primary
    val shape = RoundedCornerShape(5.dp)
    val mark = if (destructive) colors.onError else colors.onPrimary
    val target = if (onClick != null) {
        Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    } else {
        Modifier.size(22.dp)
    }
    Box(modifier.then(target), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(20.dp)
                .background(if (selected) accent else Color.Transparent, shape)
                .border(1.dp, if (selected) accent else colors.outline, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Canvas(Modifier.size(13.dp)) {
                    val middle = Offset(size.width * 0.42f, size.height * 0.75f)
                    drawLine(mark, Offset(size.width * 0.13f, size.height * 0.49f), middle, 1.8.dp.toPx(), StrokeCap.Round)
                    drawLine(mark, middle, Offset(size.width * 0.89f, size.height * 0.24f), 1.8.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

/** Shared inset treatment for in-page choices and tab strips without Material outlines. */
@Composable
internal fun SettingsSegmentedRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().selectableGroup().clip(SettingsDesign.SearchShape)
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        content = content,
    )
}

@Composable
internal fun RowScope.SettingsSegment(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable () -> Unit,
) {
    SettingsSegmentContent(
        selected, modifier.weight(1f), enabled,
        Modifier.selectable(selected, enabled = enabled, role = Role.Tab, onClick = onClick),
        label,
    )
}

@Composable
internal fun RowScope.SettingsSegment(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable () -> Unit,
) {
    SettingsSegmentContent(
        checked, modifier.weight(1f), enabled,
        Modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        label,
    )
}

@Composable
private fun SettingsSegmentContent(
    selected: Boolean,
    modifier: Modifier,
    enabled: Boolean,
    interaction: Modifier,
    label: @Composable () -> Unit,
) {
    val tint = if (selected) SettingsDesign.primary() else SettingsDesign.secondary()
    Box(
        modifier.heightIn(min = 44.dp).clip(SettingsDesign.BadgeShape)
            .background(if (selected) SettingsDesign.card() else Color.Transparent)
            .then(interaction).padding(horizontal = 6.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides tint.copy(alpha = if (enabled) 1f else 0.55f)) {
            ProvideTextStyle(MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
            )) { label() }
        }
    }
}

@Composable
internal fun SettingsScrollingTabs(
    modifier: Modifier = Modifier,
    minTabWidth: Dp = 64.dp,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalSettingsTabMinWidth provides minTabWidth) {
        Row(
            modifier.fillMaxWidth().selectableGroup().horizontalScroll(rememberScrollState())
                .padding(horizontal = SettingsDesign.PageInset, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { content() }
    }
}

private val LocalSettingsTabMinWidth = staticCompositionLocalOf { 64.dp }

@Composable
internal fun SettingsScrollingTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: @Composable () -> Unit,
) {
    val target = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) { if (selected) target.bringIntoView() }
    SettingsSegmentContent(
        selected = selected,
        modifier = modifier.bringIntoViewRequester(target).widthIn(min = LocalSettingsTabMinWidth.current),
        enabled = true,
        interaction = Modifier.selectable(selected, role = Role.Tab, onClick = onClick),
        label = text,
    )
}

/** Quiet filled input, shared by settings search and editable rows inside grouped cards. */
@Composable
internal fun settingsFieldColors(search: Boolean = false) = TextFieldDefaults.colors(
    focusedContainerColor = if (search) SettingsDesign.card() else MaterialTheme.colorScheme.surfaceVariant,
    unfocusedContainerColor = if (search) SettingsDesign.card() else MaterialTheme.colorScheme.surfaceVariant,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f),
    errorContainerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = .35f),
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
)

/** Pixel-aligned separator shared by settings headers, tabs and grouped rows. */
@Composable
internal fun SettingsDivider(modifier: Modifier = Modifier) {
    val height = with(LocalDensity.current) { 1f.toDp() }
    Box(modifier.fillMaxWidth().height(height).background(SettingsDesign.divider()))
}
