package com.clma.app.data.ai.transformers

import android.util.Log
import kotlinx.coroutines.CancellationException
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.db.entity.WorkspaceEntity
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.workspace.WorkspaceShellStatus
import java.io.ByteArrayOutputStream
import java.nio.file.Paths

/**
 * Workspace 系统提示注入转换器
 *
 * 根据 workspace 状态向系统提示注入不同内容, 让模型"认知"到 workspace 并能在需要时指导用户:
 * - 已绑定且 shell 就绪: 注入完整 <workspace> 引导 (workspace_* 工具可用), 并读取
 *   ~/.agents、/workspace 和会话当前目录中的 AGENTS.md 作为工作区指令。
 * - 已绑定但 shell 未就绪: 注入 <workspace-setup>, 告知模型如何引导用户让 shell 就绪。
 * - 未绑定但存在至少一个 workspace: 注入 <workspace-setup>, 告知模型如何引导用户绑定。
 * - 完全没有 workspace: 不注入。
 *
 * 引导中包含 Rootfs 实际使用的 shell 与发行版, 避免模型默认按 bash / apt 来写命令。
 *
 * 工具是否真正提供仍由 ChatService.createWorkspaceToolsIfReady 决定 (仅 READY 时提供),
 * 本转换器只扩展模型对 workspace 的认知, 不改变工具可用性。
 */
class WorkspaceReminderTransformer(
    private val workspaceRepository: WorkspaceRepository,
) : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val workspaceId = ctx.assistant.workspaceId?.toString()
        val workspace = workspaceId?.let { workspaceRepository.getById(it) }
        // 仅在未解析到绑定的 workspace 时才需要查询是否存在其它 workspace (短路避免多余查询)
        val hasAnyWorkspace = workspace != null || workspaceRepository.getAll().isNotEmpty()

        val readyWorkspace = workspace?.takeIf { it.shellStatus == WorkspaceShellStatus.READY.name }
        var prompt = buildWorkspaceReminder(
            workspace = workspace,
            hasAnyWorkspace = hasAnyWorkspace,
            cwd = ctx.workspaceCwd,
            shell = readyWorkspace?.let { workspaceRepository.rootfsShell(it.id) },
            distro = readyWorkspace?.let { readDistroName(it.id) },
        ) ?: return messages

        // 与 ChatToolFactory.createWorkspaceToolsIfReady 保持一致: 仅在 shell 就绪时才读取 AGENTS.md 作为工作区指令
        if (readyWorkspace != null) {
            prompt += buildAgentsPrompt(readyWorkspace.id, ctx.workspaceCwd)
        }

        // 写到第一条 system 消息的可变槽，不改稳定前缀；没有 system 消息时才插入一条。
        val systemIndex = messages.indexOfFirst { it.role == MessageRole.SYSTEM }
        return if (systemIndex >= 0) {
            messages.toMutableList().apply {
                this[systemIndex] = this[systemIndex]
                    .writeMutableSystemSlot(prompt)
                    .copy(isSynthetic = true)
            }
        } else {
            listOf(UIMessage.system(prompt).copy(isSynthetic = true)) + messages
        }
    }

    private suspend fun buildAgentsPrompt(workspaceId: String, cwd: String?): String {
        // ProotShellRunner 将 HOME 固定为 /root；相对 PWD 按 /workspace 解析。
        val workingDirectory = Paths.get("/workspace")
            .resolve(cwd?.takeIf { it.isNotBlank() } ?: ".")
            .normalize()
        val paths = linkedSetOf(
            "/root/.agents/AGENTS.md",
            "/workspace/AGENTS.md",
            workingDirectory.resolve("AGENTS.md").toString(),
        )
        val instructions = paths.mapNotNull { path ->
            readRootfsText(workspaceId, path, MAX_AGENTS_BYTES)?.let { path to it }
        }
        if (instructions.isEmpty()) return ""
        return buildString {
            appendLine()
            appendLine()
            appendLine("<workspace_instructions>")
            appendLine("Follow the AGENTS.md instructions below.")
            instructions.forEach { (path, content) ->
                appendLine()
                appendLine("AGENTS.md source: $path")
                appendLine(content)
            }
            append("</workspace_instructions>")
        }
    }

    private suspend fun readDistroName(workspaceId: String): String? =
        OS_RELEASE_PATHS.firstNotNullOfOrNull { path ->
            readRootfsText(workspaceId, path, MAX_OS_RELEASE_BYTES)?.let(::parseOsReleaseName)
        }

    // 文件不存在、过大或不可读时返回 null, 不影响提示词的其余部分
    private suspend fun readRootfsText(workspaceId: String, path: String, maxBytes: Long): String? =
        try {
            val size = workspaceRepository.rootfsFileSize(workspaceId, path)
            require(size <= maxBytes) { "$path exceeds $maxBytes bytes" }
            val content = ByteArrayOutputStream().use { output ->
                workspaceRepository.exportRootfsFile(workspaceId, path, output)
                output.toString(Charsets.UTF_8.name())
            }
            content.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("WorkspaceReminder", "Skipping workspace file: $path", e)
            null
        }

    private companion object {
        const val MAX_AGENTS_BYTES = 64L * 1024
        const val MAX_OS_RELEASE_BYTES = 16L * 1024
        val OS_RELEASE_PATHS = listOf("/etc/os-release", "/usr/lib/os-release")
    }
}

