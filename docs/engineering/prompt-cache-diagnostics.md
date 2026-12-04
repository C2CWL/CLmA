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
