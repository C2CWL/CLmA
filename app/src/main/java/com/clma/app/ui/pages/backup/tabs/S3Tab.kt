package com.clma.app.ui.pages.backup.tabs

import com.clma.app.utils.userMessage
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.View
import me.rerere.hugeicons.stroke.ViewOff
import me.rerere.hugeicons.stroke.Upload02
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.settingsFieldColors
import androidx.compose.runtime.saveable.rememberSaveable
import com.clma.app.data.sync.BackupPasswordIssue
import com.clma.app.data.sync.backupPasswordIssue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import com.clma.app.R
import com.clma.app.data.sync.BackupItem
import com.clma.app.data.sync.S3BackupItem
import com.clma.app.data.sync.s3.S3Config
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.pages.backup.BackupVM
import com.clma.app.ui.pages.backup.components.BackupItemPicker
import com.clma.app.utils.UiState
import com.clma.app.utils.fileSizeToString
import com.clma.app.utils.onError
import com.clma.app.utils.onLoading
import com.clma.app.utils.onSuccess
import com.clma.app.utils.toLocalDateTime
import java.time.Instant

@Composable
fun S3Tab(
    vm: BackupVM,
    onShowRestartDialog: () -> Unit
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s3Config = settings.s3Config
    val backupItemsState by vm.s3BackupItems.collectAsStateWithLifecycle()
    val backupItemSizes by vm.backupItemSizes.collectAsStateWithLifecycle()
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showBackupFiles by remember { mutableStateOf(false) }
    var restoringItemId by remember { mutableStateOf<String?>(null) }
    var isBackingUp by remember { mutableStateOf(false) }
    var pendingPlainBackup by remember { mutableStateOf<S3Config?>(null) }

    var useLocal by rememberSaveable { mutableStateOf(false) }

    // Local, IME-safe field state; persisted asynchronously via an atomic transform.
    val endpointField = rememberSyncedTextField(
        externalValue = s3Config.endpoint,
        key = Unit,
        expectedEcho = { it.trim() },
    ) { text ->
        vm.updateSettings { it.copy(s3Config = it.s3Config.copy(endpoint = text.trim())) }
    }
    val accessKeyIdField = rememberSyncedTextField(
        externalValue = s3Config.accessKeyId,
        key = Unit,
        expectedEcho = { it.trim() },
    ) { text ->
        vm.updateSettings { it.copy(s3Config = it.s3Config.copy(accessKeyId = text.trim())) }
    }
    val secretAccessKeyField = rememberSyncedTextField(
        externalValue = s3Config.secretAccessKey,
        key = Unit,
        expectedEcho = { it.trim() },
    ) { text ->
        vm.updateSettings { it.copy(s3Config = it.s3Config.copy(secretAccessKey = text.trim())) }
    }
    val bucketField = rememberSyncedTextField(
        externalValue = s3Config.bucket,
        key = Unit,
        expectedEcho = { it.trim() },
    ) { text ->
        vm.updateSettings { it.copy(s3Config = it.s3Config.copy(bucket = text.trim())) }
    }
    val encPasswordField = rememberSyncedTextField(
        externalValue = s3Config.encryptionPassword,
        key = Unit,
    ) { text ->
        vm.updateSettings { it.copy(s3Config = it.s3Config.copy(encryptionPassword = text)) }
    }
    val regionField = rememberSyncedTextField(
        externalValue = s3Config.region,
        key = Unit,
        expectedEcho = { it.trim() },
    ) { text ->
        vm.updateSettings { it.copy(s3Config = it.s3Config.copy(region = text.trim())) }
    }

    val passwordError = if (useLocal) null else when (
        backupPasswordIssue(s3Config.encryptEntireArchive, s3Config.items, encPasswordField.text)
    ) {
        BackupPasswordIssue.INVALID_ARCHIVE_PASSWORD -> stringResource(R.string.backup_length, encPasswordField.text.length)
        BackupPasswordIssue.MISSING_SECRETS_PASSWORD -> stringResource(R.string.backup_secrets_password_required)
        null -> null
    }
    val lastBackupText = if (settings.backupReminderConfig.lastBackupTime == 0L) {
        stringResource(R.string.backup_page_reminder_no_record)
    } else {
        stringResource(
            R.string.backup_page_reminder_last_time,
            Instant.ofEpochMilli(settings.backupReminderConfig.lastBackupTime).toLocalDateTime()
        )
    }
    val backupFileSummary = when (val state = backupItemsState) {
        is UiState.Success -> "${stringResource(R.string.backup_page_files)}: ${state.data.size} · " +
            stringResource(R.string.backup_page_files_total_size, state.data.sumOf { it.size }.fileSizeToString())
        UiState.Loading -> "${stringResource(R.string.backup_page_files)}: ..."
        UiState.Idle -> "${stringResource(R.string.backup_page_files)}: -"
        is UiState.Error -> "${stringResource(R.string.backup_page_files)}: -"
    }

    fun runBackup(config: S3Config, preset: Boolean = false) {
        scope.launch {
            isBackingUp = true
            runCatching {
                vm.backupToS3(config, preset)
                vm.loadS3BackupFileItems()
                toaster.show(
                    context.getString(R.string.backup_page_backup_success),
                    type = ToastType.Success
                )
            }.onFailure {
                it.printStackTrace()
                toaster.show(
                    it.userMessage(context),
                    type = ToastType.Error
                )
            }
            isBackingUp = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BackupStatusCard(
                title = stringResource(R.string.backup_page_s3_backup),
                lastBackupText = lastBackupText,
                fileSummaryText = backupFileSummary
            )

            CardGroup {
                item(
                    headlineContent = { Text(stringResource(R.string.backup_page_s3_endpoint)) },
                    supportingContent = {
                        TextField(
                            shape = SettingsDesign.SearchShape,
                            colors = settingsFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                            value = endpointField.value,
                            onValueChange = endpointField::onValueChange,
                            placeholder = { Text("https://s3.amazonaws.com") },
                            singleLine = true
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.backup_page_s3_access_key_id)) },
                    supportingContent = {
                        TextField(
                            shape = SettingsDesign.SearchShape,
                            colors = settingsFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                            value = accessKeyIdField.value,
                            onValueChange = accessKeyIdField::onValueChange,
                            singleLine = true
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.backup_page_s3_secret_access_key)) },
                    supportingContent = {
                        var passwordVisible by remember { mutableStateOf(false) }
                        TextField(
                            shape = SettingsDesign.SearchShape,
                            colors = settingsFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                            value = secretAccessKeyField.value,
                            onValueChange = secretAccessKeyField::onValueChange,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                val image = if (passwordVisible) {
                                    HugeIcons.ViewOff
                                } else {
                                    HugeIcons.View
                                }
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(imageVector = image, contentDescription = stringResource(if (passwordVisible) R.string.accessibility_hide_password else R.string.accessibility_show_password))
                                }
                            },
                            singleLine = true
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.backup_page_s3_bucket)) },
                    supportingContent = {
                        TextField(
                            shape = SettingsDesign.SearchShape,
                            colors = settingsFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                            value = bucketField.value,
                            onValueChange = bucketField::onValueChange,
                            placeholder = { Text("my-bucket") },
                            singleLine = true
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.backup_page_s3_path_style)) },
                    supportingContent = { Text(stringResource(R.string.backup_page_s3_path_style_desc)) },
                    trailingContent = {
                        Switch(
                            checked = s3Config.pathStyle,
                            onCheckedChange = { enabled ->
                                vm.updateSettings { it.copy(s3Config = it.s3Config.copy(pathStyle = enabled)) }
                            },
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.backup_use_local)) },
                    supportingContent = { Text(stringResource(R.string.backup_use_local_hint)) },
                    trailingContent = {
                        Switch(checked = useLocal, onCheckedChange = { useLocal = it }, enabled = !isBackingUp)
                    },
                )
                if (!useLocal) {
                    item(
                        headlineContent = { Text(stringResource(R.string.backup_archive_encryption)) },
                        supportingContent = { Text(stringResource(R.string.backup_archive_remote_note)) },
                        trailingContent = {
                            Switch(checked = s3Config.encryptEntireArchive,
                                onCheckedChange = { enabled ->
                                    vm.updateSettings { it.copy(s3Config = it.s3Config.copy(encryptEntireArchive = enabled)) }
                                })
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.backup_secrets_encryption_password)) },
                        supportingContent = {
                            var encVisible by remember { mutableStateOf(false) }
                            TextField(
                                shape = SettingsDesign.SearchShape,
                                colors = settingsFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                                value = encPasswordField.value,
                                onValueChange = encPasswordField::onValueChange,
                                placeholder = { Text(stringResource(if (s3Config.encryptEntireArchive)
                                    R.string.backup_archive_encryption else R.string.backup_optional)) },
                                isError = passwordError != null,
                                supportingText = if (passwordError != null) { { Text(passwordError) } } else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                visualTransformation = if (encVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    val image = if (encVisible) HugeIcons.ViewOff else HugeIcons.View
                                    IconButton(onClick = { encVisible = !encVisible }) {
                                        Icon(imageVector = image, contentDescription = null)
                                    }
                                },
                                singleLine = true
                            )
                        },
                    )
                }
                item(
                    headlineContent = { Text(stringResource(R.string.backup_page_s3_region)) },
                    supportingContent = {
                        TextField(
                            shape = SettingsDesign.SearchShape,
                            colors = settingsFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                            value = regionField.value,
                            onValueChange = regionField::onValueChange,
                            placeholder = { Text("auto") },
                            singleLine = true
                        )
                    },
                )
            }

            CardGroup {
                item(
                    headlineContent = { Text(stringResource(R.string.backup_page_backup_items)) },
                    supportingContent = {
                        BackupItemPicker(
                            selected = BackupItem.normalize(s3Config.items),
                            sizes = backupItemSizes,
                            onToggle = { item ->
                                vm.updateSettings { latest ->
                                    val config = latest.s3Config
                                    val current = BackupItem.normalize(config.items)
                                    val next = if (item in current) current - item else current + item
                                    latest.copy(s3Config = config.copy(items = BackupItem.normalize(next)))
                                }
                            },
                        )
                    },
                )
            }
        }

        HorizontalDivider()
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
        ) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        try {
                            vm.testS3()
                            toaster.show(
                                context.getString(R.string.backup_page_connection_success),
                                type = ToastType.Success
                            )
                        } catch (e: Exception) {
                            e.printStackTrace()
                            toaster.show(
                                context.getString(
                                    R.string.backup_page_connection_failed,
                                    e.userMessage(context)
                                ),
                                type = ToastType.Error
                            )
                        }
                    }
                }
            ) {
                Text(stringResource(R.string.backup_page_test_connection))
            }
            OutlinedButton(
                onClick = {
                    vm.loadS3BackupFileItems()
                    showBackupFiles = true
                }
            ) {
                Text(stringResource(R.string.backup_page_restore))
            }

            Button(
                onClick = {
                    val config = s3Config.copy(encryptionPassword = encPasswordField.text)
                    when {
                        passwordError != null -> toaster.show(passwordError, type = ToastType.Error)
                        useLocal || config.encryptEntireArchive -> runBackup(config, useLocal)
                        else -> pendingPlainBackup = config
                    }
                },
                enabled = !isBackingUp
            ) {
                if (isBackingUp) {
                    CircularWavyProgressIndicator(
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(HugeIcons.Upload02, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isBackingUp) {
                        stringResource(R.string.backup_page_backing_up)
                    } else {
                        stringResource(R.string.backup_page_backup_now)
                    }
                )
            }
        }
    }

    pendingPlainBackup?.let { config ->
        PlainBackupWarningDialog(
            onDismiss = { pendingPlainBackup = null },
            onConfirm = {
                pendingPlainBackup = null
                runBackup(config)
            },
        )
    }

    if (showBackupFiles) {
        ModalBottomSheet(
            onDismissRequest = {
                showBackupFiles = false
            },
            sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    stringResource(R.string.backup_page_s3_backup_files),
                    modifier = Modifier.fillMaxWidth()
                )
                backupItemsState.onSuccess {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(it) { item ->
                            S3BackupItemCard(
                                item = item,
                                isRestoring = restoringItemId == item.displayName,
                                onDelete = {
                                    scope.launch {
                                        runCatching {
                                            vm.deleteS3BackupFile(item)
                                            toaster.show(
                                                context.getString(R.string.backup_page_delete_success),
                                                type = ToastType.Success
                                            )
                                            vm.loadS3BackupFileItems()
                                        }.onFailure { err ->
                                            err.printStackTrace()
                                            toaster.show(
                                                context.getString(
                                                    R.string.backup_page_delete_failed,
                                                    err.userMessage(context)
                                                ),
                                                type = ToastType.Error
                                            )
                                        }
                                    }
                                },
                                onRestore = { restoreItem ->
                                    scope.launch {
                                        restoringItemId = restoreItem.displayName
                                        runCatching {
                                            vm.restoreFromS3(restoreItem, useLocal, encPasswordField.text)
                                            toaster.show(
                                                context.getString(R.string.backup_page_restore_success),
                                                type = ToastType.Success
                                            )
                                            showBackupFiles = false
                                            onShowRestartDialog()
                                        }.onFailure { err ->
                                            err.printStackTrace()
                                            toaster.show(
                                                context.getString(
                                                    R.string.backup_page_restore_failed,
                                                    err.userMessage(context)
                                                ),
                                                type = ToastType.Error
                                            )
                                        }
                                        restoringItemId = null
                                    }
                                },
                            )
                        }
                    }
                }.onError {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.backup_page_loading_failed, it.userMessage(context)),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }.onLoading {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularWavyProgressIndicator()
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupStatusCard(
    title: String,
    lastBackupText: String,
    fileSummaryText: String,
) {
    CardGroup {
        item(
            headlineContent = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            supportingContent = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = lastBackupText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = fileSummaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
        )
    }
}

@Composable
private fun S3BackupItemCard(
    item: S3BackupItem,
    isRestoring: Boolean = false,
    onDelete: (S3BackupItem) -> Unit = {},
    onRestore: (S3BackupItem) -> Unit = {},
) {
    CardGroup {
        item(
            headlineContent = {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            supportingContent = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.lastModified.toLocalDateTime(),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = item.size.fileSizeToString(),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                onDelete(item)
                            },
                            enabled = !isRestoring
                        ) {
                            Text(stringResource(R.string.backup_page_delete))
                        }
                        Button(
                            onClick = {
                                onRestore(item)
                            },
                            enabled = !isRestoring
                        ) {
                            if (isRestoring) {
                                CircularWavyProgressIndicator(
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                if (isRestoring) {
                                    stringResource(R.string.backup_page_restoring)
                                } else {
                                    stringResource(R.string.backup_page_restore_now)
                                }
                            )
                        }
                    }
                }
            },
        )
    }
}
