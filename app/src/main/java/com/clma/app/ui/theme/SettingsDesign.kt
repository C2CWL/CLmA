package com.clma.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Only settings destinations opt in, so every use of shared components in chat is unchanged. */
internal val LocalSettingsChrome = staticCompositionLocalOf { false }

@Composable
internal fun SettingsChrome(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSettingsChrome provides true, content = content)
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

    @Composable
    fun card(): Color = if (LocalDarkMode.current) DarkCard else LightCard

    @Composable
    fun primary(): Color = if (LocalDarkMode.current) DarkPrimary else LightPrimary

    @Composable
    fun secondary(): Color = if (LocalDarkMode.current) DarkSecondary else LightSecondary

    @Composable
    fun divider(): Color = if (LocalDarkMode.current) DarkDivider else LightDivider
}
