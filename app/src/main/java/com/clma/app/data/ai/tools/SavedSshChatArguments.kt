package com.clma.app.data.ai.tools

import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.tools.local.normalizeSshArguments
import com.clma.app.data.ai.tools.local.sshArgumentProblem
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One chat turn only. Never store commands, host names, stdin or vault names in retry state. */
internal class SavedSshChatArguments {
    private val failures = mutableSetOf<String>()
    @Volatile private var stopped = false

    fun blocked(name: String) = stopped && name == SAVED_SSH

    fun available(tools: List<Tool>) = if (stopped) tools.filterNot { blocked(it.name) } else tools

    fun wrap(tools: List<Tool>): List<Tool> {
        if (tools.none { it.name == SAVED_SSH }) return tools
        return tools.map { tool ->
            if (tool.name != SAVED_SSH) tool else tool.copy(
                description = tool.description + " For ordinary commands send only name and command. Omit unused stdin and vault fields.",
                execute = execute@{ input ->
                    if (stopped) return@execute refusal("ssh_argument_loop", true)
                    val args = input as? JsonObject ?: return@execute tool.execute(input)
                    val clean = args.normalizeSshArguments()
                    val problem = clean.sshArgumentProblem()
                    if (problem != null) {
                        synchronized(failures) {
                            if (!failures.add(problem)) stopped = true
                        }
                        return@execute refusal(problem, stopped)
                    }
                    synchronized(failures) { failures.clear() }
                    tool.execute(clean)
                },
            )
        }
    }

    private fun refusal(code: String, stop: Boolean) = listOf(UIMessagePart.Text(buildJsonObject {
        put("error", code)
        put("retryable", false)
        put("recovery", if (stop) {
            "No command ran. Saved SSH is paused for this turn. Report the argument error; do not retry or bypass capture."
        } else {
            "No command ran. Correct the conflicting I/O fields, not the command. Never replace vault input or capture with plaintext. Do not retry unchanged."
        })
    }.toString()))

    private companion object {
        const val SAVED_SSH = "ssh_exec_saved"
    }
}
