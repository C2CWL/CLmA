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
import com.clma.app.reliability.ReleaseHistory
import com.clma.app.reliability.ReleaseHistoryRepository
import com.clma.app.reliability.ReleaseNote
import com.clma.app.reliability.displayReleaseHistory
import com.clma.app.reliability.isInstalledRelease
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.update.CHANGELOG_AUTO_PROMPT
import com.clma.app.ui.components.update.ChangelogBlock
import com.clma.app.ui.hooks.rememberSharedPreferenceBoolean
import com.clma.app.ui.theme.SettingsSwitch
import com.clma.app.ui.components.update.parseChangelog
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingReleaseHistoryPage() {
    val context = LocalContext.current
    val repo = remember(context.cacheDir) { ReleaseHistoryRepository(context.cacheDir) }
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf(ReleaseHistory()) }
    var busyPage by remember { mutableStateOf<Int?>(null) }
    var failedPage by remember { mutableStateOf<Int?>(null) }
    var ready by remember { mutableStateOf(false) }
    var bundledNotes by remember { mutableStateOf<List<ReleaseNote>>(emptyList()) }
    var autoPrompt by rememberSharedPreferenceBoolean(CHANGELOG_AUTO_PROMPT, defaultValue = true)
    val current = BuildConfig.VERSION_NAME
    val latestStable = history.latestStable
    val displayNotes = remember(bundledNotes, history.notes) { displayReleaseHistory(bundledNotes, history.notes) }

    suspend fun loadPage(page: Int) {
        if (busyPage != null) return
        busyPage = page
        failedPage = null
        try {
            val result = repo.fetchPage(page)
            history = history.withPage(page, result, System.currentTimeMillis())
            repo.writeCache(history)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failedPage = page
        } finally {
            busyPage = null
        }
    }

    LaunchedEffect(repo) {
        // Entering this route is entirely offline; this is the same asset catalog that ships
        // the automatic post-update dialog's notes. GitHub is only contacted on explicit taps.
        bundledNotes = withContext(Dispatchers.IO) {
            context.assets.list("changelog").orEmpty().mapNotNull { entry ->
                if (!entry.endsWith(".txt")) return@mapNotNull null
                val version = entry.removeSuffix(".txt")
                runCatching {
                    val body = context.assets.open("changelog/$entry").bufferedReader().use { it.readText() }
                    ReleaseNote(tag_name = "v$version", name = "CLmA $version", body = body)
                }.getOrNull()
            }
        }
        history = repo.readCache()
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
                    headlineContent = { Text(stringResource(R.string.release_history_latest)) },
                    supportingContent = {
                        Text(latestStable?.tag_name ?: stringResource(R.string.release_history_unknown))
                    },
                )
                item(
                    onClick = if (ready && busyPage == null) ({ scope.launch { loadPage(1) }; Unit }) else null,
                    headlineContent = {
                        Text(stringResource(if (!ready || busyPage == 1) R.string.release_history_loading else R.string.release_history_refresh))
                    },
                    supportingContent = {
                        val timestamp = history.lastRefresh
                        if (timestamp != null) {
                            Text(stringResource(
                                R.string.release_history_updated,
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp)),
                            ))
                        } else {
                            Text(stringResource(R.string.release_history_description))
                        }
                    },
                )
            }
        }
        failedPage?.let { failed ->
            item("load-error") {
                HistoryAction(
                    title = stringResource(R.string.release_history_retry),
                    detail = stringResource(if (displayNotes.isEmpty())
                        R.string.release_history_error else R.string.release_history_cached_error),
                    onClick = if (busyPage == null) ({ scope.launch { loadPage(failed) }; Unit }) else null,
                )
            }
        }
        itemsIndexed(displayNotes, key = { _, note -> "release-${note.tag_name.removePrefix("v")}" }) { index, note ->
            val date = note.published_at?.take(10)?.takeIf { it.isNotBlank() }
            val status = listOfNotNull(
                stringResource(R.string.release_history_installed).takeIf { isInstalledRelease(note.tag_name, current) },
                stringResource(R.string.release_history_prerelease).takeIf { note.prerelease },
                note.tag_name.takeIf { !note.name.isNullOrBlank() && !note.name.contains(note.tag_name, ignoreCase = true) },
                date,
            ).joinToString("  ·  ")
            ReleaseHistoryCard(
                title = note.name?.takeIf { it.isNotBlank() } ?: note.tag_name,
                status = status,
                rawNotes = note.body.orEmpty(),
                version = note.tag_name.removePrefix("v"),
                initiallyExpanded = index == 0,
            )
        }
        if (displayNotes.isEmpty() && ready && busyPage == null &&
            failedPage == null
        ) {
            item("empty") { HistoryAction(stringResource(R.string.release_history_empty)) }
        }
        val next = history.nextPage
        if (next != null && next > 1 && failedPage != next) {
            item("more") {
                HistoryAction(
                    title = stringResource(if (busyPage == next) R.string.release_history_loading else R.string.release_history_more),
                    onClick = if (busyPage == null) ({ scope.launch { loadPage(next) }; Unit }) else null,
                )
            }
        }
    }
}

@Composable
private fun HistoryAction(title: String, detail: String? = null, onClick: (() -> Unit)? = null) {
    CardGroup {
        item(
            onClick = onClick,
            headlineContent = { Text(title) },
            supportingContent = { if (detail != null) Text(detail) },
        )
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