/**
 * 纯函数: 根据 workspace 状态选择要注入的系统提示, 返回 null 表示不注入。
 * 抽离出来以便单元测试, 不依赖 Android / Repository。
 *
 * - workspace 就绪 (READY): 完整工具引导。
 * - workspace 已绑定但未就绪: 指导用户安装/修复 rootfs。
 * - 未绑定但存在 workspace: 指导用户绑定。
 * - 其它 (无 workspace): null。
 */
internal fun buildWorkspaceReminder(
    workspace: WorkspaceEntity?,
    hasAnyWorkspace: Boolean,
    cwd: String? = null,
    shell: String? = null,
    distro: String? = null,
): String? = when {
    workspace != null && workspace.shellStatus == WorkspaceShellStatus.READY.name ->
        buildWorkspacePrompt(workspace, shell ?: "/bin/bash", distro, cwd)

    workspace != null -> buildWorkspaceNotReadyPrompt(workspace)

    hasAnyWorkspace -> buildWorkspaceUnboundPrompt()

    else -> null
}


private const val MAX_DISTRO_NAME_LENGTH = 80

/** 从 os-release 内容中取发行版名称, 优先 PRETTY_NAME, 其次 NAME + VERSION_ID */
internal fun parseOsReleaseName(content: String): String? {
    val values = content.lineSequence()
        .map { it.trim() }
        .filter { !it.startsWith("#") && it.indexOf('=') > 0 }
        .associate { line ->
            line.substringBefore('=') to line.substringAfter('=').trim().removeSurrounding("\"").removeSurrounding("'")
        }
    val name = values["PRETTY_NAME"]?.takeIf { it.isNotBlank() }
        ?: listOfNotNull(values["NAME"], values["VERSION_ID"]).joinToString(" ")
    // 内容来自 Rootfs 内的文件, 拼进系统提示前去掉控制字符并限制长度
    return name.filterNot { it.isISOControl() }.trim().take(MAX_DISTRO_NAME_LENGTH).ifBlank { null }
}

private fun buildWorkspacePrompt(
    workspace: WorkspaceEntity,
    shell: String,
    distro: String?,
    cwd: String? = null,
): String = buildString {
    appendLine("<workspace>")
    appendLine("You have access to a persistent Linux workspace named \"${workspace.name}\", running in a sandboxed proot rootfs environment.")
    appendLine("- The workspace files area is mounted at `/workspace`. Use it as your working directory; files written there persist across turns of this conversation.")
    appendLine("- All paths passed to workspace tools must be absolute and inside the Rootfs (for example `/workspace/notes.md`).")
    if (distro != null) {
        appendLine("- The Rootfs distribution is $distro. Use its native package manager when you need to install missing tools.")
    }
    if (shell == "/bin/bash") {
        appendLine("- `workspace_shell` runs commands with `/bin/bash`.")
    } else {
        appendLine("- `workspace_shell` runs commands with `$shell`, a POSIX shell. Bash is not installed, so avoid bash-only syntax such as arrays, here-strings (`<<<`) and brace expansion.")
    }
    appendLine("- Available tools:")
    appendLine("  - `workspace_read_file`: read file contents.")
    appendLine("  - `workspace_write_file` / `workspace_edit_file`: create files, or make precise edits to existing files.")
    appendLine("  - `workspace_create_folder`: create a directory (and missing parents).")
    appendLine("  - `workspace_read_folder`: recursively list a directory as an indented tree.")
    appendLine("  - `workspace_shell`: run shell commands (the files area is mounted at /workspace).")
    appendLine("  - `workspace_run_background`: start a long-running command that persists across tool calls and survives after the call returns (dev servers, long installs, file watchers, batch jobs); returns a task id. The command runs in the FOREGROUND of its own persistent process, so do NOT append `&`.")
    appendLine("  - `workspace_background_status`: check status and recent output of background tasks (all, or one by task id).")
    appendLine("  - `workspace_background_kill`: stop a background task by task id.")
    appendLine("- Prefer `workspace_shell` for tasks that standard Unix tools handle well, and prefer `workspace_edit_file` for targeted edits over rewriting whole files.")
    appendLine("- To preview web files in the browser, start a static server with `workspace_run_background` (for example `python3 -m http.server 8000`) and then open it, since file:// breaks ES modules and fetch.")
    appendLine("- The skills directory is mounted at `/skills`. Each skill is a subdirectory `/skills/<skill-name>/` containing a `SKILL.md` (with `name` and `description` frontmatter) plus any supporting files. Read a skill's `SKILL.md` before using it, and follow its instructions.")
    appendLine("- Files the user uploaded are mounted at `/upload`. Treat `/upload` as READ-ONLY: read uploaded files from `/upload/<file-name>`, but never modify, overwrite, or delete anything there. If you need to change an uploaded file, copy it into `/workspace` first and edit the copy.")
    if (!cwd.isNullOrBlank()) {
        appendLine("- Current working directory: `$cwd`. Use this as the default context for file operations and shell commands.")
    }
    append("</workspace>")
}

