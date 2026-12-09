package com.clma.app.ui.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.delay
import com.clma.app.data.datastore.PopupMenuStyle
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.theme.LocalSettingsChrome
import com.clma.app.ui.theme.SettingsChrome
import com.clma.app.ui.theme.SettingsDesign
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Tick02
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Shared bubble treatment, including menus hosted outside the main settings provider. */
object AppMenuDefaults {
    val Shape = RoundedCornerShape(14.dp)
    val ItemShape = RoundedCornerShape(10.dp)
    val HorizontalPadding = 8.dp
    val ShadowElevation = 12.dp
    internal val surfaceShape: RoundedCornerShape
        @Composable get() = if (LocalSettingsChrome.current) SettingsDesign.CardShape else Shape
    val ItemContentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)

    /** Elevated fill so the bubble stays readable over chat wallpaper / scrims. */
    val containerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh

    /** No hairline — elevated fill + soft shadow reads clearer than an outlined bubble. */
    val border: BorderStroke?
        @Composable get() = null
}

/** One row in an [AppDropdownMenu]; null [selected] denotes an action, not a choice. */
data class AppMenuEntry(
    val text: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val supporting: String? = null,
    val selected: Boolean? = null,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun AppGroupedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    groups: List<List<AppMenuEntry>>,
    modifier: Modifier = Modifier,
    softMotion: Boolean = false,
) {
    AppDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        softMotion = softMotion,
    ) {
        GroupedMenuRows(groups, onDismissRequest)
    }
}

@Composable
private fun GroupedMenuRows(
    groups: List<List<AppMenuEntry>>,
    onDismissRequest: () -> Unit,
    acceptsInput: Boolean = true,
) {
    groups.filter { it.isNotEmpty() }.forEachIndexed { index, group ->
        if (index > 0) AppMenuDivider()
        group.forEachIndexed { entryIndex, entry ->
            AppDropdownMenuItem(
                text = { Text(entry.text) },
                onClick = {
                    if (acceptsInput) {
                        entry.onClick()
                        onDismissRequest()
                    }
                },
                leadingIcon = entry.icon?.let { icon ->
                    { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) }
                },
                supportingText = entry.supporting?.let { supporting -> { Text(supporting) } },
                enabled = entry.enabled,
                selected = entry.selected,
                destructive = entry.destructive,
                badgeIndex = entryIndex,
            )
        }
    }
}

/** Separate name for grouped lists avoids JVM generic type erasure. */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<AppMenuEntry>,
    modifier: Modifier = Modifier,
    softMotion: Boolean = false,
) {
    AppGroupedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        groups = listOf(items),
        modifier = modifier,
        softMotion = softMotion,
    )
}

/** Use the shared inset look on action menus without re-theming the chat or drawer behind them. */
@Composable
internal fun FeatureActionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<AppMenuEntry>,
    modifier: Modifier = Modifier,
    softMotion: Boolean = false,
    compactConversation: Boolean = false,
    onClosed: (() -> Unit)? = null,
) {
    // Scope the theme only while the popup is present, not for every closed list item.
    var keepForExit by remember { mutableStateOf(false) }
    if (!softMotion && onClosed == null) {
        LaunchedEffect(expanded) {
            if (expanded) {
                keepForExit = true
            } else if (keepForExit) {
                delay(280)
                keepForExit = false
            }
        }
    }
    // The anchored animation owns its own lifetime, including at slower animator scales.
    if (!softMotion && onClosed == null && !expanded && !keepForExit) return

    val groups = remember(items) {
        buildList<List<AppMenuEntry>> {
            var start = 0
            items.forEachIndexed { index, entry ->
                if (index > start && entry.destructive != items[start].destructive) {
                    add(items.subList(start, index))
                    start = index
                }
            }
            if (start < items.size) add(items.subList(start, items.size))
        }
    }
    SettingsChrome {
        if (onClosed == null) {
            AppGroupedDropdownMenu(expanded, onDismissRequest, groups, modifier, softMotion)
        } else {
            QuickAnchoredMenu(expanded, onDismissRequest, onClosed, modifier, compactConversation) {
                if (compactConversation) {
                    CompactConversationMenuRows(groups, expanded, onDismissRequest)
                } else {
                    GroupedMenuRows(groups, onDismissRequest, acceptsInput = expanded)
                }
            }
        }
    }
}

