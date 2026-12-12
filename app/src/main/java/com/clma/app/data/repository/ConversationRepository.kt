package com.clma.app.data.repository

import com.clma.app.data.assistant.AssistantScope
import android.database.sqlite.SQLiteBlobTooBigException
import android.util.Log
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.map
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.clma.ai.provider.NativeResponsesContext
import com.clma.ai.ui.UIMessage
import kotlinx.serialization.json.Json
import com.clma.common.android.Logging
import com.clma.app.data.db.AppDatabase
import com.clma.app.data.db.fts.MessageFtsManager
import com.clma.app.data.db.fts.MessageSearchSort
import com.clma.app.data.db.dao.ConversationDAO
import com.clma.app.data.db.dao.ConversationCompactionDAO
import com.clma.app.data.db.dao.ConversationProgressDAO
import com.clma.app.data.db.dao.FavoriteDAO
import com.clma.app.data.db.dao.MessageNodeDAO
import com.clma.app.data.db.entity.ConversationEntity
import com.clma.app.data.db.entity.ConversationCompactionEntity
import com.clma.app.data.db.entity.ConversationProgressEntity
import com.clma.app.data.db.entity.ContextOperationLogEntity
import com.clma.app.data.db.entity.ContextOperationType
import com.clma.app.data.db.entity.ContextOperationResult
import com.clma.app.data.db.entity.MessageNodeEntity
import com.clma.app.data.files.FilesManager
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.ConversationCompaction
import com.clma.app.data.model.MessageNode
import com.clma.app.data.usage.UsageLedger
import com.clma.app.utils.JsonInstant
import java.time.Instant
import kotlin.uuid.Uuid

