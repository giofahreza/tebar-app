package us.qif.contentai.tebar.data

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Kinds of rows in the generic cache table. */
internal object Kinds {
    const val MEDIA = "media"
    const val MEDIA_USAGE = "media_usage"
    const val IDEA_BOARD = "idea_board"
    const val CONVERSATION = "conversation"
    const val MESSAGE = "message"
    const val SAVED_REPLY = "saved_reply"
    const val INSIGHTS = "insights"
    const val POST_INSIGHTS = "post_insights"
    const val AUTOMATION = "automation"
    const val AUTOMATION_RUN = "automation_run"
    const val LINK = "link"
    const val LINK_STATS = "link_stats"
}

/** Decides what is stale and keeps refreshes, and clearing the cache, from overlapping. */
class SyncGate(
    private val store: LocalStore,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val mutex = Mutex()

    /** Runs [block] unless [resource] is still fresh. Records success only. */
    suspend fun sync(resource: String, maxAge: Duration, force: Boolean, block: suspend () -> Unit) {
        mutex.withLock {
            val last = parseInstant(store.getMeta("sync:$resource"))
            if (!force && last != null && now() - last < maxAge) return
            block()
            store.setMeta("sync:$resource", now().toString())
        }
    }

    suspend fun locked(block: suspend () -> Unit) = mutex.withLock { block() }

    fun lastSync(resource: String): Flow<Instant?> = store.meta("sync:$resource").map { parseInstant(it) }
}

/** Reads and writes API objects in the generic cache table. */
internal class ItemCache(
    val store: LocalStore,
    val now: () -> Instant = { Clock.System.now() },
) {
    fun objects(kind: String, parent: String = ""): Flow<List<JsonObject>> =
        store.items(kind, parent).map { rows -> rows.mapNotNull { it.parsed() } }

    fun row(kind: String, id: String, json: JsonElement, parent: String = "", position: Long = 0) =
        ItemRow(kind, id, json.toString(), parent, position, now().toEpochMilliseconds())

    /** Rows in the order the server listed them. */
    fun rows(kind: String, items: List<JsonObject>, parent: String = "", from: Int = 0) =
        items.mapIndexed { index, json -> row(kind, checkNotNull(json.str("id")), json, parent, (from + index).toLong()) }

    /** Saves one changed object, keeping its place in the list. */
    suspend fun update(kind: String, json: JsonObject) {
        val id = checkNotNull(json.str("id"))
        val old = store.itemSnapshot(kind).firstOrNull { it.id == id }
        store.upsertItems(listOf(row(kind, id, json, old?.parent.orEmpty(), old?.position ?: -now().toEpochMilliseconds())))
    }

    /** A single object kept under [id]. */
    suspend fun put(kind: String, id: String, json: JsonElement) = store.upsertItems(listOf(row(kind, id, json)))

    fun single(kind: String, id: String): Flow<JsonObject?> =
        store.items(kind).map { rows -> rows.firstOrNull { it.id == id }?.parsed() }

    suspend fun delete(kind: String, id: String) = store.deleteItems(kind, listOf(id))

    /**
     * Saves one page of a paged list. A first page that is also the last is the whole
     * list, so what is missing from it was deleted. Otherwise nothing is removed.
     */
    suspend fun savePage(kind: String, items: List<JsonObject>, first: Boolean, last: Boolean, parent: String = "") {
        if (first && last) {
            store.replaceItems(kind, parent, rows(kind, items, parent))
            return
        }
        val count = store.itemSnapshot(kind).count { it.parent == parent }
        val known = store.itemSnapshot(kind).associateBy(ItemRow::id)
        val rows = rows(kind, items, parent, from = if (first) 0 else count)
        store.upsertItems(rows.map { row -> if (first) row else row.copy(position = known[row.id]?.position ?: row.position) })
    }
}

internal fun ItemRow.parsed(): JsonObject? = runCatching { tebarJson.parseToJsonElement(json) as? JsonObject }.getOrNull()
