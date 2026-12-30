package us.qif.contentai.tebar.data

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private fun String.path() = encodeURLPathPart()

private suspend fun TebarApi.page(path: String, vararg query: Pair<String, String?>) =
    list(send(HttpMethod.Get, path, query.toList() + ("limit" to "50")))

private suspend fun TebarApi.getObject(path: String, query: List<Pair<String, String?>> = emptyList()) =
    obj(send(HttpMethod.Get, path, query))

private suspend fun TebarApi.write(
    method: HttpMethod,
    path: String,
    body: JsonObject? = null,
    headers: Map<String, String> = emptyMap(),
) = send(method, path, json = body?.toString(), headers = headers)

private suspend fun TebarApi.delete(path: String, query: List<Pair<String, String?>> = emptyList()) {
    send(HttpMethod.Delete, path, query)
}

// Media library

suspend fun TebarApi.media(cursor: String?) = page("/v1/media", "cursor" to cursor)
suspend fun TebarApi.mediaUsage(): MediaUsageDto = decode(send(HttpMethod.Get, "/v1/media/usage"))
suspend fun TebarApi.setAltText(id: String, text: String) =
    obj(write(HttpMethod.Patch, "/v1/media/${id.path()}", buildJsonObject { put("alt_text", text.takeIf(String::isNotBlank)) }))
suspend fun TebarApi.deleteMedia(id: String) = delete("/v1/media/${id.path()}")

// Ideas

suspend fun TebarApi.ideaBoard() = getObject("/v1/ideas/board")
suspend fun TebarApi.idea(id: String) = getObject("/v1/ideas/${id.path()}")
suspend fun TebarApi.createIdea(body: JsonObject) = obj(write(HttpMethod.Post, "/v1/ideas", body))
suspend fun TebarApi.updateIdea(id: String, body: JsonObject) = obj(write(HttpMethod.Patch, "/v1/ideas/${id.path()}", body))
suspend fun TebarApi.deleteIdea(id: String) = delete("/v1/ideas/${id.path()}")

suspend fun TebarApi.createColumn(name: String) {
    write(HttpMethod.Post, "/v1/idea-columns", buildJsonObject { put("name", name) })
}

suspend fun TebarApi.renameColumn(id: String, name: String) {
    write(HttpMethod.Patch, "/v1/idea-columns/${id.path()}", buildJsonObject { put("name", name) })
}

suspend fun TebarApi.deleteColumn(id: String, moveTo: String?) =
    delete("/v1/idea-columns/${id.path()}", listOf("move_to" to moveTo))

// Direct messages

suspend fun TebarApi.conversations(status: String, cursor: String?) =
    page("/v1/inbox/conversations", "status" to status, "cursor" to cursor)

suspend fun TebarApi.conversation(id: String) = getObject("/v1/inbox/conversations/${id.path()}")

suspend fun TebarApi.updateConversation(id: String, body: JsonObject) =
    obj(write(HttpMethod.Patch, "/v1/inbox/conversations/${id.path()}", body))

suspend fun TebarApi.messages(id: String, cursor: String?) =
    page("/v1/inbox/conversations/${id.path()}/messages", "cursor" to cursor)

suspend fun TebarApi.sendMessage(id: String, body: JsonObject, key: String) = list(
    write(HttpMethod.Post, "/v1/inbox/conversations/${id.path()}/messages", body, mapOf("Idempotency-Key" to key)),
).first

suspend fun TebarApi.retryMessage(id: String) = obj(write(HttpMethod.Post, "/v1/inbox/messages/${id.path()}/retry"))

// Saved replies

suspend fun TebarApi.savedReplies() = list(send(HttpMethod.Get, "/v1/inbox/saved-replies")).first

suspend fun TebarApi.saveSavedReply(id: String?, title: String, text: String): JsonObject {
    val body = buildJsonObject {
        put("title", title)
        put("text", text)
    }
    return if (id == null) {
        obj(write(HttpMethod.Post, "/v1/inbox/saved-replies", body))
    } else {
        obj(write(HttpMethod.Put, "/v1/inbox/saved-replies/${id.path()}", body))
    }
}

suspend fun TebarApi.deleteSavedReply(id: String) = delete("/v1/inbox/saved-replies/${id.path()}")

// Automations

suspend fun TebarApi.automations() = list(send(HttpMethod.Get, "/v1/automations")).first
suspend fun TebarApi.createAutomation(body: JsonObject) = obj(write(HttpMethod.Post, "/v1/automations", body))
suspend fun TebarApi.updateAutomation(id: String, body: JsonObject) =
    obj(write(HttpMethod.Patch, "/v1/automations/${id.path()}", body))
suspend fun TebarApi.deleteAutomation(id: String) = delete("/v1/automations/${id.path()}")
suspend fun TebarApi.automationRuns(id: String, cursor: String?) =
    page("/v1/automations/${id.path()}/runs", "cursor" to cursor)

// Short links

suspend fun TebarApi.links(cursor: String?) = page("/v1/links", "cursor" to cursor)
suspend fun TebarApi.createLink(body: JsonObject, key: String) =
    obj(write(HttpMethod.Post, "/v1/links", body, mapOf("Idempotency-Key" to key)))
suspend fun TebarApi.updateLink(id: String, body: JsonObject) = obj(write(HttpMethod.Patch, "/v1/links/${id.path()}", body))
suspend fun TebarApi.deleteLink(id: String) = delete("/v1/links/${id.path()}")
suspend fun TebarApi.linkStats(id: String) = getObject("/v1/links/${id.path()}/stats")

// Statistics

suspend fun TebarApi.insightsSummary(accountIds: List<String>, timeZone: String) = getObject(
    "/v1/insights/summary",
    listOf("account_ids" to accountIds.joinToString(","), "tz" to timeZone),
)

/** Returns false while the server is still reading the platforms. */
suspend fun TebarApi.startInsightSync(): Boolean = write(HttpMethod.Post, "/v1/insights/sync").status != 202

suspend fun TebarApi.insightSyncState(): SyncStateDto = decode(send(HttpMethod.Get, "/v1/insights/sync"))

// Replies with media (Threads)

/** The status is 200 when the reply is already out, 202 when it was queued. */
suspend fun TebarApi.replyWithMedia(commentId: String, text: String, mediaIds: List<String>): Pair<Int, JsonObject> {
    val body = buildJsonObject {
        if (text.isNotBlank()) put("text", text)
        putJsonArray("media_ids") { mediaIds.forEach { add(it) } }
    }
    val response = write(HttpMethod.Post, "/v1/comments/${commentId.path()}/reply", body)
    return response.status to obj(response)
}

suspend fun TebarApi.queuedReply(id: String): QueuedReplyDto = decode(send(HttpMethod.Get, "/v1/replies/${id.path()}"))