class ConversationRepository(
    private val conversationDAO: ConversationDAO,
    private val conversationCompactionDAO: ConversationCompactionDAO,
    private val conversationProgressDAO: ConversationProgressDAO,
    private val messageNodeDAO: MessageNodeDAO,
    private val favoriteDAO: FavoriteDAO,
    private val database: AppDatabase,
    private val filesManager: FilesManager,
    private val messageFtsManager: MessageFtsManager,
    private val usageLedger: UsageLedger,
) {
    companion object {
        private const val TAG = "ConversationRepository"
        private const val PAGE_SIZE = 20
        private const val INITIAL_LOAD_SIZE = 40
    }

    suspend fun hasFileReference(fileUrl: String): Boolean =
        messageNodeDAO.hasFileReference(JsonInstant.encodeToString(fileUrl))

    suspend fun getFileReferenceAssistantIds(fileUrl: String): List<String> =
        messageNodeDAO.getFileReferenceAssistantIds(JsonInstant.encodeToString(fileUrl))

    suspend fun getRecentConversations(assistantId: Uuid, limit: Int = 10): List<Conversation> {
        return conversationDAO.getRecentConversationsOfAssistant(
            assistantId = assistantId.toString(),
            limit = limit
        ).map { entity ->
            val nodes = loadMessageNodes(entity.id)
            conversationEntityToConversation(entity, nodes)
        }
    }

    fun getConversationsOfAssistant(assistantId: Uuid): Flow<List<Conversation>> {
        return conversationDAO
            .getConversationsOfAssistant(assistantId.toString())
            .map { flow ->
                flow.map { entity ->
                    // 列表视图不需要完整的 nodes，使用空列表
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun observeOverlayConversations(includedIds: Set<Uuid>, limit: Int = 30, scope: AssistantScope = AssistantScope.ALL): Flow<List<Conversation>> =
        conversationDAO.observeOverlayConversations(
            includedIds.map { it.toString() }, limit,
            scope.include == null, scope.include.orEmpty().toList(), scope.exclude.toList(),
        ).map { rows ->
            rows.map { conversationSummaryToConversation(it) }
        }

    fun observeSubAgentConversations(assistantId: Uuid): Flow<List<Conversation>> =
        conversationDAO.observeSubAgentConversations(assistantId.toString()).map { rows ->
            rows.map { conversationSummaryToConversation(it) }
        }

    fun getConversationsOfAssistantPaging(assistantId: Uuid): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.getConversationsOfAssistantPaging(assistantId.toString()) }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    fun getUnfiledConversationsOfAssistantPaging(assistantId: Uuid): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.getDrawerUnfiledPaging(assistantId.toString()) }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    /** How many conversations are filed in [folderId] — drives the folder delete guard. */
    fun countInFolderFlow(folderId: Uuid): Flow<Int> =
        conversationDAO.countInFolderFlow(folderId.toString())

    fun getConversationsOfFolderPaging(folderId: Uuid): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.getDrawerFolderPaging(folderId.toString()) }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    suspend fun getConversationsOfAssistantPage(
        assistantId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        val pagingSource = conversationDAO.getConversationsOfAssistantPaging(assistantId.toString())
        return try {
            when (
                val result = pagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = if (offset == 0) null else offset,
                        loadSize = limit,
                        placeholdersEnabled = false
                    )
                )
            ) {
                is PagingSource.LoadResult.Page -> ConversationPageResult(
                    items = result.data.map { entity ->
                        conversationSummaryToConversation(entity)
                    },
                    nextOffset = result.nextKey
                )

                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> ConversationPageResult(emptyList(), null)
            }
        } finally {
            pagingSource.invalidate()
        }
    }

    suspend fun searchConversationsOfAssistantPage(
        assistantId: Uuid,
        titleKeyword: String,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        val pagingSource = conversationDAO.searchConversationsOfAssistantPaging(
            assistantId = assistantId.toString(),
            searchText = titleKeyword
        )
        return try {
            when (
                val result = pagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = if (offset == 0) null else offset,
                        loadSize = limit,
                        placeholdersEnabled = false
                    )
                )
            ) {
                is PagingSource.LoadResult.Page -> ConversationPageResult(
                    items = result.data.map { entity ->
                        conversationSummaryToConversation(entity)
                    },
                    nextOffset = result.nextKey
                )

                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> ConversationPageResult(emptyList(), null)
            }
        } finally {
            pagingSource.invalidate()
        }
    }

    suspend fun getUnfiledConversationsOfAssistantPage(
        assistantId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult = loadConversationPage(
        conversationDAO.getUnfiledConversationsOfAssistantPaging(assistantId.toString()),
        offset,
        limit,
    )

    fun getUnfiledConversationIdsFlow(assistantId: Uuid): Flow<List<Uuid>> =
        conversationDAO.getUnfiledConversationIdsFlow(assistantId.toString())
            .map { list -> list.map { Uuid.parse(it) } }

    fun getConversationIdsOfFolderFlow(folderId: Uuid): Flow<List<Uuid>> =
        conversationDAO.getConversationIdsOfFolderFlow(folderId.toString())
            .map { list -> list.map { Uuid.parse(it) } }

    suspend fun getConversationsOfFolderPage(
        folderId: Uuid,
        offset: Int,
        limit: Int,
        scope: AssistantScope = AssistantScope.ALL,
    ): ConversationPageResult = loadConversationPage(
        conversationDAO.getConversationsOfFolderPaging(
            folderId.toString(),
            scope.include == null,
            scope.include.orEmpty().toList(),
            scope.exclude.toList(),
        ),
        offset,
        limit,
    )

    private suspend fun loadConversationPage(
        pagingSource: PagingSource<Int, LightConversationEntity>,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        return try {
            when (
                val result = pagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = if (offset == 0) null else offset,
                        loadSize = limit,
                        placeholdersEnabled = false
                    )
                )
            ) {
                is PagingSource.LoadResult.Page -> ConversationPageResult(
                    items = result.data.map { entity ->
                        conversationSummaryToConversation(entity)
                    },
                    nextOffset = result.nextKey
                )

                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> ConversationPageResult(emptyList(), null)
            }
        } finally {
            pagingSource.invalidate()
        }
    }

    fun searchConversations(titleKeyword: String): Flow<List<Conversation>> {
        return conversationDAO
            .searchConversations(titleKeyword)
            .map { flow ->
                flow.map { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun searchConversationsPaging(titleKeyword: String): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.searchConversationsPaging(titleKeyword) }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    fun searchConversationsOfAssistant(assistantId: Uuid, titleKeyword: String): Flow<List<Conversation>> {
        return conversationDAO
            .searchConversationsOfAssistant(assistantId.toString(), titleKeyword)
            .map { flow ->
                flow.map { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun searchConversationsOfAssistantPaging(assistantId: Uuid, titleKeyword: String): Flow<PagingData<Conversation>> =
        Pager(
            config = PagingConfig(
                pageSize = PAGE_SIZE,
                initialLoadSize = INITIAL_LOAD_SIZE,
                enablePlaceholders = false
            ),
            pagingSourceFactory = {
                conversationDAO.searchConversationsOfAssistantPaging(
                    assistantId.toString(),
                    titleKeyword
                )
            }
        ).flow.map { pagingData ->
            pagingData.map { entity ->
                conversationSummaryToConversation(entity)
            }
        }

    /** 向量索引扫描用：所有会话 id，不加载消息正文。 */
    suspend fun getAllConversationIds(): List<String> = conversationDAO.getAllIds()

    suspend fun getConversationById(uuid: Uuid): Conversation? {
        val entity = conversationDAO.getConversationById(uuid.toString())
        return if (entity != null) {
            val nodes = loadMessageNodes(entity.id)
            conversationEntityToConversation(entity, nodes)
        } else null
    }

    suspend fun existsConversationById(uuid: Uuid): Boolean {
        return conversationDAO.existsById(uuid.toString())
    }

    suspend fun countConversations(): Int {
        return conversationDAO.countAll()
    }

    suspend fun getCompaction(conversationId: Uuid): ConversationCompaction? {
        val entity = conversationCompactionDAO.getByConversationId(conversationId.toString()) ?: return null
        val nativeContext = entity.nativeResponsesContext?.let { encoded ->
            try {
                Json.decodeFromString(NativeResponsesContext.serializer(), encoded)
            } catch (_: IllegalArgumentException) {
                // Do not use the display label as a summary if the saved window is invalid.
                return null
            }
        }
        return ConversationCompaction(
            conversationId = Uuid.parse(entity.conversationId),
            summary = entity.summary,
            tailStartNodeId = entity.tailStartNodeId?.let(Uuid::parse),
            sourceEndNodeId = Uuid.parse(entity.sourceEndNodeId),
            summaryModelId = Uuid.parse(entity.summaryModelId),
            isAuto = entity.isAuto,
            sourceTokenEstimate = entity.sourceTokenEstimate,
            createdAt = Instant.ofEpochMilli(entity.createdAt),
            sourcePrefixFingerprint = entity.sourcePrefixFingerprint,
            nativeContext = nativeContext,
        )
    }

    suspend fun upsertCompaction(
        compaction: ConversationCompaction,
        conversationTitle: String? = null,
        messageCount: Int = 0,
        summaryTokenEstimate: Int = 0,
    ) {
        conversationCompactionDAO.upsert(
            ConversationCompactionEntity(
                conversationId = compaction.conversationId.toString(),
                summary = compaction.summary,
                tailStartNodeId = compaction.tailStartNodeId?.toString(),
                sourceEndNodeId = compaction.sourceEndNodeId.toString(),
                summaryModelId = compaction.summaryModelId.toString(),
                isAuto = compaction.isAuto,
                sourceTokenEstimate = compaction.sourceTokenEstimate,
                createdAt = compaction.createdAt.toEpochMilli(),
                sourcePrefixFingerprint = compaction.sourcePrefixFingerprint,
                nativeResponsesContext = compaction.nativeContext?.let { Json.encodeToString(NativeResponsesContext.serializer(), it) },
            )
        )
        logContextOperation(
            conversationId = compaction.conversationId,
            conversationTitle = conversationTitle,
            operationType = ContextOperationType.COMPACT,
            isAuto = compaction.isAuto,
            sourceTokenEstimate = compaction.sourceTokenEstimate,
            summaryTokenEstimate = summaryTokenEstimate,
            messageCount = messageCount,
        )
    }

    suspend fun clearCompaction(conversationId: Uuid) {
        conversationCompactionDAO.deleteByConversationId(conversationId.toString())
        logContextOperation(
            conversationId = conversationId,
            operationType = ContextOperationType.CLEAR,
            isAuto = true,
            details = "compaction cleared",
        )
    }

    /**
     * 写入一条上下文操作历史（压缩 / 清空）。日志属于审计旁路：
     * 写失败不能影响压缩或清空主流程，因此用 runCatching 吞掉异常。
     */
    suspend fun logContextOperation(
        conversationId: Uuid,
        operationType: String,
        conversationTitle: String? = null,
        isAuto: Boolean = false,
        sourceTokenEstimate: Int = 0,
        summaryTokenEstimate: Int = 0,
        messageCount: Int = 0,
        result: String = ContextOperationResult.SUCCESS,
        details: String? = null,
    ) {
        runCatching {
            database.contextOperationLogDao().insert(
                ContextOperationLogEntity(
                    conversationId = conversationId.toString(),
                    conversationTitle = conversationTitle,
                    operationType = operationType,
                    isAuto = isAuto,
                    sourceTokenEstimate = sourceTokenEstimate,
                    summaryTokenEstimate = summaryTokenEstimate,
                    messageCount = messageCount,
                    result = result,
                    details = details,
                    createdAt = System.currentTimeMillis(),
                )
            )
        }.onFailure {
            Log.w(TAG, "failed to write context operation log: $operationType", it)
        }
    }

    /** 全部上下文操作记录，供「压缩与清空记录」页观察（按时间倒序）。 */
    fun observeContextOperationLogs(scope: AssistantScope): Flow<List<ContextOperationLogEntity>> =
        database.contextOperationLogDao().observeAll(
            scope.include == null, scope.include.orEmpty().toList(), scope.exclude.toList(),
        )

    suspend fun deleteContextOperationLogs(scope: AssistantScope) {
        runCatching {
            database.contextOperationLogDao().deleteAll(
                scope.include == null, scope.include.orEmpty().toList(), scope.exclude.toList(),
            )
        }
            .onFailure { Log.w(TAG, "failed to clear context operation logs", it) }
    }

    suspend fun countConversationsByAssistant(): Map<Uuid, Int> {
        return conversationDAO.countByAssistant().mapNotNull { row ->
            runCatching { Uuid.parse(row.assistantId) }.getOrNull()?.let { it to row.count }
        }.toMap()
    }

    internal suspend fun indexSavedConversation(conversation: Conversation) {
        messageFtsManager.indexConversation(conversation)
    }

    suspend fun insertConversation(
        conversation: Conversation,
        updateSearchIndex: Boolean = true,
    ) {
        val entities = encodeMessageNodes(conversation.id.toString(), conversation.messageNodes)
        database.withTransaction {
            conversationDAO.insert(
                conversationToConversationEntity(conversation)
            )
            messageNodeDAO.insertAll(entities)
        }
        if (updateSearchIndex) {
            messageFtsManager.indexConversation(conversation)
        }
    }

    suspend fun updateConversation(
        conversation: Conversation,
        updateSearchIndex: Boolean = true,
    ) {
        usageLedger.initializeLifetimeUsage()
        val entities = encodeMessageNodes(conversation.id.toString(), conversation.messageNodes)
        database.withTransaction {
            conversationDAO.update(
                conversationToConversationEntity(conversation)
            )
            // 删除旧的节点，插入新的节点
            messageNodeDAO.deleteByConversation(conversation.id.toString())
            messageNodeDAO.insertAll(entities)
        }
        if (updateSearchIndex) {
            messageFtsManager.indexConversation(conversation)
        }
    }

    /**
     * Streaming snapshots usually change only the last node. Diff against the committed rows so
     * a long conversation is not deleted and reinserted twice per second while generating.
     * Callers that may restructure branches keep using [updateConversation] for a full rewrite.
     */
    suspend fun updateConversationNodes(
        conversation: Conversation,
        updateSearchIndex: Boolean = true,
    ) {
        usageLedger.initializeLifetimeUsage()
        val entities = encodeMessageNodes(conversation.id.toString(), conversation.messageNodes)
        database.withTransaction {
            val diff = diffMessageNodes(
                messageNodeDAO.getNodesOfConversation(conversation.id.toString()),
                entities,
            )
            conversationDAO.update(conversationToConversationEntity(conversation))
            if (diff.changed.isNotEmpty()) messageNodeDAO.insertAll(diff.changed)
            diff.removedIds.forEach { messageNodeDAO.deleteById(it) }
        }
        if (updateSearchIndex) {
            messageFtsManager.indexConversation(conversation)
        }
    }

    suspend fun deleteConversation(conversation: Conversation, preserveSharedFiles: Boolean = false) {
        usageLedger.initializeLifetimeUsage()
        // 获取完整的 Conversation（包含 messageNodes）以正确清理文件
        val fullConversation = if (conversation.messageNodes.isEmpty()) {
            getConversationById(conversation.id) ?: conversation
        } else {
            conversation
        }
        database.withTransaction {
            // message_node 会通过 CASCADE 自动删除
            conversationDAO.delete(
                conversationToConversationEntity(conversation)
            )
        }
        // message_fts is a derived index over the same rows: only touch it after the
        // authoritative delete has committed, so a failed/rolled-back transaction can't
        // leave the conversation still present but unsearchable (matches insert/update,
        // which already index only after their transaction completes).
        messageFtsManager.deleteConversation(conversation.id.toString())
        val files = fullConversation.files
        filesManager.deleteChatFiles(
            if (preserveSharedFiles) files.filterNot { hasFileReference(it.toString()) } else files,
        )
    }

    suspend fun getConversationProgress(conversationId: Uuid): String? =
        conversationProgressDAO.getByConversationId(conversationId.toString())?.body

    suspend fun saveConversationProgress(conversationId: Uuid, body: String) {
        conversationProgressDAO.upsert(
            ConversationProgressEntity(
                conversationId = conversationId.toString(),
                body = body,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun searchMessages(
        keyword: String,
        sort: MessageSearchSort = MessageSearchSort.RELEVANCE,
        assistantId: Uuid? = null,
        conversationId: Uuid? = null,
        limit: Int = 50,
        offset: Int = 0,
        scope: AssistantScope = AssistantScope.ALL,
    ) = messageFtsManager.search(keyword, sort, assistantId?.toString(), conversationId?.toString(), limit, offset, scope)

    internal suspend fun searchBotRecall(terms: List<String>, assistantId: Uuid, conversationId: Uuid) =
        messageFtsManager.search(
            keyword = "",
            assistantId = assistantId.toString(),
            recallTerms = terms,
            excludeConversationId = conversationId.toString(),
            limit = 32,
        )

    internal suspend fun loadBotRecallMessage(
        hit: com.clma.app.data.db.fts.MessageSearchResult,
        assistantId: Uuid,
    ): UIMessage? {
        val node = messageNodeDAO.getRecallNode(hit.nodeId, hit.conversationId, assistantId.toString())
            ?: return null
        val messages = JsonInstant.decodeFromString<List<UIMessage>>(node.messages)
        return (messages.getOrNull(node.selectIndex) ?: messages.firstOrNull())
            ?.takeIf { it.id.toString() == hit.messageId }
    }

    /** Assistant a conversation is bound to, without loading its messages (null if it does not exist yet). */
    suspend fun getAssistantIdOfConversation(conversationId: Uuid): Uuid? =
        conversationDAO.getAssistantIdOf(conversationId.toString())?.let { runCatching { Uuid.parse(it) }.getOrNull() }

    suspend fun rebuildAllIndexes(onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }) {
        messageFtsManager.deleteAll()
        val allIds = conversationDAO.getAllIds()
        val total = allIds.size
        allIds.forEachIndexed { index, id ->
            val entity = conversationDAO.getConversationById(id) ?: return@forEachIndexed
            val nodes = loadMessageNodes(entity.id)
            val conversation = conversationEntityToConversation(entity, nodes)
            messageFtsManager.indexConversation(conversation)
            onProgress(index + 1, total)
        }
    }

    /**
     * Repair the FTS5 search index when SQLite reports a malformed inverted index. Drops
     * the message_fts virtual table (frees the corrupted index pages, DELETE alone won't),
     * recreates it via the shared schema, then re-indexes every conversation. Returns the
     * number of conversations re-indexed so the Doctor can report progress.
     */
    suspend fun repairAndRebuildIndexes(onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }): Int {
        messageFtsManager.dropAndRecreate()
        val allIds = conversationDAO.getAllIds()
        val total = allIds.size
        allIds.forEachIndexed { index, id ->
            val entity = conversationDAO.getConversationById(id) ?: return@forEachIndexed
            val nodes = loadMessageNodes(entity.id)
            val conversation = conversationEntityToConversation(entity, nodes)
            messageFtsManager.indexConversation(conversation)
            onProgress(index + 1, total)
        }
        return total
    }

    suspend fun deleteConversationOfAssistant(assistantId: Uuid) {
        getConversationsOfAssistant(assistantId).first().forEach { conversation ->
            deleteConversation(conversation)
        }
    }

    fun conversationToConversationEntity(conversation: Conversation): ConversationEntity {
        require(conversation.messageNodes.none { it.messages.any { message -> message.hasBase64Part() } })
        return ConversationEntity(
            id = conversation.id.toString(),
            title = conversation.title,
            nodes = "[]",  // nodes 现在存储在单独的表中
            createAt = conversation.createAt.toEpochMilli(),
            updateAt = conversation.updateAt.toEpochMilli(),
            assistantId = conversation.assistantId.toString(),
            chatSuggestions = JsonInstant.encodeToString(conversation.chatSuggestions),
            isPinned = conversation.isPinned,
            customSystemPrompt = conversation.customSystemPrompt ?: "",
            modeInjectionIds = JsonInstant.encodeToString(conversation.modeInjectionIds),
            lorebookIds = JsonInstant.encodeToString(conversation.lorebookIds),
            workspaceCwd = conversation.workspaceCwd ?: "",
            folderId = conversation.folderId?.toString() ?: "",
            chatModelId = encodeChatModelId(conversation.chatModelId),
            parentConversationId = conversation.parentConversationId?.toString() ?: "",
            isDelegatedConversation = conversation.isDelegatedConversation,
            agentModeEnabled = conversation.agentModeEnabled,
        )
    }

    fun conversationEntityToConversation(
        conversationEntity: ConversationEntity,
        messageNodes: List<MessageNode>
    ): Conversation {
        return Conversation(
            id = Uuid.parse(conversationEntity.id),
            title = conversationEntity.title,
            messageNodes = messageNodes.filter { it.messages.isNotEmpty() },
            createAt = Instant.ofEpochMilli(conversationEntity.createAt),
            updateAt = Instant.ofEpochMilli(conversationEntity.updateAt),
            assistantId = Uuid.parse(conversationEntity.assistantId),
            chatSuggestions = JsonInstant.decodeFromString(conversationEntity.chatSuggestions),
            isPinned = conversationEntity.isPinned,
            customSystemPrompt = conversationEntity.customSystemPrompt.ifEmpty { null },
            modeInjectionIds = JsonInstant.decodeFromString(conversationEntity.modeInjectionIds),
            lorebookIds = JsonInstant.decodeFromString(conversationEntity.lorebookIds),
            workspaceCwd = conversationEntity.workspaceCwd.ifEmpty { null },
            folderId = conversationEntity.folderId.ifEmpty { null }?.let { Uuid.parse(it) },
            chatModelId = decodeChatModelId(conversationEntity.chatModelId),
            parentConversationId = conversationEntity.parentConversationId.ifEmpty { null }?.let { runCatching { Uuid.parse(it) }.getOrNull() },
            isDelegatedConversation = conversationEntity.isDelegatedConversation,
            agentModeEnabled = conversationEntity.agentModeEnabled,
        )
    }

    fun getPinnedConversations(): Flow<List<Conversation>> {
        return conversationDAO
            .getPinnedConversations()
            .map { flow ->
                flow.map { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    suspend fun togglePinStatus(conversationId: Uuid) {
        // Single atomic UPDATE: avoids the read->write TOCTOU that existed when
        // we read isPinned with getConversationById() and then flipped it.
        conversationDAO.togglePinStatus(conversationId.toString())
    }

    /**
     * 把子智能体会话独立出来：单条 SQL 清掉父对话关联与 delegated 标记，消息节点不动。
     * 活跃会话的内存态由 ChatService 的 detachSubAgentConversation 同步，避免后续整对象保存覆盖。
     */
    suspend fun detachSubAgentConversation(conversationId: Uuid, clearFolder: Boolean = false) {
        conversationDAO.detachSubAgentConversation(conversationId.toString(), clearFolder)
    }

    /**
     * 单列更新会话的文件夹归属，folderId 为 null 表示移出文件夹（未归类）。
     */
    suspend fun updateConversationFolderId(conversationId: Uuid, folderId: Uuid?) {
        conversationDAO.updateFolderId(
            id = conversationId.toString(),
            folderId = folderId?.toString() ?: ""
        )
    }

    /**
     * 批量更新会话的文件夹归属，folderId 为 null 表示移出文件夹（未归类）。
     */
    suspend fun updateConversationsFolderId(conversationIds: Collection<Uuid>, folderId: Uuid?) {
        val ids = conversationIds.map { it.toString() }.distinct()
        if (ids.isEmpty()) return
        val folder = folderId?.toString() ?: ""
        // SQLite 默认最多 999 个绑定变量；folderId 占 1 个，按 500 分批避免大批量 IN 失败。
        ids.chunked(500).forEach { chunk ->
            conversationDAO.updateFolderIdBatch(ids = chunk, folderId = folder)
        }
    }

    /**
     * 单列更新会话标题。刻意不走 [updateConversation]：抽屉列表项来自
     * [LightConversationEntity] 投影，messageNodes 为空，若传入 updateConversation
     * 会把消息节点全部删除重建，等于清空聊天记录。
     */
    suspend fun renameConversation(conversationId: Uuid, title: String) {
        conversationDAO.updateTitle(conversationId.toString(), title)
        messageFtsManager.updateConversationTitle(conversationId.toString(), title)
    }

    private fun conversationSummaryToConversation(entity: LightConversationEntity): Conversation {
        return Conversation(
            id = Uuid.parse(entity.id),
            assistantId = Uuid.parse(entity.assistantId),
            title = entity.title,
            isPinned = entity.isPinned,
            createAt = Instant.ofEpochMilli(entity.createAt),
            updateAt = Instant.ofEpochMilli(entity.updateAt),
            messageNodes = emptyList(),
            folderId = entity.folderId.ifEmpty { null }?.let { Uuid.parse(it) },
            parentConversationId = entity.parentConversationId.ifEmpty { null }?.let { runCatching { Uuid.parse(it) }.getOrNull() },
            isDelegatedConversation = entity.isDelegatedConversation,
        )
    }

    private suspend fun loadMessageNodes(conversationId: String): List<MessageNode> {
        val favoriteNodeIds = favoriteDAO
            .getFavoriteNodeIdsOfConversation(conversationId)
            .mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }
            .toSet()

        // Keep pagination consistent, but release Room's transaction before decoding JSON.
        val entities = database.withTransaction {
            val rows = mutableListOf<MessageNodeEntity>()

            // Fallback for when a whole pageSize-row page fails to decode (a corrupt blob or
            // bad cursor state somewhere in the window): retry one row at a time so only the
            // row(s) that actually can't be read are dropped, instead of silently discarding
            // the entire page like the old `offset += pageSize; continue` did. Returns the
            // number of node_index positions consumed, always pageSize unless the
            // conversation's data ends inside the window, which the caller MUST use to
            // advance its OFFSET-based pagination; advancing by the recovered count instead
            // would re-read rows already added to `rows` on the next iteration.
            suspend fun recoverPageRowByRow(offset: Int, pageSize: Int): Int {
                for (i in 0 until pageSize) {
                    val rowOffset = offset + i
                    val row = try {
                        messageNodeDAO.getNodesOfConversationPaged(conversationId, 1, rowOffset)
                    } catch (e: SQLiteBlobTooBigException) {
                        Log.e(TAG, "loadMessageNodes: dropping unreadable node (conversationId=$conversationId, position=$rowOffset)", e)
                        continue
                    } catch (e: IllegalStateException) {
                        Log.e(TAG, "loadMessageNodes: dropping unreadable node (conversationId=$conversationId, position=$rowOffset)", e)
                        continue
                    }
                    if (row.isEmpty()) return i
                    rows.add(row.single())
                }
                return pageSize
            }

            var offset = 0
            val pageSize = 64
            while (true) {
                val page = try {
                    messageNodeDAO.getNodesOfConversationPaged(conversationId, pageSize, offset)
                } catch (e: SQLiteBlobTooBigException) {
                    Log.e(TAG, "loadMessageNodes: page failed to decode (conversationId=$conversationId, offset=$offset, pageSize=$pageSize); retrying row-by-row", e)
                    val consumed = recoverPageRowByRow(offset, pageSize)
                    offset += consumed
                    if (consumed < pageSize) break else continue
                } catch (e: IllegalStateException) {
                    Log.e(TAG, "loadMessageNodes: page failed to decode (conversationId=$conversationId, offset=$offset, pageSize=$pageSize); retrying row-by-row", e)
                    val consumed = recoverPageRowByRow(offset, pageSize)
                    offset += consumed
                    if (consumed < pageSize) break else continue
                }
                if (page.isEmpty()) break
                rows.addAll(page)
                offset += page.size
            }
            rows
        }
        return withContext(Dispatchers.Default) {
            entities.map { entity ->
                currentCoroutineContext().ensureActive()
                val nodeId = Uuid.parse(entity.id)
                MessageNode(
                    id = nodeId,
                    messages = JsonInstant.decodeFromString<List<UIMessage>>(entity.messages),
                    selectIndex = entity.selectIndex,
                    isFavorite = favoriteNodeIds.contains(nodeId),
                )
            }
        }
    }

    private suspend fun encodeMessageNodes(
        conversationId: String,
        nodes: List<MessageNode>,
    ): List<MessageNodeEntity> = withContext(Dispatchers.Default) {
        nodes.mapIndexed { index, node ->
            currentCoroutineContext().ensureActive()
            MessageNodeEntity(
                id = node.id.toString(),
                conversationId = conversationId,
                nodeIndex = index,
                messages = JsonInstant.encodeToString(node.messages),
                selectIndex = node.selectIndex
            )
        }
    }
}

internal data class MessageNodeDiff(
    val changed: List<MessageNodeEntity>,
    val removedIds: Set<String>,
)

/** Pure diff used by [ConversationRepository.updateConversationNodes]. */
internal fun diffMessageNodes(
    stored: List<MessageNodeEntity>,
    desired: List<MessageNodeEntity>,
): MessageNodeDiff {
    val storedById = stored.associateBy { it.id }
    val currentIds = desired.mapTo(HashSet(desired.size)) { it.id }
    return MessageNodeDiff(
        changed = desired.filter { storedById[it.id] != it },
        removedIds = storedById.keys.filterNotTo(mutableSetOf()) { it in currentIds },
    )
}

private const val CONVERSATION_REPOSITORY_TAG = "ConversationRepository"

/**
 * Encodes [Conversation.chatModelId] for the `chat_model_id` column. `null` (no override)
 * stores as the empty string, matching the `folder_id` convention.
 */
internal fun encodeChatModelId(chatModelId: Uuid?): String = chatModelId?.toString() ?: ""

/**
 * Decodes the `chat_model_id` column back to [Conversation.chatModelId]. A blank column means
 * "no override". A malformed stored value must not throw - a corrupt row would otherwise make
 * the conversation unopenable - so it decodes to `null` with a warning naming the bad value.
 */
internal fun decodeChatModelId(stored: String): Uuid? {
    if (stored.isEmpty()) return null
    return try {
        Uuid.parse(stored)
    } catch (e: IllegalArgumentException) {
        // android.util.Log is unmocked in JVM unit tests (throws instead of logging), so this
        // testable top-level function uses the Logging facade instead - see the identical note
        // in GeminiProvider.kt's resolveStreamFailureCause.
        Logging.log(CONVERSATION_REPOSITORY_TAG, "Malformed chat_model_id \"$stored\" in conversation row; treating as unset: ${e.message}")
        null
    }
}

/**
 * 轻量级的会话查询结果，不包含 nodes 和 suggestions 字段
 */
data class LightConversationEntity(
    val id: String,
    val assistantId: String,
    val title: String,
    val isPinned: Boolean,
    val createAt: Long,
    val updateAt: Long,
    val folderId: String = "",
    val parentConversationId: String = "",
    val isDelegatedConversation: Boolean = false,
)

data class ConversationPageResult(
    val items: List<Conversation>,
    val nextOffset: Int?,
)
