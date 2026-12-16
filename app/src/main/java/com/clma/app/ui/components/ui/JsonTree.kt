package com.clma.app.ui.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.ui.theme.JetbrainsMono
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowRight01

private val STRING_COLOR = Color(0xFF6A8759)
private val BOOLEAN_COLOR = Color(0xFFCC7832)
private val NUMBER_COLOR = Color(0xFF6897BB)

/**
 * Collapsible tree view of JSON. Containers above [initialExpandLevel] start expanded.
 * Tapping a string value opens a bottom sheet with the raw string.
 */
@Composable
fun JsonTree(
    json: JsonElement,
    modifier: Modifier = Modifier,
    initialExpandLevel: Int = 1
) {
    var sheetText by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.horizontalScroll(rememberScrollState())) {
        JsonNode(json, null, 0, initialExpandLevel) { sheetText = it }
    }

    sheetText?.let { content ->
        ModalBottomSheet(
            onDismissRequest = { sheetText = null },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            Text(
                text = content,
                fontFamily = JetbrainsMono,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun JsonNode(
    element: JsonElement,
    key: String?,
    depth: Int,
    initialExpandLevel: Int,
    onStringClick: (String) -> Unit
) {
    when (element) {
        is JsonObject -> JsonContainerNode(
            key = key,
            depth = depth,
            initialExpandLevel = initialExpandLevel,
            open = "{",
            close = "}",
            collapsedSummary = "{ ... } (${element.size})",
            children = element.entries.map { it.key to it.value },
            onStringClick = onStringClick,
        )
        is JsonArray -> JsonContainerNode(
            key = key,
            depth = depth,
            initialExpandLevel = initialExpandLevel,
            open = "[",
            close = "]",
            collapsedSummary = "[ ... ] (${element.size})",
            children = element.mapIndexed { index, child -> index.toString() to child },
            onStringClick = onStringClick,
        )
        is JsonPrimitive -> JsonLeafRow(key, depth) {
            ValueText(
                primitive = element,
                onClick = if (element.isString) ({ onStringClick(element.contentOrNull ?: "") }) else null,
            )
        }
        is JsonNull -> JsonLeafRow(key, depth) {
            Text(text = "null", fontFamily = JetbrainsMono, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun JsonContainerNode(
    key: String?,
    depth: Int,
    initialExpandLevel: Int,
    open: String,
    close: String,
    collapsedSummary: String,
    children: List<Pair<String, JsonElement>>,
    onStringClick: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(depth < initialExpandLevel) }
    val stateDesc = stringResource(if (expanded) R.string.code_block_collapse else R.string.code_block_expand)
    Column {
        Row(
            modifier = Modifier
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    stateDescription = stateDesc
                }
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (expanded) HugeIcons.ArrowDown01 else HugeIcons.ArrowRight01,
                contentDescription = stateDesc,
                modifier = Modifier
                    .padding(start = (depth * 16).dp)
                    .size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            KeyPrefix(key)
            Text(
                text = if (expanded) open else collapsedSummary,
                fontFamily = JetbrainsMono,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically(), exit = shrinkVertically()) {
            Column {
                for ((childKey, child) in children) {
                    JsonNode(child, childKey, depth + 1, initialExpandLevel, onStringClick)
                }
                Row(modifier = Modifier.padding(start = (depth * 16 + 14).dp)) {
                    Text(
                        text = close,
                        fontFamily = JetbrainsMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun JsonLeafRow(key: String?, depth: Int, value: @Composable () -> Unit) {
    Row(
        modifier = Modifier.padding(start = (depth * 16 + 14).dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyPrefix(key)
        value()
    }
}

@Composable
private fun KeyPrefix(key: String?) {
    if (key == null) return
    Text(text = "\"$key\"", fontFamily = JetbrainsMono, color = MaterialTheme.colorScheme.primary)
    Text(": ", fontFamily = JetbrainsMono)
}

/** Escapes backslash, newline, carriage return and tab for display inside quotes. */
internal fun escapeJsonStringForDisplay(content: String): String = buildString(content.length) {
    for (c in content) {
        when (c) {
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(c)
        }
    }
}

@Composable
private fun ValueText(primitive: JsonPrimitive, onClick: (() -> Unit)? = null) {
    val text: String
    val color: Color
    when {
        primitive.isString -> {
            text = "\"" + escapeJsonStringForDisplay(primitive.contentOrNull ?: "") + "\""
            color = STRING_COLOR
        }
        primitive.booleanOrNull != null -> {
            text = primitive.content
            color = BOOLEAN_COLOR
        }
        primitive.longOrNull != null || primitive.doubleOrNull != null -> {
            text = primitive.content
            color = NUMBER_COLOR
        }
        else -> {
            text = primitive.content
            color = MaterialTheme.colorScheme.onSurface
        }
    }
    Text(
        text = text,
        fontFamily = JetbrainsMono,
        color = color,
        textDecoration = if (onClick != null) TextDecoration.Underline else null,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}
