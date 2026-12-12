package com.clma.app.ui.components.ai

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.Dp

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.clma.ai.core.ReasoningLevel
import com.clma.app.data.datastore.findProvider
import com.clma.app.ui.theme.SettingsDesign
import androidx.compose.runtime.key
import androidx.compose.ui.text.style.TextOverflow
import com.clma.ai.provider.nearestSupportedReasoningLevel
import com.clma.ai.provider.chatReasoningLevels
import com.clma.ai.provider.reasoningMinimumIsNotOff
import com.clma.ai.provider.Model
import com.clma.app.R
import com.clma.app.ui.components.ui.ToggleSurface
import com.clma.app.ui.components.ui.LocalModernChatLayout
import com.clma.app.ui.components.ui.ModernSmallCorner
import com.clma.app.ui.components.ui.modernAccentSoft
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.context.LocalSettings
import androidx.compose.runtime.CompositionLocalProvider

@Composable
fun ReasoningButton(
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = false,
    reasoningLevel: ReasoningLevel,
    onUpdateReasoningLevel: (ReasoningLevel) -> Unit,
    showCodexSpeed: Boolean = false,
    codexServiceTier: String? = null,
    onUpdateCodexServiceTier: (String?) -> Unit = {},
    model: Model? = null,
    supportedLevels: List<ReasoningLevel>? = null,
) {
    val settings = LocalSettings.current
    val derivedLevels = remember(model?.id, model?.modelId, settings.providers) {
        if (model == null) ReasoningLevel.entries.toList()
        else chatReasoningLevels(model.findProvider(settings.providers), model)
    }
    val levels = supportedLevels ?: derivedLevels
    val provider = model?.findProvider(settings.providers)
    ReasoningPickerButton(
        reasoningLevel = reasoningLevel,
        onUpdateReasoningLevel = onUpdateReasoningLevel,
        modifier = modifier,
        onlyIcon = onlyIcon,
        showCodexSpeed = showCodexSpeed,
        codexServiceTier = codexServiceTier,
        onUpdateCodexServiceTier = onUpdateCodexServiceTier,
        supportedLevels = levels,
        modelKey = model?.id,
        modelName = model?.displayName?.takeIf(String::isNotBlank) ?: model?.modelId,
        useMinimalLabel = reasoningMinimumIsNotOff(provider, model),
    )
}

