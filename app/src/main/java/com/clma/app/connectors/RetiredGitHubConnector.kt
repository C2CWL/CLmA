package com.clma.app.connectors

import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessagePart

/** Exact historical built-in names only. User-configured MCP has its own namespace. */
internal object RetiredGitHubConnector {
    private val names = setOf(
        "connectors_list", "github_repositories", "github_repository", "github_issues",
        "github_pulls", "github_issue", "github_issue_create", "github_comment_create",
    )

    const val UNAVAILABLE_REASON = "The built-in GitHub connector was removed. Use a configured MCP server instead."
    val unavailableOutput = listOf(
        UIMessagePart.Text("""{"error":"connector_removed","detail":"$UNAVAILABLE_REASON"}"""),
    )

    fun isTool(name: String): Boolean = name in names

    fun unavailable(tool: UIMessagePart.Tool): UIMessagePart.Tool {
        val detail = if (tool.executionStartedAt != null) {
            "$UNAVAILABLE_REASON An earlier attempt started and its outcome is unknown; verify it before retrying."
        } else UNAVAILABLE_REASON
        return tool.copy(
            approvalState = ToolApprovalState.Denied(detail),
            output = listOf(UIMessagePart.Text(detail)),
        )
    }
}
