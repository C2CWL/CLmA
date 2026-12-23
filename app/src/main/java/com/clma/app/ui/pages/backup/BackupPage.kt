package com.clma.app.ui.pages.backup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.TextButton
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.Scaffold
import com.clma.app.ui.theme.SettingsScrollingTabs
import com.clma.app.ui.theme.SettingsScrollingTab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.clma.app.R
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.pages.backup.components.BackupDialog
import com.clma.app.ui.pages.backup.tabs.StorageUsageTab
import com.clma.app.ui.pages.backup.tabs.LocalSnapshotsTab
import com.clma.app.ui.pages.backup.tabs.ImportExportTab
import com.clma.app.ui.pages.backup.tabs.ReminderTab
import com.clma.app.ui.pages.backup.tabs.S3Tab
import com.clma.app.ui.pages.backup.tabs.WebDavTab
import com.clma.app.ui.theme.CustomColors
import org.koin.androidx.compose.koinViewModel

@Composable
fun BackupPage(initialTab: Int = 0, vm: BackupVM = koinViewModel()) {
    val pagerState = rememberPagerState(initialPage = initialTab.coerceIn(0, 5)) { 6 }
    val scope = rememberCoroutineScope()
    var showSafeguards by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            SettingsTopBar(
                title = {
                    Text(stringResource(R.string.backup_page_title))
                },
                navigationIcon = {
                    BackButton()
                },

            )
        },

        containerColor = CustomColors.topBarColors.containerColor
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            SettingsScrollingTabs {
                SettingsScrollingTab(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text(stringResource(R.string.backup_page_import_export)) }
                )
                SettingsScrollingTab(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text(stringResource(R.string.backup_page_webdav_backup)) }
                )
                SettingsScrollingTab(
                    selected = pagerState.currentPage == 2,
                    onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                    text = { Text(stringResource(R.string.backup_page_s3_backup)) }
                )
                SettingsScrollingTab(
                    selected = pagerState.currentPage == 3,
                    onClick = { scope.launch { pagerState.animateScrollToPage(3) } },
                    text = { Text(stringResource(R.string.backup_page_reminder)) }
                )
                SettingsScrollingTab(
                    selected = pagerState.currentPage == 4,
                    onClick = { scope.launch { pagerState.animateScrollToPage(4) } },
                    text = { Text(stringResource(R.string.local_snapshot_title)) }
                )
                SettingsScrollingTab(
                    selected = pagerState.currentPage == 5,
                    onClick = { scope.launch { pagerState.animateScrollToPage(5) } },
                    text = { Text(stringResource(R.string.storage_usage_title)) }
                )
            }

            if (pagerState.currentPage in listOf(0, 1, 2, 4)) {
                TextButton(onClick = { showSafeguards = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.backup_safeguards))
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                when (page) {
                    0 -> {
                        ImportExportTab(
                            vm = vm,
                            onShowRestartDialog = { showRestartDialog = true }
                        )
                    }

                    1 -> {
                        WebDavTab(
                            vm = vm,
                            onShowRestartDialog = { showRestartDialog = true }
                        )
                    }

                    2 -> {
                        S3Tab(
                            vm = vm,
                            onShowRestartDialog = { showRestartDialog = true }
                        )
                    }

                    3 -> {
                        ReminderTab(vm = vm)
                    }

                    4 -> LocalSnapshotsTab(onShowRestartDialog = { showRestartDialog = true })
                    5 -> StorageUsageTab()
                }
            }
        }
    }

    if (showSafeguards) {
        AppAlertDialog(
            onDismissRequest = { showSafeguards = false },
            title = { Text(stringResource(R.string.backup_safeguards)) },
            text = { Text(stringResource(R.string.local_snapshot_restore_notice)) },
            confirmButton = {
                DialogPrimaryButton(onClick = { showSafeguards = false }) { Text(stringResource(R.string.confirm)) }
            },
        )
    }
    if (showRestartDialog) {
        BackupDialog()
    }
}