/**
 * An action pill button placed on the chat input bar to quickly inspect and tune thinking depth.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun ReasoningPickerButton(
    reasoningLevel: ReasoningLevel,
    onUpdateReasoningLevel: (ReasoningLevel) -> Unit,
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = true,
    showCodexSpeed: Boolean = false,
    codexServiceTier: String? = null,
    onUpdateCodexServiceTier: (String?) -> Unit = {},
    supportedLevels: List<ReasoningLevel> = ReasoningLevel.entries,
    modelKey: Any? = null,
    modelName: String? = null,
    useMinimalLabel: Boolean = false,
    useFloatingPowerSlider: Boolean = false,
) {
    var showPicker by remember { mutableStateOf(false) }
    var waitingForIme by remember { mutableStateOf(false) }
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun isImeMovingComposer(): Boolean = ime.getBottom(density) > 0 || imeTarget.getBottom(density) > 0

    BackHandler(enabled = waitingForIme) { waitingForIme = false }
    LaunchedEffect(waitingForIme, ime, imeTarget, density) {
        if (waitingForIme) {
            showPicker = awaitReasoningComposerAfterIme(
                imeActive = snapshotFlow { isImeMovingComposer() },
                currentlyActive = { isImeMovingComposer() },
                nextFrame = { withFrameNanos { } },
            )
            waitingForIme = false
        }
    }
    val displayed = nearestSupportedReasoningLevel(reasoningLevel, supportedLevels)
    val displayedLabel = if (useMinimalLabel && displayed == ReasoningLevel.OFF) {
        stringResource(R.string.reasoning_picker_level_minimal)
    } else displayed.label()
    val picker: @Composable (Boolean) -> Unit = { floating ->
        if (showPicker) {
            key(modelKey) {
                ReasoningPicker(
                    reasoningLevel = displayed,
                    onDismissRequest = { showPicker = false },
                    onUpdateReasoningLevel = onUpdateReasoningLevel,
                    showCodexSpeed = showCodexSpeed,
                    codexServiceTier = codexServiceTier,
                    onUpdateCodexServiceTier = onUpdateCodexServiceTier,
                    supportedLevels = supportedLevels,
                    modelName = modelName,
                    useMinimalLabel = useMinimalLabel,
                    floating = floating,
                )
            }
        }
    }

    // 现代布局：输入框工具栏里的按钮是 8dp 小方块，开启时铺一层浅主题色。
    val modern = LocalModernChatLayout.current
    val button: @Composable (Modifier) -> Unit = { buttonModifier ->
        ToggleSurface(
            checked = displayed.isEnabled || useMinimalLabel,
            onClick = {
                if (!waitingForIme && !showPicker) {
                    if (useFloatingPowerSlider && isImeMovingComposer()) {
                        // The focusable popup would hide the IME itself, moving the anchor
                        // after its entrance. Dismiss first and let the composer settle.
                        waitingForIme = true
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                    } else {
                        showPicker = true
                    }
                }
            },
            modifier = (if (onlyIcon) buttonModifier.size(if (modern) 32.dp else 30.dp) else buttonModifier)
                .semantics { stateDescription = displayedLabel },
            shape = when {
                onlyIcon && modern -> RoundedCornerShape(ModernSmallCorner)
                onlyIcon -> CircleShape
                else -> RoundedCornerShape(12.dp)
            },
            checkedColor = Color.Transparent,
        ) {
            if (onlyIcon) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ReasoningTierMark(displayed, iconSize = 16.dp)
                }
            } else {
                Row(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier.size(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ReasoningTierMark(displayed, iconSize = 14.dp)
                    }
                    Text(stringResource(R.string.setting_provider_page_reasoning))
                }
            }
        }
    }
    if (useFloatingPowerSlider) {
        Box(modifier) {
            button(Modifier)
            picker(true)
        }
    } else {
        picker(false)
        button(modifier)
    }
}

@Composable
fun ReasoningPicker(
    reasoningLevel: ReasoningLevel,
    onDismissRequest: () -> Unit = {},
    onUpdateReasoningLevel: (ReasoningLevel) -> Unit,
    showCodexSpeed: Boolean = false,
    codexServiceTier: String? = null,
    onUpdateCodexServiceTier: (String?) -> Unit = {},
    supportedLevels: List<ReasoningLevel> = ReasoningLevel.entries,
    modelName: String? = null,
    useMinimalLabel: Boolean = false,
    floating: Boolean = false,
) {
    val levels = remember(supportedLevels) { supportedLevels.ifEmpty { listOf(ReasoningLevel.AUTO) } }
    val displayLevel = nearestSupportedReasoningLevel(reasoningLevel, levels)
    var previewLevel by remember(levels, if (floating) null else displayLevel) { mutableStateOf(displayLevel) }
    var committedFloatingLevel by remember(levels) { mutableStateOf(displayLevel) }
    var closingPower by remember { mutableStateOf(false) }
    val title = stringResource(R.string.reasoning_picker_sheet_title)
    val labelFor: @Composable (ReasoningLevel) -> String = { level ->
        if (useMinimalLabel && level == ReasoningLevel.OFF) stringResource(R.string.reasoning_picker_level_minimal)
        else level.label()
    }

    val content: @Composable () -> Unit = {
        Column(
            modifier = if (floating) {
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 13.dp, top = 10.dp, end = 13.dp, bottom = 9.dp)
            } else {
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)
            },
            verticalArrangement = Arrangement.spacedBy(if (floating) 2.dp else 12.dp),
        ) {
            if (floating) {
                val ultra = isPowerUltra(levels, previewLevel)
                val secondary = SettingsDesign.secondary()
                var showQuota by remember(ultra) { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(ultra) {
                    if (ultra) {
                        showQuota = true
                        kotlinx.coroutines.delay(1_600)
                        showQuota = false
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (levels.size == 1) stringResource(R.string.reasoning_picker_no_levels)
                            else if (showQuota) stringResource(R.string.reasoning_picker_max_usage_hint)
                            else title,
                        modifier = Modifier.weight(1f),
                        color = if (showQuota || levels.size == 1) secondary else SettingsDesign.primary(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (levels.size > 1) Text(
                        text = labelFor(previewLevel),
                        color = if (ultra) powerVioletLabel() else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(40.dp).background(modernAccentSoft(), SettingsDesign.BadgeShape),
                    contentAlignment = Alignment.Center,
                ) {
                    ReasoningTierMark(previewLevel, iconSize = 19.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (!modelName.isNullOrBlank()) Text(
                        text = modelName,
                        color = SettingsDesign.secondary(),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = labelFor(previewLevel),
                    modifier = Modifier.background(modernAccentSoft(), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (levels.size > 1) {
                Column(
                    modifier = if (floating) Modifier.fillMaxWidth() else {
                        Modifier.fillMaxWidth().clip(SettingsDesign.CardShape).background(
                            MaterialTheme.colorScheme.surfaceContainerLow,
                        )
                    },
                ) {
                    if (floating) {
                        ReasoningStepRail(
                            levels = levels,
                            index = levels.indexOf(previewLevel).coerceAtLeast(0),
                            title = title,
                            labelFor = { labelFor(levels[it]) },
                            onPreview = { previewLevel = levels[it] },
                            onCommit = { index ->
                                if (!closingPower && levels[index] != committedFloatingLevel) {
                                    committedFloatingLevel = levels[index]
                                    onUpdateReasoningLevel(committedFloatingLevel)
                                }
                            },
                            acceptsDrag = !closingPower,
                            intense = isPowerUltra(levels, previewLevel),
                        )
                    } else {
                        ReasoningEnergyBar(
                            currentLevel = displayLevel,
                            onSelectLevel = onUpdateReasoningLevel,
                            onPreviewLevel = { previewLevel = it },
                            levels = levels,
                            labelFor = labelFor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (!floating) {
                Text(
                    text = stringResource(when {
                        levels.size == 1 -> R.string.reasoning_picker_no_levels
                        previewLevel == ReasoningLevel.MAX -> R.string.reasoning_picker_max_usage_hint
                        else -> R.string.reasoning_picker_model_hint
                    }),
                    color = SettingsDesign.secondary(),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // Codex 标准/快速：only when the model supports speed tiers; under the bar to match v7.
            if (showCodexSpeed) {
                CodexSpeedSelector(
                    serviceTier = codexServiceTier,
                    onUpdate = onUpdateCodexServiceTier,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    if (floating) {
        ReasoningPowerPopup(
            closing = closingPower,
            onDismissRequest = { closingPower = true },
            onCloseFinished = onDismissRequest,
            content = content,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = SettingsDesign.card(),
            contentColor = SettingsDesign.primary(),
        ) {
            content()
        }
    }
}

/** The compact mark is stable when a provider exposes only some levels. */
internal fun ReasoningLevel.tierBadge(): String = when (this) {
    ReasoningLevel.OFF -> "Off"
    ReasoningLevel.AUTO -> "Auto"
    ReasoningLevel.LOW -> "Low"
    ReasoningLevel.MEDIUM -> "Mid"
    ReasoningLevel.HIGH -> "High"
    ReasoningLevel.XHIGH -> "Ultra"
    ReasoningLevel.MAX -> "Max"
}

