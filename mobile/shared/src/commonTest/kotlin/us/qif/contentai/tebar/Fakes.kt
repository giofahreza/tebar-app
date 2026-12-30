package us.qif.contentai.tebar

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import us.qif.contentai.tebar.data.AccountRow
import us.qif.contentai.tebar.data.CommentRow
import us.qif.contentai.tebar.data.ItemRow
import us.qif.contentai.tebar.data.LocalStore
import us.qif.contentai.tebar.data.MediaFiles
import us.qif.contentai.tebar.data.PostRow
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.data.TebarRepository

internal class FakeStore : LocalStore {
    private val accountRows = MutableStateFlow(emptyMap<String, AccountRow>())
    private val postRows = MutableStateFlow(emptyMap<String, PostRow>())
    private val commentRows = MutableStateFlow(emptyMap<String, CommentRow>())
    private val values = MutableStateFlow(emptyMap<String, String>())

    private val itemRows = MutableStateFlow(emptyMap<Pair<String, String>, ItemRow>())

    override fun items(kind: String, parent: String) = itemRows.map { rows ->
        rows.values.filter { it.kind == kind && it.parent == parent }.sortedWith(compareBy({ it.position }, { it.id }))
    }
    override suspend fun itemSnapshot(kind: String) = itemRows.value.values.filter { it.kind == kind }
    override suspend fun upsertItems(rows: List<ItemRow>) { itemRows.value += rows.associateBy { it.kind to it.id } }
    override suspend fun replaceItems(kind: String, parent: String, rows: List<ItemRow>) {
        itemRows.value = itemRows.value.filterValues { it.kind != kind || it.parent != parent } +
            rows.associateBy { it.kind to it.id }
    }
    override suspend fun deleteItems(kind: String, ids: List<String>) { itemRows.value -= ids.map { kind to it }.toSet() }

    override fun accounts() = accountRows.map { it.values.toList() }
    override fun posts() = postRows.map { it.values.toList() }
    override fun comments() = commentRows.map { it.values.toList() }
    override fun meta(key: String) = values.map { it[key] }
    override suspend fun accountSnapshot() = accountRows.value.values.toList()
    override suspend fun postSnapshot() = postRows.value.values.toList()
    override suspend fun commentSnapshot() = commentRows.value.values.toList()
    override suspend fun replaceAccounts(rows: List<AccountRow>) { accountRows.value = rows.associateBy { it.id } }
    override suspend fun upsertPosts(rows: List<PostRow>) { postRows.value += rows.associateBy { it.id } }
    override suspend fun deletePosts(ids: List<String>) { postRows.value -= ids.toSet() }
    override suspend fun upsertComments(rows: List<CommentRow>) { commentRows.value += rows.associateBy { it.id } }
    override suspend fun deleteComments(ids: List<String>) { commentRows.value -= ids.toSet() }
    override suspend fun getMeta(key: String) = values.value[key]
    override suspend fun setMeta(key: String, value: String?) {
        values.value = if (value == null) values.value - key else values.value + (key to value)
    }
    override suspend fun clear(everything: Boolean) {
        accountRows.value = emptyMap()
        postRows.value = emptyMap()
        commentRows.value = emptyMap()
        itemRows.value = emptyMap()
        values.value = if (everything) emptyMap() else values.value.filterKeys { !it.startsWith("sync:") && !it.startsWith("count:") }
    }
}

internal class FakeFiles : MediaFiles {
    val content = mutableMapOf<String, ByteArray>()
    var pickedCleared = 0
    override suspend fun read(path: String, offset: Long, length: Int) =
        content.getValue(path).copyOfRange(offset.toInt(), offset.toInt() + length)
    override suspend fun delete(path: String) { content.remove(path) }
    override suspend fun deleteAllPicked() { pickedCleared++ }
    override fun thumbnailPath(mediaId: String): String? = null
    override suspend fun saveThumbnail(mediaId: String, url: String) = Unit
    override suspend fun deleteThumbnails(mediaIds: List<String>) = Unit
    override suspend fun deleteAllThumbnails() = Unit
}

internal class Recorded(val method: String, val path: String, val body: String, val idempotencyKey: String?, val size: Long)

/** A server whose answers each test decides. Every request is recorded. */
internal class FakeServer(
    var handle: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { notFound() },
) {
    val requests = mutableListOf<Recorded>()
    val engine = MockEngine { request ->
        val body = request.body
        requests += Recorded(
            method = request.method.value,
            path = request.url.encodedPath,
            body = (body as? TextContent)?.text.orEmpty(),
            idempotencyKey = request.headers["Idempotency-Key"],
            size = (body as? OutgoingContent.ByteArrayContent)?.bytes()?.size?.toLong() ?: 0,
        )
        handle(request)
    }

    fun repository(store: LocalStore, files: MediaFiles, scope: CoroutineScope, now: () -> Instant) =
        TebarRepository(TebarApi("tb_live_test", "https://tebar.test", engine), store, files, scope, now)
}

internal fun MockRequestHandleScope.json(body: String, status: Int = 200) =
    respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))

internal fun MockRequestHandleScope.notFound() = json("""{"error":{"code":"not_found","message":"No"}}""", 404)

internal fun postJson(id: String, status: String = "scheduled", at: String = "2027-01-05T10:00:00Z", account: String = "a1") =
    """{"id":"$id","content":"Hello $id","status":"$status","scheduled_at":"$at","created_at":"2026-12-01T00:00:00Z",
    "media":[],"targets":[{"account_id":"$account","platform":"instagram","username":"shop","status":"pending"}]}"""

internal fun commentJson(id: String, replies: String = "[]", status: String = "unreplied") =
    """{"id":"$id","account":{"id":"a1","platform":"instagram","username":"shop"},"author_username":"ana",
    "text":"Price?","reply_status":"$status","commented_at":"2026-12-29T00:00:00Z","replies":$replies}"""

internal fun list(vararg items: String, next: String? = null) =
    """{"data":[${items.joinToString(",")}],"next_cursor":${next?.let { "\"$it\"" }}}"""
