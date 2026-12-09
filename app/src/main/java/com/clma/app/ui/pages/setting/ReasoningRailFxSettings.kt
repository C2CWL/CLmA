package com.clma.app.ui.pages.setting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.provider.chatReasoningLevels
import com.clma.ai.provider.nearestSupportedReasoningLevel
import com.clma.ai.provider.reasoningMinimumIsNotOff
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.datastore.resolveChatModel
import com.clma.app.data.db.dao.ConversationModelReference
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.ui.hooks.readStringPreference
import org.koin.compose.koinInject
import kotlin.uuid.Uuid
import com.clma.app.data.datastore.ReasoningRailFx
import com.clma.app.data.datastore.ReasoningRailMotion
import com.clma.app.data.datastore.ReasoningRailPalette
import com.clma.app.data.datastore.ReasoningRailParticle
import com.clma.app.data.datastore.ReasoningRailTick
import com.clma.app.ui.components.ai.ReasoningStepRail
import com.clma.app.ui.components.ai.isPowerUltra
import com.clma.app.ui.components.ai.label
import com.clma.app.ui.components.ai.railShuffled
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.Select
import com.clma.app.ui.theme.CustomColors
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsSwitch as Switch

/** Preview the same supported stops as the last regular chat, or the default model. */
@Composable
internal fun ReasoningRailFxSettings(
    settings: Settings,
    fx: ReasoningRailFx,
    onChange: (ReasoningRailFx) -> Unit,
) {
    val context = LocalContext.current
    val repository = koinInject<ConversationRepository>()
    val recentId = remember(context) { context.readStringPreference("lastConversationId")?.toReasoningPreviewUuid() }
    val lookup by produceState<Pair<Boolean, ConversationModelReference?>>(
        initialValue = (recentId == null) to null,
        key1 = recentId,
        key2 = repository,
    ) {
        value = true to recentId?.let { repository.getConversationModelReference(it) }
    }
    val reference = lookup.second
    val model = settings.resolveChatModel(
        reference?.chatModelId?.toReasoningPreviewUuid(),
        reference?.assistantId?.toReasoningPreviewUuid(),
    )
    val provider = model?.findProvider(settings.providers)
    val levels = remember(provider, model) { chatReasoningLevels(provider, model) }
    val savedLevel = nearestSupportedReasoningLevel(model?.reasoningLevel ?: ReasoningLevel.AUTO, levels)
    var preview by remember(model?.id, levels, savedLevel) { mutableStateOf(savedLevel) }
    val index = levels.indexOf(preview).coerceAtLeast(0)
    val useMinimalLabel = reasoningMinimumIsNotOff(provider, model)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(SettingsDesign.CardShape).background(SettingsDesign.card())
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                stringResource(R.string.reasoning_rail_fx_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            if (lookup.first && levels.size > 1) {
                ReasoningStepRail(
                    levels = levels,
                    index = index,
                    title = stringResource(R.string.reasoning_rail_fx_title),
                    labelFor = {
                        val level = levels[it]
                        if (useMinimalLabel && level == ReasoningLevel.OFF) {
                            stringResource(R.string.reasoning_picker_level_minimal)
                        } else level.label()
                    },
                    onPreview = { preview = levels[it] },
                    onCommit = { preview = levels[it] },
                    intense = isPowerUltra(levels, preview),
                    fxOverride = fx,
                )
            } else if (lookup.first) {
                Text(
                    stringResource(R.string.reasoning_picker_no_levels),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        CardGroup(title = { Text(stringResource(R.string.reasoning_rail_fx_title)) }) {
            item(
                headlineContent = { Text(stringResource(R.string.reasoning_rail_fx_motion)) },
                trailingContent = {
                    RailSelect(ReasoningRailMotion.entries, fx.motion, { onChange(fx.copy(motion = it, shuffle = false)) }) {
                        when (it) {
                            ReasoningRailMotion.STARDUST -> R.string.reasoning_rail_motion_stardust
                            ReasoningRailMotion.THRUST -> R.string.reasoning_rail_motion_thrust
                            ReasoningRailMotion.FLUID -> R.string.reasoning_rail_motion_fluid
                            ReasoningRailMotion.DREAM -> R.string.reasoning_rail_motion_dream
                            ReasoningRailMotion.TECH -> R.string.reasoning_rail_motion_tech
                            ReasoningRailMotion.NONE -> R.string.reasoning_rail_motion_none
                        }
                    }
                },
            )
            item(
                headlineContent = { Text(stringResource(R.string.reasoning_rail_fx_particle)) },
                trailingContent = {
                    RailSelect(ReasoningRailParticle.entries, fx.particle, { onChange(fx.copy(particle = it, shuffle = false)) }) {
                        when (it) {
                            ReasoningRailParticle.DOT -> R.string.reasoning_rail_particle_dot
                            ReasoningRailParticle.STAR -> R.string.reasoning_rail_particle_star
                            ReasoningRailParticle.DIAMOND -> R.string.reasoning_rail_particle_diamond
                            ReasoningRailParticle.ROCKET_FLAME -> R.string.reasoning_rail_particle_rocket
                            ReasoningRailParticle.ION_ARROW -> R.string.reasoning_rail_particle_ion
                            ReasoningRailParticle.OVERDRIVE_WARP -> R.string.reasoning_rail_particle_warp
                        }
                    }
                },
            )
            item(
                headlineContent = { Text(stringResource(R.string.reasoning_rail_fx_palette)) },
                trailingContent = {
                    RailSelect(ReasoningRailPalette.entries, fx.palette, { onChange(fx.copy(palette = it, shuffle = false)) }) {
                        when (it) {
                            ReasoningRailPalette.NEBULA -> R.string.reasoning_rail_palette_nebula
                            ReasoningRailPalette.AURORA -> R.string.reasoning_rail_palette_aurora
                            ReasoningRailPalette.EMBER -> R.string.reasoning_rail_palette_ember
                            ReasoningRailPalette.SAKURA -> R.string.reasoning_rail_palette_sakura
                            ReasoningRailPalette.MOONLIGHT -> R.string.reasoning_rail_palette_moonlight
                            ReasoningRailPalette.THEME -> R.string.reasoning_rail_palette_theme
                        }
                    }
                },
            )
            item(
                headlineContent = { Text(stringResource(R.string.reasoning_rail_fx_tick)) },
                trailingContent = {
                    RailSelect(ReasoningRailTick.entries, fx.tick, { onChange(fx.copy(tick = it)) }) {
                        when (it) {
                            ReasoningRailTick.LINES -> R.string.reasoning_rail_tick_lines
                            ReasoningRailTick.GROOVE -> R.string.reasoning_rail_tick_groove
                            ReasoningRailTick.SEGMENTS -> R.string.reasoning_rail_tick_segments
                            ReasoningRailTick.DIAMOND -> R.string.reasoning_rail_tick_diamond
                            ReasoningRailTick.NONE -> R.string.reasoning_rail_tick_none
                        }
                    }
                },
            )
            item(
                headlineContent = { Text(stringResource(R.string.reasoning_rail_fx_shuffle)) },
                supportingContent = { Text(stringResource(R.string.reasoning_rail_fx_shuffle_desc)) },
                trailingContent = {
                    Switch(checked = fx.shuffle, onCheckedChange = { onChange(fx.copy(shuffle = it)) })
                },
            )
            item(
                onClick = { onChange(railShuffled().copy(shuffle = false, tick = fx.tick)) },
                headlineContent = { Text(stringResource(R.string.reasoning_rail_fx_randomize)) },
                trailingContent = {
                    TextButton(onClick = { onChange(railShuffled().copy(shuffle = false, tick = fx.tick)) }) {
                        Text(stringResource(R.string.reasoning_rail_fx_randomize))
                    }
                },
            )
        }
    }
}

@Composable
private fun <T> RailSelect(options: List<T>, selected: T, onSelect: (T) -> Unit, nameRes: (T) -> Int) {
    Select(
        options = options,
        selectedOption = selected,
        onOptionSelected = onSelect,
        optionToString = { stringResource(nameRes(it)) },
        containerColor = CustomColors.listItemColors.containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.width(150.dp),
    )
}

private fun String.toReasoningPreviewUuid(): Uuid? = runCatching { Uuid.parse(this) }.getOrNull()
