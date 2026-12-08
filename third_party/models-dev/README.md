# Offline model context windows

The bundled table is generated from [models.dev](https://github.com/sst/models.dev/tree/84e51149820e52f5c17f9e4d19a9a5370a9664dc) (MIT). It contains published, positive total windows for selected mainstream text-in/text-out models from families available through CLmA's adapters. To regenerate, use Python 3.11+ with the desired upstream checkout:

```sh
python3 scripts/sync-model-context-catalog.py /path/to/models.dev \
  > ai/src/main/java/com/clma/ai/registry/UpstreamContextWindows.kt
```

A manual model setting and a window returned by model discovery take priority over the table. The global TOKENS mode retains its existing explicit ceiling. The app does not contact models.dev at runtime or change the wire ID. If a provider reports no limit, the offline value is an estimate: a relay, free route or account may use a smaller window. Unknown IDs and conflicting catalog entries are not estimated from similar names.

- [OpenAI API GPT-6.2 Sol](https://developers.openai.com/api/docs/models/gpt-6.2-sol): 1,050,000 total, 922,000 maximum input, 128,000 output. [Native Codex](https://learn.chatgpt.com/docs/models): Sol defaults to 500,000, Astra to 272,000, unless native discovery reports a window.
- [xAI Grok 4.7](https://docs.x.ai/developers/models/grok-4.7): 500,000.
- [DeepSeek model IDs](https://api-docs.deepseek.com/api/list-models/) and [window specifications](https://api-docs.deepseek.com/quick_start/pricing/): 1,000,000 for the named V4.1 Flash and V4 Pro variants.
- [Tencent Hy4 Flash release](https://developer.cloud.tencent.com/article/2787397) and [WorkBuddy offering](https://developer.cloud.tencent.com/techpedia/2753/22718): the exact WorkBuddy free route uses the upstream Hy4 Flash estimate, not a guarantee of routing quota. The opaque hy4std deployment is deliberately left unknown.
