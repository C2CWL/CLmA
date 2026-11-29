package com.clma.app.service

import java.util.concurrent.ConcurrentHashMap
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

/**
 * 生成中插话的暂存队列（per-conversation）。
 *
 * 与 [com.clma.app.data.ai.tools.ConversationInjections] 的区别：那里的通知是
 * request-only 的（不渲染、不持久化），而插话是**真实的用户消息**——GenerationLoop
 * 在下一次模型请求前把它并入 messages 并 emit，于是它既进入请求上下文，也作为普通
 * 用户气泡落盘。
 *
 * 为什么需要队列而不是直接写 conversation：生成期间 ChatService 会用
 * `updateCurrentMessages(chunk.messages)` 整体对齐消息列表，外部写入会被下一次
 * chunk 回写覆盖。由 GenerationLoop 自己把消息并入 messages 再 emit，顺序才是确定的。
 *
 * 生命周期：进程内有效。未被消费的条目在本轮结束时由 ChatService 转成普通排队消息，
 * 不会丢。撤销入口跟随队列本身，不随 ChatVM 存活——切换对话后 VM 重建仍能撤销。
 */
object ConversationSteers {

    /** 单会话最多暂存的插话数；超出丢最旧，避免放弃的会话无限累积。 */
    private const val MAX_PENDING = 8

    /** 一条待并入当前回合的插话；保留用户输入原文，撤销时原样放回输入框。 */
    private data class PendingSteer(
        val message: UIMessage,
        val originalContent: List<UIMessagePart>,
    )

    /** 当前可撤销的插话（每会话一条：最新入队且尚未消费的那条）。 */
    data class UndoInterject(val id: Uuid, val content: List<UIMessagePart>)

    private val byConv = ConcurrentHashMap<Uuid, ArrayDeque<PendingSteer>>()

    private val _undoByConv = MutableStateFlow<Map<Uuid, UndoInterject>>(emptyMap())
    val undoByConv: StateFlow<Map<Uuid, UndoInterject>> = _undoByConv.asStateFlow()

    /** 暂存一条待并入当前回合的用户消息。 */
    fun push(conversationId: Uuid, message: UIMessage, originalContent: List<UIMessagePart>) {
        val deque = byConv.computeIfAbsent(conversationId) { ArrayDeque() }
        synchronized(deque) {
            deque.addLast(PendingSteer(message, originalContent))
            while (deque.size > MAX_PENDING) deque.removeFirst()
            publishUndo(conversationId, deque)
        }
    }

    /** 当前有多少条待消费的插话（0 表示没有）。 */
    fun pendingCount(conversationId: Uuid): Int {
        val deque = byConv[conversationId] ?: return 0
        return synchronized(deque) { deque.size }
    }

    /** 原子取走全部待消费插话（按入队顺序），并清空该会话的队列。 */
    fun drain(conversationId: Uuid): List<UIMessage> {
        val deque = byConv[conversationId] ?: return emptyList()
        return synchronized(deque) {
            if (deque.isEmpty()) return emptyList()
            val out = deque.map { it.message }
            deque.clear()
            publishUndo(conversationId, deque)
            // 不 remove key：与并发 push 的 computeIfAbsent 竞态时，删掉 key 会让新消息进入
            // 一个已被移除的 deque 而永久丢失。空 deque 由 clear() 回收。
            out
        }
    }

    /** 按消息 id 撤销一条尚未消费的插话；已并入生成的消息无法撤销。 */
    fun remove(conversationId: Uuid, messageId: Uuid): Boolean {
        val deque = byConv[conversationId] ?: return false
        return synchronized(deque) {
            val iterator = deque.iterator()
            var removed = false
            while (iterator.hasNext()) {
                if (iterator.next().message.id == messageId) {
                    iterator.remove()
                    removed = true
                    break
                }
            }
            if (removed) publishUndo(conversationId, deque)
            // 不 remove key：与并发 push 的 computeIfAbsent 竞态时，删掉 key 会让新消息进入
            // 一个已被移除的 deque 而永久丢失。
            removed
        }
    }

    /** 该插话是否仍在队列中，便于 UI 在它被消费后收起撤销入口。 */
    fun contains(conversationId: Uuid, messageId: Uuid): Boolean {
        val deque = byConv[conversationId] ?: return false
        return synchronized(deque) { deque.any { it.message.id == messageId } }
    }

    /** 丢弃该会话所有未消费的插话（用户主动停止生成时调用）。 */
    fun clear(conversationId: Uuid) {
        byConv.remove(conversationId)
        _undoByConv.update { it - conversationId }
    }

    /** 队列变化后重算撤销入口；调用方必须持有对应 deque 的锁。 */
    private fun publishUndo(conversationId: Uuid, deque: ArrayDeque<PendingSteer>) {
        val latest = deque.lastOrNull()
        val undo = latest?.let { UndoInterject(it.message.id, it.originalContent) }
        _undoByConv.update { current ->
            if (undo == null) current - conversationId else current + (conversationId to undo)
        }
    }
}
