package us.qif.contentai.tebar.data

import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import us.qif.contentai.tebar.model.Idea

private const val BOARD = "board"
private const val USAGE = "usage"

/** The media library and the ideas board. */
class LibraryRepository internal constructor(
    private val api: TebarApi,
    private val cache: ItemCache,
    private val gate: SyncGate,
) {
    val media = cache.objects(Kinds.MEDIA).map { items -> items.map { it.toMediaItem() } }
    val usage = cache.single(Kinds.MEDIA_USAGE, USAGE).map { it?.toMediaUsage() }
    val board = cache.single(Kinds.IDEA_BOARD, BOARD).map { it?.toIdeaColumns() }

    val mediaUpdatedAt = gate.lastSync("media")
    val boardUpdatedAt = gate.lastSync("ideas")

    /** One page of the library; returns the cursor of the next one. */
    suspend fun mediaPage(cursor: String?): String? {
        val (items, next) = api.media(cursor)
        cache.savePage(Kinds.MEDIA, items, first = cursor == null, last = next == null)
        if (cursor == null) cache.put(Kinds.MEDIA_USAGE, USAGE, api.mediaUsage())
        cache.store.setMeta("sync:media", cache.now().toString())
        return next
    }

    suspend fun deleteMedia(id: String) {
        api.deleteMedia(id)
        cache.delete(Kinds.MEDIA, id)
        cache.put(Kinds.MEDIA_USAGE, USAGE, api.mediaUsage())
    }

    suspend fun refreshBoard(force: Boolean) = gate.sync("ideas", 5.minutes, force) { loadBoard() }

    private suspend fun loadBoard() = cache.put(Kinds.IDEA_BOARD, BOARD, api.ideaBoard())

    suspend fun idea(id: String): Idea = api.idea(id).toIdea()

    /** Every change is followed by reading the board again, which holds the order. */
    private suspend fun change(block: suspend () -> Unit) {
        block()
        loadBoard()
    }

    suspend fun createIdea(text: String, columnId: String) = change {
        api.createIdea(
            buildJsonObject {
                put("text", text)
                put("column_id", columnId)
            },
        )
    }

    suspend fun updateIdea(id: String, text: String) = change { api.updateIdea(id, buildJsonObject { put("text", text) }) }

    suspend fun moveIdea(id: String, columnId: String? = null, beforeId: String? = null, afterId: String? = null) = change {
        api.updateIdea(
            id,
            buildJsonObject {
                columnId?.let { put("column_id", it) }
                beforeId?.let { put("before_id", it) }
                afterId?.let { put("after_id", it) }
            },
        )
    }

    suspend fun deleteIdea(id: String) = change { api.deleteIdea(id) }

    suspend fun createColumn(name: String) = change { api.createIdeaColumn(buildJsonObject { put("name", name) }) }

    suspend fun renameColumn(id: String, name: String) =
        change { api.updateIdeaColumn(id, buildJsonObject { put("name", name) }) }

    suspend fun deleteColumn(id: String, moveTo: String?) = change { api.deleteIdeaColumn(id, moveTo) }
}
