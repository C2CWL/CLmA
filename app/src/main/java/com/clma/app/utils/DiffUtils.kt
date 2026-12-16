package com.clma.app.utils

import com.github.difflib.DiffUtils
import com.github.difflib.UnifiedDiffUtils

fun generateUnifiedDiff(
    oldText: String,
    newText: String,
    path: String,
    contextLines: Int = 3,
): String? {
    if (oldText == newText) return null
    val before = oldText.lines()
    val patch = DiffUtils.diff(before, newText.lines())
    if (patch.deltas.isEmpty()) return null

    return UnifiedDiffUtils.generateUnifiedDiff(
        "a/$path", "b/$path", before, patch, contextLines
    ).joinToString("\n")
}
