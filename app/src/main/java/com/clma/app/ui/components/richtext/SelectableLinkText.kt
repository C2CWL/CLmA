package com.clma.app.ui.components.richtext

import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.withAnnotation
import androidx.core.net.toUri
import com.clma.app.R
import com.clma.app.ui.context.LocalToaster
import com.clma.app.utils.FileOpenUtil
import com.dokar.sonner.ToastType
import java.io.File
import kotlinx.coroutines.launch

/** Compose 的 LinkAnnotation 会吞掉长按事件，改用普通字符串注解，让 SelectionContainer 能正常复制。 */
internal const val SelectableLinkAnnotationTag = "clma:selectable-link"

/** 没有外部 provider 时静默；MarkdownBlock / MarkdownNew 会注入真实处理器。 */
val LocalMarkdownLinkClick = compositionLocalOf<(String) -> Unit> { {} }

internal fun AnnotatedString.Builder.withSelectableLink(
    url: String,
    block: AnnotatedString.Builder.() -> Unit,
) {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) {
        block()
    } else {
        withAnnotation(SelectableLinkAnnotationTag, trimmed) {
            block()
        }
    }
}

/** 返回 offset 命中的链接；链接末尾的下一个字符不算命中。 */
internal fun AnnotatedString.linkAt(offset: Int): String? {
    if (offset < 0 || offset >= length) return null
    return getStringAnnotations(SelectableLinkAnnotationTag, offset, offset)
        .firstOrNull { offset in it.start until it.end }
        ?.item
}

/**
 * 只对链接区域做点击跳转；长按交给 SelectionContainer，所以能直接选中复制。
 * [textLayoutResult] 由 Text 的 onTextLayout 回填，保证 inlineContent 的 offset 也正确。
 */
internal fun Modifier.selectableLinks(
    textLayoutResult: () -> TextLayoutResult?,
    annotatedString: AnnotatedString,
    onLinkClick: (String) -> Unit,
): Modifier = pointerInput(annotatedString, onLinkClick) {
    detectTapGestures { position ->
        val offset = textLayoutResult()?.getOffsetForPosition(position) ?: return@detectTapGestures
        annotatedString.linkAt(offset)?.let(onLinkClick)
    }
}

/**
 * 与 Markdown 原来的 INLINE_LINK 点击行为保持一致：工作区路径走宿主解析 + FileProvider，
 * 普通 http(s)/mailto 等交给系统，失败时用 Toast 提示。
 */
@Composable
internal fun rememberMarkdownLinkClickHandler(): (String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workspaceResolver = LocalWorkspaceImageResolver.current
    val toaster = runCatching { LocalToaster.current }.getOrNull()

    return remember(context, scope, workspaceResolver, toaster) {
        { raw ->
            val dest = raw.trim()
            if (dest.isNotEmpty()) {
                scope.launch {
                    val result = runCatching {
                        val workspacePath = ChatImagePaths.workspacePathOf(dest)
                        val hostFile = workspacePath
                            ?.let { workspaceResolver?.resolve(it) }
                            ?.let(::File)
                        when {
                            hostFile != null && hostFile.isFile ->
                                FileOpenUtil.open(context, hostFile).getOrThrow()

                            workspacePath != null ->
                                error("工作区里找不到该文件：$workspacePath")

                            else -> {
                                val uri = dest.toUri()
                                if (uri.scheme.isNullOrEmpty()) {
                                    FileOpenUtil.open(context, File(dest)).getOrThrow()
                                } else {
                                    FileOpenUtil.openUri(context, uri).getOrThrow()
                                }
                            }
                        }
                    }
                    result.onFailure {
                        val message = context.getString(R.string.attachment_open_failed)
                        if (toaster != null) {
                            toaster.show(message = message, type = ToastType.Error)
                        } else {
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
}
