package us.qif.contentai.tebar.data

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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
) : Exception("Tebar API $status $code")

internal val tebarJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/**
 * [credential] is an API key or stored OAuth tokens. [credentials] is where renewed tokens
 * are kept; without it an expired token is not renewed.
 */
class TebarApi(
    private val credential: String,
    private val baseUrl: String,
    engine: HttpClientEngine,
    private val credentials: SecureCredentialStore? = null,
) {
    private var bearer = OAuthTokens.decode(credential)?.access ?: credential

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

    /** Untyped in the OpenAPI spec, so the caller reads it leniently. */
    suspend fun tiktokCreatorInfo(accountId: String): JsonObject =
        obj(send(HttpMethod.Get, "/v1/accounts/${accountId.path()}/tiktok/creator-info"))

    /** [keep] puts the file in the media library rather than leaving it to expire. */
    suspend fun uploadPhoto(name: String, mimeType: String, bytes: ByteArray, keep: Boolean = false): MediaDto = decode(
        send(
            HttpMethod.Post,
            "/v1/media/upload",
            listOf("name" to name, "keep" to "true".takeIf { keep }),
            bytes = bytes,
            bytesType = ContentType.parse(mimeType),
        ),
    )

    suspend fun startUpload(name: String, mimeType: String, size: Long, keep: Boolean = false): UploadDto {
        val body = buildJsonObject {
            put("mime_type", mimeType)
            put("size_bytes", size)
            put("original_name", name)
            if (keep) put("keep", true)
        }
        return decode(send(HttpMethod.Post, "/v1/media/uploads", json = body.toString()))
    }

    suspend fun uploadPart(id: String, part: Int, bytes: ByteArray) {
        send(HttpMethod.Put, "/v1/media/${id.path()}/parts/$part", bytes = bytes, bytesType = ContentType.Application.OctetStream)
    }

    suspend fun completeUpload(id: String): MediaDto = decode(send(HttpMethod.Post, "/v1/media/${id.path()}/complete"))

    private suspend fun commentAction(id: String, action: String, body: JsonObjectBuilder.() -> Unit): Response =
        send(HttpMethod.Post, "/v1/comments/${id.path()}/$action", json = buildJsonObject(body).toString())

    internal class Response(val status: Int, val body: String)

    internal suspend fun send(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String?>> = emptyList(),
        json: String? = null,
        bytes: ByteArray? = null,
        bytesType: ContentType? = null,
        headers: Map<String, String> = emptyMap(),
    ): Response {
        suspend fun attempt(token: String) = client.request(baseUrl + path) {
            this.method = method
            header(HttpHeaders.Authorization, "Bearer $token")
            headers.forEach { (name, value) -> header(name, value) }
            query.forEach { (name, value) -> if (value != null) parameter(name, value) }
            if (json != null) setBody(TextContent(json, ContentType.Application.Json))
            if (bytes != null) setBody(ByteArrayContent(bytes, bytesType))
        }
        val used = bearer
        var response = attempt(used)
        // A 401 means nothing was done, so sending once more cannot repeat a write.
        if (response.status.value == 401) renew(used)?.let { response = attempt(it) }
        val body = response.bodyAsText()
        val status = response.status.value
        if (status !in 200..299) {
            val error = runCatching { tebarJson.decodeFromString<ErrorEnvelopeDto>(body).error }.getOrNull()
            throw ApiException(
                status = status,
                code = error?.code.orEmpty(),
                serverMessage = error?.message.orEmpty(),
                retryAfterSeconds = response.headers[HttpHeaders.RetryAfter]?.toIntOrNull(),
            )
        }
        return Response(status, body)
    }

    /** A newer access token, or null if there is none to be had. */
    private suspend fun renew(used: String): String? {
        val store = credentials ?: return null
        if (OAuthTokens.decode(credential) == null) return null
        // Refresh tokens may work only once, so the app and the background check take turns.
        return renewal.withLock {
            val stored = store.read()
            val tokens = OAuthTokens.decode(stored)
            if (tokens == null || !isSameSignIn(credential, stored)) return@withLock null
            val next = if (tokens.access != used) {
                tokens
            } else {
                val renewed = OAuthClient(client, baseUrl).refresh(tokens) ?: return@withLock null
                // Signed out meanwhile: do not bring the sign-in back.
                if (store.read() != stored || !store.write(renewed.encode())) return@withLock null
                renewed
            }
            bearer = next.access
            next.access
        }
    }

    internal inline fun <reified T> decode(response: Response): T = tebarJson.decodeFromString(response.body)

    internal fun obj(response: Response): JsonObject = tebarJson.parseToJsonElement(response.body).jsonObject

    internal fun list(response: Response): Pair<List<JsonObject>, String?> {
        val page = tebarJson.decodeFromString<ListDto<JsonObject>>(response.body)
        return page.data to page.nextCursor
    }

    internal fun String.path() = encodeURLPathPart()

    companion object {
        const val RANGE_LIMIT = 500
        private val renewal = Mutex()
    }
}
