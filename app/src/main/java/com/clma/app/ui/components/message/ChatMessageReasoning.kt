package com.clma.app.ui.components.message

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.clma.ai.provider.Model
import com.clma.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Atom02
import me.rerere.hugeicons.stroke.Message01
import com.clma.app.R
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantAffectScope
import com.clma.app.data.model.replaceRegexes
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.components.ui.ChainOfThoughtScope
import com.clma.app.ui.context.LocalSettings
import com.clma.app.data.datastore.usesModernChatUi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import com.clma.app.ui.modifier.shimmer
import com.clma.app.utils.extractThinkingTitle
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

enum class ReasoningCardState(val expanded: Boolean) {
    Collapsed(false),
    Preview(true),
    Expanded(true),
}

internal fun reasoningToggle(open: Boolean, streaming: Boolean): ReasoningCardState = when {
    open -> ReasoningCardState.Expanded
    streaming -> ReasoningCardState.Preview
    else -> ReasoningCardState.Collapsed
}

internal fun narrationHeading(body: String): String =
    body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: body.take(48)

internal fun narrationNeedsDetails(body: String, heading: String): Boolean =
    body.length > 96 || heading != body

@Stable
private class ThinkingSession(val scroll: ScrollState, elapsed: Duration) {
    var card by mutableStateOf(ReasoningCardState.Collapsed)
    var duration by mutableStateOf(elapsed)
}

@Composable
private fun rememberSession(reasoning: UIMessagePart.Reasoning, loading: Boolean): ThinkingSession {
    val display = LocalSettings.current.displaySetting
    val scroll = rememberScrollState()
    val start = reasoning.createdAt
    val end = reasoning.finishedAt
    val session = remember(start) {
        ThinkingSession(scroll, (end ?: Clock.System.now()) - start)
    }

    LaunchedEffect(reasoning.reasoning, loading) {
        when {
            loading -> {
                if (!session.card.expanded && display.showThinkingContent) {
                    session.card = ReasoningCardState.Preview
                }
                scroll.scrollTo(scroll.maxValue)
            }
            session.card.expanded -> session.card = reasoningToggle(!display.autoCloseThinking, false)
        }
    }
    LaunchedEffect(loading, start, end) {
        if (!loading) {
            if (end != null) session.duration = end - start
            return@LaunchedEffect
        }
        while (isActive) {
            session.duration = (end ?: Clock.System.now()) - start
            delay(200)
        }
    }
    return session
}

private fun Modifier.previewWindow(scroll: ScrollState, fade: Float): Modifier =
    graphicsLayer { alpha = 0.99f }
        .drawWithCache {
            val fraction = fade / size.height
            val mask = Brush.verticalGradient(
                0.0f to Color.Transparent, fraction to Color.Black,
                (1 - fraction) to Color.Black, 1.0f to Color.Transparent,
                startY = 0f, endY = size.height,
            )
            onDrawWithContent {
                drawContent()
                drawRect(brush = mask, size = Size(size.width, size.height), blendMode = BlendMode.DstIn)
            }
        }
        .heightIn(max = 100.dp)
        .verticalScroll(scroll)

@Composable
private fun ThinkingBody(
    session: ThinkingSession,
    reasoning: UIMessagePart.Reasoning,
    assistant: Assistant?,
    fade: Float,
    streaming: Boolean,
) {
    val small = MaterialTheme.typography.bodySmall
    val style = small.copy(
        color = LocalBubbleTextColor.current ?: small.color,
        fontFamily = LocalTextStyle.current.fontFamily,
    )
    val width = Modifier.fillMaxWidth()
    Column(if (session.card == ReasoningCardState.Preview) width.previewWindow(session.scroll, fade) else width) {
        WithSelection(!streaming) {
            MarkdownBlock(
                content = reasoning.reasoning.replaceRegexes(
                    assistant = assistant, scope = AssistantAffectScope.ASSISTANT, visual = true,
                ),
                style = style,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ThinkingMarker(modern: Boolean) {
    if (modern) {
        Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    } else {
        Icon(
            imageVector = HugeIcons.Atom02,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
fun ChainOfThoughtScope.ChatMessageReasoningStep(
    reasoning: UIMessagePart.Reasoning,
    generationActive: Boolean,
    model: Model?,
    assistant: Assistant?,
    fadeHeight: Float = 64f,
    collapsedAdaptiveWidth: Boolean = false,
) {
    val loading = generationActive && reasoning.finishedAt == null
    val state = rememberSession(reasoning, loading)
    val heading = reasoning.reasoning.extractThinkingTitle().takeIf { loading }
    val chatFontFamily = LocalTextStyle.current.fontFamily
    val modern = LocalSettings.current.displaySetting.usesModernChatUi
    ControlledChainOfThoughtStep(
        expanded = state.card == ReasoningCardState.Expanded,
        onExpandedChange = { state.card = reasoningToggle(it, loading) },
        icon = { ThinkingMarker(modern) },
        label = {
            if (heading != null) {
                AnimatedHeading(title = heading, loading = loading)
            } else {
                Text(
                    text = stringResource(
                        if (modern) R.string.deep_thinking_seconds_modern else R.string.deep_thinking_seconds,
                        state.duration.toDouble(DurationUnit.SECONDS).toFloat()
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = chatFontFamily),
                    color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.shimmer(isLoading = loading),
                )
            }
        },
        extra = {
            if (heading != null && state.duration > 0.seconds) {
                Text(
                    text = state.duration.toString(DurationUnit.SECONDS, 1),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = chatFontFamily),
                    color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.shimmer(isLoading = loading),
                )
            }
        },
        collapsedAdaptiveWidth = collapsedAdaptiveWidth,
        contentVisible = state.card.expanded,
        content = { ThinkingBody(state, reasoning, assistant, fadeHeight, loading) },
    )
}

@Composable
private fun AnimatedHeading(title: String, loading: Boolean) {
    val chatFontFamily = LocalTextStyle.current.fontFamily
    AnimatedContent(
        targetState = title,
        transitionSpec = {
            (slideInVertically { height -> height } + fadeIn()).togetherWith(
                slideOutVertically { height -> -height } + fadeOut()
            )
        }
    ) {
        Text(
            text = it,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = chatFontFamily),
            color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.secondary,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .shimmer(isLoading = loading),
        )
    }
}

@Composable
fun ChainOfThoughtScope.ChatMessageNarrationStep(
    text: UIMessagePart.Text,
    assistant: Assistant?,
    selectable: Boolean = false,
) {
    val chatFontFamily = LocalTextStyle.current.fontFamily
    val body = remember(text.text, assistant) {
        text.text.replaceRegexes(
            assistant = assistant,
            scope = AssistantAffectScope.ASSISTANT,
            visual = true,
        ).trim()
    }
    if (body.isEmpty()) return

    val heading = remember(body) { narrationHeading(body) }
    val marker = @Composable {
        Icon(HugeIcons.Message01, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!narrationNeedsDetails(body, heading)) {
        ChainOfThoughtStep(icon = marker, label = {
            WithSelection(selectable) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = chatFontFamily),
                    color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        })
        return
    }

    var expanded by remember(text) { mutableStateOf(false) }
    ControlledChainOfThoughtStep(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        icon = marker,
        label = {
            Text(
                text = heading,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = chatFontFamily),
                color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        content = {
            WithSelection(selectable) {
                MarkdownBlock(
                    content = body,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = chatFontFamily),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

@Composable
private fun WithSelection(selectable: Boolean, content: @Composable () -> Unit) {
    if (selectable) SelectionContainer(content = content) else content()
}
