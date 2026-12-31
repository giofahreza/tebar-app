package us.qif.contentai.tebar.data

import kotlinx.serialization.json.JsonPrimitive
import io.ktor.client.plugins.timeout
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add

/** The server answered with an error. [code] is stable; [serverMessage] is for display only. */
class ApiException(
    val status: Int,
    val code: String,
    val serverMessage: String,
    val retryAfterSeconds: Int?,
    /** The account the server blames, when it names one. */
    val accountId: String? = null,
) : Exception("Tebar API $status $code")

internal val tebarJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

class TebarApi(
    private val auth: ApiAuth,
    private val baseUrl: String,
    engine: HttpClientEngine,
) {
    constructor(apiKey: String, baseUrl: String, engine: HttpClientEngine) : this(KeyAuth(apiKey), baseUrl, engine)

    private val client = HttpClient(engine) {
        expectSuccess = false
        // Never forward the key to another host.
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 120_000
            requestTimeoutMillis = 600_000
        }
    }

    fun close() = client.close()

    suspend fun me(): MeDto = decode(send(HttpMethod.Get, "/v1/me"))

    suspend fun accounts(): List<JsonObject> = list(send(HttpMethod.Get, "/v1/accounts")).first

    suspend fun postsInRange(from: String, to: String): List<JsonObject> =
        list(send(HttpMethod.Get, "/v1/posts", listOf("from" to from, "to" to to, "limit" to "$RANGE_LIMIT"))).first

    suspend fun posts(status: String? = null, excludeStatus: String? = null, sort: String? = null, cursor: String? = null) =
        list(
            send(
                HttpMethod.Get,
                "/v1/posts",
                listOf("status" to status, "exclude_status" to excludeStatus, "sort" to sort, "cursor" to cursor, "limit" to "50"),
            ),
        )

    suspend fun post(id: String): JsonObject = obj(send(HttpMethod.Get, "/v1/posts/${id.path()}"))

    suspend fun postCounts(): CountsDto = decode(send(HttpMethod.Get, "/v1/posts/counts"))

    suspend fun createPost(body: String, idempotencyKey: String): JsonObject =
        obj(send(HttpMethod.Post, "/v1/posts", json = body, headers = mapOf("Idempotency-Key" to idempotencyKey)))

    suspend fun updatePost(id: String, body: JsonObject): JsonObject =
        obj(send(HttpMethod.Patch, "/v1/posts/${id.path()}", json = body.toString()))

    suspend fun cancelPost(id: String): JsonObject = obj(send(HttpMethod.Delete, "/v1/posts/${id.path()}"))

    suspend fun retryPost(id: String): JsonObject = obj(send(HttpMethod.Post, "/v1/posts/${id.path()}/retry"))

    suspend fun comments(status: String, cursor: String? = null) =
        list(send(HttpMethod.Get, "/v1/comments", listOf("status" to status, "cursor" to cursor, "limit" to "50")))

    suspend fun comment(id: String): JsonObject = obj(send(HttpMethod.Get, "/v1/comments/${id.path()}"))

    suspend fun commentCounts(): CountsDto = decode(send(HttpMethod.Get, "/v1/comments/counts"))

    suspend fun reply(id: String, text: String): JsonObject = obj(commentAction(id, "reply") { put("text", text) })

    /** A reply with files is only queued (202): the answer is the queued reply, not the comment. */
    suspend fun replyWithMedia(id: String, text: String, mediaIds: List<String>): JsonObject = obj(
        commentAction(id, "reply") {
            if (text.isNotEmpty()) put("text", text)
            putJsonArray("media_ids") { mediaIds.forEach { add(it) } }
        },
    )

    suspend fun queuedReply(id: String): JsonObject = obj(send(HttpMethod.Get, "/v1/replies/${id.path()}"))

    suspend fun setReplyStatus(id: String, status: String): JsonObject = obj(
        send(HttpMethod.Patch, "/v1/comments/${id.path()}", json = buildJsonObject { put("reply_status", status) }.toString()),
    )

    suspend fun hide(id: String, hidden: Boolean): JsonObject = obj(commentAction(id, "hide") { put("hidden", hidden) })

    suspend fun like(id: String, liked: Boolean): JsonObject = obj(commentAction(id, "like") { put("liked", liked) })

    /** Returns false while the server is still reading the platforms. */
    suspend fun startCommentSync(): Boolean = send(HttpMethod.Post, "/v1/comments/sync").status != 202

    suspend fun commentSyncState(): SyncStateDto = decode(send(HttpMethod.Get, "/v1/comments/sync"))

    suspend fun pinterestBoards(accountId: String): List<BoardDto> {
        val text = send(HttpMethod.Get, "/v1/accounts/${accountId.path()}/pinterest/boards").body
        val root = tebarJson.parseToJsonElement(text)
        val items = (root as? JsonObject)?.get("data") ?: root
        return items.jsonArray.map { tebarJson.decodeFromJsonElement(BoardDto.serializer(), it) }
    }

    /** Popular tracks a TikTok business account may use. */
    suspend fun tiktokMusic(accountId: String, query: String): List<JsonObject> = list(
        send(HttpMethod.Get, "/v1/accounts/${accountId.path()}/tiktok/music", listOf("q" to query.ifBlank { null })),
    ).first

    /** "Posts used and allowed in the last 24 hours"; the spec gives no field names. */
    suspend fun publishingLimit(accountId: String): JsonObject =
        obj(send(HttpMethod.Get, "/v1/accounts/${accountId.path()}/publishing-limit"))

    /** Untyped in the OpenAPI spec, so the caller reads it leniently. */
    suspend fun tiktokCreatorInfo(accountId: String): JsonObject =
        obj(send(HttpMethod.Get, "/v1/accounts/${accountId.path()}/tiktok/creator-info"))

    suspend fun uploadPhoto(name: String, mimeType: String, bytes: ByteArray): MediaDto = decode(
        send(HttpMethod.Post, "/v1/media/upload", listOf("name" to name), bytes = bytes, bytesType = ContentType.parse(mimeType)),
    )

    suspend fun startUpload(name: String, mimeType: String, size: Long): UploadDto {
        val body = buildJsonObject {
            put("mime_type", mimeType)
            put("size_bytes", size)
            put("original_name", name)
        }
        return decode(send(HttpMethod.Post, "/v1/media/uploads", json = body.toString()))
    }

    suspend fun uploadPart(id: String, part: Int, bytes: ByteArray) {
        send(HttpMethod.Put, "/v1/media/${id.path()}/parts/$part", bytes = bytes, bytesType = ContentType.Application.OctetStream)
    }

    suspend fun completeUpload(id: String): MediaDto = decode(send(HttpMethod.Post, "/v1/media/${id.path()}/complete"))

    /** Tebar downloads the file before it answers, so this can take minutes. */
    suspend fun importMedia(url: String): MediaDto = decode(
        send(HttpMethod.Post, "/v1/media/from-url", json = buildJsonObject { put("url", url) }.toString(), slow = true),
    )

    // region media library and ideas

    suspend fun media(cursor: String?) = list(send(HttpMethod.Get, "/v1/media", listOf("cursor" to cursor, "limit" to "40")))

    suspend fun mediaUsage(): JsonObject = obj(send(HttpMethod.Get, "/v1/media/usage"))

    suspend fun deleteMedia(id: String) {
        send(HttpMethod.Delete, "/v1/media/${id.path()}")
    }

    suspend fun ideaBoard(): JsonObject = obj(send(HttpMethod.Get, "/v1/ideas/board"))

    suspend fun idea(id: String): JsonObject = obj(send(HttpMethod.Get, "/v1/ideas/${id.path()}"))

    suspend fun createIdea(body: JsonObject): JsonObject = obj(send(HttpMethod.Post, "/v1/ideas", json = body.toString()))

    suspend fun updateIdea(id: String, body: JsonObject): JsonObject =
        obj(send(HttpMethod.Patch, "/v1/ideas/${id.path()}", json = body.toString()))

    suspend fun deleteIdea(id: String) {
        send(HttpMethod.Delete, "/v1/ideas/${id.path()}")
    }

    suspend fun createIdeaColumn(body: JsonObject) {
        send(HttpMethod.Post, "/v1/idea-columns", json = body.toString())
    }

    suspend fun updateIdeaColumn(id: String, body: JsonObject) {
        send(HttpMethod.Patch, "/v1/idea-columns/${id.path()}", json = body.toString())
    }

    suspend fun deleteIdeaColumn(id: String, moveTo: String?) {
        send(HttpMethod.Delete, "/v1/idea-columns/${id.path()}", listOf("move_to" to moveTo))
    }

    // endregion

    // region direct messages

    suspend fun conversations(status: String, cursor: String?) = list(
        send(HttpMethod.Get, "/v1/inbox/conversations", listOf("status" to status, "cursor" to cursor, "limit" to "30")),
    )

    suspend fun conversation(id: String): JsonObject = obj(send(HttpMethod.Get, "/v1/inbox/conversations/${id.path()}"))

    suspend fun updateConversation(id: String, body: JsonObject): JsonObject =
        obj(send(HttpMethod.Patch, "/v1/inbox/conversations/${id.path()}", json = body.toString()))

    suspend fun messages(conversationId: String, cursor: String?) = list(
        send(
            HttpMethod.Get,
            "/v1/inbox/conversations/${conversationId.path()}/messages",
            listOf("cursor" to cursor, "limit" to "50"),
        ),
    )

    suspend fun sendMessage(conversationId: String, body: String, idempotencyKey: String): List<JsonObject> = list(
        send(
            HttpMethod.Post,
            "/v1/inbox/conversations/${conversationId.path()}/messages",
            json = body,
            headers = mapOf("Idempotency-Key" to idempotencyKey),
        ),
    ).first

    suspend fun retryMessage(id: String): JsonObject = obj(send(HttpMethod.Post, "/v1/inbox/messages/${id.path()}/retry"))

    suspend fun savedReplies(): List<JsonObject> = list(send(HttpMethod.Get, "/v1/inbox/saved-replies")).first

    suspend fun createSavedReply(body: JsonObject) {
        send(HttpMethod.Post, "/v1/inbox/saved-replies", json = body.toString())
    }

    suspend fun updateSavedReply(id: String, body: JsonObject) {
        send(HttpMethod.Put, "/v1/inbox/saved-replies/${id.path()}", json = body.toString())
    }

    suspend fun deleteSavedReply(id: String) {
        send(HttpMethod.Delete, "/v1/inbox/saved-replies/${id.path()}")
    }

    // endregion

    // region statistics, automations and short links

    suspend fun insightsSummary(accountIds: List<String>, from: String, to: String, zone: String): JsonObject = obj(
        send(
            HttpMethod.Get,
            "/v1/insights/summary",
            listOf("account_ids" to accountIds.joinToString(","), "from" to from, "to" to to, "tz" to zone),
        ),
    )

    suspend fun postInsights(accountId: String, from: String, to: String, zone: String): JsonObject = obj(
        send(HttpMethod.Get, "/v1/accounts/${accountId.path()}/post-insights", listOf("from" to from, "to" to to, "tz" to zone)),
    )

    suspend fun platformPosts(accountId: String, cursor: String?) = list(
        send(HttpMethod.Get, "/v1/accounts/${accountId.path()}/posts", listOf("cursor" to cursor, "limit" to "30")),
    )

    suspend fun automations(): List<JsonObject> = list(send(HttpMethod.Get, "/v1/automations")).first

    suspend fun createAutomation(body: JsonObject): JsonObject =
        obj(send(HttpMethod.Post, "/v1/automations", json = body.toString()))

    suspend fun updateAutomation(id: String, body: JsonObject): JsonObject =
        obj(send(HttpMethod.Patch, "/v1/automations/${id.path()}", json = body.toString()))

    suspend fun deleteAutomation(id: String) {
        send(HttpMethod.Delete, "/v1/automations/${id.path()}")
    }

    suspend fun automationRuns(id: String, cursor: String?) =
        list(send(HttpMethod.Get, "/v1/automations/${id.path()}/runs", listOf("cursor" to cursor, "limit" to "30")))

    suspend fun links(cursor: String?) = list(send(HttpMethod.Get, "/v1/links", listOf("cursor" to cursor, "limit" to "20")))

    suspend fun createLink(body: String, idempotencyKey: String): JsonObject =
        obj(send(HttpMethod.Post, "/v1/links", json = body, headers = mapOf("Idempotency-Key" to idempotencyKey)))

    suspend fun updateLink(id: String, body: JsonObject): JsonObject =
        obj(send(HttpMethod.Patch, "/v1/links/${id.path()}", json = body.toString()))

    suspend fun deleteLink(id: String) {
        send(HttpMethod.Delete, "/v1/links/${id.path()}")
    }

    suspend fun linkStats(id: String): JsonObject = obj(send(HttpMethod.Get, "/v1/links/${id.path()}/stats"))

    // endregion

    private suspend fun commentAction(id: String, action: String, body: JsonObjectBuilder.() -> Unit): Response =
        send(HttpMethod.Post, "/v1/comments/${id.path()}/$action", json = buildJsonObject(body).toString())

    private class Response(val status: Int, val body: String)

    private suspend fun send(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String?>> = emptyList(),
        json: String? = null,
        bytes: ByteArray? = null,
        bytesType: ContentType? = null,
        headers: Map<String, String> = emptyMap(),
        slow: Boolean = false,
    ): Response {
        suspend fun attempt(token: String) = client.request(baseUrl + path) {
            this.method = method
            if (slow) timeout { socketTimeoutMillis = 600_000 }
            header(HttpHeaders.Authorization, "Bearer $token")
            headers.forEach { (name, value) -> header(name, value) }
            query.forEach { (name, value) -> if (value != null) parameter(name, value) }
            if (json != null) setBody(TextContent(json, ContentType.Application.Json))
            if (bytes != null) setBody(ByteArrayContent(bytes, bytesType))
        }
        val used = auth.token()
        var response = attempt(used)
        // An expired OAuth token is renewed once; the refused call changed nothing.
        if (response.status.value == 401 && auth.renew(used)) response = attempt(auth.token())
        val body = response.bodyAsText()
        val status = response.status.value
        if (status !in 200..299) {
            val error = runCatching { tebarJson.decodeFromString<ErrorEnvelopeDto>(body).error }.getOrNull()
            throw ApiException(
                status = status,
                code = error?.code.orEmpty(),
                serverMessage = error?.message.orEmpty(),
                retryAfterSeconds = response.headers[HttpHeaders.RetryAfter]?.toIntOrNull(),
                accountId = ((error?.details as? JsonObject)?.get("account_id") as? JsonPrimitive)?.content,
            )
        }
        return Response(status, body)
    }

    private inline fun <reified T> decode(response: Response): T = tebarJson.decodeFromString(response.body)

    private fun obj(response: Response): JsonObject = tebarJson.parseToJsonElement(response.body).jsonObject

    private fun list(response: Response): Pair<List<JsonObject>, String?> {
        val page = tebarJson.decodeFromString<ListDto<JsonObject>>(response.body)
        return page.data to page.nextCursor
    }

    private fun String.path() = encodeURLPathPart()

    companion object {
        const val RANGE_LIMIT = 500
    }
}
