package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.css
import com.clma.app.R
import com.clma.app.ui.hooks.rememberAvatarShape
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.utils.computeAIIconByName
import com.clma.app.utils.computeModelIconPath
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cpu
import com.clma.app.utils.toCssHex

@Composable
private fun rememberAIIconRequest(path: String, fixedFill: Color? = null): ImageRequest {
    val contentColor = fixedFill ?: LocalContentColor.current
    val context = LocalContext.current
    return remember(path, contentColor, context) {
        ImageRequest.Builder(context)
            .data("file:///android_asset/icons/$path")
            .css(
                """
                svg {
                  fill: ${contentColor.toCssHex()};
                }
            """.trimIndent()
            )
            .build()
    }
}

@Composable
private fun AIIcon(
    path: String,
    name: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    Surface(
        modifier = modifier.size(24.dp),
        shape = rememberAvatarShape(loading),
        color = color,
    ) {
        AsyncImage(
            model = rememberAIIconRequest(path),
            contentDescription = name,
            modifier = Modifier.padding(4.dp)
        )
    }
}

@Composable
fun AutoAIIcon(
    name: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    val path = remember(name) { computeAIIconByName(name) } ?: run {
        TextAvatar(text = name, modifier = modifier, loading = loading, color = color)
        return
    }
    AIIcon(
        path = path,
        name = name,
        modifier = modifier,
        loading = loading,
        color = color,
    )
}

/** Model family first, provider brand only as fallback, a neutral chip for unknown routes. */
@Composable
internal fun ModelAIIcon(
    modelId: String,
    displayName: String,
    providerName: String?,
    modifier: Modifier = Modifier,
) {
    val path = remember(modelId, displayName, providerName) {
        computeModelIconPath(modelId, displayName, providerName)
    }
    if (path != null) {
        AIIcon(path, displayName, modifier = modifier, color = Color.Transparent)
    } else {
        Icon(
            imageVector = HugeIcons.Cpu,
            contentDescription = null,
            modifier = modifier.padding(3.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The same brand icon as [AutoAIIcon], but it fills whatever space it is given instead of being
 * pinned to 24dp. Used as an assistant's default avatar, where the icon has to fill the avatar
 * box the same way a picture would.
 */
@Composable
fun AutoAIIconFill(
    name: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
    iconPadding: Dp = 6.dp,
    fixedFill: Color? = null,
) {
    val path = remember(name) { computeAIIconByName(name) } ?: run {
        TextAvatar(text = name, modifier = modifier, loading = loading, color = color)
        return
    }
    Surface(
        modifier = modifier,
        shape = rememberAvatarShape(loading),
        color = color,
    ) {
        AsyncImage(
            model = rememberAIIconRequest(path, fixedFill),
            contentDescription = name,
            modifier = Modifier.padding(iconPadding),
        )
    }
}

@Preview
@Composable
private fun PreviewAutoAIIcon() {
    Column {
        AutoAIIcon("测试")
    }
}

@Composable
fun SiliconFlowPowerByIcon(modifier: Modifier = Modifier) {
    val darkMode = LocalDarkMode.current
    if (!darkMode) {
        AsyncImage(model = R.drawable.siliconflow_light, contentDescription = null, modifier = modifier)
    } else {
        AsyncImage(model = R.drawable.siliconflow_dark, contentDescription = null, modifier = modifier)
    }
}
