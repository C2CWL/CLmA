package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Full width row with a leading checkbox and the item [content] filling the rest.
 * The checkbox is shown only while [enabled]; it is checked when [key] is in [selectedKeys].
 * Tapping the checkbox reports [key] through [onSelectChange]; the caller owns the selection.
 */
@Composable
fun ListSelectableItem(
    key: Any,
    selectedKeys: List<Any>,
    onSelectChange: (Any) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (enabled) {
            Checkbox(
                checked = selectedKeys.contains(key),
                onCheckedChange = { onSelectChange(key) },
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}
