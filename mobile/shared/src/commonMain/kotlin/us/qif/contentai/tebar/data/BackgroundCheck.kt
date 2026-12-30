package us.qif.contentai.tebar.data

import kotlinx.serialization.json.JsonObject

/** Meta keys of the background check. */
internal const val META_NOTIFY = "notify"
private const val META_SEEN_COMMENTS = "background:comments"
private const val META_SEEN_FAILED = "background:failed"

data class BackgroundNews(val newComments: Int = 0, val newFailedPosts: Int = 0)

/**
 * Looks for comments and failed posts that appeared since the last look. It only reads,
 * and the first look sets the starting point without reporting anything.
 */
class BackgroundCheck(private val api: TebarApi, private val store: LocalStore) {

    /** [stillSignedIn] guards against writing into a cache that was wiped meanwhile. */
    suspend fun run(stillSignedIn: () -> Boolean): BackgroundNews {
        val open = api.commentCounts().total
        val failed = (api.posts(status = "failed").first + api.posts(status = "partial").first)
            .mapNotNull(JsonObject::idOrNull)
        if (!stillSignedIn()) return BackgroundNews()
        val seenComments = store.getMeta(META_SEEN_COMMENTS)?.toIntOrNull()
        val seenFailed = store.getMeta(META_SEEN_FAILED)?.split(',')?.toSet()
        store.setMeta(META_SEEN_COMMENTS, open.toString())
        store.setMeta(META_SEEN_FAILED, failed.joinToString(","))
        return BackgroundNews(
            newComments = if (seenComments == null) 0 else (open - seenComments).coerceAtLeast(0),
            newFailedPosts = if (seenFailed == null) 0 else failed.count { it !in seenFailed },
        )
    }
}

private fun JsonObject.idOrNull(): String? = str("id")
