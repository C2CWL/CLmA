package com.clma.app.data.datastore

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Packed ARGB values for the shared preview and overlay renderer. */
data class EdgeBarColors(val face: Int, val lip: Int, val rim: Int)

/** IDs and legacy serial names remain stable in settings and backups. */
@Serializable
enum class EdgeBarColor(val id: Int, private val light: EdgeBarColors, private val dark: EdgeBarColors) {
    @SerialName("DARK_GRAY")
    FOLLOW_THEME(1, colors(0xEE, 0xE9E1D6, 0xFCF6EC, 0xA39788), colors(0xEC, 0x292727, 0x4C4440, 0x93867D)),
    LIGHT_GRAY(2, colors(0xEE, 0xABB4C5, 0xDFE5EE, 0x657187), colors(0xEC, 0x536177, 0x8392A7, 0xAEB9CD)),
    BLACK(3, colors(0xF0, 0x21242C, 0x4B505D, 0x697080), colors(0xED, 0x111421, 0x30354B, 0x7D86A8)),
    WHITE(4, colors(0xF5, 0xFAFAFC, 0xFFFFFF, 0xAAAEBB), colors(0xEE, 0xB3BDD0, 0xE7EBF8, 0xF3F5FF)),
    BLUE(5, colors(0xEE, 0x2B62BE, 0x76B3F9, 0x25519B), colors(0xEE, 0x193A77, 0x547DBC, 0x82AEF5)),
    TEAL(6, colors(0xEE, 0x247D73, 0x7FC8BB, 0x226B63), colors(0xEE, 0x154F4A, 0x4A9288, 0x7BCCBA));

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
enum class EdgeBarStyle {
    @SerialName("capsule") CAPSULE,
    @SerialName("line") LINE,
    @SerialName("glass") GLASS,
    @SerialName("rectangle") RECTANGLE;

    internal val width: Float get() = if (this == LINE) 7f else 16f
    internal val corner: Float get() = when (this) {
        RECTANGLE -> 1.5f
        GLASS -> 4f
        CAPSULE, LINE -> 8f
    }
}
