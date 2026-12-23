package com.clma.app.data.sync

/** New exports only: existing archives must still accept their original passwords. */
internal enum class BackupPasswordIssue { INVALID_ARCHIVE_PASSWORD, MISSING_SECRETS_PASSWORD }

internal fun backupPasswordIssue(
    wholeArchive: Boolean,
    items: Collection<BackupItem>,
    entered: String,
): BackupPasswordIssue? = when {
    wholeArchive && !WholeBackupEncryption.acceptsPassword(entered) -> BackupPasswordIssue.INVALID_ARCHIVE_PASSWORD
    BackupItem.SECRETS in items && entered.isBlank() -> BackupPasswordIssue.MISSING_SECRETS_PASSWORD
    else -> null
}
