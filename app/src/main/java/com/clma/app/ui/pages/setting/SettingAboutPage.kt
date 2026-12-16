package com.clma.app.ui.pages.setting

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.Github
import me.rerere.hugeicons.stroke.SmartPhone01
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clma.app.BuildConfig
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.easteregg.EmojiBurstHost
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.CustomColors
import com.clma.app.utils.openUrl
import android.os.Build
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.clma.app.ui.components.update.VersionChangelogDialog

@Composable
fun SettingAboutPage() {
    val context = LocalContext.current
    val nav = LocalNavController.current
    val symbols = remember {
        listOf(
            "🎉", "✨", "🌟", "💫", "🎊", "🥳", "🎈", "🎆", "🎇", "🧨",
            "🌈", "🧧", "🎁", "🍬", "🍭", "🍉", "🍓", "🍒", "🍍", "🥭",
            "🐱", "🐶", "🦊", "🐼", "🦁", "🐯", "🐵", "🦄",
            "❤️", "🧡", "💛", "💚", "💙", "💜",
            "🇨🇳", "🌏", "🌍", "🌎",
            "🤗", "🤩", "😆", "😺", "😸", "🤡",
            "💡", "🔥", "💥", "🚀", "⭐", "🌙"
        )
    }
    var changelog by remember { mutableStateOf(false) }
    val showVersions = { changelog = true }
    if (changelog) VersionChangelogDialog { changelog = false }

    Scaffold(
        containerColor = CustomColors.topBarColors.containerColor,
        topBar = {
            SettingsTopBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.about_page_title)) },
            )
        },
    ) { insets ->
        EmojiBurstHost(emojiOptions = symbols, burstCount = 12, modifier = Modifier.fillMaxSize()) { burst ->
            AboutContent(Modifier.fillMaxSize().padding(insets)) {
                VersionBanner(showVersions) { burst(Offset.Zero) }
                OfficialUpdateSettings()
                BuildInformation(
                    versions = showVersions,
                    debug = { nav.navigate(Screen.Debug) },
                    history = { nav.navigate(Screen.SettingReleaseHistory) },
                )
                ProjectLinks { context.openUrl(it) }
            }
        }
    }
}

@Composable
private fun AboutContent(modifier: Modifier, details: @Composable () -> Unit) {
    BoxWithConstraints(modifier) {
        val viewport = maxHeight
        val density = LocalDensity.current
        var measured by remember { mutableStateOf(0) }
        val minimum = 168.dp
        val remaining = when (measured) {
            0 -> minimum
            else -> maxOf(minimum, viewport - with(density) { measured.toDp() } - 32.dp)
        }
        val spacing = Arrangement.spacedBy(16.dp)
        Column(
            verticalArrangement = spacing,
            modifier = Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewport)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Column(
                verticalArrangement = spacing,
                modifier = Modifier.onSizeChanged { measured = it.height },
            ) { details() }
            Orbit(Modifier.padding(horizontal = 8.dp).heightIn(min = remaining))
        }
    }
}

@Composable
private fun VersionBanner(versions: () -> Unit, celebrate: () -> Unit) {
    val background = Brush.linearGradient(
        listOf(Color(0xFF1A1C2C), Color(0xFF2B3A67), Color(0xFF4A3F6B)),
        end = Offset(900f, 700f),
        start = Offset.Zero,
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(220.dp)
            .clip(RoundedCornerShape(24.dp)).background(background).clickable(onClick = celebrate),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        ) {
            Text(
                stringResource(R.string.app_name),
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                fontSize = 42.sp,
                color = Color.White,
            )
            Text(BuildConfig.VERSION_NAME, color = Color.White.copy(alpha = 0.92f),
                fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                stringResource(R.string.about_page_tagline),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
            )
            TextButton(onClick = versions, modifier = Modifier.padding(top = 4.dp)) {
                Text(stringResource(R.string.about_page_version), fontWeight = FontWeight.Medium, color = Color.White)
            }
        }
    }
}

@Composable
private fun BuildInformation(versions: () -> Unit, debug: () -> Unit, history: () -> Unit) {
    CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
        item(
            modifier = Modifier.combinedClickable(onLongClick = debug, onClick = versions),
            headlineContent = { Text(stringResource(R.string.about_page_build_number)) },
            leadingContent = { Icon(HugeIcons.Code, null) },
            supportingContent = { Text(BuildConfig.VERSION_CODE.toString()) },
        )
        item(
            onClick = history,
            headlineContent = { Text(stringResource(R.string.release_history_title)) },
            leadingContent = { Icon(HugeIcons.File02, null) },
            supportingContent = { Text(stringResource(R.string.release_history_description)) },
        )
        item(
            headlineContent = { Text(stringResource(R.string.about_page_system)) },
            leadingContent = { Icon(HugeIcons.SmartPhone01, null) },
            supportingContent = {
                val device = "${Build.MANUFACTURER} ${Build.MODEL}"
                Text("$device / Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}")
            },
        )
    }
}

@Composable
private fun ProjectLinks(open: (String) -> Unit) {
    CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
        item(
            headlineContent = { Text(stringResource(R.string.about_page_github)) },
            supportingContent = { Text("github.com/C2CWL/CLmA") },
            leadingContent = { Icon(HugeIcons.Github, null) },
            onClick = { open("https://github.com/C2CWL/CLmA") },
        )
        item(
            headlineContent = { Text(stringResource(R.string.about_page_license)) },
            supportingContent = { Text("AGPL-3.0") },
            leadingContent = { Icon(HugeIcons.File02, null) },
            onClick = { open("https://github.com/C2CWL/CLmA/blob/main/LICENSE") },
        )
    }
}

@Composable
private fun Orbit(modifier: Modifier) {
    var active by rememberSaveable { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    val ink = if (active) palette.tertiary else palette.primary
    val tint = ink.copy(alpha = if (active) 0.10f else 0.05f)
    val title = if (active) R.string.about_orbit_revealed else R.string.about_orbit_title
    val subtitle = if (active) R.string.about_orbit_message else R.string.about_orbit_hint
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(tint)
            .clickable(role = Role.Button) { active = !active }
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        Canvas(Modifier.size(56.dp)) { drawOrbit(ink, active) }
        Text(
            stringResource(title),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
        )
        Text(
            stringResource(subtitle),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant,
        )
    }
}

private fun DrawScope.drawOrbit(ink: Color, active: Boolean) {
    fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
    val path = ink.copy(alpha = if (active) 0.75f else 0.36f)
    rotate(-27f) {
        drawOval(
            path,
            topLeft = point(0.10f, 0.30f),
            size = Size(size.width * 0.80f, size.height * 0.40f),
            style = Stroke(width = 1.dp.toPx()),
        )
        drawCircle(ink, 2.dp.toPx(), point(0.89f, 0.5f))
    }
    drawCircle(ink.copy(alpha = 0.14f), 11.dp.toPx(), center)
    drawCircle(ink, 4.dp.toPx(), center)
    if (!active) return
    val star = ink.copy(alpha = 0.66f)
    drawCircle(star, 1.5.dp.toPx(), point(0.77f, 0.75f))
    drawCircle(star, 1.dp.toPx(), point(0.23f, 0.25f))
}
