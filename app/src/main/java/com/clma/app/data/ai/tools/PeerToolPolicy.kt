package com.clma.app.data.ai.tools

/** An explicit read-only lane, not the headless auto-approval tool surface. */
internal object PeerToolPolicy {
    private val conversations = java.util.concurrent.ConcurrentHashMap.newKeySet<kotlin.uuid.Uuid>()
    private val READ_ONLY = setOf("get_time_info", "search_web", "scrape_web", "web_extract")
    fun mark(id: kotlin.uuid.Uuid) { conversations.add(id) }
    fun clear(id: kotlin.uuid.Uuid) { conversations.remove(id) }
    fun isPeer(id: kotlin.uuid.Uuid): Boolean = id in conversations
    fun allows(name: String): Boolean = name in RetiredChatToolIds.peerNames || name in READ_ONLY
}
