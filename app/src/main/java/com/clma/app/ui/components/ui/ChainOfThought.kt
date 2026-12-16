package com.clma.app.ui.components.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import com.clma.app.ui.components.message.ChatBubbleSurface
import com.clma.app.ui.components.message.ResolvedBubbleStyle
import dev.chrisbanes.haze.HazeState
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Sparkles
import com.clma.app.R
import com.clma.app.data.datastore.ToolCallStyle

private val LocalCardColor = staticCompositionLocalOf { Color.White }

val LocalToolCallStyle = staticCompositionLocalOf { ToolCallStyle.CLASSIC }

val LocalChainMaskIcons = staticCompositionLocalOf { true }

@Composable
fun <T> ChainOfThought(
    modifier: Modifier = Modifier,
    cardColors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ),
    steps: List<T>,
    collapsedVisibleCount: Int = 2,
    collapsedAdaptiveWidth: Boolean = false,
    forceExpanded: Boolean = false,
    showTimeline: Boolean = true,
    maskIcons: Boolean = true,
    shape: Shape = RoundedCornerShape(16.dp),
    toolCallStyle: ToolCallStyle = ToolCallStyle.CLASSIC,
    bubbleStyle: ResolvedBubbleStyle? = null,
    hazeState: HazeState? = null,
    content: @Composable ChainOfThoughtScope.(T) -> Unit
) {
    var requested by remember { mutableStateOf(false) }
    val open = requested || forceExpanded
    val backing = when {
        bubbleStyle == null -> cardColors.containerColor
        bubbleStyle.showBubble || bubbleStyle.showPlate -> bubbleStyle.background
        else -> Color.Transparent
    }
    CompositionLocalProvider(
        LocalCardColor provides backing,
        LocalToolCallStyle provides toolCallStyle,
        LocalChainMaskIcons provides maskIcons,
    ) {
        val body = @Composable {
            val inset = if (bubbleStyle == null) Modifier.padding(horizontal = 12.dp, vertical = 4.dp) else Modifier
            Column(inset.animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())) {
                val visible = visibleChainSteps(steps, collapsedVisibleCount, open)
                if (steps.size > collapsedVisibleCount) {
                    ChainToggle(
                        open, steps.size, collapsedVisibleCount, collapsedAdaptiveWidth,
                        bubbleStyle?.textColor ?: MaterialTheme.colorScheme.primary,
                    ) { requested = !open }
                }
                Timeline(visible, showTimeline, content)
            }
        }
        if (bubbleStyle != null) {
            ChatBubbleSurface(bubbleStyle, modifier, hazeState) { body() }
        } else {
            Card(modifier = modifier, colors = cardColors, shape = shape) { body() }
        }
    }
}

internal fun <T> visibleChainSteps(steps: List<T>, limit: Int, expanded: Boolean): List<T> =
    if (!expanded && steps.size > limit) steps.takeLast(limit) else steps

private fun chainWidth(fill: Boolean): Modifier = if (fill) Modifier.fillMaxWidth() else Modifier

