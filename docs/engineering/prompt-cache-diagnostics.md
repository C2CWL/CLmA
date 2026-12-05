# Diagnosing a low first-round cache hit

Enable **Prompt cache diagnostics** on the logs page; full HTTP bodies are not needed. With
one provider and model, send short messages in two new chats in quick succession. Filter
for `PromptCachePrefix` and pair each request line with its usage line by `request=`.

For Responses API requests (including Grok), `instructionsBytes`, `toolsBytes`,
`inputItemBytes`, and `userItemBytes` are serialized UTF-8 byte sizes, **not** token counts.
Item sizes sum the individually encoded items without the outer array delimiters and count
at most `measuredItems` (capped at 1,024). `systemInputBytes` reports the upstream system
assembly inputs (the cold-memory index is part of `addendum`); it does not sum to the final
`instructionsBytes`, which includes formatting and request transformations.

- `previous=` identifies the preceding trace in the same conversation. Input-prefix counts
  compare array items, independently of `instructionsChanged`, `toolsChanged` and
  `optionsChanged`.
- When a chat has no same-session baseline, `reference=` may point to the last captured chat
  on the same local provider, configured endpoint and wire model. Only system instructions,
  tools and selected options are compared across sessions, not conversation items.
- Check `systemInputsChanged` for changed assembly inputs. If it is `none` but
  `instructionsChanged=true`, the final instructions changed outside those measured inputs.
- `cacheHit=0` is an explicit zero; `cacheHit=unreported` means no count was supplied to the
  client. `cacheMiss=unreported` does not imply zero misses.

The tracker is process-local and bounded. A local reference does not prove the proxy used
the same upstream account, route or cache. If static blocks match but the provider reports
low hits, investigate the gateway or backend rather than assuming the app rewrote its prefix.

## Low hits in an active conversation

Pair each request's prefix line with its cache usage line. A `rewrite` with
`toolProjection=added` is local history compaction, not a cache failure on an
unchanged request. Long `read_app_logs` pages are now spilled before their
first use when the spill reader is available; the preview retains the original
live-log cursor and the saved snapshot can be searched by line. This does not
rewrite log pages already in history or disable context-pressure recovery.
An early `user` → `user` rewrite can also come from request-only image aging:
adding a user turn may replace a much earlier attachment with a reference.

If the request is `append` or `identical` and tool definitions, instructions and
options are unchanged, check the absolute hit count, not only the ratio. New
input can lower coverage without reducing the cached prefix. An actual drop
under these conditions calls for checking cache residency and upstream routing;
a matching client prefix doesn't guarantee an upstream cache hit.

## Cross-turn cache reuse on compatible Chat Completions gateways

For a gateway that preserves late system messages, enable **Keep memory out of the cached
prefix** in its provider settings. Only hot memories and the cold-memory index move; they
remain request-only system context. Assistant instructions, the trusted addendum and
runtime policy stay in the leading prompt. Responses and OpenRouter keep the existing layout.
The first request after turning this on can be cold because the layout changes once.

To validate, keep the same model, tools and conversation. Change a memory between two user
turns and compare the **first** request for each turn, not aggregate tool-step hits. The leading
system message and retained history should remain unchanged; confirm cache usage with the
provider. This does not change context-compaction thresholds or guarantee cache retention.

### Compare the first requests of two new chats

While the existing cache diagnostics switch is on, open two independent chats
without restarting the app. Use the same provider, route, model, assistant,
tools and input text. Find the two `firstChatStage=opening_turn` entries, then
match each entry's `request` to its cache usage line. That stage is a client
hint (no prior transcript in the unprojected chat and step zero), not proof of
a brand-new provider cache. Resuming a chat after an app restart therefore
does not establish a fresh-chat baseline.

- `firstRef` points to an earlier opening request on the same effective route,
  not to history included in the new chat. `firstRefAgeMs` is elapsed time in
  this process. A tool continuation never replaces that reference.
- `wireLeadSystemBytes`, `wireTailSystemBytes`, `wireInstructionsBytes`,
  `wireToolBytes` and `wireUserBytes` describe bytes from the serialized
  client request, not tokens. `wireSystemSections` breaks down known portions
  of system prompt assembly.
- `firstRefLeadingSystemChanged`, `firstRefInstructionsChanged`,
  `firstRefSystemInputsChanged`, `firstRefToolsChanged` and
  `firstRefOptionFields` identify which sections differ. The common wire-item
  count and first differing item/role do not estimate a provider's token match.
- `cacheRoutingHint` only indicates whether a cache key was present;
  `cacheCoveragePct` uses the provider-reported hit count. It is
  `unreported` when the provider omits it, not zero. Matching wire data does
  not prove the provider used the same cache shard or retained the entry.

No request text, URLs, API keys, header values or cache key values are emitted.

### Tool continuations

The chat UI can show several model responses as one assistant bubble. On the
wire, tool calls from each response stay in their own batch: later tool-only
responses append to the transcript instead of extending a previously sent
assistant `tool_calls` item. Parallel calls in one response still share a batch.

A `toolProjection=added` rewrite is a separate event: a previously sent result
was replaced by a spill reference. Compare both cached and total input tokens;
compaction can lower total input while temporarily reducing cache coverage.

### Native OpenAI Responses

For chat requests sent directly to the official OpenAI Responses endpoint on
GPT‑6.2 and newer, CLmA places the leading trusted instructions in the first
`developer` input item. Only turn-local memory and its cold-index references
are sent as top-level `instructions`; OpenAI appends these after input and bills
them uncached. This keeps the preceding input eligible for reuse when only
memory changes. The wire diagnostics still compare `input` and the top-level
instructions separately. Older models, unknown gateways, and explicit request
overrides retain the prior layout. Changing tools or earlier input items can
still reduce cache hits. See [OpenAI's prefix guide](https://developers.openai.com/api/docs/guides/keep-prefix-unchanged#how-to-update-integrations-to-avoid-prefix-changes).
