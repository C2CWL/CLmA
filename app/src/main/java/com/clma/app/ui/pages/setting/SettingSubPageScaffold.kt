package com.clma.app.ui.pages.setting

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.hooks.rememberAmoledDarkMode
import com.clma.app.ui.theme.SettingsChrome
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.utils.plus

// Kept for legacy callers outside the settings frame.
internal val SettingsPageBackgroundDark = Color.Black

/** Opaque blend: translucent white over black still looks white. */
internal fun blendOver(foreground: Color, background: Color, alpha: Float): Color {
    val a = alpha.coerceIn(0f, 1f)
    return Color(
        red = foreground.red * a + background.red * (1f - a),
        green = foreground.green * a + background.green * (1f - a),
        blue = foreground.blue * a + background.blue * (1f - a),
        alpha = 1f,
    )
}

@Composable
internal fun settingsPageContainerColor(): Color {
    val oled by rememberAmoledDarkMode()
    return SettingsDesign.page(dark = LocalDarkMode.current, oled = oled)
}

@Composable
internal fun settingsPrimaryTextColor(): Color = SettingsDesign.primary()

@Composable
internal fun settingsSecondaryTextColor(): Color = SettingsDesign.secondary()

@Composable
internal fun settingsIconTint(): Color = SettingsDesign.secondary()

@Composable
internal fun SettingsBackButton(modifier: Modifier = Modifier) {
    val nav = LocalNavController.current
    Box(
        modifier = modifier.size(48.dp).clip(CircleShape)
            .clickable(role = Role.Button) { nav.popBackStack() },
        contentAlignment = Alignment.Center,
    ) {
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
        Image(
            imageVector = HugeIcons.ArrowLeft01,
            modifier = Modifier.size(24.dp).scale(scaleX = direction, scaleY = 1f),
            contentDescription = stringResource(R.string.back),
            colorFilter = ColorFilter.tint(settingsPrimaryTextColor()),
        )
    }
}

/**
 * The frame every simple settings sub-page shares: compact title bar, back button and a lazy
 * column of grouped cards. The old large collapsing title ate vertical space; the compact bar
 * keeps the title visible on every nested page.
 */
@Composable
internal fun SettingSubPageScaffold(
    title: String,
    content: LazyListScope.() -> Unit,
) = SettingsChrome {
    val pageColor = settingsPageContainerColor()
    MiuixScaffold(
        topBar = {
            SettingsTopBar(
                title = { androidx.compose.material3.Text(title) },
                navigationIcon = { SettingsBackButton() },
            )
        },
        containerColor = pageColor,
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(horizontal = SettingsDesign.PageInset, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
            content = content,
        )
    }
}
