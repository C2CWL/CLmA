# Local snapshots and restore safety

## Policy

- Automatic snapshots are opt-in: 24-hour interval, three archives, 256 MiB combined automatic archive budget.
- The backup page exposes intervals of 12/24/72/168 hours, retention of 1/3/5/10 archives and 128/256/512/1024 MiB budgets.
- A process foreground transition schedules one check after 15 seconds. Backgrounding cancels it. There is no periodic worker, foreground service, cloud transfer or persistent timer.
- Failures and interrupted attempts back off for 1/2/4/8/16/24 hours. No repeated notifications are emitted. The page exposes the unfinished-attempt status and last successful time.
- Automatic archives contain settings (always included by BackupManager), database, skills and assistant memory. Large attachment trees, workspaces, extra configuration stores and secret vaults are excluded.

## Storage and integrity

`LocalSnapshotStore` stores archives, manifests and device-local scheduler configuration under `Context.noBackupFilesDir/local-snapshots`. Configuration intentionally stays outside restored Settings/DataStore: importing an old backup must not overwrite this device's retention policy, retry timestamps or snapshot index. It is not another application-data backup format; every archive is created by the existing BackupManager.

Archives are written and synced in a preparing directory, verified, hashed with SHA-256, and published with an atomic rename. New encrypted archives are verified by authenticating the entire envelope. Legacy ZIPs are checked with RestoreQuota and ZIP CRC32. Restore rechecks the recorded size/hash and verifies the archive again before passing it to shared staging, which enforces the normal restore quotas. An unpublished replacement never causes pruning of older archives. Configuration uses a synced temporary file and atomic replacement.

Automatic archives share one count/byte budget. The latest pre-restore archive has a separate single-archive budget of the configured size. Steady-state archive space can therefore reach twice the budget; creation and restore also need temporary archive/staging space. Retention changes take effect after the next verified snapshot. Malformed configuration/manifests fail closed and are not silently discarded.

## Restore integration

`BackupManager.stageRestore` validates the incoming archive first, then saves current settings and the selected categories through the same createBackup path before publishing PendingRestore. Failure to create the safety archive aborts staging, including when automatic snapshots are disabled. Local, WebDAV and S3 restores all reach this hook. Chatbox/Cherry Studio additive imports are not covered.

The local snapshot tab lists automatic and pre-restore archives, asks for confirmation, stages the restore and shows the existing mandatory restart dialog. After restart, selecting the pre-restore archive provides a return path. The selected archive is pinned in cache before staging because publishing its replacement safety copy can prune its original directory.

New automatic and pre-restore snapshots encrypt the entire archive. The installation's random snapshot password is wrapped by Android Keystore; it is not requested from the user or persisted in plaintext. Previously created ZIP snapshots remain readable and are not retroactively encrypted. Clearing app data or uninstalling destroys this recovery path, so keep a separately encrypted off-device backup when needed. Existing secret imports merge entries; rollback does not remove newly added secret names. File restore follows existing PendingRestore semantics and is not an exact directory mirror.

## Verification

`LocalSnapshotStoreTest` exercises the real store with temporary directories and real ZIP archives: configuration round-trip/defaults, publication/reopening, hash and CRC corruption, missing settings, cancellation cleanup, traversal rejection, oversize rejection, separate retention pools, combined byte retention, due scheduling and capped backoff.

The [Native privacy regressions workflow](../../.github/workflows/native-privacy-regressions.yml) runs the Keystore round-trip and restore tests on a disposable, offline Android 14 emulator. It runs for relevant pull requests, weekly on the default branch, and on demand. The full restore/restart UI is not covered by these data-layer tests; do not validate destructive restores on a user's live data.
