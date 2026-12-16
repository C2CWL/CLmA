package com.clma.app.ui.hooks

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.clma.app.ui.context.LocalSharedTransitionScope

/** Marks this element as the shared element [key] of the navigation shared-element transition. */
@Composable
fun Modifier.heroAnimation(
    key: Any,
): Modifier {
    val transitionScope = LocalSharedTransitionScope.current
    val navScope = LocalNavAnimatedContentScope.current
    return with(transitionScope) {
        this@heroAnimation.sharedElement(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = navScope,
        )
    }
}
