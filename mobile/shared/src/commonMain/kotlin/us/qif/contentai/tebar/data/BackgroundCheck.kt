package us.qif.contentai.tebar.data

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What appeared since the last background check. */
data class BackgroundNews(val newComments: Int, val failedPosts: Int)

private const val META_COMMENTS = "background:comments"
private const val META_FAILED = "background:failed"
internal val BACKGROUND_KEYS = listOf(META_COMMENTS, META_FAILED)

/**
 * Two requests: the open comment count and the newest failed posts. The first run only
 * records what is already there.
 */
class BackgroundCheck(private val api: TebarApi, private val store: LocalStore) {
    suspend fun run(): BackgroundNews {
        val comments = api.commentCounts().total
        val failed = api.posts(status = "failed").first.mapNotNull { (it["id"] as? JsonPrimitive)?.contentOrNull }

        val oldComments = store.getMeta(META_COMMENTS)?.toIntOrNull()
        val oldFailed = store.getMeta(META_FAILED)?.split(',')?.toSet()

        store.setMeta(META_COMMENTS, comments.toString())
        // Remembered ids accumulate so a post does not notify twice after leaving the first page.
        store.setMeta(META_FAILED, (failed + oldFailed.orEmpty()).distinct().take(200).joinToString(","))

        return BackgroundNews(
            newComments = if (oldComments == null) 0 else (comments - oldComments).coerceAtLeast(0),
            failedPosts = if (oldFailed == null) 0 else failed.count { it !in oldFailed },
        )
    }
}