@Composable
internal fun ReasoningTierMark(
    level: ReasoningLevel,
    iconSize: Dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    inline: Boolean = false,
) {
    val badge: @Composable () -> Unit = {
        Text(
            text = level.tierBadge(),
            color = tint,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
    if (inline) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReasoningIcon(level, Modifier.size(iconSize), tint)
            badge()
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ReasoningIcon(level, Modifier.size(iconSize), tint)
            badge()
        }
    }
}

@Composable
internal fun ReasoningIcon(
    level: ReasoningLevel,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        if (unit <= 0f) return@Canvas
        val stroke = Stroke(width = 1.65f * unit, cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round)
        fun point(x: Float, y: Float) = center + Offset((x - 12f) * unit, (y - 12f) * unit)
        fun variant(vararg points: Pair<Float, Float>, closed: Boolean = false) {
            val path = Path().apply {
                points.forEachIndexed { index, (x, y) ->
                    val p = point(x, y)
                    if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
                if (closed) close()
            }
            drawPath(path, tint, style = stroke)
        }

        when (level) {
            // Off: open power ring. Auto: two cycling arrows.
            ReasoningLevel.OFF -> {
                drawArc(tint, -48f, 276f, false, point(4f, 4f), Size(16f * unit, 16f * unit), style = stroke)
                variant(12f to 2.8f, 12f to 11f)
            }
            ReasoningLevel.AUTO -> {
                val bounds = Size(15f * unit, 15f * unit)
                drawArc(tint, 200f, 154f, false, point(4.5f, 4.5f), bounds, style = stroke)
                drawArc(tint, 20f, 154f, false, point(4.5f, 4.5f), bounds, style = stroke)
                variant(15.5f to 11f, 19.5f to 11f, 20.2f to 7.1f)
                variant(8.5f to 13f, 4.5f to 13f, 3.8f to 16.9f)
            }
            // Low: a feather; Mid: stacked layers.
            ReasoningLevel.LOW -> {
                val feather = Path().apply {
                    point(6f, 16f).let { moveTo(it.x, it.y) }
                    val a = point(6f, 6f); val b = point(13f, 3f); val c = point(20f, 4f)
                    cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)
                    val d = point(20f, 12f); val e = point(16f, 18f); val f = point(7f, 17f)
                    cubicTo(d.x, d.y, e.x, e.y, f.x, f.y)
                }
                drawPath(feather, tint, style = stroke)
                variant(4f to 20f, 15f to 9f)
            }
            ReasoningLevel.MEDIUM -> {
                variant(3.5f to 9f, 12f to 4.4f, 20.5f to 9f, 12f to 13.6f, closed = true)
                variant(4f to 13.3f, 12f to 17.6f, 20f to 13.3f)
                variant(4f to 17.2f, 12f to 21f, 20f to 17.2f)
            }
            // High: a bolt; Ultra: a double chevron; Max: a faceted gem.
            ReasoningLevel.HIGH ->
                variant(13.4f to 2.8f, 5f to 13f, 11.2f to 13f, 10.4f to 21.2f,
                    19.4f to 10f, 13.3f to 10f, closed = true)
            ReasoningLevel.XHIGH -> {
                variant(4.5f to 12f, 12f to 5f, 19.5f to 12f)
                variant(4.5f to 18f, 12f to 11f, 19.5f to 18f)
            }
            ReasoningLevel.MAX -> {
                variant(6.5f to 5f, 17.5f to 5f, 21f to 10f, 12f to 20.5f,
                    3f to 10f, closed = true)
                variant(3f to 10f, 21f to 10f)
                variant(10f to 5f, 8.5f to 10f, 12f to 20.5f, 15.5f to 10f, 14f to 5f)
            }
        }
    }
}

