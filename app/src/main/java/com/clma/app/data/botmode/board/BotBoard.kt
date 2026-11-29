// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), shared/board.ts, server/board/state.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.board

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
internal enum class BoardStatus(val key: String) {
    @SerialName("todo") TODO("todo"),
    @SerialName("in_progress") IN_PROGRESS("in_progress"),
    @SerialName("review") REVIEW("review"),
    @SerialName("failed") FAILED("failed"),
    @SerialName("done") DONE("done"),
}

@Serializable
internal data class BoardComment(val botId: String?, val text: String, val createdAt: Long)

@Serializable
internal data class BoardTask(
    val id: String,
    val title: String,
    val description: String,
    val createdByBotId: String?,
    val ownerBotId: String? = null,
    val status: BoardStatus = BoardStatus.TODO,
    val createdAt: Long,
    val comments: List<BoardComment> = emptyList(),
    val channelId: String? = null,
    val dependencies: Set<String> = emptySet(),
    val autoDispatch: Boolean = false,
    val attempts: Int = 0,
    val retryAt: Long? = null,
    val runConversationId: String? = null,
    val runBotId: String? = null,
    val running: Boolean = false,
    val awaitingApproval: Boolean = false,
)

internal fun BoardTask.blockedBy(tasks: List<BoardTask>): Set<String> =
    if (dependencies.isEmpty()) emptySet()
    else dependencies - tasks.asSequence().filter { it.status == BoardStatus.DONE }.map { it.id }.toSet()

internal class BotBoard(
    private val botIds: Set<String>,
    private val reportsTo: Map<String, String?> = emptyMap(),
    private val coordinatorIds: Set<String> = emptySet(),
) {
    fun requireMember(botId: String?) {
        require(botId == null || botId in botIds) { "You must be a current Bot team member." }
    }

    fun canAssign(actor: String?, target: String): Boolean =
        target in botIds && (actor == null ||
            (actor in botIds && (actor in coordinatorIds || reportsTo[target] == actor)))

    fun create(
        tasks: List<BoardTask>, actor: String?, title: String, description: String,
        channelId: String? = null, dependencies: Set<String> = emptySet(), autoDispatch: Boolean = false,
    ): BoardTask {
        requireMember(actor)
        requireSpace(tasks)
        return BoardTask(
            id = UUID.randomUUID().toString(),
            title = cleanTitle(title),
            description = cleanDescription(description),
            createdByBotId = actor,
            createdAt = System.currentTimeMillis(),
            channelId = channelId,
            autoDispatch = autoDispatch,
        ).let { withDependencies(tasks, it, dependencies) }
    }

    fun claim(task: BoardTask, actor: String, tasks: List<BoardTask> = emptyList()): BoardTask {
        requireMember(actor)
        require(!task.running && !task.awaitingApproval && task.retryAt == null && task.blockedBy(tasks).isEmpty()) {
            "This task is waiting for a run, retry or dependency."
        }
        require(task.status == BoardStatus.TODO ||
            (task.status == BoardStatus.IN_PROGRESS && task.ownerBotId !in botIds)) {
            "Only to-do tasks or in-progress tasks with a missing owner can be claimed."
        }
        require(task.ownerBotId == actor || task.ownerBotId !in botIds) { "This task belongs to another Bot." }
        return task.copy(ownerBotId = actor, status = BoardStatus.IN_PROGRESS)
    }

    fun assign(task: BoardTask, actor: String?, target: String?): BoardTask {
        requireMember(actor)
        require(!task.running && !task.awaitingApproval) { "This task has an active run." }
        require(task.status != BoardStatus.DONE) { "Reopen this task before assigning it." }
        require(target == null || canAssign(actor, target)) { "You cannot assign work to this Bot." }
        val current = task.ownerBotId
        require(actor == null || current == null || current !in botIds || current == actor || canAssign(actor, current)) {
            "You cannot reassign work owned by this Bot."
        }
        require(actor == null || target != null) { "Only the user can clear the owner." }
        return task.copy(
            ownerBotId = target,
            status = if (current == target || task.status == BoardStatus.FAILED) task.status else BoardStatus.TODO,
        )
    }

    fun update(
        tasks: List<BoardTask>,
        task: BoardTask,
        actor: String?,
        status: BoardStatus?,
        title: String?,
        description: String?,
        dependencies: Set<String>? = null,
        retry: Boolean = false,
    ): BoardTask {
        requireMember(actor)
        require(status != null || title != null || description != null || dependencies != null || retry) { "Specify a change." }
        require(actor == null || task.ownerBotId == actor ||
            (task.status == BoardStatus.TODO && task.createdByBotId == actor && task.ownerBotId !in botIds &&
                status == null)) { "Claim the task before updating it." }
        require(!retry || (status == null && title == null && description == null && dependencies == null)) {
            "Schedule a retry separately from other changes."
        }
        if (retry) {
            require(actor == null || task.autoDispatch && (task.running || task.status == BoardStatus.FAILED)) {
                "The user must enable automatic dispatch first."
            }
            return task.defer(tasks, System.currentTimeMillis(), fromRun = actor != null && task.running)
        }
        require(!task.running || status != BoardStatus.TODO) { "The task is already running." }
        val edited = dependencies?.let {
            require(!task.running && !task.awaitingApproval) { "This task has an active run." }
            withDependencies(tasks, task, it)
        } ?: task
        val nextStatus = status ?: task.status
        require(status == null || status in setOf(BoardStatus.TODO, BoardStatus.FAILED) ||
            edited.blockedBy(tasks).isEmpty()) { "Complete the task dependencies first." }
        if (task.status == BoardStatus.DONE && nextStatus != BoardStatus.DONE) {
            require(tasks.none { task.id in it.dependencies && (it.running || it.status in
                setOf(BoardStatus.IN_PROGRESS, BoardStatus.REVIEW, BoardStatus.DONE)) }) {
                "A dependent task has already started. Move it back to to-do first."
            }
        }
        if (task.status == BoardStatus.DONE && nextStatus != BoardStatus.DONE) requireSpace(tasks)
        require(nextStatus != BoardStatus.IN_PROGRESS && nextStatus != BoardStatus.REVIEW ||
            task.ownerBotId in botIds) { "Assign the task to a current Bot first." }
        return edited.copy(
            status = nextStatus,
            retryAt = if (status != null) null else task.retryAt,
            attempts = if (actor == null && status == BoardStatus.TODO && task.status != BoardStatus.TODO) 0 else task.attempts,
            awaitingApproval = task.awaitingApproval && status == null,
            title = title?.let(::cleanTitle) ?: task.title,
            description = description?.let(::cleanDescription) ?: task.description,
        )
    }

    fun comment(task: BoardTask, actor: String?, text: String): BoardTask {
        requireMember(actor)
        val cleaned = text.trim()
        require(cleaned.isNotEmpty() && cleaned.length <= MAX_TEXT) { "Comment must be 1–$MAX_TEXT characters." }
        require(task.comments.size < 200) { "This task has reached its comment limit." }
        return task.copy(comments = task.comments + BoardComment(actor, cleaned, System.currentTimeMillis()))
    }

    fun withDependencies(tasks: List<BoardTask>, task: BoardTask, dependencies: Set<String>): BoardTask {
        require(dependencies.size <= 20) { "A task can have at most 20 dependencies." }
        val byId = tasks.associateBy { it.id }
        val visited = mutableSetOf<String>()
        val pending = ArrayDeque(dependencies)
        while (pending.isNotEmpty()) {
            val id = pending.removeLast()
            require(id != task.id) { "Task dependencies cannot form a cycle." }
            if (!visited.add(id)) continue
            val dependency = requireNotNull(byId[id]) { "Dependency not found." }
            require(dependency.channelId == task.channelId) { "Dependencies must be on the same board." }
            pending.addAll(dependency.dependencies)
        }
        val updated = task.copy(dependencies = dependencies)
        require(task.status in setOf(BoardStatus.TODO, BoardStatus.FAILED) || updated.blockedBy(tasks).isEmpty()) {
            "Move the task back to to-do before adding unfinished dependencies."
        }
        return updated
    }

    private fun requireSpace(tasks: List<BoardTask>) {
        require(tasks.count { it.status != BoardStatus.DONE } < 200) { "The board has 200 open tasks." }
    }

    private fun cleanTitle(raw: String): String = raw.trim().split(Regex("\\s+")).joinToString(" ").also {
        require(it.isNotEmpty() && it.length <= MAX_TITLE) { "Title must be 1–$MAX_TITLE characters." }
    }

    private fun cleanDescription(raw: String): String = raw.trim().also {
        require(it.length <= MAX_TEXT) { "Description must be at most $MAX_TEXT characters." }
    }

    companion object {
        const val MAX_TITLE = 120
        const val MAX_TEXT = 2_000
    }
}

