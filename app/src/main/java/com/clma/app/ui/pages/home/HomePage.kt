package com.clma.app.ui.pages.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.ui.Greeting
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.utils.base64Encode
import com.clma.app.utils.navigateToChatPage
import com.composables.icons.lucide.ArrowUp
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.CodeXml
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.FolderOpen
import com.composables.icons.lucide.Lightbulb
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Menu
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Plus

const val HOME_AS_START_PAGE_PREF_KEY = "home_as_start_page_enabled"

private data class HomePrompt(
    val icon: ImageVector,
    val titleRes: Int,
    val subtitleRes: Int,
    val promptRes: Int,
)

/** A calm, standalone starting page.
 *  It never touches the existing chat layouts: cards and the composer simply open
 *  a fresh temporary chat with a prefill. */
@Composable
fun HomePage() {
    val navController = LocalNavController.current
    val keyboard = LocalSoftwareKeyboardController.current
    var draft by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    val prompts = listOf(
        HomePrompt(Lucide.FolderOpen, R.string.home_prompt_workspace_title,
            R.string.home_prompt_workspace_sub, R.string.home_prompt_workspace_text),
        HomePrompt(Lucide.CodeXml, R.string.home_prompt_script_title,
            R.string.home_prompt_script_sub, R.string.home_prompt_script_text),
        HomePrompt(Lucide.BookOpen, R.string.home_prompt_project_title,
            R.string.home_prompt_project_sub, R.string.home_prompt_project_text),
        HomePrompt(Lucide.Lightbulb, R.string.home_prompt_git_title,
            R.string.home_prompt_git_sub, R.string.home_prompt_git_text),
    )

    fun newChat() {
        navigateToChatPage(navigator = navController, isTemporary = true)
    }

    fun start(text: String) {
        if (text.isBlank()) return
        // Screen.Chat.text is base64-encoded by convention (see applyInitialChatInput).
        navigateToChatPage(navigator = navController, initText = text.trim().base64Encode(), isTemporary = true)
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        SettingsTopBar(
            title = { Text(stringResource(R.string.home_drawer_entry)) },
            navigationIcon = {
                IconButton(onClick = { navController.navigate(Screen.Setting) }) {
                    Icon(Lucide.Menu, contentDescription = stringResource(R.string.settings))
                }
            },
            actions = {
                IconButton(onClick = { newChat() }) {
                    Icon(Lucide.Plus, contentDescription = stringResource(R.string.home_new_chat))
                }
                IconButton(onClick = { navController.navigate(Screen.Assistant) }) {
                    Icon(Lucide.Bot, contentDescription = stringResource(R.string.home_assistant))
                }
            },
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = SettingsDesign.PageInset, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(SettingsDesign.GroupGap),
        ) {
            Greeting(
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = SettingsDesign.secondary(),
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = SettingsDesign.card(),
                shape = SettingsDesign.CardShape,
            ) {
                Column {
                    prompts.forEachIndexed { index, prompt ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 64.dp, end = SettingsDesign.RowInset),
                                color = SettingsDesign.divider(),
                            )
                        }
                        val promptText = stringResource(prompt.promptRes)
                        HomePromptRow(prompt, index, onClick = { start(promptText) })
                    }
                }
            }
        }

        // Bottom: floating composer
        Surface(
            shape = SettingsDesign.CardShape,
            color = SettingsDesign.card(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsDesign.PageInset, vertical = 12.dp)
                .heightIn(min = 60.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Lucide.Plus, contentDescription = null,
                    modifier = Modifier.padding(start = 16.dp).size(22.dp),
                    tint = SettingsDesign.secondary(),
                )
                TextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = {
                        Text(
                            stringResource(R.string.home_composer_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.weight(1f),
                )
                if (draft.isBlank()) {
                    Icon(
                        Lucide.Mic, contentDescription = null,
                        modifier = Modifier.padding(end = 18.dp).size(22.dp),
                        tint = SettingsDesign.secondary(),
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(40.dp)
                            .clickable {
                                start(draft)
                                draft = ""
                                keyboard?.hide()
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Lucide.ArrowUp, contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePromptRow(
    prompt: HomePrompt,
    index: Int,
    onClick: () -> Unit,
) {
    val tint = SettingsDesign.badgeTint(index)
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = SettingsDesign.RowHeight)
            .padding(horizontal = SettingsDesign.RowInset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = SettingsDesign.BadgeShape, color = tint.copy(alpha = 0.16f)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp)) {
                Icon(prompt.icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = tint)
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                stringResource(prompt.titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = SettingsDesign.primary(),
            )
            Text(
                stringResource(prompt.subtitleRes),
                style = MaterialTheme.typography.bodySmall,
                color = SettingsDesign.secondary(),
            )
        }
        Icon(
            Lucide.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = SettingsDesign.secondary(),
        )
    }
}
