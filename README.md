# CLmA

I use this as my Android AI chat app. You bring your own model accounts, or download an open-source model and run it on the phone. The assistant can also work with files, browse the web, generate images, and (if you allow it) control the screen or read things like SMS. Almost every one of those tools starts off. You turn the group on for that assistant, grant the Android permission, and many calls still ask you first.

This is a personal build, not an official client from any model vendor. It is derived from RikkaHub Agent · Pure.

This repository is private. Source code and prebuilt APKs are not publicly accessible; the app's built-in update check can no longer reach this repository's Releases anonymously.

## Models

Settings already lists the usual providers. Put in your own key, or add any OpenAI-compatible endpoint.

- International: OpenAI, Gemini, xAI, Mistral, OpenRouter, Vercel AI Gateway
- China: DeepSeek, Moonshot, Alibaba DashScope, Volcengine, Zhipu, StepFun, Tencent Hunyuan, MiniMax, Xiaomi MIMO, SiliconFlow
- Sign-in accounts: Codex (OpenAI OAuth), Grok, and Gemini OAuth (Google sign-in)
- On the phone: llama.cpp. The catalog has downloadable presets, including MiniCPM5, Qwen3, Qwen3-VL (with vision), and lighter Qwen3.5 and Nexus builds.

You can also configure a search provider and text-to-speech / speech recognition.

## Chat, images, and video

You can keep several assistants, each with its own model and prompt. Attach images, video, or files. If a model cannot take video, the app sends key frames instead. Text from other apps can be shared or selected into CLmA. There is a translation page.

In Translator, choose your configured model or on-device [Mozilla Bergamot](https://github.com/mozilla/bergamot-translator), integrated through [TranslateKit](https://github.com/duckduckgo/translate-kit). On supported 64‑bit devices running Android 9+, it translates English ↔ Simplified Chinese directly. Model packs download separately by direction (about 37–38 MB each), then translation runs on-device with no online fallback. This also applies to chat message translations.

Memory is off unless you turn it on. Long chats can be summarized automatically so they stay within the model's context.

There is a separate image page, and the assistant can generate or edit pictures in a chat. You pick an aspect ratio. Results show in the conversation and can be saved to the gallery. Video generation works the same way. It currently talks to DashScope Wanxiang, Volcengine Seedance, MiniMax Hailuo, Zhipu CogVideoX, and SiliconFlow. It usually takes a minute or two. You can pass a still as the first frame.

## Device tools

A new assistant only gets the current time. The rest is opt-in.

Screen automation uses CLmA's accessibility service (you enable that in system settings). Once both that and that tool group are on, the assistant can read the current screen, take a screenshot, tap, long-press, swipe, scroll, type into a field, wake the screen, and fire system actions such as Home, Back, Recents, or lock. Off by default.

Shizuku is a separate switch. Install the Shizuku app, start its service, and grant access in CLmA → Settings → Shizuku. The assistant can then run shell commands with ADB/shell privileges. That does not require root, and each command needs approval. If the phone is rooted and you started Shizuku as root, the same tool runs as UID 0; it does not assume that. This build has no separate `root_exec` tool. Starting a virtual display tries Shizuku first and, if that is not available, falls back to `su` on a rooted device.

For typing into other apps, install the companion agent-keyboard app (it must be signed with the same certificate as CLmA), set it as the current keyboard, and enable keyboard control. The assistant can then type, read the field, delete, move the cursor, and press keys. Writes need approval each time.

It can read contacts (name, numbers, email), the call log, and SMS if you enable those groups and grant the Android permissions. Those reads are treated as sensitive and go through the usual approval list. It can send an SMS itself (`SEND_SMS`, approval every time), or open the system composer so you press Send. It cannot place a phone call: there is no call tool and no `CALL_PHONE` permission. NFC read and write is also optional; the app has to be in the foreground to see a tag.

Other optional tools include files, the in-app browser, downloads, SSH, Termux, scheduled jobs, workflows, sub-agents, skills, MCP, and plugins. A scheduled job is confirmed before it is created.

The optional web server (off by default) only listens on `127.0.0.1` (port 8080 by default) and always requires an access password. Tool approvals are handled in the Android app. For access from another device, use an authenticated, encrypted tunnel that keeps the server-facing connection on loopback; there is no direct LAN listener.

## Usage, backup, and appearance

The stats page keeps token counts and an approximate cost, by day, model, provider, and purpose, including lifetime totals. Those totals are included in backups. You can export a local backup, back up to S3, or import from ChatBox or Cherry Studio.

Themes, fonts, chat layout, and light/dark mode are in settings. An optional edge bar sits on the screen so you can jump back to CLmA from another app.

## Privacy and logs

Talking to a cloud model sends the conversation to the provider you configured. You can mask things like phone numbers and emails before they leave the phone; that is off by default. The local preview of masking is not sent or saved. Text in documents attached to a message is checked; images and binary attachments are not.

CLmA encrypts the on-device chat database, main settings, and new automatic or pre-restore snapshots with keys protected by Android Keystore. This does not encrypt portable backups by default. A standard ZIP can contain provider credentials in settings and saved SSH credentials in the database. Enable [whole-backup encryption](docs/backup-archive-encryption.md) before sharing or uploading a backup that contains private data.

Once a local model is on the phone, that chat does not need a cloud model API. Downloading the weights still needs a network. CLmA does not ship sponsored relay providers.

Request logging is on by default. It records URL, method, headers (redacted), size, and response metadata, both in the Logs screen (an in-memory ring of recent entries) and in a rolling file under the app's private `files/logs` directory (`app.log`, rotated, about 1 MB). Prompt and response bodies are not stored unless you turn on Temporary body capture, which keeps a redacted preview in memory for up to 30 minutes and does not write those bodies to the file. Failed requests are always recorded, even if you turn the main switch off.

## Download

Official APKs are on [Releases](https://github.com/C2CWL/CLmA/releases), which are now private and require repository access.

- Package name: `com.clma.app`
- Android 8 and above
- Signing certificate SHA256: `580d1ab49c5330a53d8752cf320a6c1dfcedddc2d58ed00340673d5c15d772e5` (CN=CLmA, O=C2CWL). Use this fingerprint if you want to confirm the APK is signed with the same key.

## License

CLmA is released under [AGPL-3.0](LICENSE).

Upstream is RikkaHub Agent · Pure (AGPL-3.0). The line is [rikkahub/rikkahub](https://github.com/rikkahub/rikkahub) → [ExTV/rikkahub-agent](https://github.com/ExTV/rikkahub-agent) → [wuyhong715/rikkahub-agent-pure](https://github.com/wuyhong715/rikkahub-agent-pure). C2CWL has made a lot of changes on top of that.

https://github.com/C2CWL/CLmA
