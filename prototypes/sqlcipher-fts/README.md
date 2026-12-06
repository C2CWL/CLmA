# CLmA SQLCipher / Chinese FTS compatibility probe

This prototype never reads, converts, alters, or packages app data. Run it only on Linux
x86_64 in a developer workspace, using committed assets from CLmA. It creates synthetic
SQLite files in a temporary directory, then removes them. There is no app branch,
runtime setting, credential, API call, or migration implied by this result.

## Repeat

- Host differential test: `./run.sh host` with GCC/Clang, make, OpenSSL development
  headers, curl, unzip, tar, Python (standard SQLite), and a Linux userspace
  compatible with the upstream Ubuntu 22.04 tokenizer release.
- Exact Android dependency test: with a dedicated running Android 14 x86_64
  emulator and Android NDK installed on a Linux x86_64 host, set
  `ANDROID_SERIAL=emulator-5554 ANDROID_NDK_HOME=<sdk>/ndk/<installed>`, then
  run `./run.sh android`. It rejects physical devices and other API/ABI versions.
  Only a synthetic native probe, the exact committed Android tokenizer, the SQLCipher
  library from the official SQLCipher AAR, and CLmA's dictionary enter the guest.
  Output databases are synthetic and removed from host and guest.

The host dependency is **not** the Android library. The CLmA x86_64 tokenizer
SHA-256 is `c14959df728630ae391c081106056b5c2ee2dead3abe0a98ec794e9fa7c778e9`,
and its Bionic imports prevent a direct glibc load. Even the official Simple v0.7.1
Android binary has a different SHA-256; it is not substituted by the Android probe.
Download hashes are pinned in the script. The Android SQLCipher AAR hash matches
Maven Central's published SHA-256; the host Simple ZIP hash matches GitHub's release
asset digest.

## What it checks

The probe uses the C SQLite extension API only, loading the one fixed local bundle
path after SQLCipher key setup. It then switches off C extension loading and checks
that the SQL loader cannot report success. No UI, SQL command line or extension path
is supplied by callers. For a live implementation, pin and guard the canonical
app packaged path on every connection; do not expose an arbitrary path or enable
the SQL-level loader.

A plaintext baseline and keyed connections must produce the same Chinese Jieba
match and exact highlighted snippet from the appended FTS fixture. JSON1 output
and regeneration selection remain intact. The probe rejects plaintext headers or
fixture text in the encrypted database and active WAL, checks MAC/integrity after
keyed reopen, and verifies wrong-key and no-key connections cannot read the file.
Ordinary SQLite independently rejects both keyed files. The plaintext → keyed →
portable sequence uses `sqlcipher_export()`; version metadata is explicitly
restored rather than assumed from the snapshot operation.

## Status and production gates

- **Host passed** on glibc, SQLCipher 4.21.0, upstream Linux Simple v0.7.1,
  the repo dictionary, and ordinary Python SQLite. The portable snapshot is
  readable and retains the sample row plus `user_version`.
- **Exact Android smoke still pending.** The current workspace has no Android
  emulator/ADB/NDK or KVM. The official Android x86_64 SQLCipher library exports
  required functions and includes FTS5 and codec compile options, which is not a
  runtime result. Run the exact Android probe before changing the app factory.
- **Room migration still pending.** After guest proof, add the Android-side native
  connection hook for the app-packaged extension and provide evidence for every
  pool connection (including readers). Retain schema/identity hashes, every
  message/alternative/selection and FTS queries, checkpoint committed WAL, compare
  to the staged encrypted copy, and swap only after verification. File/sidecar
  swaps need a durable recovery journal and failed-key/failed-copy interruption
  tests. Test real Room/Jieba, `DatabaseBackup`, restore/relaunch, attachment
  references, and existing synthetic request-shape tests on Android x86_64 and
  arm64; emitting unchanged bytes is not inferred from the CLI probe.

Sources: [SQLCipher v4.21.0](https://github.com/sqlcipher/sqlcipher/releases/tag/v4.21.0),
[SQLCipher Android](https://github.com/sqlcipher/sqlcipher-android),
[SQLite scoped extension loading](https://sqlite.org/c3ref/enable_load_extension.html),
[Simple release](https://github.com/wangfenjin/simple/releases/tag/v0.7.1).
