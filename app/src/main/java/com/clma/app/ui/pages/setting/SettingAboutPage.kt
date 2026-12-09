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

@Composable
fun SettingAboutPage() {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val emojiOptions = remember {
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
    var showChangelog by remember { mutableStateOf(false) }
    if (showChangelog) {
        com.clma.app.ui.components.update.VersionChangelogDialog { showChangelog = false }
    }
    Scaffold(
        topBar = {
            SettingsTopBar(
                title = {
                    Text(stringResource(R.string.about_page_title))
                },
                navigationIcon = {
                    BackButton()
                },


            )
        },

        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        EmojiBurstHost(
            modifier = Modifier.fillMaxSize(),
            emojiOptions = emojiOptions,
            burstCount = 12
        ) { onBurst ->
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                val availableHeight = maxHeight
                val density = LocalDensity.current
                var detailsHeightPx by remember { mutableStateOf(0) }
                val footerHeight = if (detailsHeightPx == 0) {
                    168.dp
                } else {
                    (availableHeight - with(density) { detailsHeightPx.toDp() } - 32.dp)
                        .coerceAtLeast(168.dp)
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = availableHeight)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(
                        modifier = Modifier.onSizeChanged { detailsHeightPx = it.height },
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AboutHeroCard(
                            onCheckUpdates = { showChangelog = true },
                            onBurst = { onBurst(Offset.Zero) },
                        )

                        OfficialUpdateSettings()

                        CardGroup(
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            item(
                                modifier = Modifier.combinedClickable(
                                    onClick = { showChangelog = true },
                                    onLongClick = { navController.navigate(Screen.Debug) },
                                ),
                                leadingContent = { Icon(HugeIcons.Code, null) },
                                supportingContent = {
                                    Text(BuildConfig.VERSION_CODE.toString())
                                },
                                headlineContent = { Text(stringResource(R.string.about_page_build_number)) },
                            )
                            item(
                                onClick = { navController.navigate(Screen.SettingReleaseHistory) },
                                leadingContent = { Icon(HugeIcons.File02, null) },
                                headlineContent = { Text(stringResource(R.string.release_history_title)) },
                                supportingContent = { Text(stringResource(R.string.release_history_description)) },
                            )
                            item(
                                leadingContent = { Icon(HugeIcons.SmartPhone01, null) },
                                supportingContent = {
                                    Text("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} / Android ${android.os.Build.VERSION.RELEASE} / SDK ${android.os.Build.VERSION.SDK_INT}")
                                },
                                headlineContent = { Text(stringResource(R.string.about_page_system)) },
                            )
                        }

                        CardGroup(
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            item(
                                onClick = { context.openUrl("https://github.com/C2CWL/CLmA") },
                                leadingContent = { Icon(HugeIcons.Github, null) },
                                supportingContent = { Text("github.com/C2CWL/CLmA") },
                                headlineContent = { Text(stringResource(R.string.about_page_github)) },
                            )
                            item(
                                onClick = { context.openUrl("https://github.com/C2CWL/CLmA/blob/main/LICENSE") },
                                leadingContent = { Icon(HugeIcons.File02, null) },
                                supportingContent = { Text("AGPL-3.0") },
                                headlineContent = { Text(stringResource(R.string.about_page_license)) },
                            )
                        }
                    }
                    AboutEasterEgg(
                        modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = footerHeight),
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutEasterEgg(modifier: Modifier = Modifier) {
    var revealed by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val accent = if (revealed) colors.tertiary else colors.primary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(accent.copy(alpha = if (revealed) 0.10f else 0.05f))
            .clickable(role = Role.Button) { revealed = !revealed }
            .padding(horizontal = 24.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Canvas(modifier = Modifier.size(56.dp)) {
            val ring = if (revealed) 0.75f else 0.36f
            rotate(-27f) {
                drawOval(
                    color = accent.copy(alpha = ring),
                    topLeft = Offset(size.width * 0.10f, size.height * 0.30f),
                    size = Size(size.width * 0.80f, size.height * 0.40f),
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawCircle(accent, 2.dp.toPx(), Offset(size.width * 0.89f, size.height * 0.5f))
            }
            drawCircle(accent.copy(alpha = 0.14f), 11.dp.toPx(), center)
            drawCircle(accent, 4.dp.toPx(), center)
            if (revealed) {
                drawCircle(accent.copy(alpha = 0.66f), 1.5.dp.toPx(), Offset(size.width * 0.77f, size.height * 0.75f))
                drawCircle(accent.copy(alpha = 0.66f), 1.dp.toPx(), Offset(size.width * 0.23f, size.height * 0.25f))
            }
        }
        Text(
            text = stringResource(if (revealed) R.string.about_orbit_revealed else R.string.about_orbit_title),
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(if (revealed) R.string.about_orbit_message else R.string.about_orbit_hint),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * CurrentMusicX 关于页顶部那张圆角玻璃卡：应用名、版本号、检查更新叠在同一块上。
 * 那边的流动底色走 COUI RuntimeShader（Android 13+），这里用深色渐变近似，不引入整套库。
 * 点按整张卡仍触发彩蛋，检查更新单独打开更新说明。
 */
@Composable
private fun AboutHeroCard(
    onCheckUpdates: () -> Unit,
    onBurst: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val brush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF1A1C2C),
            Color(0xFF2B3A67),
            Color(0xFF4A3F6B),
        ),
        start = Offset.Zero,
        end = Offset(900f, 700f),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(220.dp)
            .clip(shape)
            .background(brush)
            .clickable(onClick = onBurst),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                color = Color.White,
                fontSize = 42.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = BuildConfig.VERSION_NAME,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.about_page_tagline),
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            TextButton(
                onClick = onCheckUpdates,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.about_page_version),
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
