package com.clma.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.clma.app.ui.hooks.rememberAmoledDarkMode
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Only settings destinations opt in, so every use of shared components in chat is unchanged. */
internal val LocalSettingsChrome = staticCompositionLocalOf { false }

@Composable
internal fun SettingsChrome(content: @Composable () -> Unit) {
    if (LocalSettingsChrome.current) {
        content()
        return
    }
    val dark = LocalDarkMode.current
    val oled by rememberAmoledDarkMode()
    val page = SettingsDesign.page(dark, oled)
    val card = SettingsDesign.card()
    val foreground = SettingsDesign.primary()
    val supporting = SettingsDesign.secondary()
    val divider = SettingsDesign.divider()
    val base = MaterialTheme.colorScheme
    val scheme = base.copy(
        background = page, onBackground = foreground,
        surface = card, onSurface = foreground, onSurfaceVariant = supporting,
        surfaceVariant = if (dark) Color(0xFF2C2C31) else Color(0xFFEBEDF1),
        surfaceContainerLowest = page, surfaceContainerLow = page,
        surfaceContainer = card, surfaceContainerHigh = card,
        surfaceContainerHighest = if (dark) Color(0xFF2C2C31) else Color(0xFFEBEDF1),
        outline = supporting, outlineVariant = divider,
    )
    CompositionLocalProvider(LocalSettingsChrome provides true) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(
                extraSmall = SettingsDesign.SearchShape,
                small = SettingsDesign.SearchShape,
                medium = SettingsDesign.SearchShape,
                large = SettingsDesign.CardShape,
                extraLarge = SettingsDesign.CardShape,
            ),
            content = content,
        )
    }
}

/** Shared settings chrome. Selecting another palette changes accents, not component geometry. */
internal object SettingsDesign {
    val LightPage = Color(0xFFF2F3F5)
    val DarkPage = Color(0xFF111113)
    val LightCard = Color(0xFFFFFFFF)
    val DarkCard = Color(0xFF1C1C1E)
    val DarkPrimary = Color(0xFFE9E9ED)
    val DarkSecondary = Color(0xFFACACB4)
    val LightPrimary = Color(0xFF17181C)
    val LightSecondary = Color(0xFF565961)
    val LightDivider = Color(0xFFE7E8EB)
    val DarkDivider = Color(0xFF36363B)

    val PageInset = 16.dp
    val GroupGap = 12.dp
    val RowInset = 16.dp
    val RowHeight = 52.dp
    val CardRadius = 20.dp
    val CardShape = RoundedCornerShape(CardRadius)
    val BadgeShape = RoundedCornerShape(9.dp)
    val SearchShape = RoundedCornerShape(14.dp)

    fun page(dark: Boolean, oled: Boolean): Color = when {
        !dark -> LightPage
        oled -> Color.Black
        else -> DarkPage
    }

    private val lightBadgeTints = listOf(
        Color(0xFF1762C1), Color(0xFF6851B5), Color(0xFF097859),
        Color(0xFF995000), Color(0xFFAD385E), Color(0xFF34657B),
    )
    private val darkBadgeTints = listOf(
        Color(0xFF79B4FF), Color(0xFFB9A9FF), Color(0xFF65D9B0),
        Color(0xFFF9B764), Color(0xFFF59BBB), Color(0xFF86C5DD),
    )

    @Composable
    fun badgeTint(index: Int): Color {
        val colors = if (LocalDarkMode.current) darkBadgeTints else lightBadgeTints
        return colors[index % colors.size]
    }

    @Composable
    fun card(): Color = if (LocalDarkMode.current) DarkCard else LightCard

    @Composable
    fun primary(): Color = if (LocalDarkMode.current) DarkPrimary else LightPrimary

    @Composable
    fun secondary(): Color = if (LocalDarkMode.current) DarkSecondary else LightSecondary

    @Composable
    fun divider(): Color = if (LocalDarkMode.current) DarkDivider else LightDivider
}
