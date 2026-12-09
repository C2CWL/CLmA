package com.clma.app.ui.components.miuix

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBar as MiuixSearchBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Search

/** Filters the caller's list in place while keeping the query when editing ends. */
@Composable
internal fun MiuixInlineSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    clearLabel: String? = null,
) {
    val focusManager = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    fun setEditing(expanded: Boolean) {
        if (!expanded) focusManager.clearFocus()
        editing = expanded
    }

    MiuixSearchBar(
        modifier = modifier.fillMaxWidth(),
        expanded = editing,
        onExpandedChange = ::setEditing,
        inputField = {
            InputField(
                modifier = Modifier.semantics {
                    contentDescription = label
                    onClick {
                        setEditing(true)
                        true
                    }
                },
                query = query,
                // InputField may emit an empty query as it collapses.
                onQueryChange = { if (editing) onQueryChange(it) },
                onSearch = { setEditing(false) },
                expanded = editing,
                onExpandedChange = ::setEditing,
                label = label,
                leadingIcon = {
                    MiuixIcon(
                        imageVector = MiuixIcons.Basic.Search,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty() && clearLabel != null) {
                        MiuixIconButton(onClick = { onQueryChange("") }) {
                            MiuixIcon(HugeIcons.Cancel01, contentDescription = clearLabel)
                        }
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }
                },
            )
        },
        content = {},
    )
}
