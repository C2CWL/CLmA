package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clma.app.BuildConfig
import com.clma.app.R
import com.clma.app.reliability.BundledReleaseNote
import com.clma.app.reliability.OfficialReleaseVersionChecker
import com.clma.app.reliability.isOfficialVersionNewer
import com.clma.app.reliability.isInstalledRelease
import com.clma.app.reliability.sortedBundledReleaseNotes
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.update.CHANGELOG_AUTO_PROMPT
import com.clma.app.ui.components.update.ChangelogBlock
import com.clma.app.ui.hooks.rememberSharedPreferenceBoolean
import com.clma.app.ui.theme.SettingsSwitch
import com.clma.app.ui.components.update.parseChangelog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingReleaseHistoryPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var latestStable by rememberSaveable { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var checkFailed by rememberSaveable { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var bundledNotes by remember { mutableStateOf<List<BundledReleaseNote>>(emptyList()) }
    var autoPrompt by rememberSharedPreferenceBoolean(CHANGELOG_AUTO_PROMPT, defaultValue = true)
    val current = BuildConfig.VERSION_NAME

    suspend fun checkLatestVersion() {
        if (checking) return
        checking = true
        checkFailed = false
        try {
            latestStable = OfficialReleaseVersionChecker.checkLatestTag()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            checkFailed = true
        } finally {
            checking = false
        }
    }

    LaunchedEffect(context.assets) {
        // Entering this route is entirely offline; this is the same asset catalog that ships
        // the automatic post-update dialog's notes. The manual check only reads the latest tag.
        bundledNotes = withContext(Dispatchers.IO) {
            context.assets.list("changelog").orEmpty().mapNotNull { entry ->
                if (!entry.endsWith(".txt")) return@mapNotNull null
                val version = entry.removeSuffix(".txt")
                runCatching {
                    val body = context.assets.open("changelog/$entry").bufferedReader().use { it.readText() }
                    BundledReleaseNote(version, body)
                }.getOrNull()
            }.let(::sortedBundledReleaseNotes)
        }
        ready = true
    }

    SettingSubPageScaffold(title = stringResource(R.string.release_history_title)) {
        item("overview") {
            CardGroup {
                item(
                    headlineContent = { Text(stringResource(R.string.release_history_auto_prompt)) },
                    supportingContent = { Text(stringResource(R.string.release_history_auto_prompt_description)) },
                    trailingContent = { SettingsSwitch(checked = autoPrompt, onCheckedChange = { autoPrompt = it }) },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.release_history_installed)) },
                    supportingContent = { Text(current) },
                )
                item(
                    onClick = if (!checking) ({ scope.launch { checkLatestVersion() }; Unit }) else null,
                    headlineContent = {
                        Text(stringResource(if (checking) R.string.release_history_checking else R.string.release_history_check))
                    },
                    supportingContent = {
                        val latest = latestStable
                        if (checkFailed) Text(stringResource(R.string.release_history_check_error))
                        else if (latest != null) {
                            Text(stringResource(
                                if (isOfficialVersionNewer(latest, current)) R.string.release_history_available
                                else R.string.release_history_up_to_date,
                                latest,
                            ))
                        } else Text(stringResource(R.string.release_history_check_description))
                    },
                )
            }
        }
        itemsIndexed(bundledNotes, key = { _, note -> note.version }) { index, note ->
            ReleaseHistoryCard(
                title = "CLmA ${note.version}",
                status = if (isInstalledRelease(note.version, current)) stringResource(R.string.release_history_installed) else "",
                rawNotes = note.body,
                version = note.version,
                initiallyExpanded = index == 0,
            )
        }
        if (ready && bundledNotes.isEmpty()) {
            item("empty") {
                CardGroup {
                    item(headlineContent = { Text(stringResource(R.string.release_history_empty)) })
                }
            }
        }
    }
}

@Composable
private fun ReleaseHistoryCard(
    title: String,
    status: String,
    rawNotes: String,
    version: String,
    initiallyExpanded: Boolean,
) {
    var expandedOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val expanded = expandedOverride ?: initiallyExpanded
    CardGroup {
        item(
            headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
            supportingContent = { if (status.isNotBlank()) Text(status) },
            trailingContent = { Text(stringResource(if (expanded) R.string.release_history_collapse else R.string.release_history_expand)) },
            onClick = { expandedOverride = !expanded },
        )
        if (expanded) {
            item(headlineContent = {
                // Present public notes with the shipped changelog's native text blocks. No WebView,
                // remote images, link handlers, or executable HTML from release descriptions.
                val blocks = remember(rawNotes, version) { parseChangelog(rawNotes, currentVersion = version) }
                SelectionContainer {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (blocks.isEmpty()) Text(stringResource(R.string.release_history_no_notes))
                        for (block in blocks) when (block) {
                            is ChangelogBlock.Heading -> Text(block.text, fontWeight = FontWeight.SemiBold)
                            is ChangelogBlock.Bullet -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("•")
                                Text(block.text, modifier = Modifier.weight(1f))
                            }
                            is ChangelogBlock.Paragraph -> Text(block.text)
                        }
                    }
                }
            })
        }
    }
}
