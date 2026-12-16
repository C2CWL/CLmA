package com.clma.app.ui.hooks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** State of an edit dialog: whether it is open and the value being edited. */
interface EditState<T> {
    var isEditing: Boolean
    var currentState: T?

    fun open(initialState: T)

    fun confirm()

    fun dismiss()
}

private class EditStateHolder<T>(
    private val editingFlag: MutableState<Boolean>,
    private val editedValue: MutableState<T?>,
    private val onConfirm: (T) -> Unit,
) : EditState<T> {
    override var isEditing: Boolean by editingFlag

    override var currentState: T? by editedValue

    override fun open(initialState: T) {
        editingFlag.value = true
        editedValue.value = initialState
    }

    /** Applies the edited value, if there is one, then closes and clears the dialog. */
    override fun confirm() {
        val value = editedValue.value ?: return
        onConfirm(value)
        close()
    }

    override fun dismiss() = close()

    private fun close() {
        editingFlag.value = false
        editedValue.value = null
    }
}

@Composable
fun <T> useEditState(
    onUpdate: (T) -> Unit
): EditState<T> {
    val editingFlag = remember { mutableStateOf(false) }
    val editedValue = remember { mutableStateOf<T?>(null) }
    return EditStateHolder(editingFlag, editedValue, onUpdate)
}

/** Shows [content] with the edited value while the dialog is open and has a value. */
@Composable
fun <T> EditState<T>.EditStateContent(
    content: @Composable (value: T, updateValue: (T) -> Unit) -> Unit
) {
    if (!isEditing) return
    val value = currentState ?: return
    content(value) { newValue -> currentState = newValue }
}