// ── Codex Ultra cool energy palette (no yellow / amber / orange / gold) ─────
private val SurgeGlowBlue = Color(0xFF2B4CC2)       // solid low/mid fill
private val SurgeGlowPurple = Color(0xFFAC72FF)
private val SurgeOffColor = Color(0xFF8B93A7)
/** Title / badge tint at 最大 — matches real Codex Ultra accent. */
internal val CodexUltraAccent = Color(0xFFB06DFF)

/**
 * Cool palette from slate → solid blue → violet. Used by the energy bar and icons.
 */
internal fun reasoningLevelColor(level: ReasoningLevel): Color = when (level) {
    ReasoningLevel.OFF -> SurgeOffColor
    ReasoningLevel.AUTO -> Color(0xFF5865F2)
    ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH -> SurgeGlowBlue
    ReasoningLevel.XHIGH -> SurgeGlowPurple
    ReasoningLevel.MAX -> CodexUltraAccent
}

/** Immediate label updates avoid stacking outgoing words during rapid level changes. */
@Composable
internal fun ReasoningLevelWord(
    level: ReasoningLevel,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Text(
        text = level.label(),
        style = style,
        modifier = modifier,
        color = reasoningLevelColor(level),
        fontWeight = FontWeight.Bold,
    )
}


/**
 * A segmented control with a smoothly animated sliding pill indicator.
 */
