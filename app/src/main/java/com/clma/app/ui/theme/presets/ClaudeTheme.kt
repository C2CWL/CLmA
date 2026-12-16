package com.clma.app.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.theme.PresetTheme

/**
 * Claude 暖调：羊皮纸米白底（#FAF8F5）、暖近黑深色底（#1F1E1D），珊瑚/陶土橙作强调色，暖灰文字。
 * 取自 Claude 界面观感的近似配色，并非官方色板。浅色主色用 #BC5A38（白字对比度 ≥ 4.5:1），
 * 更亮的品牌珊瑚 #D97757 留给发送键等图形元素（见启动页资源）。
 */
val ClaudeThemePreset by lazy {
    PresetTheme(
        id = "claude",
        name = {
            Text(stringResource(id = R.string.theme_name_claude))
        },
        standardLight = lightPresetScheme(lightColors),
        standardDark = darkPresetScheme(darkColors),
    )
}

private val lightColors = longArrayOf(
    0xFFBC5A38, 0xFFFFFFFF, 0xFFF5E2D6, 0xFF7A3420, 0xFF7A7066,
    0xFFFFFFFF, 0xFFECE7DF, 0xFF2E2A26, 0xFF9A6C3E, 0xFFFFFFFF,
    0xFFEFE0C8, 0xFF4F3A1E, 0xFFB3261E, 0xFFFFFFFF, 0xFFF9DEDC,
    0xFF601410, 0xFFFAF8F5, 0xFF2E2A26, 0xFFFAF8F5, 0xFF2E2A26,
    0xFFECE7DF, 0xFF6F665C, 0xFFA89E92, 0xFFD6CEC2, 0xFF000000,
    0xFF34302C, 0xFFF5F1EB, 0xFFF0A88C, 0xFFE6E1D8, 0xFFFFFFFF,
    0xFFFFFFFF, 0xFFF6F3EE, 0xFFF2EFE9, 0xFFECE7DF, 0xFFE6E1D8,
)

private val darkColors = longArrayOf(
    0xFFE08A6D, 0xFF3A170A, 0xFF7A3A24, 0xFFFFDBCD, 0xFFC9C0B4,
    0xFF36312B, 0xFF3A3631, 0xFFECE7DF, 0xFFE0BE8C, 0xFF422C0C,
    0xFF5C4525, 0xFFFFDDB0, 0xFFF2B8B5, 0xFF601410, 0xFF8C1D18,
    0xFFF9DEDC, 0xFF1F1E1D, 0xFFECE8E1, 0xFF1F1E1D, 0xFFECE8E1,
    0xFF3A3631, 0xFFB8AFA4, 0xFF8A8279, 0xFF45413B, 0xFF000000,
    0xFFECE8E1, 0xFF34302C, 0xFFBC5A38, 0xFF1F1E1D, 0xFF44423E,
    0xFF171614, 0xFF242321, 0xFF2A2927, 0xFF33312E, 0xFF3D3A36,
)
