# Context compaction and tool output

CLmA separates three limits: the chat model's input capacity after output reserve, the user's automatic-compaction trigger, and a device byte ceiling for assembling requests. A fixed trigger does not set the summary model's context length. If that model has no declared or catalog window, summary planning uses 8,192 tokens.

- Summarize an eligible old prefix once per ordinary turn. Keep the active turn and tool-call pairs intact. If the outgoing request is still under pressure, prune recoverable tool results without rewriting the chat. Process older results before the recent tail; only touch the recent tail if necessary. Retain a head/tail preview and a paged read handle. Crossing a soft trigger does not by itself reject a request. Apply the projected-input and byte checks to both streaming and non-streaming sends, including stream continuations.
- Plan summary chunks and output against the summary model's window. Recheck the full rendered prompt before each request. Bound retries when a provider reports a lower window or truncates its output. Keep recent execution outcomes in a size-limited ledger; older source messages remain searchable.
- Preserve spilled files still referenced by messages, summaries or favorite snapshots. Startup cleanup removes unreferenced spills older than seven days; it does not erase the directory. A backup that needs those files must include the **Tool outputs** item in addition to the database. A previous version's already-deleted spill cannot be reconstructed.

## Fast summary

Select **Fast summary** under **Settings → Runtime & Context → Compaction → Compaction engine**. It is opt-in and applies to both manual and automatic compaction. The chosen compression model receives a single summary request: either the selected prefix with bounded tool results, or source-linked excerpts selected locally if that prefix does not fit. The recent raw tail and original chat remain intact. The same summary prompt and deterministic tool/state records still apply.

Fast mode trades exhaustive coverage for fewer requests. It does not split, retry as map-reduce, or install an invalid summary. If the model window is too small for the important evidence, choose a larger-window compression model or use the existing **TOMC + online** mode. This is text summarization, not the OpenAI Responses native compact endpoint.

## OpenAI native Compact

**OpenAI native Compact** is a separate opt-in engine. Both manual and automatic compaction use the current chat model on the official OpenAI Responses API, not the separately configured summary model. The app sends the older prefix to `POST /v1/responses/compact`, stores the entire replacement window separately, and prepends its items unchanged to subsequent Responses input. Recent raw messages and the original chat remain intact. The server controls the output length; the app does not turn the returned encrypted item into prose or log its contents.

The engine does not use Codex OAuth, Chat Completions, or compatible relays, and is unavailable with cloud text masking enabled. If this connection cannot compact the prefix, the previous context is kept; there is no automatic switch to another engine. When the engine or connection changes, the saved native window is not sent to the new route. A single API key is required; changing the key, organization, or project restores a raw view. Request-body logging is disabled for both Compact and replay. Compact endpoint usage is tracked separately from the estimated size of the replacement window.

Design references: [OpenClaw session pruning](https://docs.openclaw.ai/concepts/session-pruning) separates request-only pruning from rewriting conversation history; [Claude Code context management](https://code.claude.com/docs/en/how-claude-code-works) keeps the work state and important decisions in the summary instead of replaying all tool chatter; [Codex configuration](https://learn.chatgpt.com/docs/config-file/config-reference) exposes separate context-window and auto-compact settings. CLmA retains its existing manual compaction and user-controlled settings rather than copying another agent's numeric defaults.

## Continuing in a fresh chat

In a regular conversation, open **Conversation settings → Continue in a new chat** or send an explicit request such as “换个新对话继续” or “Continue in a new chat”. Add a focus after `:` to prioritize a particular unfinished task. CLmA drafts a note from recent messages, a valid saved text summary when available, and relevant earlier excerpts selected on device. The note should say what remains, what to do first, and how to verify it, without replaying the old conversation. This works with the progress card and cold memory off.

Review or edit the draft before choosing **Create and open**. The text opens in the new composer unsent. The new chat belongs to the same assistant, keeps the same chat/Agent mode, and does not copy messages, attachments, approvals, or the old context window. Canceling or simply copying the note does not create a chat. Handoff never dispatches a sub-agent.
