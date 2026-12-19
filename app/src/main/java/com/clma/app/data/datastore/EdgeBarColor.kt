package com.clma.app.data.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Packed ARGB values for the shared preview and overlay renderer. */
data class EdgeBarColors(val face: Int, val lip: Int, val rim: Int)

/** IDs and legacy serial names remain stable in settings and backups. */
@Serializable
enum class EdgeBarColor(val id: Int, private val light: EdgeBarColors, private val dark: EdgeBarColors) {
    @SerialName("DARK_GRAY")
    FOLLOW_THEME(1, colors(0xF2, 0xEFF1F6, 0xF9FBFF, 0x788398), colors(0xF2, 0x272B36, 0x393F4F, 0x8993AB)),
    LIGHT_GRAY(2, colors(0xF2, 0xB8C1CE, 0xD0D7E1, 0x667389), colors(0xF2, 0x69758A, 0x8390A5, 0xBCC8DB)),
    BLACK(3, colors(0xF2, 0x212331, 0x323545, 0x626678), colors(0xF2, 0x10121A, 0x232635, 0x757D96)),
    WHITE(4, colors(0xF2, 0xFAFBFF, 0xFFFFFF, 0x929BAD), colors(0xF2, 0xE2E7EF, 0xF5F8FF, 0xA1ADC4)),
    BLUE(5, colors(0xF2, 0x4468B2, 0x6486CB, 0x304F92), colors(0xF2, 0x4765A1, 0x6789CC, 0xA2BDF7)),
    TEAL(6, colors(0xF2, 0x237C79, 0x409892, 0x165F5D), colors(0xF2, 0x286966, 0x418982, 0x91D4CA)),
    IRIS(7, colors(0xF2, 0x7962B0, 0x9983CB, 0x59438F), colors(0xF2, 0x67558F, 0x927ABD, 0xCCBAFF)),
    ROSE(8, colors(0xF2, 0xBA627F, 0xD58499, 0x91415F), colors(0xF2, 0x954E68, 0xBC718D, 0xF6B2CA)),
    APRICOT(9, colors(0xF2, 0xD38250, 0xEDA373, 0xA05832), colors(0xF2, 0xAF643F, 0xD58A5E, 0xFFC69B)),
    SAGE(10, colors(0xF2, 0x70885E, 0x91A67C, 0x516941), colors(0xF2, 0x536A4A, 0x788F65, 0xBED7A5));

    fun colors(dark: Boolean): EdgeBarColors = if (dark) this.dark else light

    fun argb(dark: Boolean): Int = colors(dark).face

    companion object {
        val DEFAULT = FOLLOW_THEME
        fun fromId(id: Int?): EdgeBarColor = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

private fun colors(alpha: Int, face: Int, lip: Int, rim: Int): EdgeBarColors =
    EdgeBarColors((alpha shl 24) or face, (alpha shl 24) or lip, 0xB0000000.toInt() or rim)

@Serializable
enum class EdgeBarStyle(internal val width: Float, internal val length: Float, internal val corner: Float) {
    @SerialName("capsule") CAPSULE(16f, 64f, 8f),
    @SerialName("line") LINE(7f, 64f, 3.5f),
    @SerialName("glass") GLASS(16f, 64f, 4f),
    @SerialName("rectangle") RECTANGLE(16f, 64f, 1.5f),
    @SerialName("dot") DOT(20f, 20f, 10f),
    @SerialName("grip") GRIP(18f, 42f, 7f),
    @SerialName("beads") BEADS(10f, 38f, 5f),
    @SerialName("wave") WAVE(18f, 40f, 9f),
    @SerialName("avatar") AVATAR(32f, 32f, 16f),
    @SerialName("tile") TILE(32f, 32f, 9f),
    @SerialName("sticker") STICKER(32f, 32f, 0f),
    @SerialName("island") ISLAND(22f, 52f, 11f);

    val usesPhoto: Boolean get() = this == AVATAR || this == TILE || this == STICKER
    fun thickness(size: Int): Float = if (usesPhoto) size.coerceIn(24, 64).toFloat() else width
}