internal const val BOARD_MAX_ATTEMPTS = 3

internal fun BoardTask.needsDispatch(): Boolean =
    running || awaitingApproval || autoDispatch && attempts < BOARD_MAX_ATTEMPTS &&
        (status == BoardStatus.TODO || status == BoardStatus.FAILED && retryAt != null)

internal fun BoardTask.readyToDispatch(tasks: List<BoardTask>, now: Long): Boolean =
    needsDispatch() && !running && !awaitingApproval &&
        (retryAt ?: 0L) <= now && blockedBy(tasks).isEmpty()

internal fun BoardTask.defer(
    tasks: List<BoardTask>, now: Long, fromRun: Boolean = false,
): BoardTask {
    require(attempts < BOARD_MAX_ATTEMPTS && retryAt == null && !awaitingApproval &&
        (fromRun || !running && (status == BoardStatus.FAILED ||
            status == BoardStatus.TODO && blockedBy(tasks).isNotEmpty()))) {
        "Only failed or blocked tasks with attempts remaining can be deferred."
    }
    return copy(
        status = BoardStatus.FAILED,
        autoDispatch = true,
        retryAt = now + 60_000L * (1L shl (attempts - 1).coerceAtLeast(0)),
    )
}

internal fun BoardTask.settleRun(tasks: List<BoardTask>, now: Long, pending: Boolean): BoardTask {
    val settled = copy(running = false)
    if (status == BoardStatus.DONE || status == BoardStatus.REVIEW) return settled
    if (pending) return settled.copy(awaitingApproval = true, retryAt = null)
    if (retryAt != null) return settled
    val failed = settled.copy(status = BoardStatus.FAILED)
    return if (autoDispatch && attempts < BOARD_MAX_ATTEMPTS) failed.defer(tasks, now) else failed
}
