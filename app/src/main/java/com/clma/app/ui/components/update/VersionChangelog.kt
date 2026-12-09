package com.clma.app.ui.components.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.clma.app.BuildConfig
import com.clma.app.R
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.hooks.readStringPreference
import com.clma.app.ui.hooks.rememberSharedPreferenceBoolean
import com.clma.app.ui.hooks.writeStringPreference
import com.clma.app.utils.openUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val CHANGELOG_AUTO_PROMPT = "changelog.autoPrompt"

internal fun shouldPromptChangelog(eligible: Boolean, enabled: Boolean, closed: Boolean, versionCode: String, dismissedVersion: String?): Boolean =
    eligible && enabled && !closed && shouldShowChangelog(versionCode, dismissedVersion)

internal const val CHANGELOG_DISMISSED_VERSION = "changelog.dismissedVersionCode"

internal fun shouldShowChangelog(versionCode: String, dismissedVersion: String?): Boolean =
    versionCode != dismissedVersion

/** Parsed presentation blocks, so raw Markdown markers never leak into the dialog. */
internal sealed interface ChangelogBlock {
    data class Heading(val text: String) : ChangelogBlock
    data class Bullet(val text: String) : ChangelogBlock
    data class Paragraph(val text: String) : ChangelogBlock
}

internal fun parseChangelog(raw: String, currentVersion: String? = null): List<ChangelogBlock> =
    raw.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { line ->
            when {
                line.startsWith("## ") -> {
                    val heading = line.removePrefix("## ").trim()
                    if (currentVersion != null && heading.equals("CLmA $currentVersion", ignoreCase = true) ||
                        currentVersion != null && heading.equals(currentVersion, ignoreCase = true)
                    ) {
                        null
                    } else {
                        ChangelogBlock.Heading(heading)
                    }
                }
                line.startsWith("- ") || line.startsWith("• ") ->
                    ChangelogBlock.Bullet(line.drop(1).trim())
                else -> ChangelogBlock.Paragraph(line)
            }
        }
        .toList()

/** One presentation per Activity session; only an explicit checked confirmation persists. */
@Composable
fun VersionChangelogPrompt(eligible: Boolean) {
    val context = LocalContext.current
    var closed by rememberSaveable { mutableStateOf(false) }
    val suppressed = remember { context.readStringPreference(CHANGELOG_DISMISSED_VERSION) }
    val autoPrompt by rememberSharedPreferenceBoolean(CHANGELOG_AUTO_PROMPT, defaultValue = true)
    if (shouldPromptChangelog(eligible, autoPrompt, closed, BuildConfig.VERSION_CODE.toString(), suppressed)) {
        VersionChangelogDialog(showSuppression = true) { suppress ->
            if (suppress) context.writeStringPreference(CHANGELOG_DISMISSED_VERSION, BuildConfig.VERSION_CODE.toString())
            closed = true
        }
    }
}

@Composable
fun VersionChangelogDialog(showSuppression: Boolean = false, onDismiss: (Boolean) -> Unit) {
    val context = LocalContext.current
    var suppress by rememberSaveable { mutableStateOf(false) }
    val fallback = stringResource(R.string.changelog_unavailable)
    var notes by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(fallback) {
        notes = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("changelog/${BuildConfig.VERSION_NAME}.txt")
                    .bufferedReader()
                    .use { it.readText() }
            }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: fallback
        }
    }
    val blocks = remember(notes) { notes?.let { parseChangelog(it, BuildConfig.VERSION_NAME) } }

    BasicAlertDialog(
        onDismissRequest = { onDismiss(false) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 680.dp),
            shape = RoundedCornerShape(28.dp),
            color = MiuixTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp)) {
                Text(
                    text = stringResource(R.string.changelog_title, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(18.dp))

                if (blocks == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (blocks.isEmpty()) {
                            Text(
                                text = fallback,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            blocks.forEachIndexed { index, block ->
                                when (block) {
                                    is ChangelogBlock.Heading -> Text(
                                        text = block.text,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = if (index == 0) 0.dp else 16.dp),
                                    )
                                    is ChangelogBlock.Bullet -> Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(end = 10.dp),
                                        )
                                        Text(
                                            text = block.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    is ChangelogBlock.Paragraph -> Text(
                                        text = block.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (showSuppression) {
                    Spacer(Modifier.height(18.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MiuixTheme.colorScheme.surfaceContainer,
                                RoundedCornerShape(16.dp),
                            )
                            .toggleable(
                                value = suppress,
                                role = Role.Checkbox,
                                onValueChange = { suppress = it },
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Checkbox(checked = suppress, onCheckedChange = null)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.changelog_suppress),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DialogSecondaryButton(
                        onClick = {
                            context.openUrl("https://github.com/C2CWL/CLmA/releases/tag/v${BuildConfig.VERSION_NAME}")
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.changelog_release_page))
                    }
                    DialogPrimaryButton(
                        onClick = { onDismiss(suppress) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.changelog_confirm))
                    }
                }
            }
        }
    }
}
