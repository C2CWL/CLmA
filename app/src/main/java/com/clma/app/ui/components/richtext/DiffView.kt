package com.clma.app.ui.components.richtext

import com.clma.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val DiffAddedColor = Color(0xFF4CAF50)
internal val DiffRemovedColor = Color(0xFFEF5350)

/** Number of added and removed lines in a unified diff. */
internal data class DiffStats(val additions: Int, val deletions: Int)

/** Counts lines starting with "+" or "-", ignoring the "+++"/"---" file headers. */
internal fun parseDiffStats(diff: String): DiffStats {
    var added = 0
    var removed = 0
    for (line in diff.lineSequence()) {
        if (line.startsWith("+++") || line.startsWith("---")) continue
        if (line.startsWith("+")) added++ else if (line.startsWith("-")) removed++
    }
    return DiffStats(added, removed)
}

/**
 * Shows unified diff text, coloring each line by its prefix. Scrolls horizontally; vertical
 * scrolling is left to the caller.
 *
 * @param maxLines maximum number of rendered lines; the rest becomes one "… +N lines" hint.
 * @param showFileHeader whether to show a leading "---"/"+++" file header pair.
 */
@Composable
fun DiffView(
    diff: String,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    showFileHeader: Boolean = true,
) {
    val allLines = remember(diff, showFileHeader) {
        val split = diff.lines()
        val hasHeader = split.size >= 2 && split[0].startsWith("---") && split[1].startsWith("+++")
        if (!showFileHeader && hasHeader) split.subList(2, split.size) else split
    }
    val visible = remember(allLines, maxLines) {
        if (maxLines < allLines.size) allLines.take(maxLines) else allLines
    }
    val hiddenCount = allLines.size - visible.size

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .horizontalScroll(rememberScrollState())
            .width(IntrinsicSize.Max)
            .padding(vertical = 4.dp),
    ) {
        for (line in visible) {
            DiffLine(line)
        }
        if (hiddenCount > 0) {
            Text(
                text = stringResource(R.string.ui_more_lines, hiddenCount),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

private enum class DiffLineKind { FILE_HEADER, HUNK, ADDED, REMOVED, CONTEXT }

private fun kindOf(line: String): DiffLineKind = when {
    line.startsWith("+++") || line.startsWith("---") -> DiffLineKind.FILE_HEADER
    line.startsWith("@@") -> DiffLineKind.HUNK
    line.startsWith("+") -> DiffLineKind.ADDED
    line.startsWith("-") -> DiffLineKind.REMOVED
    else -> DiffLineKind.CONTEXT
}

@Composable
private fun DiffLine(line: String) {
    val scheme = MaterialTheme.colorScheme
    val textColor: Color
    val background: Color
    when (kindOf(line)) {
        DiffLineKind.FILE_HEADER -> { textColor = scheme.onSurfaceVariant; background = Color.Transparent }
        DiffLineKind.HUNK -> { textColor = scheme.primary; background = Color.Transparent }
        DiffLineKind.ADDED -> { textColor = DiffAddedColor; background = DiffAddedColor.copy(alpha = 0.12f) }
        DiffLineKind.REMOVED -> { textColor = DiffRemovedColor; background = DiffRemovedColor.copy(alpha = 0.12f) }
        DiffLineKind.CONTEXT -> { textColor = scheme.onSurface; background = Color.Transparent }
    }
    Text(
        text = line.ifEmpty { " " },
        color = textColor,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        softWrap = false,
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .padding(horizontal = 8.dp),
    )
}
