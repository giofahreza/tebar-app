package us.qif.contentai.tebar.data

import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import us.qif.contentai.tebar.model.Automation
import us.qif.contentai.tebar.model.AutomationKind
import us.qif.contentai.tebar.model.AutomationRun
import us.qif.contentai.tebar.model.Conversation
import us.qif.contentai.tebar.model.Idea
import us.qif.contentai.tebar.model.IdeaColumn
import us.qif.contentai.tebar.model.LibraryMedia
import us.qif.contentai.tebar.model.LinkStats
import us.qif.contentai.tebar.model.MediaUsage
import us.qif.contentai.tebar.model.Message
import us.qif.contentai.tebar.model.NewAutomation
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.model.SavedReply
import us.qif.contentai.tebar.model.ShortLink

/** The media reply was accepted but is not out yet. */
class ReplyQueuedException : Exception()

private const val MEDIA = "media"
private const val COLUMNS = "idea_columns"
private const val IDEAS = "ideas"
private const val CONVERSATIONS = "conversations"
private const val SAVED_REPLIES = "saved_replies"
private const val AUTOMATIONS = "automations"
private const val LINKS = "links"
private const val LINK_STATS = "link_stats"
private const val SUMMARY = "summary"
private fun messagesKind(conversationId: String) = "messages:$conversationId"
private fun runsKind(automationId: String) = "runs:$automationId"

/** What an unanswered write was, so that trying again reuses its idempotency key. */
@Serializable
private data class PendingWrite(val key: String, val body: String)

/**
 * The media library, ideas, messages, automations, links and statistics.
 * The same rule as [TebarRepository]: screens read the cache, writes go to the API first.
 */
