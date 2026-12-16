package com.clma.app.ui.hooks

import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.clma.ai.ui.UIMessagePart
import kotlin.uuid.Uuid

/**
 * Draft of the chat input: the typed text, the attached media/files, and, while an existing
 * message is being edited, the id and original parts of that message.
 *
 * Attachments are shown in [messageContent]. When a message is loaded for editing, the original
 * order of all its parts (text included) is remembered so that sending the edit keeps text and
 * attachments interleaved the way they were, unless the user reorders the attachments.
 */
class ChatInputState {
    val textContent = TextFieldState()

    /** Attachments currently shown in the input, in display order. */
    var messageContent by mutableStateOf(listOf<UIMessagePart>())

    /** Id of the message being edited, or null when composing a new message. */
    var editingMessage by mutableStateOf<Uuid?>(null)

    private var userReorderedAttachments = false
    private var loadedParts: List<UIMessagePart>? = null
    private var loadedAttachmentUrls: Set<String> = emptySet()

    private val typedText: String get() = textContent.text.toString()

    private fun replaceText(text: String) = textContent.setTextAndPlaceCursorAtEnd(text)

    private fun forgetLoadedMessage() {
        userReorderedAttachments = false
        loadedParts = null
        loadedAttachmentUrls = emptySet()
    }

    fun clearInput() {
        replaceText("")
        messageContent = emptyList()
        editingMessage = null
        forgetLoadedMessage()
    }

    fun isEditing() = editingMessage != null

    fun setMessageText(text: String) = replaceText(text)

    fun appendText(content: String) = replaceText(typedText + content)

    /** Loads the parts of an existing message: its last text part goes into the field. */
    fun setContents(contents: List<UIMessagePart>) {
        val lastText = contents.lastOrNull { it is UIMessagePart.Text } as UIMessagePart.Text?
        replaceText(lastText?.text ?: "")
        messageContent = contents.withoutText()
        userReorderedAttachments = false
        loadedParts = contents
        loadedAttachmentUrls = contents.mapNotNullTo(mutableSetOf()) { it.localOrRemoteUrl() }
    }

    fun getContents(): List<UIMessagePart> {
        val text = typedText
        val original = loadedParts
        if (isEditing() && original != null) {
            return rebuildEditedMessage(original, text)
        }
        return if (text.isBlank()) messageContent else listOf(UIMessagePart.Text(text)) + messageContent
    }

    /**
     * Rebuilds an edited message from its original part list:
     * - the last original text part is replaced by the field text (dropped when blank);
     * - other original text parts stay where they were (dropped when blank);
     * - each original attachment slot takes the attachment still present at the same position,
     *   or, once the user has reordered attachments, the next attachment in display order;
     * - attachments added while editing are appended at the end.
     */
    private fun rebuildEditedMessage(original: List<UIMessagePart>, text: String): List<UIMessagePart> {
        val replacedTextIndex = original.indexOfLast { it is UIMessagePart.Text }
        val unused = ArrayDeque(messageContent)
        val result = mutableListOf<UIMessagePart>()

        original.forEachIndexed { index, part ->
            if (part is UIMessagePart.Text) {
                val kept = if (index == replacedTextIndex) text else part.text
                if (kept.isNotBlank()) {
                    result += if (index == replacedTextIndex) UIMessagePart.Text(text) else part
                }
                return@forEachIndexed
            }
            val taken = when {
                unused.isEmpty() -> null
                userReorderedAttachments -> unused.removeFirst()
                else -> unused.firstOrNull { it == part }?.also { unused.remove(it) }
            }
            if (taken != null) result += taken
        }
        if (replacedTextIndex < 0 && text.isNotBlank()) {
            result.add(0, UIMessagePart.Text(text))
        }
        result.addAll(unused)
        return result
    }

    fun moveAttachment(fromIndex: Int, toIndex: Int) {
        val attachments = messageContent
        if (fromIndex !in attachments.indices || toIndex !in attachments.indices) return
        userReorderedAttachments = true
        messageContent = attachments.toMutableList().also { list ->
            list.add(toIndex, list.removeAt(fromIndex))
        }
    }

    fun isEmpty(): Boolean = textContent.text.isBlank() && messageContent.isEmpty()

    private fun addAttachments(parts: List<UIMessagePart>) {
        if (parts.isEmpty()) return
        messageContent = messageContent + parts
    }

    fun addImages(uris: List<Uri>) = addAttachments(uris.map { UIMessagePart.Image(it.toString()) })

    fun addVideos(uris: List<Uri>) = addAttachments(uris.map { UIMessagePart.Video(it.toString()) })

    fun addAudios(uris: List<Uri>) = addAttachments(uris.map { UIMessagePart.Audio(it.toString()) })

    fun addFiles(uris: List<UIMessagePart.Document>) = addAttachments(uris)

    /**
     * True when removing [part] from the input may also delete its local file: only files that
     * were added in the input itself (file: URLs). Attachments that belong to the message being
     * edited are kept, because the conversation layer cleans those up by comparing old and new.
     */
    fun shouldDeleteFileOnRemove(part: UIMessagePart): Boolean {
        val url = part.localOrRemoteUrl() ?: return false
        if (!url.startsWith("file:")) return false
        return !isEditing() || url !in loadedAttachmentUrls
    }
}

private fun List<UIMessagePart>.withoutText(): List<UIMessagePart> =
    filterNot { it is UIMessagePart.Text }

private fun UIMessagePart.localOrRemoteUrl(): String? = when (this) {
    is UIMessagePart.Image -> url
    is UIMessagePart.Video -> url
    is UIMessagePart.Audio -> url
    is UIMessagePart.Document -> url
    else -> null
}
