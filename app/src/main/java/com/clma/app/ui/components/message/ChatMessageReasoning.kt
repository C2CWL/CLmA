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

@Stable
private class ReasoningState(
    val scrollState: ScrollState,
    initialDuration: Duration,
) {
    var expandState by mutableStateOf(ReasoningCardState.Collapsed)
    var duration by mutableStateOf(initialDuration)

    fun onExpandedChange(nextExpanded: Boolean, loading: Boolean) {
        expandState = if (loading) {
            if (nextExpanded) ReasoningCardState.Expanded else ReasoningCardState.Preview
        } else {
            if (nextExpanded) ReasoningCardState.Expanded else ReasoningCardState.Collapsed
        }
    }
}

@Composable
private fun rememberReasoningState(
    reasoning: UIMessagePart.Reasoning,
    generationActive: Boolean,
): Pair<ReasoningState, Boolean> {
    val settings = LocalSettings.current
    // An interrupted part may remain open after this message stops generating.
    val loading = generationActive && reasoning.finishedAt == null
    val scrollState = rememberScrollState()

    val state = remember(reasoning.createdAt) {
        ReasoningState(
            scrollState = scrollState,
            initialDuration = reasoning.finishedAt?.let { it - reasoning.createdAt }
                ?: (Clock.System.now() - reasoning.createdAt)
        )
    }

    LaunchedEffect(reasoning.reasoning, loading) {
        if (loading) {
            if (!state.expandState.expanded && settings.displaySetting.showThinkingContent)
                state.expandState = ReasoningCardState.Preview
            // 流式期间每个 delta 都调用：用 animateScrollTo 会在每次新 token 到来时取消
            // 上一个动画协程再起一个新的，动画帧与列表自动跟随滚动抢同一帧的主线程时间。
            // 直接 scrollTo 一步到位，视觉上没有区别（内容本来就在底部追加）。
            scrollState.scrollTo(scrollState.maxValue)
        } else {
            if (state.expandState.expanded) {
                state.expandState = if (settings.displaySetting.autoCloseThinking)
                    ReasoningCardState.Collapsed
                else
                    ReasoningCardState.Expanded
            }
        }
    }

    LaunchedEffect(loading, reasoning.createdAt, reasoning.finishedAt) {
        if (loading) {
            while (isActive) {
                state.duration = (reasoning.finishedAt ?: Clock.System.now()) - reasoning.createdAt
                // 这个计时器每 tick 都会重组整个思考卡（标题 + 内容）。50ms 是 20fps 的
                // 无谓重组，而秒表本身只显示到 0.1s 精度，200ms 已经足够顺滑。
                delay(200)
            }
        } else {
            reasoning.finishedAt?.let { state.duration = it - reasoning.createdAt }
        }
    }

    return state to loading
}

@Composable
private fun ReasoningContent(
    reasoning: UIMessagePart.Reasoning,
    assistant: Assistant?,
    expandState: ReasoningCardState,
    scrollState: ScrollState,
    fadeHeight: Float,
    loading: Boolean,
) {
    val isPreview = expandState == ReasoningCardState.Preview
    val reasoningTextStyle = MaterialTheme.typography.bodySmall.copy(
        color = LocalBubbleTextColor.current ?: MaterialTheme.typography.bodySmall.color,
        fontFamily = LocalTextStyle.current.fontFamily,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .let { contentModifier ->
                if (isPreview) {
                    contentModifier
                        .graphicsLayer { alpha = 0.99f }
                        .drawWithCache {
                            val brush = Brush.verticalGradient(
                                startY = 0f,
                                endY = size.height,
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    (fadeHeight / size.height) to Color.Black,
                                    (1 - fadeHeight / size.height) to Color.Black,
                                    1.0f to Color.Transparent
                                )
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(
                                    brush = brush,
                                    size = Size(size.width, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .heightIn(max = 100.dp)
                        .verticalScroll(scrollState)
                } else {
                    contentModifier
                }
            }
    ) {
        val reasoningContent = @Composable {
            MarkdownBlock(
                content = reasoning.reasoning.replaceRegexes(
                    assistant = assistant,
                    scope = AssistantAffectScope.ASSISTANT,
                    visual = true,
                ),
                style = reasoningTextStyle,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // 流式生成期间不启用 SelectionContainer，避免 selectable 列表并发修改导致的
        // ConcurrentModificationException（详见 ChatMessage.kt 文本块同样处理）。
        if (loading) {
            reasoningContent()
        } else {
            SelectionContainer {
                reasoningContent()
            }
        }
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
    val (state, loading) = rememberReasoningState(reasoning, generationActive)
    val thinkingTitle = reasoning.reasoning.extractThinkingTitle()
    val showThinkingTitle = loading && thinkingTitle != null
    val chatFontFamily = LocalTextStyle.current.fontFamily
    // 现代布局：思考条前面是一个主题色小圆点，文案写成「深度思考 · 用时 N 秒」。
    val modern = LocalSettings.current.displaySetting.usesModernChatUi

    ControlledChainOfThoughtStep(
        expanded = state.expandState == ReasoningCardState.Expanded,
        onExpandedChange = { state.onExpandedChange(it, loading) },
        icon = {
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
        },
        label = {
            if (showThinkingTitle) {
                ReasoningTitle(title = thinkingTitle, loading = loading)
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
            if (showThinkingTitle && state.duration > 0.seconds) {
                Text(
                    text = state.duration.toString(DurationUnit.SECONDS, 1),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = chatFontFamily),
                    color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.shimmer(isLoading = loading),
                )
            }
        },
        collapsedAdaptiveWidth = collapsedAdaptiveWidth,
        contentVisible = state.expandState != ReasoningCardState.Collapsed,
        content = {
            ReasoningContent(
                reasoning = reasoning,
                assistant = assistant,
                expandState = state.expandState,
                scrollState = state.scrollState,
                fadeHeight = fadeHeight,
                loading = loading,
            )
        },
    )
}


@Composable
private fun ReasoningTitle(title: String, loading: Boolean) {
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


/**
 * 过程旁白：夹在工具/思考轮次之间的短说明，并进 CoT 时间线，不当正式回答气泡。
 *
 * 短文本直接铺在步骤标题行；偏长时标题只留首行摘要，点开看全文（Markdown）。
 */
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

    val preview = remember(body) {
        body.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            .ifEmpty { body.take(48) }
    }
    // 大约两行以上或明显长于预览时，才做成可展开，避免每句旁白都带箭头。
    val expandable = body.length > 96 || body != preview

    val icon = @Composable {
        Icon(
            imageVector = HugeIcons.Message01,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (expandable) {
        var expanded by remember(text) { mutableStateOf(false) }
        ControlledChainOfThoughtStep(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            icon = icon,
            label = {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = chatFontFamily),
                    color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            content = {
                SelectableNarration(selectable) {
                    MarkdownBlock(
                        content = body,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = chatFontFamily),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
        )
    } else {
        ChainOfThoughtStep(
            icon = icon,
            label = {
                SelectableNarration(selectable) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = chatFontFamily),
                        color = LocalBubbleTextColor.current ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

@Composable
private fun SelectableNarration(selectable: Boolean, content: @Composable () -> Unit) {
    // Match the main reply: rebuilding selectable nodes mid-stream can crash Compose.
    if (selectable) SelectionContainer(content = content) else content()
}
