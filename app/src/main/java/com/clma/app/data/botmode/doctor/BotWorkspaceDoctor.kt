// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/bot-box/self-check.ts, server/doctor/checks/folders.ts, server/doctor/checks/settings-file.ts, server/doctor/checks/temp-files.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.doctor

import android.content.Context
import com.clma.app.R
import com.clma.app.data.db.AppDatabase
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.app.utils.JsonInstant
import com.clma.workspace.WorkspaceManager
import com.clma.workspace.WorkspaceShellStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal data class WorkspaceDoctorReport(
    val findings: List<Int>,
    val canRepair: Boolean = false,
    val canProbe: Boolean = false,
)

internal class BotWorkspaceDoctor(
    private val context: Context,
    private val repository: WorkspaceRepository,
    private val manager: WorkspaceManager,
    private val database: AppDatabase,
) {
    suspend fun inspect(
        bot: Assistant,
        repair: Boolean = false,
        probe: Boolean = false,
    ): WorkspaceDoctorReport =
        withContext(Dispatchers.IO) {
            require(bot.isBot)
            val id = bot.workspaceId?.toString()
                ?: return@withContext WorkspaceDoctorReport(listOf(R.string.bot_doctor_no_workspace))
            val workspace = repository.getById(id)
                ?: return@withContext WorkspaceDoctorReport(listOf(R.string.bot_doctor_missing_record))
            val root = runCatching { manager.workspaceDir(workspace.root) }.getOrNull()
            val expectedBase = File(context.filesDir, "workspaces")
            if (root == null || !directoryIsUsable(expectedBase) || !directoryIsUsable(root) ||
                root.canonicalFile != File(expectedBase.canonicalFile, workspace.root)
            ) {
                return@withContext WorkspaceDoctorReport(listOf(R.string.bot_doctor_workspace_unavailable))
            }

            val files = manager.filesDir(workspace.root)
            val linux = manager.linuxDir(workspace.root)
            val temp = manager.tempDir(workspace.root)
            val directories = listOf(files, linux, temp)
            // Leave the data directory alone if it is wholly absent. An empty replacement
            // would mask workspace data missing after a restore.
            val canCreate = workspace.shellStatus != WorkspaceShellStatus.INSTALLING.name &&
                directories.all { isAbsent(it) || directoryIsUsable(it) }
            if (repair && canCreate) {
                for (directory in directories.filter(::isAbsent)) {
                    if (!directory.mkdir() && !directoryIsUsable(directory)) {
                        return@withContext WorkspaceDoctorReport(listOf(R.string.bot_doctor_error), canRepair = true)
                    }
                }
            }

            val missing = directories.any(::isAbsent)
            val ready = workspace.shellStatus == WorkspaceShellStatus.READY.name
            val installing = workspace.shellStatus == WorkspaceShellStatus.INSTALLING.name
            val rootfsReady = ready && directoryIsUsable(linux) && manager.hasRootfs(workspace.root)
            val runtimeReady = rootfsReady && hasShellRuntime()
            val canProbe = runtimeReady && directories.all(::directoryIsUsable)
            val findings = buildList {
                add(when {
                    directories.all(::directoryIsUsable) -> R.string.bot_doctor_folders_ok
                    canCreate && missing -> R.string.bot_doctor_folders_missing
                    else -> R.string.bot_doctor_folders_unavailable
                })
                add(when {
                    installing -> R.string.bot_doctor_shell_installing
                    !ready -> R.string.bot_doctor_shell_disabled
                    !rootfsReady -> R.string.bot_doctor_rootfs_missing
                    !runtimeReady -> R.string.bot_doctor_runtime_missing
                    workspace.shellCompatibilityMode -> R.string.bot_doctor_shell_compatibility
                    else -> R.string.bot_doctor_shell_ready
                })
                if (probe && canProbe) {
                    add(if (probeWorkspaceMount(workspace.root)) R.string.bot_doctor_probe_ok else R.string.bot_doctor_probe_failed)
                }
                if (runCatching { JsonInstant.decodeFromString<Map<String, Boolean>>(workspace.toolApprovals) }.isFailure) {
                    add(R.string.bot_doctor_approvals_invalid)
                }
                if (!installing && directoryIsUsable(temp) && temp.list().orEmpty().any {
                    it == "rootfs-staging" || it == "rootfs.tar.gz" || it == "rootfs.tar.xz"
                }) {
                    add(R.string.bot_doctor_staging_found)
                }
                val databaseResult = runCatching {
                    database.openHelper.readableDatabase.query("PRAGMA quick_check(1)").use {
                        it.moveToFirst() && it.getString(0) == "ok"
                    }
                }.getOrDefault(false)
                add(if (databaseResult) R.string.bot_doctor_db_ok else R.string.bot_doctor_db_failed)
            }
            WorkspaceDoctorReport(findings, canRepair = canCreate && missing, canProbe = canProbe)
        }

    // The diagnostic only exercises the existing workspace mount using a fixed shell built-in.
    private suspend fun probeWorkspaceMount(root: String): Boolean =
        try {
            runInterruptible {
                val result = manager.executeCommand(
                    root = root,
                    command = "test -d /workspace && test -r /workspace && test -w /workspace",
                    timeoutMillis = 3_000L,
                )
                !result.timedOut && result.exitCode == 0
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

    private fun hasShellRuntime(): Boolean {
        val libraries = File(context.applicationInfo.nativeLibraryDir)
        return File(libraries, "libproot_exec.so").canExecute() &&
            File(libraries, "libproot_loader.so").isFile
    }

    private fun directoryIsUsable(file: File): Boolean =
        Files.isDirectory(file.toPath(), NOFOLLOW_LINKS) && file.canRead() && file.canWrite()

    private fun isAbsent(file: File): Boolean = Files.notExists(file.toPath(), NOFOLLOW_LINKS)
}
