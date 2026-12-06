package com.clma.app.ui.pages.setting.components

import android.content.ClipData
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dokar.sonner.ToastType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderManager
import com.clma.ai.provider.ProviderSetting
import com.clma.app.R
import com.clma.app.data.grok.GrokAccount
import com.clma.app.data.grok.GrokAccountRepository
import com.clma.app.data.grok.GrokOAuthManager
import com.clma.app.data.grok.GrokOAuthStatus
import com.clma.app.data.grok.GrokFailure
import com.clma.app.data.grok.GrokFailureKind
import com.clma.app.data.grok.GrokStage
import com.clma.app.data.grok.GrokTokenStatus
import com.clma.app.data.grok.GrokUsageWindow
import com.clma.app.ui.context.LocalToaster
import org.koin.compose.koinInject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// Navigation 3 scopes this ViewModel to the provider details entry. Opening a browser or
// recreating the Activity keeps the entry alive; popping the entry actually ends the login.
private class GrokLoginEntry(private val manager: GrokOAuthManager) : ViewModel() {
    fun begin() = manager.startLogin(this)
    fun continueInBrowser() = manager.continueLogin(this)
    fun cancel() = manager.cancel(this, showStatus = true)
    override fun onCleared() = manager.cancel(this)
}

@Composable
fun GrokProviderConfigure(
    provider: ProviderSetting.Grok,
    onEdit: (ProviderSetting.Grok) -> Unit,
) {
    val repository = koinInject<GrokAccountRepository>()
    val oauthManager = koinInject<GrokOAuthManager>()
    val providerManager = koinInject<ProviderManager>()
    val login: GrokLoginEntry = viewModel { GrokLoginEntry(oauthManager) }
    val clipboard = LocalClipboard.current
    val accounts by repository.accounts.collectAsStateWithLifecycle()
    val oauthStatus by oauthManager.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val loginInProgress = oauthStatus is GrokOAuthStatus.Starting ||
        oauthStatus is GrokOAuthStatus.AwaitingApproval
    val canEnable = accounts.any { it.enabled && it.tokenStatus != GrokTokenStatus.INVALID }

    LaunchedEffect(oauthStatus) {
        when (val status = oauthStatus) {
            is GrokOAuthStatus.Success -> {
                toaster.show(
                    context.getString(R.string.grok_oauth_success),
                    type = ToastType.Success,
                )
                try {
                    val models = providerManager.getProviderByType(provider).listModels(provider)
                    onEdit(provider.copy(models = mergeGrokModels(provider.models, models)))
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    toaster.show(
                        context.getString(grokFailureMessage(error, R.string.grok_models_failed_after_login)),
                        type = ToastType.Error,
                    )
                }
                oauthManager.consumeResult(status)
            }

            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = provider.name,
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.grok_provider_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!loginInProgress) {
            Button(
                onClick = login::begin,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.grok_sign_in))
            }
        }

        when (val status = oauthStatus) {
            GrokOAuthStatus.Starting -> {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(R.string.grok_oauth_requesting),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = login::cancel) {
                    Text(stringResource(R.string.cancel))
                }
            }

            is GrokOAuthStatus.AwaitingApproval -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.grok_oauth_pending),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.grok_enter_code_prompt),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = status.userCode,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        val codeLabel = stringResource(R.string.grok_oauth_copy_code)
                        TextButton(onClick = {
                            scope.launch {
                                val entry = ClipData.newPlainText(codeLabel, status.userCode)
                                entry.description.extras = PersistableBundle().apply {
                                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                                }
                                clipboard.setClipEntry(ClipEntry(entry))
                            }
                        }) {
                            Text(codeLabel)
                        }
                        if (status.browserUnavailable) {
                            Text(
                                text = stringResource(R.string.grok_oauth_browser_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                        }
                        OutlinedButton(onClick = login::continueInBrowser) {
                            Text(stringResource(R.string.grok_oauth_continue))
                        }
                        TextButton(onClick = login::cancel) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                }
            }

            GrokOAuthStatus.Cancelled -> Text(
                text = stringResource(R.string.grok_oauth_cancelled),
                style = MaterialTheme.typography.bodyMedium,
            )

            is GrokOAuthStatus.Error -> Text(
                text = stringResource(status.message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )

            else -> Unit
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.grok_enable),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = if (canEnable) {
                        stringResource(R.string.grok_round_robin_description)
                    } else {
                        stringResource(R.string.grok_sign_in_required)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = provider.enabled,
                onCheckedChange = { onEdit(provider.copy(enabled = it)) },
                enabled = provider.enabled || canEnable,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.grok_accounts_count, accounts.size),
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedButton(
                onClick = {
                    scope.launch {
                        try {
                            repository.refreshAll()
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            toaster.show(
                                context.getString(grokFailureMessage(error, R.string.grok_refresh_failed)),
                                type = ToastType.Error,
                            )
                        }
                    }
                },
                enabled = accounts.isNotEmpty(),
            ) {
                Text(stringResource(R.string.grok_check_status))
            }
        }

        if (accounts.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            ) {
                Text(
                    text = stringResource(R.string.grok_no_accounts),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            accounts.forEach { account ->
                GrokAccountCard(
                    account = account,
                    onEnabledChange = { enabled ->
                        scope.launch { repository.setEnabled(account.id, enabled) }
                    },
                    onRefresh = {
                        scope.launch {
                            try {
                                repository.refreshAccount(account.id)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (error: Exception) {
                                toaster.show(
                                    context.getString(grokFailureMessage(error, R.string.grok_refresh_failed)),
                                    type = ToastType.Error,
                                )
                            }
                        }
                    },
                    canReauthenticate = !loginInProgress,
                    onReauthenticate = login::begin,
                    onDelete = {
                        scope.launch {
                            repository.delete(account.id)
                            if (repository.accounts.value.isEmpty() && provider.enabled) {
                                onEdit(provider.copy(enabled = false))
                            }
                        }
                    },
                )
            }
        }
    }
}

