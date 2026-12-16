package com.clma.app.ui.theme

import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.clma.app.ui.pages.setting.SettingsPageBackgroundDark
import com.clma.app.ui.pages.setting.blendOver

/** Extra status colours (red, orange, green, blue, gray), each as a scale of 10 steps. */
data class ExtendColors(
    val red1: Color,
    val red2: Color,
    val red3: Color,
    val red4: Color,
    val red5: Color,
    val red6: Color,
    val red7: Color,
    val red8: Color,
    val red9: Color,
    val red10: Color,
    val orange1: Color,
    val orange2: Color,
    val orange3: Color,
    val orange4: Color,
    val orange5: Color,
    val orange6: Color,
    val orange7: Color,
    val orange8: Color,
    val orange9: Color,
    val orange10: Color,
    val green1: Color,
    val green2: Color,
    val green3: Color,
    val green4: Color,
    val green5: Color,
    val green6: Color,
    val green7: Color,
    val green8: Color,
    val green9: Color,
    val green10: Color,
    val blue1: Color,
    val blue2: Color,
    val blue3: Color,
    val blue4: Color,
    val blue5: Color,
    val blue6: Color,
    val blue7: Color,
    val blue8: Color,
    val blue9: Color,
    val blue10: Color,
    val gray1: Color,
    val gray2: Color,
    val gray3: Color,
    val gray4: Color,
    val gray5: Color,
    val gray6: Color,
    val gray7: Color,
    val gray8: Color,
    val gray9: Color,
    val gray10: Color,
)

private fun extendColorsOf(rgb: List<IntArray>): ExtendColors {
    require(rgb.size == 50) { "expected 50 colours, got " + rgb.size }
    val colors = rgb.map { (r, g, b) -> Color(r, g, b) }
    return ExtendColors(
        red1 = colors[0],
        red2 = colors[1],
        red3 = colors[2],
        red4 = colors[3],
        red5 = colors[4],
        red6 = colors[5],
        red7 = colors[6],
        red8 = colors[7],
        red9 = colors[8],
        red10 = colors[9],
        orange1 = colors[10],
        orange2 = colors[11],
        orange3 = colors[12],
        orange4 = colors[13],
        orange5 = colors[14],
        orange6 = colors[15],
        orange7 = colors[16],
        orange8 = colors[17],
        orange9 = colors[18],
        orange10 = colors[19],
        green1 = colors[20],
        green2 = colors[21],
        green3 = colors[22],
        green4 = colors[23],
        green5 = colors[24],
        green6 = colors[25],
        green7 = colors[26],
        green8 = colors[27],
        green9 = colors[28],
        green10 = colors[29],
        blue1 = colors[30],
        blue2 = colors[31],
        blue3 = colors[32],
        blue4 = colors[33],
        blue5 = colors[34],
        blue6 = colors[35],
        blue7 = colors[36],
        blue8 = colors[37],
        blue9 = colors[38],
        blue10 = colors[39],
        gray1 = colors[40],
        gray2 = colors[41],
        gray3 = colors[42],
        gray4 = colors[43],
        gray5 = colors[44],
        gray6 = colors[45],
        gray7 = colors[46],
        gray8 = colors[47],
        gray9 = colors[48],
        gray10 = colors[49],
    )
}

private val lightScale: List<IntArray> = listOf(
        // red
        intArrayOf(255, 236, 232), intArrayOf(253, 205, 197), intArrayOf(251, 172, 163), intArrayOf(249, 137, 129), intArrayOf(247, 101, 96),
        intArrayOf(245, 63, 63), intArrayOf(203, 39, 45), intArrayOf(161, 21, 30), intArrayOf(119, 8, 19), intArrayOf(77, 0, 10),
        // orange
        intArrayOf(255, 247, 232), intArrayOf(255, 228, 186), intArrayOf(255, 207, 139), intArrayOf(255, 182, 93), intArrayOf(255, 154, 46),
        intArrayOf(255, 125, 0), intArrayOf(210, 95, 0), intArrayOf(166, 69, 0), intArrayOf(121, 46, 0), intArrayOf(77, 27, 0),
        // green
        intArrayOf(232, 255, 234), intArrayOf(175, 240, 181), intArrayOf(123, 225, 136), intArrayOf(76, 210, 99), intArrayOf(35, 195, 67),
        intArrayOf(0, 180, 42), intArrayOf(0, 154, 41), intArrayOf(0, 128, 38), intArrayOf(0, 102, 34), intArrayOf(0, 77, 28),
        // blue
        intArrayOf(232, 247, 255), intArrayOf(195, 231, 254), intArrayOf(159, 212, 253), intArrayOf(123, 192, 252), intArrayOf(87, 169, 251),
        intArrayOf(52, 145, 250), intArrayOf(32, 108, 207), intArrayOf(17, 75, 163), intArrayOf(6, 48, 120), intArrayOf(0, 26, 77),
        // gray
        intArrayOf(247, 248, 250), intArrayOf(242, 243, 245), intArrayOf(229, 230, 235), intArrayOf(201, 205, 212), intArrayOf(169, 174, 184),
        intArrayOf(134, 144, 156), intArrayOf(107, 119, 133), intArrayOf(78, 89, 105), intArrayOf(39, 46, 59), intArrayOf(29, 33, 41),
)

