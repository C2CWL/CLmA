package com.clma.app.data.ai

import com.clma.app.data.datastore.CompactionEngine

internal enum class CompactionOutcomeReason {
    NO_OLDER_RAW,
    NO_NEW_GROWTH,
    NOT_IN_PROJECTED_INPUT,
    CIRCUIT_OPEN,
    IDLE_VIEW_CHANGED,
    NO_HYBRID_EVIDENCE,
}

internal fun completedCompactionEngine(configured: CompactionEngine, keptEvidence: Boolean): CompactionEngine =
    if (configured == CompactionEngine.HYBRID && !keptEvidence) CompactionEngine.MODEL else configured
