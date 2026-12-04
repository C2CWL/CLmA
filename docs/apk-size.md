# CLmA APK size baseline

The official v6.0 ARM64 APK was measured directly from the GitHub release.
Its SHA-256 is `37af916b001be5c0ee97933d48fc0cbda43842e5a5a4d77d787b52762ffeff04`
and its physical size is 44,395,234 bytes (42.34 MiB).

| Payload | In APK | Uncompressed |
|---|---:|---:|
| All native libraries | 12.96 MiB | 30.82 MiB |
| llama/ggml/mtmd subset of native libraries | 3.59 MiB | 9.56 MiB |
| MuPDF subset of native libraries | 4.36 MiB | 9.01 MiB |
| DEX | 11.71 MiB | 27.38 MiB |
| Jieba dictionaries | 4.76 MiB | 13.11 MiB |
| Compiled resource table | 3.77 MiB | 3.77 MiB |
| Embedded web UI static files | 3.08 MiB | 11.88 MiB |

The launcher release already contains only ARM64; removing extra ABIs cannot
shrink that download. The native llama.cpp engine is about 8.5% of the APK and
ships as seven linked libraries. These numbers measure ZIP payloads; they are
not a prediction of what Android Settings reports for app, cache, and user data.

`python3 scripts/release/apk_size_guard.py path/to/existing.apk` prints the
breakdown without changing the APK. CI uses `--check` before uploading builds:
the ARM64 split must exist and not exceed 48 MiB, and any APK packaging the
ARM64 runtime must keep that runtime at or below 6 MiB compressed and 18 MiB
expanded. All APK variants still need the bundled JNI library for every ABI
they contain. x86_64 payloads are reported but do not have a guessed budget.
For an intentional size increase, measure the before/after build at the same
ABI and adjust the budget with the new breakdown and reason; do not copy an
universal or x86_64 APK size into the ARM64 baseline.

An optional runtime cannot be made the default from this baseline alone. A
future lean variant needs a published, immutable dependency bundle for the exact
APK build/ABI, SHA-256 and version checks before loading any library, and a
device test of both the installed bundle and the normal bundled fallback.