@Composable
internal fun <T> SlidingSegmentedControl(
    items: List<T>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    indicatorColor: Color = MaterialTheme.colorScheme.surface,
    indicatorBrush: Brush? = null,
    shape: RoundedCornerShape = RoundedCornerShape(12.dp),
    indicatorShape: RoundedCornerShape = RoundedCornerShape(9.dp),
    contentPadding: Dp = 4.dp,
    label: @Composable (item: T, isSelected: Boolean) -> Unit,
) {
    val count = items.size.coerceAtLeast(1)
    val safeIndex = selectedIndex.coerceIn(0, count - 1)

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .padding(contentPadding),
    ) {
        val availableWidth = maxWidth
        val itemWidth = availableWidth / count
        val targetOffset = itemWidth * safeIndex
        val animatedOffset by animateDpAsState(
            targetValue = targetOffset,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "slidingIndicatorOffset",
        )

        // The sliding pill indicator
        Box(
            modifier = Modifier
                .offset(x = animatedOffset)
                .width(itemWidth)
                .fillMaxHeight()
                .clip(indicatorShape)
                .then(
                    if (indicatorBrush != null) Modifier.background(indicatorBrush)
                    else Modifier.background(indicatorColor)
                )
        )

        // Clickable item labels
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == safeIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (index != safeIndex) {
                                onSelectIndex(index)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    label(item, isSelected)
                }
            }
        }
    }
}

@Composable
internal fun CodexSpeedSelector(
    serviceTier: String?,
    onUpdate: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val speedOptions = listOf(
        stringResource(R.string.codex_speed_standard) to null,
        stringResource(R.string.codex_speed_fast) to "fast",
    )
    val selectedIndex = if (serviceTier == "fast") 1 else 0

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.codex_speed_title),
            style = MaterialTheme.typography.titleMedium,
        )
        SlidingSegmentedControl(
            items = speedOptions,
            selectedIndex = selectedIndex,
            onSelectIndex = { index -> onUpdate(speedOptions[index].second) },
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            indicatorColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            indicatorShape = RoundedCornerShape(9.dp),
            contentPadding = 4.dp,
        ) { item, isSelected ->
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "codexSpeedTextColor",
            )
            Text(
                text = item.first,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            text = stringResource(
                if (serviceTier == "fast") R.string.codex_speed_fast_hint
                else R.string.codex_speed_standard_hint,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ReasoningLevel.label(): String = when (this) {
    ReasoningLevel.OFF -> stringResource(R.string.reasoning_picker_level_off)
    ReasoningLevel.AUTO -> stringResource(R.string.reasoning_picker_level_auto)
    ReasoningLevel.LOW -> stringResource(R.string.reasoning_picker_level_low)
    ReasoningLevel.MEDIUM -> stringResource(R.string.reasoning_picker_level_medium)
    ReasoningLevel.HIGH -> stringResource(R.string.reasoning_picker_level_high)
    ReasoningLevel.XHIGH -> stringResource(R.string.reasoning_picker_level_xhigh)
    ReasoningLevel.MAX -> stringResource(R.string.reasoning_picker_level_max)
}

@Composable
@Preview(showBackground = true)
private fun ReasoningPickerPreview() {
    MaterialTheme {
        CompositionLocalProvider(LocalSettings provides Settings()) {
            var level by remember { mutableStateOf(ReasoningLevel.AUTO) }
            ReasoningPicker(
                reasoningLevel = level,
                onUpdateReasoningLevel = { level = it }
            )
        }
    }
}
