package com.clma.app.ui.pages.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.provider.ProviderManager
import com.clma.ai.provider.ProviderSetting
import com.clma.app.R
import com.clma.app.data.chatgptplan.ChatGptPlanSession
import com.clma.app.data.chatgptplan.PlanFailure
import com.clma.app.data.chatgptplan.PlanProblem
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.theme.SettingsSwitch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun ChatGptPlanConfigure(
    provider: ProviderSetting.Codex,
    onEdit: (ProviderSetting.Codex) -> Unit,
) {
    val session = koinInject<ChatGptPlanSession>()
    val manager = koinInject<ProviderManager>()
    val state by session.status.collectAsStateWithLifecycle()
    val latestProvider by rememberUpdatedState(provider)
    val save by rememberUpdatedState(onEdit)
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var listProblem by remember { mutableStateOf<PlanProblem?>(null) }

    suspend fun refreshCatalog() {
        if (loading) return
        loading = true
        listProblem = null
        val activeAtStart = state.activeId
        try {
            val current = latestProvider
            val listed = manager.getProviderByType(current).listModels(current)
            if (session.status.value.activeId == activeAtStart) {
                // Keep ids for existing selectable models, but use only the official account's
                // current catalog/capabilities. Do not reintroduce legacy tool/image flags.
                val oldIds = latestProvider.models.associate { it.modelId to it.id }
                save(latestProvider.copy(models = listed.map { oldIds[it.modelId]?.let { id -> it.copy(id = id) } ?: it }))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlanFailure) {
            listProblem = e.reason
        } catch (_: Exception) {
            listProblem = PlanProblem.NETWORK
        } finally {
            loading = false
        }
    }

    LaunchedEffect(session) { session.load() }
    LaunchedEffect(state.activeId, state.revision) {
        if (state.activeId != null) refreshCatalog()
    }
    val connected = state.activeId != null && state.accounts.any { it.id == state.activeId && it.connected }
    val busy = state.signingIn || state.disconnecting

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CardGroup {
            item(supportingContent = { Text(stringResource(R.string.chatgpt_plan_description)) }) {
                Text(stringResource(R.string.chatgpt_plan_title))
            }
            item(trailingContent = {
                SettingsSwitch(
                    checked = provider.enabled && connected,
                    onCheckedChange = { onEdit(provider.copy(enabled = it)) },
                    enabled = connected && !busy,
                )
            }) { Text(stringResource(R.string.chatgpt_plan_enable)) }
            item(
                onClick = if (state.signingIn) ({ session.cancel() }) else if (!busy) ({ session.connect() }) else null,
                supportingContent = if (state.signingIn) ({ Text(stringResource(R.string.chatgpt_plan_waiting)) }) else null,
            ) {
                Text(stringResource(if (state.signingIn) R.string.chatgpt_plan_cancel else R.string.chatgpt_plan_continue))
            }
            item(
                onClick = if (connected && !loading && !busy) ({ scope.launch { refreshCatalog() } }) else null,
                supportingContent = {
                    Text(if (loading) stringResource(R.string.chatgpt_plan_loading)
                    else stringResource(R.string.chatgpt_plan_model_count, provider.models.size))
                },
            ) { Text(stringResource(R.string.chatgpt_plan_models)) }
            item(onClick = { runCatching { uriHandler.openUri("https://chatgpt.com/settings/usage") } }) {
                Text(stringResource(R.string.chatgpt_plan_usage))
            }
        }
        if (state.accounts.isNotEmpty()) {
            CardGroup {
                state.accounts.forEach { account ->
                    val active = account.id == state.activeId && account.connected
                    item(
                        onClick = if (!busy && !active) ({ session.connect(account.id) }) else null,
                        supportingContent = {
                            Text(stringResource(
                                if (active) R.string.chatgpt_plan_active else R.string.chatgpt_plan_reconnect,
                            ))
                        },
                    ) { Text(account.label) }
                    if (account.connected) {
                        item(onClick = if (!busy) ({
                            if (active && provider.enabled) onEdit(provider.copy(enabled = false))
                            session.disconnect(account.id)
                        }) else null) { Text(stringResource(R.string.chatgpt_plan_sign_out, account.label)) }
                    }
                }
            }
        }
        (state.problem ?: listProblem)?.let { reason ->
            CardGroup {
                item {
                    Text(stringResource(when (reason) {
                        PlanProblem.CANCELLED -> R.string.chatgpt_plan_cancelled
                        PlanProblem.TIMED_OUT -> R.string.chatgpt_plan_timeout
                        PlanProblem.DENIED, PlanProblem.NOT_GRANTED -> R.string.chatgpt_plan_denied
                        PlanProblem.RECONNECT -> R.string.chatgpt_plan_reconnect
                        PlanProblem.RATE_LIMITED -> R.string.chatgpt_plan_limit
                        PlanProblem.NETWORK -> R.string.chatgpt_plan_network
                        PlanProblem.STORAGE -> R.string.chatgpt_plan_storage
                        PlanProblem.INVALID -> R.string.chatgpt_plan_invalid
                        PlanProblem.REVOKE_UNCONFIRMED -> R.string.chatgpt_plan_remote_revoke
                    }))
                }
            }
        }
    }
}
