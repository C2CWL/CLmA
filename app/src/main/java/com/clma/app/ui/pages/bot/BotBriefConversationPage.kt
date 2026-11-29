package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.ui.components.miuix.MiuixPageScaffold
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.context.LocalNavController
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import org.koin.compose.koinInject
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotBriefConversationPage(botId: Uuid, conversationId: Uuid) {
    val nav = LocalNavController.current
    val repository: ConversationRepository = koinInject()
    val body by produceState<String?>(null, botId, conversationId) {
        value = repository.getConversationById(conversationId)
            ?.takeIf { it.assistantId == botId }
            ?.currentMessages?.firstOrNull()?.toText().orEmpty()
    }
    MiuixPageScaffold(
        title = stringResource(R.string.bot_brief_title),
        navigationIcon = {
            MiuixIconButton(onClick = { nav.popBackStack() }) {
                MiuixIcon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
            }
        },
    ) { padding ->
        val content = body
        when {
            content == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                MiuixCircularProgressIndicator()
            }
            content.isEmpty() -> MiuixText(
                stringResource(R.string.bot_brief_unavailable),
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            else -> MarkdownBlock(
                content = content,
                modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            )
        }
    }
}
