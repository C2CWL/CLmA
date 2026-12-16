package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Section header container: its text uses titleSmall in the secondary color. */
@Composable
fun StickyHeader(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val headerStyle = MaterialTheme.typography.titleSmall.copy(
        color = MaterialTheme.colorScheme.secondary,
    )
    Box(modifier = modifier) {
        ProvideTextStyle(value = headerStyle, content = content)
    }
}
