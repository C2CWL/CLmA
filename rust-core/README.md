# CLmA retrieval

The Android CI job builds the Rust cdylib for arm64-v8a and x86_64 (API 26,
16 KiB ELF alignment). The same Cargo.lock is used for the Linux host JNI tests.
On the Ubuntu Actions runner with the Android NDK and rustup installed:

```sh
cd rust-core
rustup target add aarch64-linux-android x86_64-linux-android
cargo test --locked
cargo build --locked --release
bash build-android.sh
cd ..
./gradlew -PrustRetrieval :app:assembleClma :app:testClmaUnitTest
```

Without the Gradle property the app uses Kotlin. No Rust toolchain is needed in
that case. The library does not own files, persist data or keep JNI references.
One batch builds postings only for query terms, and returns scores in input order.
Kotlin owns the stop list, cold-memory case folding, chunk boundaries, ties and
excerpt policy. TOMC inputs with unsupported alphabets fall back as a whole.
The incremental TOMC agent index stays on the JVM. Cold-memory sessions reuse
chunks by exact content; they do not cache scores or skip reading files.

The 8 Ki–2 Mi UTF-16 code unit window is provisional, not a measured crossover.
The JVM test prints warm medians for a synthetic query, not Android timings.
Compare device p50/p95, Java allocations, peak RSS and APK size before widening
this window. Re-run parity tests when changing either tokenizer or BM25 formula.