@Composable
private fun CompactConversationMenuRows(
    groups: List<List<AppMenuEntry>>,
    acceptsInput: Boolean,
    onDismissRequest: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    groups.forEachIndexed { section, entries ->
        if (section > 0) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                color = colors.outlineVariant.copy(alpha = 0.60f),
            )
        }
        entries.forEachIndexed { index, entry ->
            val foreground = if (entry.destructive) colors.error else colors.onSurface
            val tint = if (entry.destructive) foreground else SettingsDesign.badgeTint(index)
            val opacity = if (entry.enabled) 1f else 0.45f
            Row(
                Modifier.widthIn(min = 152.dp, max = 193.dp).fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .clickable(enabled = acceptsInput && entry.enabled, role = Role.Button) {
                        entry.onClick()
                        onDismissRequest()
                    }
                    .padding(horizontal = 11.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                entry.icon?.let { icon ->
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = tint.copy(alpha = opacity))
                }
                Text(
                    entry.text,
                    color = foreground.copy(alpha = opacity),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

/** Keeps the stored motion preference; both paths use the same lightweight bubble surface. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    style: PopupMenuStyle = LocalSettings.current.displaySetting.popupMenuStyle,
    softMotion: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    when {
        softMotion -> SoftAnchoredMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            content = content,
        )
        style == PopupMenuStyle.EXPRESSIVE -> DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
        ) {
            AppScrollableMenuSurface(content = content)
        }
        else -> DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            shape = AppMenuDefaults.surfaceShape,
            containerColor = AppMenuDefaults.containerColor,
            tonalElevation = 0.dp,
            shadowElevation = AppMenuDefaults.ShadowElevation,
            border = AppMenuDefaults.border,
        ) {
            Column(Modifier.padding(horizontal = AppMenuDefaults.HorizontalPadding), content = content)
        }
    }
}

@Composable
private fun AppScrollableMenuSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = AppMenuDefaults.surfaceShape,
        color = AppMenuDefaults.containerColor,
        tonalElevation = 0.dp,
        shadowElevation = AppMenuDefaults.ShadowElevation,
        border = AppMenuDefaults.border,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppMenuDefaults.HorizontalPadding, vertical = 10.dp),
            content = content,
        )
    }
}

@Composable
private fun CompactConversationMenuSurface(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = RectangleShape,
        color = AppMenuDefaults.containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)),
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState())
                .padding(horizontal = 2.dp, vertical = 3.dp),
            content = content,
        )
    }
}

private val OverlayArrivalEasing = CubicBezierEasing(0.2f, 0.78f, 0.22f, 1f)
private val OverlayDepartureEasing = CubicBezierEasing(0.4f, 0f, 0.75f, 0.3f)

internal class TopActionsPopupPosition(
    private val gap: Int,
    private val margin: Int,
    private val centerOnAnchor: Boolean = false,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val horizontalInset = minOf(margin, ((windowSize.width - width) / 2).coerceAtLeast(0))
        val verticalInset = minOf(margin, ((windowSize.height - height) / 2).coerceAtLeast(0))
        val maxX = (windowSize.width - width - horizontalInset).coerceAtLeast(horizontalInset)
        val maxY = (windowSize.height - height - verticalInset).coerceAtLeast(verticalInset)
        val trailingX = when {
            centerOnAnchor -> anchorBounds.left + (anchorBounds.width - width) / 2
            layoutDirection == LayoutDirection.Ltr -> anchorBounds.right - width
            else -> anchorBounds.left
        }
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - height - gap
        val y = when {
            below <= maxY -> below
            above >= verticalInset -> above
            else -> below
        }
        return IntOffset(trailingX.coerceIn(horizontalInset, maxX), y.coerceIn(verticalInset, maxY))
    }
}

/** Create the popup before moving toward visible, and dispose it only when the exit finishes. */
@Composable
private fun SoftAnchoredMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    if (visibility.currentState || visibility.targetState || !visibility.isIdle) {
        val position = with(LocalDensity.current) {
            TopActionsPopupPosition(gap = 6.dp.roundToPx(), margin = 8.dp.roundToPx())
        }
        val movement = with(LocalDensity.current) { 8.dp.roundToPx() }
        val origin = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f
        Popup(
            popupPositionProvider = position,
            onDismissRequest = { if (expanded) onDismissRequest() },
            properties = PopupProperties(focusable = true),
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn(tween(165, easing = OverlayArrivalEasing)) +
                    scaleIn(
                        initialScale = 0.98f,
                        transformOrigin = TransformOrigin(origin, 0f),
                        animationSpec = tween(215, easing = OverlayArrivalEasing),
                    ) +
                    slideInVertically(
                        initialOffsetY = { -movement },
                        animationSpec = tween(215, easing = OverlayArrivalEasing),
                    ),
                exit = fadeOut(tween(145, easing = OverlayDepartureEasing)) +
                    slideOutVertically(
                        targetOffsetY = { -movement / 2 },
                        animationSpec = tween(145, easing = OverlayDepartureEasing),
                    ),
            ) {
                AppScrollableMenuSurface(
                    modifier = modifier.widthIn(max = 280.dp),
                    content = content,
                )
            }
        }
    }
}

/** A fixed-size layer for drawer actions that hand off to another window. */
@Composable
private fun QuickAnchoredMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onClosed: () -> Unit,
    modifier: Modifier,
    compactConversation: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = expanded
    val transition = rememberTransition(state, label = "Drawer actions")
    val fraction by transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(150, easing = OverlayArrivalEasing)
            else tween(95, easing = OverlayDepartureEasing)
        },
        label = "Drawer action visibility",
    ) { if (it) 1f else 0f }
    val shown = state.currentState || state.targetState || !state.isIdle
    val latestOnClosed by rememberUpdatedState(onClosed)
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        if (shown) {
            opened = true
        } else if (opened) {
            opened = false
            latestOnClosed()
        }
    }
    if (shown) {
        val position = with(LocalDensity.current) {
            TopActionsPopupPosition(
                gap = (if (compactConversation) 4.dp else 6.dp).roundToPx(),
                margin = 8.dp.roundToPx(),
                centerOnAnchor = compactConversation,
            )
        }
        Popup(
            popupPositionProvider = position,
            onDismissRequest = { if (expanded) onDismissRequest() },
            properties = PopupProperties(focusable = true),
        ) {
            val popupModifier = modifier.widthIn(max = if (compactConversation) 198.dp else 280.dp)
                .graphicsLayer {
                    alpha = fraction
                    translationY = -(if (compactConversation) 3.dp else 6.dp).toPx() * (1f - fraction)
                }
            if (compactConversation) CompactConversationMenuSurface(popupModifier, content)
            else AppScrollableMenuSurface(modifier = popupModifier, content = content)
        }
    }
}

