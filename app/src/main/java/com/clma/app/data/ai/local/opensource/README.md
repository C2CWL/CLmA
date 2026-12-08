# Offline Mozilla translation source
This integration is original CLmA code; Omnify was consulted only to identify the public Android artifact. No GPL-covered Omnify code is included.

- [DuckDuckGo translate-kit 0.1.0 corresponding source](https://github.com/duckduckgo/translate-kit/tree/v0.1.0) (Apache-2.0); see [NOTICE](https://github.com/duckduckgo/translate-kit/blob/v0.1.0/NOTICE) and [third-party licenses and corresponding-source paths](https://github.com/duckduckgo/translate-kit/blob/v0.1.0/THIRD_PARTY_LICENSES.md) for the native binary.
- [Mozilla training and model source](https://github.com/mozilla/translations) (MPL-2.0); [official model registry](https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/db/models.json). Data files are not shipped in the APK. The registry lists the selected English-to-Simplified-Chinese variant as Release (COMET22 0.8628 on FLORES200-plus), and the selected Simplified-Chinese-to-English variant as Release Android. English-to-Japanese and both German directions use the official Release packs; Japanese-to-English and both Korean directions use the compact Release Android packs. The compact variants use the registry’s base-memory architecture.
- Model and tokenizer files were downloaded directly from Mozilla and SHA-256 checked prior to pinning. The app only downloads on explicit action and performs inference without networking.
- Mozilla, Firefox, Bergamot and DuckDuckGo are used for provenance only; no endorsement is implied.

## Supported routes and storage

| Direct leg | Download (MB) | Installed (MB) |
| --- | ---: | ---: |
| English → Simplified Chinese | 36.7 | 49.9 |
| Simplified Chinese → English | 38.3 | 54.6 |
| English → Japanese | 36.2 | 49.6 |
| Japanese → English | 38.1 | 54.8 |
| English → Korean | 38.0 | 51.9 |
| Korean → English | 37.2 | 54.0 |
| English → German | 25.7 | 36.7 |
| German → English | 25.4 | 37.3 |

Between two non-English languages the engine runs two local models using English as the intermediate text. This costs an extra inference pass, and errors in the intermediate English can affect the final translation. Around 62–76 MB (decimal) would be downloaded for a Chinese pivot direction with neither leg installed. Existing packs are reused; no models, cloud fallback, or user text are fetched or transmitted by inference.
