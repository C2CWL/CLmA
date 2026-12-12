package com.clma.app.data.ai.tools

import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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
                    val problem = problem(args)
                    if (problem != null) {
                        synchronized(failures) {
                            if (!failures.add(problem)) stopped = true
                        }
                        return@execute refusal(problem, stopped)
                    }
                    // Only exact empty strings are padding. Do not trim data or discard a
                    // malformed non-empty capture target: vault validation must fail closed.
                    val clean = JsonObject(args.filterNot { (key, value) ->
                        key in OPTIONAL && value == JsonPrimitive("")
                    })
                    synchronized(failures) { failures.clear() }
                    tool.execute(clean)
                },
            )
        }
    }

    private fun problem(args: JsonObject): String? {
        fun value(key: String) = (args[key] as? JsonPrimitive)?.contentOrNull
        val input = value("stdin_secret")
        val data = value("stdin")
        val output = value("stdout_secret")
        return when {
            input != null && input.isBlank() && (input.isNotEmpty() || !data.isNullOrEmpty()) -> "empty_secret_reference"
            !input.isNullOrEmpty() && !data.isNullOrEmpty() -> "conflicting_secret_and_plain_input"
            output.isNullOrBlank() && (!value("stdout_secret_purpose").isNullOrEmpty() || !output.isNullOrEmpty()) -> "invalid_output_secret_name"
            value("background") == "true" && (!input.isNullOrEmpty() || !data.isNullOrEmpty() || !output.isNullOrEmpty()) -> "ssh_background_io_conflict"
            else -> null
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
        val OPTIONAL = setOf("stdin", "stdin_secret", "stdout_secret", "stdout_secret_purpose")
    }
}
