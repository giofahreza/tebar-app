package us.qif.contentai.tebar.data

import kotlin.time.Duration
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Direct messages and saved replies. Message text is never logged. */
class InboxRepository internal constructor(
    private val api: TebarApi,
    private val cache: ItemCache,
    private val gate: SyncGate,
) {
    private val sendMutex = Mutex()

    val conversations = cache.objects(Kinds.CONVERSATION).map { items -> items.map { it.toConversation() } }
    val savedReplies = cache.objects(Kinds.SAVED_REPLY).map { items -> items.map { it.toSavedReply() } }
    val conversationsUpdatedAt = gate.lastSync("conversations:open")

    fun messages(conversationId: String) =
        cache.objects(Kinds.MESSAGE, conversationId).map { items -> items.map { it.toMessage() } }

    /** The first page of the open or done list; returns the cursor of the next one. */
    suspend fun refreshConversations(done: Boolean, force: Boolean, maxAge: Duration): String? {
        var next: String? = null
        gate.sync("conversations:${status(done)}", maxAge, force) { next = conversationsPage(done, null) }
        return next
    }

    suspend fun conversationsPage(done: Boolean, cursor: String?): String? {
        val (items, next) = api.conversations(status(done), cursor)
        saveConversations(items)
        // Only a complete listing says anything about what is missing.
        if (cursor == null && next == null) {
            val seen = items.mapNotNull { it.str("id") }.toSet()
            cache.store.itemSnapshot(Kinds.CONVERSATION)
                .filter { it.str("status") == status(done) && it.id !in seen }
                .forEach { recheckConversation(it.id) }
        }
        return next
    }

    private fun status(done: Boolean) = if (done) "done" else "open"

    private suspend fun saveConversations(items: List<JsonObject>) = cache.store.upsertItems(
        items.map { json ->
            cache.row(
                Kinds.CONVERSATION,
                checkNotNull(json.str("id")),
                json,
                position = -json.toConversation().lastMessageAt.toEpochMilliseconds(),
            )
        },
    )

    suspend fun recheckConversation(id: String) {
        try {
            saveConversations(listOf(api.conversation(id)))
        } catch (error: ApiException) {
            if (error.status != 404) throw error
            cache.delete(Kinds.CONVERSATION, id)
            cache.store.replaceItems(Kinds.MESSAGE, id, emptyList())
        }
    }

    /** Returns the cursor for older messages. */
    suspend fun messagesPage(conversationId: String, cursor: String?): String? {
        val (items, next) = api.messages(conversationId, cursor)
        val rows = messageRows(conversationId, items)
        if (cursor == null && next == null) {
            cache.store.replaceItems(Kinds.MESSAGE, conversationId, rows)
        } else {
            cache.store.upsertItems(rows)
        }
        return next
    }

    private fun messageRows(conversationId: String, items: List<JsonObject>) = items.map { json ->
        cache.row(
            Kinds.MESSAGE,
            checkNotNull(json.str("id")),
            json,
            parent = conversationId,
            position = -json.toMessage().sentAt.toEpochMilliseconds(),
        )
    }

    suspend fun markRead(id: String) = saveConversations(
        listOf(api.updateConversation(id, buildJsonObject { put("read", true) })),
    )

    suspend fun setDone(id: String, done: Boolean) = saveConversations(
        listOf(api.updateConversation(id, buildJsonObject { put("status", status(done)) })),
    )

    /**
     * The key is stored with the body before sending, so trying the same text again,
     * even after the app was closed, cannot deliver it twice.
     */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun send(conversationId: String, text: String, mediaIds: List<String> = emptyList()): Unit = sendMutex.withLock {
        val body = buildJsonObject {
            if (text.isNotEmpty()) put("text", text)
            if (mediaIds.isNotEmpty()) putJsonArray("media_ids") { mediaIds.forEach { add(it) } }
        }.toString()
        val slot = "dm_pending:$conversationId"
        val saved = cache.store.getMeta(slot)?.takeIf { it.substringAfter('\n') == body }
        val key = saved?.substringBefore('\n') ?: Uuid.random().toString()
        cache.store.setMeta(slot, "$key\n$body")
        val sent = try {
            api.sendMessage(conversationId, body, key)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            // A refusal created nothing, so the next try starts fresh.
            if (error.status < 500) cache.store.setMeta(slot, null)
            throw error
        } catch (_: Exception) {
            // No answer: the same key and body make the second try safe.
            api.sendMessage(conversationId, body, key)
        }
        cache.store.upsertItems(messageRows(conversationId, sent))
        cache.store.setMeta(slot, null)
    }

    /** Sends a failed message again. The API allows this only for failed or unknown ones. */
    suspend fun retry(conversationId: String, messageId: String) =
        cache.store.upsertItems(messageRows(conversationId, listOf(api.retryMessage(messageId))))

    suspend fun refreshSavedReplies(force: Boolean, maxAge: Duration) =
        gate.sync("saved_replies", maxAge, force) { loadSavedReplies() }

    private suspend fun loadSavedReplies() =
        cache.store.replaceItems(Kinds.SAVED_REPLY, "", cache.rows(Kinds.SAVED_REPLY, api.savedReplies()))

    /** [id] is null for a new reply. */
    suspend fun saveReply(id: String?, title: String, text: String) {
        val body = buildJsonObject {
            put("title", title)
            put("text", text)
        }
        if (id == null) api.createSavedReply(body) else api.updateSavedReply(id, body)
        loadSavedReplies()
    }

    suspend fun deleteReply(id: String) {
        api.deleteSavedReply(id)
        cache.delete(Kinds.SAVED_REPLY, id)
    }
}
