# Offline Mozilla translation source
This integration is original CLmA code; Omnify was consulted only to identify the public Android artifact. No GPL-covered Omnify code is included.

- [DuckDuckGo translate-kit 0.1.0 corresponding source](https://github.com/duckduckgo/translate-kit/tree/v0.1.0) (Apache-2.0); see [NOTICE](https://github.com/duckduckgo/translate-kit/blob/v0.1.0/NOTICE) and [third-party licenses and corresponding-source paths](https://github.com/duckduckgo/translate-kit/blob/v0.1.0/THIRD_PARTY_LICENSES.md) for the native binary.
- [Mozilla training and model source](https://github.com/mozilla/translations) (MPL-2.0); [official model registry](https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/db/models.json). Data files are not shipped in the APK. The registry lists the selected English-to-Simplified-Chinese variant as Release (COMET22 0.8628 on FLORES200-plus), and the selected Simplified-Chinese-to-English variant as Release Android. There is no claim of equal or superior quality versus ML Kit without a device test.
- Model and tokenizer files were downloaded directly from Mozilla and SHA-256 checked prior to pinning. The app only downloads on explicit action and performs inference without networking.
- Mozilla, Firefox, Bergamot and DuckDuckGo are used for provenance only; no endorsement is implied.