private fun grokFailureMessage(error: Exception, fallback: Int): Int {
    val failure = error as? GrokFailure ?: return fallback
    return when (failure.stage) {
        GrokStage.TOKEN_REFRESH -> when (failure.kind) {
            GrokFailureKind.AUTHENTICATION -> R.string.grok_refresh_reauthenticate
            GrokFailureKind.PERMISSION -> R.string.grok_refresh_forbidden
            GrokFailureKind.TIMEOUT -> R.string.grok_refresh_timeout
            else -> R.string.grok_refresh_failed
        }
        GrokStage.MODELS -> when (failure.kind) {
            GrokFailureKind.AUTHENTICATION -> R.string.grok_models_reauthenticate
            GrokFailureKind.PERMISSION -> R.string.grok_models_forbidden
            GrokFailureKind.TIMEOUT -> R.string.grok_models_timeout
            else -> fallback
        }
        else -> fallback
    }
}

internal fun mergeGrokModels(existing: List<Model>, refreshed: List<Model>): List<Model> {
    val refreshedByModelId = refreshed.associateBy(Model::modelId)
    val merged = existing.map { model ->
        refreshedByModelId[model.modelId]?.let { refreshedModel ->
            model.copy(
                inputModalities = refreshedModel.inputModalities,
                outputModalities = refreshedModel.outputModalities,
                abilities = refreshedModel.abilities,
            )
        } ?: model
    }
    val existingModelIds = existing.mapTo(mutableSetOf(), Model::modelId)
    return merged + refreshed.filterNot { it.modelId in existingModelIds }
}

@Composable
private fun GrokAccountCard(
    account: GrokAccount,
    onEnabledChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    canReauthenticate: Boolean,
    onReauthenticate: () -> Unit,
    onDelete: () -> Unit,
) {
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    if (showDeleteConfirmation) {
        AppAlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(stringResource(R.string.grok_remove_account_title)) },
            text = { Text(stringResource(R.string.grok_remove_account_message)) },
            confirmButton = {
                DialogPrimaryButton(
                    destructive = true,
                    onClick = {
                        showDeleteConfirmation = false
                        onDelete()
                    }
                ) {
                    Text(
                        stringResource(R.string.grok_remove),
                    )
                }
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { showDeleteConfirmation = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.titleMedium)
                    if (account.email.isNotBlank()) {
                        Text(
                            account.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = account.enabled,
                    onCheckedChange = onEnabledChange,
                )
            }

            Text(
                text = when (account.tokenStatus) {
                    GrokTokenStatus.AVAILABLE -> stringResource(R.string.grok_token_available)
                    GrokTokenStatus.EXPIRED -> stringResource(R.string.grok_token_expired)
                    GrokTokenStatus.INVALID -> stringResource(R.string.grok_token_unavailable)
                    GrokTokenStatus.UNKNOWN -> stringResource(R.string.grok_token_not_checked)
                },
                style = MaterialTheme.typography.labelMedium,
                color = when (account.tokenStatus) {
                    GrokTokenStatus.AVAILABLE -> MaterialTheme.colorScheme.primary
                    GrokTokenStatus.INVALID, GrokTokenStatus.EXPIRED -> MaterialTheme.colorScheme.error
                    GrokTokenStatus.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )

            account.usage?.planName?.let { plan ->
                Text(
                    text = stringResource(R.string.grok_plan, plan),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            account.usage?.weekly?.let { GrokUsageRow(window = it) }
            account.usage?.let { usage ->
                Text(
                    text = if (usage.onDemandCap > 0) {
                        stringResource(R.string.grok_on_demand_cap, formatCap(usage.onDemandCap))
                    } else {
                        stringResource(R.string.grok_on_demand_disabled)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onRefresh) {
                    Text(stringResource(R.string.grok_refresh))
                }
                TextButton(onClick = onReauthenticate, enabled = canReauthenticate) {
                    Text(stringResource(R.string.grok_reauthenticate))
                }
                TextButton(onClick = { showDeleteConfirmation = true }) {
                    Text(
                        stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun GrokUsageRow(window: GrokUsageWindow) {
    val remaining = (100.0 - window.usedPercent).coerceIn(0.0, 100.0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.grok_weekly_limit), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.grok_percent_remaining, remaining.roundToInt()),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        LinearProgressIndicator(
            progress = { (remaining / 100.0).toFloat() },
            modifier = Modifier.fillMaxWidth(),
        )
        window.resetsAt?.let { epochSeconds ->
            Text(
                text = stringResource(
                    R.string.grok_resets_at,
                    GROK_RESET_FORMAT.format(Instant.ofEpochSecond(epochSeconds)),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatCap(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

private val GROK_RESET_FORMAT: DateTimeFormatter = DateTimeFormatter
    .ofPattern("yyyy-MM-dd HH:mm")
    .withZone(ZoneId.systemDefault())
