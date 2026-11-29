package com.clma.app.ui.components.miuix

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar as MiuixNavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem as MiuixNavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixPageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val background = MiuixTheme.colorScheme.background
    MiuixScaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = background,
        topBar = {
            MiuixTopAppBar(
                title = title,
                largeTitle = title,
                color = background,
                titleColor = MiuixTheme.colorScheme.onBackground,
                largeTitleColor = MiuixTheme.colorScheme.onBackground,
                navigationIcon = navigationIcon,
                actions = actions,
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        content = content,
    )
}

internal data class MiuixBottomBarItem(val label: String, val icon: ImageVector)

@Composable
internal fun MiuixBottomBar(
    items: List<MiuixBottomBarItem>,
    selectedIndex: Int,
    onItemClick: (Int) -> Unit,
) {
    MiuixNavigationBar {
        items.forEachIndexed { index, item ->
            MiuixNavigationBarItem(
                selected = index == selectedIndex,
                onClick = { onItemClick(index) },
                label = item.label,
                icon = item.icon,
            )
        }
    }
}