private val darkScale: List<IntArray> = listOf(
        // red
        intArrayOf(77, 0, 10), intArrayOf(119, 6, 17), intArrayOf(161, 22, 31), intArrayOf(203, 46, 52), intArrayOf(245, 78, 78),
        intArrayOf(247, 105, 101), intArrayOf(249, 141, 134), intArrayOf(251, 176, 167), intArrayOf(253, 209, 202), intArrayOf(255, 240, 236),
        // orange
        intArrayOf(77, 27, 0), intArrayOf(121, 48, 4), intArrayOf(166, 75, 10), intArrayOf(210, 105, 19), intArrayOf(255, 141, 31),
        intArrayOf(255, 150, 38), intArrayOf(255, 179, 87), intArrayOf(255, 205, 135), intArrayOf(255, 227, 184), intArrayOf(255, 247, 232),
        // green
        intArrayOf(0, 77, 28), intArrayOf(4, 102, 37), intArrayOf(10, 128, 45), intArrayOf(18, 154, 55), intArrayOf(29, 180, 64),
        intArrayOf(39, 195, 70), intArrayOf(80, 210, 102), intArrayOf(126, 225, 139), intArrayOf(178, 240, 183), intArrayOf(235, 255, 236),
        // blue
        intArrayOf(0, 26, 77), intArrayOf(5, 47, 120), intArrayOf(19, 76, 163), intArrayOf(41, 113, 207), intArrayOf(70, 154, 250),
        intArrayOf(90, 170, 251), intArrayOf(125, 193, 252), intArrayOf(161, 213, 253), intArrayOf(198, 232, 254), intArrayOf(234, 248, 255),
        // gray
        intArrayOf(23, 23, 26), intArrayOf(46, 46, 48), intArrayOf(72, 72, 73), intArrayOf(95, 95, 96), intArrayOf(120, 120, 122),
        intArrayOf(146, 146, 147), intArrayOf(171, 171, 172), intArrayOf(197, 197, 197), intArrayOf(223, 223, 223), intArrayOf(246, 246, 246),
)

fun lightExtendColors(): ExtendColors = extendColorsOf(lightScale)

fun darkExtendColors(): ExtendColors = extendColorsOf(darkScale)

/** Colours shared by app bars, cards and list rows. */
object CustomColors {
    var black = false

    val topBarColors: TopAppBarColors
        @Composable get() = TopAppBarDefaults.topAppBarColors(
            containerColor = colorScheme.surfaceContainerLow,
            scrolledContainerColor = colorScheme.surfaceContainerLow,
        )

    val cardColors: CardColors
        @Composable get() = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainer)

    val cardColorsOnSurfaceContainer: CardColors
        @Composable get() = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainer)

    /**
     * Light mode: white rows. Dark mode (including AMOLED): rows keep surfaceContainer so they sit
     * slightly above the background, and text and icons are blended towards the dark page
     * background so they do not glare at low brightness.
     */
    val listItemColors: ListItemColors
        @Composable get() {
            if (!LocalDarkMode.current) {
                return ListItemDefaults.colors(containerColor = colorScheme.surfaceContainerLowest)
            }
            val pageBackground = SettingsPageBackgroundDark
            val onSurface = colorScheme.onSurface
            val onSurfaceVariant = colorScheme.onSurfaceVariant
            return ListItemDefaults.colors(
                containerColor = colorScheme.surfaceContainer,
                headlineColor = blendOver(onSurface, pageBackground, 0.68f),
                supportingColor = blendOver(onSurfaceVariant, pageBackground, 0.68f),
                leadingIconColor = blendOver(onSurface, pageBackground, 0.60f),
                trailingIconColor = blendOver(onSurfaceVariant, pageBackground, 0.48f),
                overlineColor = blendOver(onSurfaceVariant, pageBackground, 0.68f),
            )
        }
}
