package com.clma.app.data.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Look of the thinking-depth slider in the floating card: how the light inside the filled track
 * moves ([motion]), what each particle looks like ([particle]), its colours ([palette]) and how
 * the stops ahead are marked on the grey part ([tick]). [shuffle] picks a fresh motion / particle /
 * palette combination every time the card opens; the tick style stays as chosen.
 *
 * Settings written before this field existed read back as the default stardust look.
 */
@Serializable
data class ReasoningRailFx(
    val motion: ReasoningRailMotion = ReasoningRailMotion.STARDUST,
    val particle: ReasoningRailParticle = ReasoningRailParticle.STAR,
    val palette: ReasoningRailPalette = ReasoningRailPalette.NEBULA,
    val shuffle: Boolean = false,
    /** Stop marks on the uncovered (grey) part of the track. The lit part never shows marks. */
    val tick: ReasoningRailTick = ReasoningRailTick.LINES,
)

/** How particles travel inside the lit part of the track. */
@Serializable
enum class ReasoningRailMotion {
    /** 星尘：slow drift toward the thumb with twinkle. */
    @SerialName("stardust") STARDUST,
    /** 推进：particles are blown backwards out of the thumb like an exhaust. */
    @SerialName("thrust") THRUST,
    /** 流体：particles ride two rolling waves; a glossy highlight slides across. */
    @SerialName("fluid") FLUID,
    /** 幻境：soft orbs rise and sway; an aurora glow breathes behind them. */
    @SerialName("dream") DREAM,
    /** 科技：particles move on lanes, a scan line sweeps and stops tick. */
    @SerialName("tech") TECH,
    /** 静止：no particles, only the gradient. */
    @SerialName("none") NONE,
}

@Serializable
enum class ReasoningRailParticle {
    @SerialName("dot") DOT,
    @SerialName("star") STAR,
    @SerialName("diamond") DIAMOND,
    /** 火箭尾焰：hot head with a widening flame tail. */
    @SerialName("rocket_flame") ROCKET_FLAME,
    /** 离子飞箭：thin bright streak with a chevron head. */
    @SerialName("ion_arrow") ION_ARROW,
    /** 超载折跃：long stretched warp lines that lengthen with energy. */
    @SerialName("overdrive_warp") OVERDRIVE_WARP,
}

@Serializable
enum class ReasoningRailPalette {
    @SerialName("nebula") NEBULA,
    @SerialName("aurora") AURORA,
    @SerialName("ember") EMBER,
    @SerialName("sakura") SAKURA,
    @SerialName("moonlight") MOONLIGHT,
    @SerialName("theme") THEME,
}

/** How stops ahead of the thumb are marked on the grey part of the track. */
@Serializable
enum class ReasoningRailTick {
    /** A 细竖线 */
    @SerialName("lines") LINES,
    /** B 小凹槽 */
    @SerialName("groove") GROOVE,
    /** C 分段胶囊 */
    @SerialName("segments") SEGMENTS,
    /** D 极淡小菱形 */
    @SerialName("diamond") DIAMOND,
    /** 无 */
    @SerialName("none") NONE,
}