/** Preserve exposed-menu anchoring and IME handling rather than substituting a generic popup. */
@Composable
fun ExposedDropdownMenuBoxScope.AppExposedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ExposedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = AppMenuDefaults.surfaceShape,
        containerColor = AppMenuDefaults.containerColor,
        tonalElevation = 0.dp,
        shadowElevation = AppMenuDefaults.ShadowElevation,
        border = AppMenuDefaults.border,
    ) {
        Column(Modifier.padding(horizontal = AppMenuDefaults.HorizontalPadding), content = content)
    }
}

@Composable
fun AppDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean? = null,
    destructive: Boolean = false,
    badgeIndex: Int = 0,
) {
    if (LocalSettingsChrome.current) {
        InsetMenuRow(text, onClick, modifier, leadingIcon, trailingIcon, supportingText,
            enabled, selected, destructive, badgeIndex)
        return
    }
    val colors = MiuixTheme.colorScheme
    val foreground = when {
        !enabled -> colors.disabledOnSurface
        destructive -> colors.error
        selected == true -> colors.primary
        else -> colors.onSurface
    }
    val secondary = if (enabled) colors.onSurfaceContainerHigh.copy(alpha = 0.76f) else colors.disabledOnSurface
    Row(
        modifier = modifier.widthIn(min = 112.dp, max = 280.dp).fillMaxWidth().heightIn(min = 48.dp)
            .clip(AppMenuDefaults.ItemShape)
            .background(if (selected == true && enabled) colors.primary.copy(alpha = 0.08f) else Color.Transparent)
            .semantics { if (selected != null) this.selected = selected }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(AppMenuDefaults.ItemContentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (leadingIcon != null) {
            val tint = if (destructive || selected == true) foreground else secondary
            CompositionLocalProvider(LocalContentColor provides tint, content = leadingIcon)
        }
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProvider(LocalContentColor provides foreground) {
                ProvideTextStyle(MiuixTheme.textStyles.main, content = text)
            }
            if (supportingText != null) {
                CompositionLocalProvider(LocalContentColor provides secondary) {
                    ProvideTextStyle(MiuixTheme.textStyles.footnote1, content = supportingText)
                }
            }
        }
        CompositionLocalProvider(LocalContentColor provides foreground) {
            if (trailingIcon != null) trailingIcon()
            else if (selected == true) Icon(HugeIcons.Tick02, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun InsetMenuRow(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
    leadingIcon: @Composable (() -> Unit)?,
    trailingIcon: @Composable (() -> Unit)?,
    supportingText: @Composable (() -> Unit)?,
    enabled: Boolean,
    selected: Boolean?,
    destructive: Boolean,
    badgeIndex: Int,
) {
    val colors = MaterialTheme.colorScheme
    val foreground = when {
        destructive -> colors.error
        selected == true -> colors.primary
        else -> SettingsDesign.primary()
    }
    val tint = if (destructive || selected == true) foreground else SettingsDesign.badgeTint(badgeIndex)
    val opacity = if (enabled) 1f else 0.45f
    // Keep popup width driven by its children; fill a bounded menu, without stretching the window.
    Row(
        modifier.widthIn(min = 168.dp, max = 224.dp).fillMaxWidth().heightIn(min = 46.dp)
            .clip(SettingsDesign.BadgeShape)
            .background(if (selected == true && enabled) colors.primary.copy(alpha = 0.09f) else Color.Transparent)
            .semantics { if (selected != null) this.selected = selected }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingIcon?.let { icon ->
            Box(
                Modifier.size(30.dp).clip(SettingsDesign.BadgeShape).background(tint.copy(alpha = 0.14f * opacity)),
                contentAlignment = Alignment.Center,
            ) { CompositionLocalProvider(LocalContentColor provides tint.copy(alpha = opacity)) { icon() } }
        }
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProvider(LocalContentColor provides foreground.copy(alpha = opacity)) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), text)
            }
            if (supportingText != null) {
                CompositionLocalProvider(LocalContentColor provides SettingsDesign.secondary().copy(alpha = opacity)) {
                    ProvideTextStyle(MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp), supportingText)
                }
            }
        }
        CompositionLocalProvider(LocalContentColor provides foreground.copy(alpha = opacity)) {
            if (trailingIcon != null) trailingIcon()
            else if (selected == true) Icon(HugeIcons.Tick02, null, Modifier.size(16.dp))
        }
    }
}

@Composable
fun AppMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )
}
