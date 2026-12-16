package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.files.SkillManager
import com.clma.app.data.files.SkillMetadata
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.ui.components.ai.ExtensionEmptyState
import com.clma.app.ui.components.ai.LorebooksContent
import com.clma.app.ui.components.ai.ModeInjectionsContent
import com.clma.app.ui.components.ai.QuickMessagesContent
import com.clma.app.ui.components.ai.SkillsContent
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.SettingsScrollingTab
import com.clma.app.ui.theme.SettingsScrollingTabs
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TAB_LABELS = listOf(
    R.string.extension_selector_tab_quick_messages,
    R.string.extension_selector_tab_mode_injections,
    R.string.extension_selector_tab_lorebooks,
    R.string.extension_selector_tab_skills,
)

private fun <T> Set<T>.toggled(item: T, on: Boolean): Set<T> = if (on) this + item else this - item

/**
 * Tabs for choosing quick messages, mode injections, lorebooks and skills for [assistant].
 * When the assistant allows per-conversation prompt injection and a conversation is given,
 * mode injections and lorebooks are read from and written to the conversation instead.
 */
@Composable
fun ExtensionSelector(
    modifier: Modifier = Modifier,
    assistant: Assistant,
    settings: Settings,
    onUpdate: (Assistant) -> Unit,
    conversation: Conversation? = null,
    onUpdateConversation: ((Conversation) -> Unit)? = null,
    onNavigateToQuickMessages: () -> Unit = {},
    onNavigateToPrompts: () -> Unit = {},
    onNavigateToSkills: () -> Unit = {},
) {
    val skillManager = koinInject<SkillManager>()
    var skills by remember { mutableStateOf<List<SkillMetadata>>(emptyList()) }
    LaunchedEffect(Unit) {
        // 打开扩展面板时清理运行时被删除的技能（残留的 enabledSkills 引用），
        // prune 顺带返回现存技能列表，避免重复读盘
        skills = skillManager.pruneOrphanedEnabledSkills()
    }

    val perConversation =
        assistant.allowConversationPromptInjection && conversation != null && onUpdateConversation != null
    val modeIds = if (perConversation) conversation!!.modeInjectionIds else assistant.modeInjectionIds
    val lorebookIds = if (perConversation) conversation!!.lorebookIds else assistant.lorebookIds

    fun saveModeIds(ids: Set<kotlin.uuid.Uuid>) {
        if (perConversation) onUpdateConversation!!(conversation!!.copy(modeInjectionIds = ids))
        else onUpdate(assistant.copy(modeInjectionIds = ids))
    }
    fun saveLorebookIds(ids: Set<kotlin.uuid.Uuid>) {
        if (perConversation) onUpdateConversation!!(conversation!!.copy(lorebookIds = ids))
        else onUpdate(assistant.copy(lorebookIds = ids))
    }

    val pagerState = rememberPagerState { TAB_LABELS.size }
    val scope = rememberCoroutineScope()

    Column(modifier = modifier) {
        SettingsScrollingTabs {
            TAB_LABELS.forEachIndexed { index, labelRes ->
                val selected = pagerState.currentPage == index
                SettingsScrollingTab(
                    selected = selected,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                    text = {
                        BasicText(
                            text = stringResource(labelRes),
                            style = MiuixTheme.textStyles.body2.copy(
                                color = if (selected) MiuixTheme.colorScheme.primary else SettingsDesign.secondary(),
                            ),
                        )
                    },
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            when (page) {
                0 -> if (settings.quickMessages.isEmpty()) {
                    ExtensionEmptyState(
                        message = stringResource(R.string.extension_selector_quick_messages_empty),
                        buttonText = stringResource(R.string.extension_selector_go_to_extensions),
                        onAction = onNavigateToQuickMessages,
                    )
                } else {
                    QuickMessagesContent(
                        quickMessages = settings.quickMessages,
                        selectedIds = assistant.quickMessageIds,
                        onToggle = { id, checked ->
                            onUpdate(assistant.copy(quickMessageIds = assistant.quickMessageIds.toggled(id, checked)))
                        },
                        onManage = onNavigateToQuickMessages,
                    )
                }

                1 -> if (settings.modeInjections.isEmpty()) {
                    ExtensionEmptyState(
                        message = stringResource(R.string.extension_selector_mode_injections_empty),
                        buttonText = stringResource(R.string.extension_selector_go_to_extensions),
                        onAction = onNavigateToPrompts,
                    )
                } else {
                    ModeInjectionsContent(
                        modeInjections = settings.modeInjections,
                        selectedIds = modeIds,
                        onToggle = { id, checked -> saveModeIds(modeIds.toggled(id, checked)) },
                        onManage = onNavigateToPrompts,
                    )
                }

                2 -> if (settings.lorebooks.isEmpty()) {
                    ExtensionEmptyState(
                        message = stringResource(R.string.extension_selector_lorebooks_empty),
                        buttonText = stringResource(R.string.extension_selector_go_to_extensions),
                        onAction = onNavigateToPrompts,
                    )
                } else {
                    LorebooksContent(
                        lorebooks = settings.lorebooks,
                        selectedIds = lorebookIds,
                        onToggle = { id, checked -> saveLorebookIds(lorebookIds.toggled(id, checked)) },
                        onManage = onNavigateToPrompts,
                    )
                }

                3 -> if (skills.isEmpty()) {
                    ExtensionEmptyState(
                        message = stringResource(R.string.extension_selector_skills_empty),
                        buttonText = stringResource(R.string.extension_selector_go_to_skills),
                        onAction = onNavigateToSkills,
                    )
                } else {
                    SkillsContent(
                        skills = skills,
                        enabledSkills = assistant.enabledSkills,
                        onToggle = { name, checked ->
                            onUpdate(assistant.copy(enabledSkills = assistant.enabledSkills.toggled(name, checked)))
                        },
                        onManage = onNavigateToSkills,
                    )
                }
            }
        }
    }
}