/**
 * 已绑定 workspace 但 shell 未就绪 (DISABLED / INSTALLING / BROKEN): 工具不可用, 指导用户使其就绪。
 */
private fun buildWorkspaceNotReadyPrompt(workspace: WorkspaceEntity): String = buildString {
    appendLine("<workspace-setup>")
    appendLine("A workspace named \"${workspace.name}\" is bound to this assistant, but its Linux shell is not ready (status: ${workspace.shellStatus}), so the workspace tools (workspace_read_file, workspace_write_file, workspace_edit_file, workspace_create_folder, workspace_read_folder, workspace_shell, workspace_run_background, workspace_background_status, workspace_background_kill) are NOT available right now.")
    val howto = when (workspace.shellStatus) {
        WorkspaceShellStatus.INSTALLING.name ->
            "the rootfs is currently installing; ask them to wait for the install to finish, then send a new message."
        WorkspaceShellStatus.BROKEN.name ->
            "the rootfs is broken; ask them to open Extensions > Workspace, open this workspace, and reinstall/repair its rootfs until the shell status shows Ready."
        else ->
            "ask them to open Extensions > Workspace, open this workspace, and install its rootfs until the shell status shows Ready."
    }
    appendLine("If the user wants to use the workspace, explain in the user's language how to make it ready: $howto")
    appendLine("Do not claim to have workspace tools or attempt to call them until the shell status is Ready.")
    append("</workspace-setup>")
}

/**
 * 存在 workspace 但未绑定到当前助手: 工具不可用, 指导用户绑定。
 */
private fun buildWorkspaceUnboundPrompt(): String = buildString {
    appendLine("<workspace-setup>")
    appendLine("The user has a workspace, but none is bound to this assistant, so the workspace tools (workspace_read_file, workspace_write_file, workspace_edit_file, workspace_create_folder, workspace_read_folder, workspace_shell, workspace_run_background, workspace_background_status, workspace_background_kill) are NOT available.")
    appendLine("If the user asks to save files or run shell / Linux commands in a workspace, explain in the user's language how to enable it:")
    appendLine("1. Tap the + button in the chat input bar and select a workspace to bind it to this assistant.")
    appendLine("2. If that workspace's shell is not Ready yet, open Extensions > Workspace, open the workspace, and install its rootfs until the shell status shows Ready.")
    appendLine("Do not claim to have workspace tools or attempt to call them until a workspace is bound and its shell is Ready.")
    append("</workspace-setup>")
}

/**
 * 写入系统消息的可变槽：三段时是中间那一段（stable 与 volatile 之间），
 * 两段时插到两者之间，一段时追加到后面。绝不改第一段，否则会改写缓存前缀。
 */
internal fun UIMessage.writeMutableSystemSlot(text: String): UIMessage {
    val updatedParts = parts.toMutableList()
    val textIndices = updatedParts.indices.filter { updatedParts[it] is UIMessagePart.Text }
    when {
        textIndices.size >= 3 -> {
            val slot = textIndices[1]
            val part = updatedParts[slot] as UIMessagePart.Text
            // Prompt injection runs first and may already own this slot. Append instead of
            // replacing, or a workspace reminder wipes the BEFORE content.
            val merged = if (part.text.isEmpty()) text else part.text + "\n" + text
            updatedParts[slot] = part.copy(text = merged)
        }
        textIndices.size == 2 -> {
            updatedParts.add(textIndices[0] + 1, UIMessagePart.Text(text))
        }
        textIndices.size == 1 -> {
            updatedParts.add(textIndices[0] + 1, UIMessagePart.Text(text))
        }
        else -> updatedParts.add(UIMessagePart.Text(text))
    }
    return copy(parts = updatedParts)
}
