package com.clma.app.ui.components.nav

import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.pages.setting.SettingsBackButton
import com.clma.app.ui.theme.CustomColors
import com.clma.app.ui.theme.LocalSettingsChrome
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01

/**
 * Top bar back button. Inside the settings chrome it delegates to the settings style button;
 * otherwise it is a tonal icon button that pops the navigation back stack once.
 */
@Composable
fun BackButton(modifier: Modifier = Modifier) {
    val settingsChrome = LocalSettingsChrome.current
    if (settingsChrome) {
        SettingsBackButton(modifier)
    } else {
        val navController = LocalNavController.current
        FilledTonalIconButton(
            onClick = { navController.popBackStack() },
            modifier = modifier,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = CustomColors.listItemColors.containerColor,
            ),
        ) {
            Icon(
                imageVector = HugeIcons.ArrowLeft01,
                contentDescription = stringResource(R.string.back),
            )
        }
    }
}
