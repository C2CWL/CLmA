# CLmA plugin source and package adapters

CLmA plugin discovery is designed for more than one ecosystem. DSH Go is only one source adapter.

## Source adapters

A source adapter reads an external registry and normalizes results into `PluginMarketEntry`.

Current sources:

- DSH Go public API V2: `https://dsh-go.pages.dev/api/v2/packages`, `/api/v2/search`.
- GitHub topic discovery: repositories tagged `clma-plugin`.

Adding a source means implementing `PluginMarketSourceAdapter`; the settings UI and package adapter registry do not need ecosystem-specific branches.

## Package adapters

A package adapter answers one question: what can CLmA safely do with this normalized entry?

| Package kind | Install in CLmA | Next step |
| --- | --- | --- |
| native APK | yes | install through Settings → Plugins |
| DSH Go package | no | run through external `dsh` CLI |
| GitHub repository | no | review source and adapt it |
| unknown | no | build a native plugin manually |

The conversion layer keeps package-format decisions out of the UI and out of the source adapters.

## Runtime adapters

A runtime adapter is a separate, non-executing decision layer. It answers what would be needed to run an entry:

| Runtime | Executable in CLmA today | Meaning |
| --- | --- | --- |
| native APK | yes | existing `PluginRepository` loader |
| dsh CLI | no | external DSH runtime only |
| JS runtime | no | planned CLmA JS/TS adapter |
| source only | no | repository discovery only |

JS/TS entries are normalized as `JS_TS_PACKAGE`, shown as requiring a runtime adapter, and never passed to `PluginRepository.install`. This PR does not add a JS engine, does not compile TypeScript at runtime, and does not execute external code.

## Conversion boundary

Automatic JS/TS-to-APK conversion is not a simple repack step. A real converter needs:

- a JS/TS runtime adapter compatible with the plugin ecosystem;
- a permission and tool bridge that maps host capabilities into the guest runtime;
- a reproducible APK build pipeline, preferably CI-driven;
- install-time manifest validation and a dedicated security review.

Until that exists, discovery entries are labeled honestly and are never passed to the native APK installer.

## Trust model

- `verified` is source-provided metadata, not a CLmA trust decision.
- Publisher, repository, source label, and adapter decision are shown to the user.
- Market discovery never downloads code automatically.
- Native APK installation remains a separate explicit user action.

## One-click install path

GitHub topic results in the first release lookup window may expose a native APK asset. Those entries are marked `DIRECT_APK`; the settings page then offers a one-click install button.

The flow is:

1. Download the APK asset into app-private storage.
2. Verify GitHub-provided SHA-256 digest when available, with a 50 MB size cap.
3. Pass the temporary file to `PluginRepository.install`, which reads `clma-plugin.json`, validates id/version/entry, checks host version, copies the APK into the plugin directory, and loads it.
4. Delete the temporary download.

This flow still requires a confirmation dialog because plugins run inside the host process. DSH Go packages remain external-runtime entries and never enter this installer.


## CLmA compatible source

`CuratedRegistrySourceAdapter` reads `assets/clma-compatible-catalog.json`. It lists only entries CLmA can use today:

- `mcp` → `REGISTER_MCP`: CLmA registers the announced MCP endpoint and calls it in-process; no external app is opened.
- `native-apk` → the existing native installer path.
- `external-only` → command only; never passed to `PluginRepository.install`.

The catalog is metadata-only. Adding an entry does not bundle or execute third-party code. Each entry carries publisher, source link, endpoint and a risk note, and registration still requires an explicit confirmation dialog.
