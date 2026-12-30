package us.qif.contentai.tebar.data

import kotlinx.coroutines.flow.Flow

/**
 * The cache the screens read. API objects are kept as their JSON so that new
 * fields survive; the other columns exist only for lookup.
 */
data class AccountRow(val id: String, val json: String)

data class PostRow(
    val id: String,
    val json: String,
    val status: String,
    val effectiveAt: Long,
    val fetchedAt: Long,
)

data class CommentRow(
    val id: String,
    val accountId: String,
    val json: String,
    val replyStatus: String,
    val commentedAt: Long,
    val fetchedAt: Long,
)

interface LocalStore {
    fun accounts(): Flow<List<AccountRow>>
    fun posts(): Flow<List<PostRow>>
    fun comments(): Flow<List<CommentRow>>
    fun meta(key: String): Flow<String?>

    suspend fun accountSnapshot(): List<AccountRow>
    suspend fun postSnapshot(): List<PostRow>
    suspend fun commentSnapshot(): List<CommentRow>

    suspend fun replaceAccounts(rows: List<AccountRow>)
    suspend fun upsertPosts(rows: List<PostRow>)
    suspend fun deletePosts(ids: List<String>)
    suspend fun upsertComments(rows: List<CommentRow>)
    suspend fun deleteComments(ids: List<String>)

    suspend fun getMeta(key: String): String?
    suspend fun setMeta(key: String, value: String?)

    /** Removes cached server data. The unsent draft and session meta are removed only with [everything]. */
    suspend fun clear(everything: Boolean)
}