@Composable
private fun ChainToggle(
    expanded: Boolean,
    count: Int,
    limit: Int,
    adaptive: Boolean,
    color: Color,
    toggle: () -> Unit,
) {
    Row(
        chainWidth(expanded || !adaptive).clip(MaterialTheme.shapes.small)
            .clickable { toggle() }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
            Icon(
                if (expanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary,
            )
        }
        val caption = when {
            expanded -> stringResource(R.string.chain_of_thought_collapse)
            limit <= 0 -> stringResource(R.string.chain_of_thought_collapsed_steps, count)
            else -> stringResource(R.string.chain_of_thought_show_more_steps, count - limit)
        }
        Text(caption, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun <T> Timeline(
    items: List<T>,
    draw: Boolean,
    render: @Composable ChainOfThoughtScope.(T) -> Unit,
) {
    val ink = MaterialTheme.colorScheme.outlineVariant
    val scope = remember { StepScope() }
    if (items.isEmpty()) return
    val line = if (!draw) Modifier else Modifier.drawBehind {
        val center = 12.dp.toPx()
        val inset = 18.dp.toPx()
        drawLine(ink, Offset(center, inset), Offset(center, size.height - inset), strokeWidth = 1.dp.toPx())
    }
    Box(line) {
        Column { items.fastForEach { item -> scope.render(item) } }
    }
}

interface ChainOfThoughtScope {
    @Composable
    fun ChainOfThoughtStep(
        icon: (@Composable () -> Unit)? = null,
        label: (@Composable () -> Unit),
        extra: (@Composable () -> Unit)? = null,
        onClick: (() -> Unit)? = null,
        collapsedAdaptiveWidth: Boolean = false,
        content: (@Composable () -> Unit)? = null,
    )

    @Composable
    fun ControlledChainOfThoughtStep(
        expanded: Boolean,
        onExpandedChange: (Boolean) -> Unit,
        icon: (@Composable () -> Unit)? = null,
        label: (@Composable () -> Unit),
        extra: (@Composable () -> Unit)? = null,
        onClick: (() -> Unit)? = null,
        collapsedAdaptiveWidth: Boolean = false,
        contentVisible: Boolean = expanded,
        content: (@Composable () -> Unit)? = null,
    )
}

private class StepScope : ChainOfThoughtScope {
    @Composable
    override fun ChainOfThoughtStep(
        icon: @Composable (() -> Unit)?,
        label: @Composable (() -> Unit),
        extra: @Composable (() -> Unit)?,
        onClick: (() -> Unit)?,
        collapsedAdaptiveWidth: Boolean,
        content: @Composable (() -> Unit)?
    ) {
        var expanded by remember { mutableStateOf(false) }
        ControlledChainOfThoughtStep(
            expanded = expanded, onExpandedChange = { expanded = it },
            icon = icon, label = label, extra = extra, onClick = onClick,
            collapsedAdaptiveWidth = collapsedAdaptiveWidth, contentVisible = expanded, content = content,
        )
    }

    @Composable
    override fun ControlledChainOfThoughtStep(
        expanded: Boolean,
        onExpandedChange: (Boolean) -> Unit,
        icon: @Composable (() -> Unit)?,
        label: @Composable (() -> Unit),
        extra: @Composable (() -> Unit)?,
        onClick: (() -> Unit)?,
        collapsedAdaptiveWidth: Boolean,
        contentVisible: Boolean,
        content: @Composable (() -> Unit)?
    ) {
        val fill = contentVisible || !collapsedAdaptiveWidth
        val width = chainWidth(fill)
        Column(width) {
            val action: (() -> Unit)? = when {
                onClick != null -> onClick
                content != null -> ({ onExpandedChange(!expanded) })
                else -> null
            }
            val header = if (action == null) width else width.clip(MaterialTheme.shapes.small).clickable { action() }
            Row(
                header.padding(vertical = 8.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                StepMarker(icon)
                Box(if (fill) Modifier.weight(1f) else Modifier) { label() }
                extra?.invoke()
                if (action != null) StepArrow(onClick != null, expanded)
            }
            if (contentVisible && content != null) {
                Box(width.padding(start = 32.dp, top = 4.dp, bottom = 8.dp)) { content() }
            }
        }
    }
}

@Composable
private fun StepArrow(opensDetails: Boolean, expanded: Boolean) {
    val glyph = when {
        opensDetails -> HugeIcons.ArrowRight01
        expanded -> HugeIcons.ArrowUp01
        else -> HugeIcons.ArrowDown01
    }
    val description = if (opensDetails) null else stringResource(
        if (expanded) R.string.code_block_collapse else R.string.code_block_expand
    )
    Icon(glyph, description, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StepMarker(icon: (@Composable () -> Unit)?) {
    Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
        if (!LocalChainMaskIcons.current) {
            icon?.invoke()
        } else {
            Box(Modifier.size(20.dp).background(LocalCardColor.current), contentAlignment = Alignment.Center) {
                if (icon == null) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
                } else {
                    Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) { icon() }
                }
            }
        }
    }
}

private data class DemoStep(
    val title: String,
    val glyph: ImageVector?,
    val status: String?,
    val details: (@Composable () -> Unit)? = null,
    val click: (() -> Unit)? = null,
    val controlled: Boolean = false,
)

@Composable
private fun DemoResults() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val links = listOf(
            "example.com - Example Domain",
            "docs.example.com - Documentation",
            "blog.example.com - Blog Post",
        )
        for (link in links) {
            Text("• $link", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DemoAnalysis() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "This is expandable content showing detailed analysis. " +
                "It can contain multiple lines of text, code snippets, " +
                "or any other composable content.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ChainOfThoughtPreview() {
    MaterialTheme {
        Scaffold(topBar = { TopAppBar(title = { Text("Chain of thought") }) }) { padding ->
            Column(Modifier.padding(padding)) {
                var open by remember { mutableStateOf(false) }
                val samples = listOf(
                    DemoStep("Searching the web", HugeIcons.Search01, "3 results", details = { DemoResults() }),
                    DemoStep("Reading documents", HugeIcons.Sparkles, "Completed", click = {}),
                    DemoStep(
                        "Analyzing results (controlled)", HugeIcons.Sparkles, "In progress",
                        details = { DemoAnalysis() }, controlled = true,
                    ),
                    DemoStep("Step without icon", null, null),
                    DemoStep("Final step", HugeIcons.Sparkles, "Done"),
                )
                ChainOfThought(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    steps = samples, collapsedVisibleCount = 2,
                ) { sample ->
                    val icon: (@Composable () -> Unit)? = sample.glyph?.let { glyph ->
                        { Icon(glyph, null, Modifier.fillMaxSize(), tint = MaterialTheme.colorScheme.primary) }
                    }
                    val label = @Composable { Text(sample.title, style = MaterialTheme.typography.bodyMedium) }
                    val extra: (@Composable () -> Unit)? = sample.status?.let { status ->
                        {
                            Text(
                                status, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (sample.controlled) {
                        ControlledChainOfThoughtStep(
                            open, { open = it }, icon, label, extra, sample.click, content = sample.details,
                        )
                    } else {
                        ChainOfThoughtStep(icon, label, extra, sample.click, content = sample.details)
                    }
                }
            }
        }
    }
}