class ExtrasRepository(
    private val api: TebarApi,
    private val store: LocalStore,
    private val files: MediaFiles,
    private val posts: TebarRepository,
    private val now: () -> Instant = { Clock.System.now() },
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    private inline fun <reified T> ItemRow.decode(): T = tebarJson.decodeFromString<T>(json)

    private fun <T> list(kind: String, sortDescending: Boolean, map: (ItemRow) -> T): Flow<List<T>> =
        store.items(kind).map { rows ->
            val sorted = if (sortDescending) rows.sortedByDescending(ItemRow::sort) else rows.sortedBy(ItemRow::sort)
            sorted.map(map)
        }

    val media: Flow<List<LibraryMedia>> = list(MEDIA, true) { it.decode<LibraryMediaDto>().toModel() }

    val mediaUsage: Flow<MediaUsage?> = store.meta(META_MEDIA_USAGE).map { value ->
        value?.split('/')?.mapNotNull(String::toLongOrNull)?.takeIf { it.size == 3 }
            ?.let { MediaUsage(it[0], it[1], it[2].toInt()) }
    }

    val board: Flow<List<IdeaColumn>> = kotlinx.coroutines.flow.combine(
        list(COLUMNS, false) { it.decode<IdeaColumnDto>() },
        list(IDEAS, false) { it.decode<IdeaDto>().toModel() },
    ) { columns, ideas ->
        columns.map { column -> IdeaColumn(column.id, column.name, ideas.filter { it.columnId == column.id }) }
    }

    val conversations: Flow<List<Conversation>> = list(CONVERSATIONS, true) { it.decode<ConversationDto>().toModel() }

    fun messages(conversationId: String): Flow<List<Message>> =
        list(messagesKind(conversationId), false) { it.decode<MessageDto>().toModel() }

    val savedReplies: Flow<List<SavedReply>> = list(SAVED_REPLIES, false) { it.decode<SavedReplyDto>().toModel() }

    val automations: Flow<List<Automation>> = list(AUTOMATIONS, false) { it.decode<AutomationDto>().toModel() }

    fun runs(automationId: String): Flow<List<AutomationRun>> =
        list(runsKind(automationId), true) { it.decode<RunDto>().toModel() }

    val links: Flow<List<ShortLink>> = list(LINKS, true) { it.decode<LinkDto>().toModel() }

    fun linkStats(id: String): Flow<LinkStats?> = store.items(LINK_STATS).map { rows ->
        rows.firstOrNull { it.id == id }?.decode<LinkStatsDto>()?.toModel()
    }

    val insights: Flow<Pair<InsightsSummary, Instant>?> = store.items(KIND_INSIGHTS).map { rows ->
        rows.firstOrNull()?.let { row ->
            parseInsights(row.decode<JsonObject>()) to Instant.fromEpochMilliseconds(row.fetchedAt)
        }
    }

    // region cache writes

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.id(): String = checkNotNull(string("id")) { "Item without id" }
    private fun JsonObject.millis(key: String): Long = parseInstant(string(key))?.toEpochMilliseconds() ?: 0
    private fun JsonObject.accountId(): String? = (get("account") as? JsonObject)?.string("id") ?: string("account_id")

    private fun row(kind: String, json: JsonObject, sort: Long = 0, accountId: String? = null, id: String = json.id()) =
        ItemRow(kind, id, json.toString(), sort, accountId, now().toEpochMilliseconds())

    /**
     * Saves one page of a list ordered newest first. Cached rows are removed only where the
     * answer proves they are gone: anywhere when the page is the whole list, otherwise only
     * among rows newer than the oldest one received. [inList] narrows to the listed subset.
     */
    private suspend fun savePage(
        kind: String,
        rows: List<ItemRow>,
        cursor: String?,
        next: String?,
        inList: (ItemRow) -> Boolean = { true },
    ) {
        store.upsertItems(rows)
        if (cursor != null) return
        val seen = rows.map(ItemRow::id).toSet()
        val oldest = rows.minOfOrNull(ItemRow::sort)
        val gone = store.itemSnapshot(kind).filter {
            it.id !in seen && inList(it) && (next == null || (oldest != null && it.sort > oldest))
        }
        store.deleteItems(kind, gone.map(ItemRow::id))
    }

    /** Saves a list that always arrives whole, keeping the server's order. */
    private suspend fun saveAll(kind: String, items: List<JsonObject>) =
        savePage(kind, items.mapIndexed { index, json -> row(kind, json, index.toLong(), json.accountId()) }, null, null)

    /** An item after a write: keeps its place, or goes last. */
    private suspend fun saveOne(kind: String, json: JsonObject) {
        val existing = store.itemSnapshot(kind)
        val sort = existing.firstOrNull { it.id == json.id() }?.sort ?: ((existing.maxOfOrNull(ItemRow::sort) ?: -1) + 1)
        store.upsertItems(listOf(row(kind, json, sort, json.accountId())))
    }

    private suspend fun remove(kind: String, id: String) = store.deleteItems(kind, listOf(id))

    // endregion

    /**
     * A reload after a write that already succeeded. Its failure must not look like the
     * write failing, or the user would do it again.
     */
    private suspend fun reload(block: suspend () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // The next refresh catches up.
        }
    }

    // region media library

    suspend fun mediaPage(cursor: String?): String? {
        val (items, next) = api.media(cursor)
        savePage(MEDIA, items.map { row(MEDIA, it, it.millis("created_at")) }, cursor, next)
        if (cursor == null) {
            val usage = api.mediaUsage()
            store.setMeta(META_MEDIA_USAGE, "${usage.usedBytes}/${usage.limitBytes}/${usage.count}")
        }
        return next
    }

    suspend fun uploadToLibrary(items: List<PickedMedia>) {
        try {
            items.forEach { posts.upload(it.path, it.name, it.mimeType, it.size, keep = true) }
        } finally {
            // Only these copies: the unsent post keeps its own.
            items.forEach { files.delete(it.path) }
        }
        reload { mediaPage(null) }
    }

    suspend fun setAltText(id: String, text: String) {
        val updated = api.setAltText(id, text)
        val cached = store.itemSnapshot(MEDIA).firstOrNull { it.id == id } ?: return
        // The single-item answer lacks the use count, so it is carried over.
        val merged = JsonObject(cached.decode<JsonObject>() + updated)
        store.upsertItems(listOf(cached.copy(json = merged.toString())))
    }

    suspend fun deleteMedia(id: String) {
        api.deleteMedia(id)
        remove(MEDIA, id)
    }

    // endregion

    // region ideas

    suspend fun refreshBoard() {
        val columns = (api.ideaBoard()["columns"] as? kotlinx.serialization.json.JsonArray)
            ?.filterIsInstance<JsonObject>().orEmpty()
        saveAll(COLUMNS, columns.map { JsonObject(it - "ideas") })
        saveAll(
            IDEAS,
            columns.flatMap { column ->
                (column["ideas"] as? kotlinx.serialization.json.JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
            },
        )
    }

    suspend fun fullIdea(id: String): Idea = tebarJson.decodeFromJsonElement(IdeaDto.serializer(), api.idea(id)).toModel()

    suspend fun saveIdea(id: String?, text: String, columnId: String) {
        if (id == null) {
            api.createIdea(buildJsonObject { put("text", text); put("column_id", columnId) })
        } else {
            api.updateIdea(id, buildJsonObject { put("text", text) })
        }
        reload { refreshBoard() }
    }

    suspend fun moveIdea(id: String, columnId: String) {
        api.updateIdea(id, buildJsonObject { put("column_id", columnId) })
        reload { refreshBoard() }
    }

    suspend fun deleteIdea(id: String) {
        api.deleteIdea(id)
        remove(IDEAS, id)
    }

    suspend fun saveColumn(id: String?, name: String) {
        if (id == null) api.createColumn(name) else api.renameColumn(id, name)
        reload { refreshBoard() }
    }

    suspend fun deleteColumn(id: String, moveTo: String?) {
        api.deleteColumn(id, moveTo)
        reload { refreshBoard() }
    }

    // endregion

    // region messages

    private fun conversationRow(json: JsonObject) =
        row(CONVERSATIONS, json, json.millis("last_message_at"), json.accountId())

    suspend fun conversationsPage(status: String, cursor: String?): String? {
        val (items, next) = api.conversations(status, cursor)
        savePage(CONVERSATIONS, items.map(::conversationRow), cursor, next) {
            it.decode<ConversationDto>().status == status
        }
        return next
    }

    private suspend fun messageRows(conversationId: String, items: List<JsonObject>): List<ItemRow> {
        val accountId = store.itemSnapshot(CONVERSATIONS).firstOrNull { it.id == conversationId }?.accountId
        return items.map { row(messagesKind(conversationId), it, it.millis("sent_at"), accountId) }
    }

    suspend fun messagesPage(conversationId: String, cursor: String?): String? {
        val (items, next) = api.messages(conversationId, cursor)
        savePage(messagesKind(conversationId), messageRows(conversationId, items), cursor, next)
        return next
    }

    suspend fun markRead(conversationId: String) {
        store.upsertItems(listOf(conversationRow(api.updateConversation(conversationId, buildJsonObject { put("read", true) }))))
    }

    suspend fun setConversationStatus(conversationId: String, status: String) {
        val updated = api.updateConversation(conversationId, buildJsonObject { put("status", status) })
        store.upsertItems(listOf(conversationRow(updated)))
    }

    /** Sending twice is prevented by the key: a lost answer is retried with the same one. */
    suspend fun sendMessage(conversationId: String, text: String) {
        val body = buildJsonObject { put("text", text) }
        val sent = idempotent("dm_send:$conversationId", body) { key -> api.sendMessage(conversationId, body, key) }
        store.upsertItems(messageRows(conversationId, sent))
        // Tebar sends within seconds; show whether it went out.
        pause(3_000)
        reload { messagesPage(conversationId, null) }
    }

    suspend fun retryMessage(conversationId: String, messageId: String) {
        val updated = api.retryMessage(messageId)
        store.upsertItems(messageRows(conversationId, listOf(updated)))
    }

    // endregion

    // region saved replies

    suspend fun refreshSavedReplies() = saveAll(SAVED_REPLIES, api.savedReplies())

    suspend fun saveSavedReply(id: String?, title: String, text: String) =
        saveOne(SAVED_REPLIES, api.saveSavedReply(id, title, text))

    suspend fun deleteSavedReply(id: String) {
        api.deleteSavedReply(id)
        remove(SAVED_REPLIES, id)
    }

    // endregion

    // region automations

    suspend fun refreshAutomations() = saveAll(AUTOMATIONS, api.automations())

    suspend fun createAutomation(new: NewAutomation) = saveOne(AUTOMATIONS, api.createAutomation(automationBody(new)))

    suspend fun setAutomationEnabled(id: String, enabled: Boolean) =
        saveOne(AUTOMATIONS, api.updateAutomation(id, buildJsonObject { put("enabled", enabled) }))

    /** Changes name and wording; everything else in the actions is sent back as it was. */
    suspend fun editAutomation(id: String, name: String, message: String, publicReplies: List<String>) {
        val cached = checkNotNull(store.itemSnapshot(AUTOMATIONS).firstOrNull { it.id == id }).decode<AutomationDto>()
        val body = buildJsonObject {
            put("name", name)
            val actions = cached.actions
            if (actions != null && (message.isNotBlank() || publicReplies.isNotEmpty())) {
                val changed = actions.toMutableMap()
                (actions["message"] as? JsonObject)?.let { old ->
                    changed["message"] = JsonObject(old + ("text" to JsonPrimitive(message)))
                }
                if ("public_replies" in actions) {
                    changed["public_replies"] = kotlinx.serialization.json.JsonArray(publicReplies.map(::JsonPrimitive))
                }
                put("actions", JsonObject(changed.filterValues { it !is JsonNull }))
            }
        }
        saveOne(AUTOMATIONS, api.updateAutomation(id, body))
    }

    suspend fun deleteAutomation(id: String) {
        api.deleteAutomation(id)
        remove(AUTOMATIONS, id)
    }

    suspend fun runsPage(automationId: String, cursor: String?): String? {
        val (items, next) = api.automationRuns(automationId, cursor)
        val kind = runsKind(automationId)
        // Runs name people, so they go when the account does.
        val accountId = store.itemSnapshot(AUTOMATIONS).firstOrNull { it.id == automationId }?.accountId
        savePage(kind, items.map { row(kind, it, it.millis("run_at"), accountId) }, cursor, next)
        return next
    }

    // endregion

    // region links

    private fun linkRow(json: JsonObject) = row(LINKS, json, json.millis("created_at"))

    suspend fun linksPage(cursor: String?): String? {
        val (items, next) = api.links(cursor)
        savePage(LINKS, items.map(::linkRow), cursor, next)
        return next
    }

    suspend fun createLink(url: String, title: String, alias: String) {
        val body = buildJsonObject {
            put("url", url)
            putIfFilled("title", title)
            putIfFilled("alias", alias)
        }
        val created = idempotent("link_create", body) { key -> api.createLink(body, key) }
        store.upsertItems(listOf(linkRow(created)))
    }

    private fun JsonObjectBuilder.putIfFilled(key: String, value: String) {
        if (value.isNotBlank()) put(key, value.trim())
    }

    suspend fun setLinkEnabled(id: String, enabled: Boolean) {
        store.upsertItems(listOf(linkRow(api.updateLink(id, buildJsonObject { put("enabled", enabled) }))))
    }

    suspend fun deleteLink(id: String) {
        api.deleteLink(id)
        remove(LINKS, id)
        remove(LINK_STATS, id)
    }

    suspend fun refreshLinkStats(id: String) {
        store.upsertItems(listOf(row(LINK_STATS, api.linkStats(id), id = id)))
    }

    // endregion

    // region statistics

    suspend fun refreshInsights(timeZone: String) {
        val ids = store.accountSnapshot().map(AccountRow::id).take(100)
        if (ids.isEmpty()) return
        store.upsertItems(listOf(row(KIND_INSIGHTS, api.insightsSummary(ids, timeZone), id = SUMMARY)))
    }

    /** Asks Tebar to read new numbers from the platforms, then reloads. */
    suspend fun syncInsights(timeZone: String) {
        if (!api.startInsightSync()) {
            var attempts = 0
            while (api.insightSyncState().status == "running" && attempts++ < 30) pause(2_000)
        }
        refreshInsights(timeZone)
    }

    // endregion

    /**
     * Threads only. Never retried automatically, like any reply: each try uploads new files,
     * so the server could not recognise the repeat.
     */
    suspend fun replyWithMedia(commentId: String, text: String, items: List<PickedMedia>) {
        val mediaIds = items.map { posts.upload(it.path, it.name, it.mimeType, it.size) }
        val (status, answer) = try {
            api.replyWithMedia(commentId, text, mediaIds)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            if (error.status < 500) throw error
            throw ReplyUnconfirmedException(null)
        } catch (_: Exception) {
            throw ReplyUnconfirmedException(null)
        }
        items.forEach { files.delete(it.path) }
        if (status == 202) awaitReply(tebarJson.decodeFromJsonElement(QueuedReplyDto.serializer(), answer).id)
        reload { posts.recheckComment(commentId) }
    }

    private suspend fun awaitReply(replyId: String) {
        repeat(20) {
            val reply = try {
                api.queuedReply(replyId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Accepted by Tebar; only its progress is unknown.
                throw ReplyQueuedException()
            }
            when (reply.status) {
                "sent" -> return
                "failed" -> throw ApiException(422, "reply_failed", reply.errorMessage.orEmpty(), null)
            }
            pause(3_000)
        }
        throw ReplyQueuedException()
    }

    /** Runs [send] with a key saved alongside the body, so that a repeat cannot act twice. */
    @OptIn(ExperimentalUuidApi::class)
    private suspend fun <T> idempotent(slot: String, body: JsonObject, send: suspend (key: String) -> T): T {
        val text = body.toString()
        val saved = store.getMeta(slot)?.let { runCatching { tebarJson.decodeFromString<PendingWrite>(it) }.getOrNull() }
        val pending = saved?.takeIf { it.body == text } ?: PendingWrite(Uuid.random().toString(), text)
        store.setMeta(slot, tebarJson.encodeToString(PendingWrite.serializer(), pending))
        val result = try {
            send(pending.key)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            throw error
        } catch (_: Exception) {
            send(pending.key)
        }
        store.setMeta(slot, null)
        return result
    }

    private companion object {
        // The "count:" prefix lets clearing the cache remove it.
        const val META_MEDIA_USAGE = "count:media_usage"
    }
}

/** The trigger and actions each automation kind takes. */
internal fun automationBody(new: NewAutomation): JsonObject = buildJsonObject {
    put("account_id", new.accountId)
    put("kind", new.kind.api)
    put("name", new.name)
    putJsonObject("trigger") {
        if (new.kind != AutomationKind.DefaultReply) {
            putJsonArray("keywords") { new.keywords.forEach { add(it) } }
            if (new.kind != AutomationKind.DmKeyword) {
                put("scope", "any")
                put("match", if (new.keywords.isEmpty()) "any" else "contains")
            } else {
                put("match", "contains")
            }
        }
    }
    putJsonObject("actions") {
        if (new.kind == AutomationKind.CommentReply) {
            putJsonArray("public_replies") { new.publicReplies.forEach { add(it) } }
        } else {
            putJsonObject("message") { put("text", new.message) }
        }
    }
}
