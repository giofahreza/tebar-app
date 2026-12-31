package us.qif.contentai.tebar.state

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import us.qif.contentai.tebar.data.PostEdit
import us.qif.contentai.tebar.data.TebarRepository
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.Comment
import us.qif.contentai.tebar.model.Post

enum class PostFilter(internal val statuses: List<String>) {
    All(listOf("scheduled", "draft", "published", "failed", "partial")),
    Scheduled(listOf("scheduled")),
    Drafts(listOf("draft")),
    Published(listOf("published")),
    Failed(listOf("failed", "partial")),
}

/** Cached content as state, plus the refresh and management actions for it. */
class ContentStateHolder(
    private val repository: TebarRepository,
    private val runner: ActionRunner,
    scope: CoroutineScope,
) {
    /** null until the cache has been read, so screens can tell loading from empty. */
    val posts: StateFlow<List<Post>?> = repository.posts.asState<List<Post>?>(scope, null)
    val accounts: StateFlow<List<Account>> = repository.accounts.asState(scope, emptyList())
    val comments: StateFlow<List<Comment>?> = repository.comments.asState<List<Comment>?>(scope, null)
    /** Creating and changing. */
    val canWrite: StateFlow<Boolean> =
        combine(repository.canWrite, runner.suspended, runner.readOnly) { write, suspended, readOnly ->
            write && !suspended && !readOnly
        }.asState(scope, false)
    /** Deleting and canceling, which a suspended user may still do. */
    val canDelete: StateFlow<Boolean> =
        combine(repository.canWrite, runner.readOnly) { write, readOnly -> write && !readOnly }.asState(scope, false)
    val userLabel: StateFlow<String> = repository.userLabel.asState(scope, "")
    val scheduledCount: StateFlow<Int?> = repository.scheduledCount.asState<Int?>(scope, null)
    val openCommentCount: StateFlow<Int?> = repository.openCommentCount.asState<Int?>(scope, null)

    val busy get() = runner.busy
    val errors get() = runner.errors

    fun lastSync(resource: String) = repository.lastSync(resource)

    fun thumbnailPath(mediaId: String) = repository.thumbnailPath(mediaId)

    private val nextPages = MutableStateFlow(emptyMap<String, String>())
    /** Cursors of lists that have more to load, by list key. */
    val cursors: StateFlow<Map<String, String>> = nextPages.asStateFlow()

    private fun remember(key: String, cursor: String?) {
        nextPages.update { if (cursor == null) it - key else it + (key to cursor) }
    }

    private fun age(force: Boolean, minutes: Int): Duration = if (force) Duration.ZERO else minutes.minutes

    fun refreshHome(force: Boolean = false) = runner.run("home", notify = force) {
        repository.purgeExpired()
        repository.refreshAccounts(force, age(force, 2))
        repository.refreshCounts(force, age(force, 2))
        repository.refreshRecent(force, age(force, 5))
    }

    fun refreshAccounts() = runner.run("accounts", notify = false) { repository.refreshAccounts(false, 5.minutes) }

    fun refreshRange(from: Instant, to: Instant, force: Boolean = false) =
        runner.run("calendar:$from:$to", notify = force) {
            repository.refreshAccounts(false, 5.minutes)
            repository.refreshRange(from, to, force, age(force, 5))
        }

    fun loadHistory(more: Boolean = false) {
        val cursor = if (more) nextPages.value["history"] ?: return else null
        runner.run("history") { remember("history", repository.historyPage(cursor)) }
    }

    private val listedAt = mutableMapOf<PostFilter, TimeMark>()

    fun refreshPosts(filter: PostFilter, force: Boolean = false) {
        val last = listedAt[filter]
        if (!force && last != null && last.elapsedNow() < 5.minutes) return
        runner.run("posts:${filter.name}", notify = force) {
            repository.refreshAccounts(false, 5.minutes)
            filter.statuses.forEach { status -> remember("posts:$status", repository.postsPage(status, null)) }
            listedAt[filter] = TimeSource.Monotonic.markNow()
        }
    }

    fun hasMore(filter: PostFilter, cursors: Map<String, String>) = filter.statuses.any { "posts:$it" in cursors }

    fun loadMorePosts(filter: PostFilter) = runner.run("posts:${filter.name}") {
        filter.statuses.forEach { status ->
            nextPages.value["posts:$status"]?.let { remember("posts:$status", repository.postsPage(status, it)) }
        }
    }

    fun refreshComments(force: Boolean = false) = runner.run("comments", notify = force) {
        repository.refreshAccounts(false, 5.minutes)
        repository.refreshOpenComments(force, age(force, 2))
    }

    fun loadDoneComments(more: Boolean = false) {
        val cursor = if (more) nextPages.value["done"] ?: return else null
        runner.run("done") { remember("done", repository.doneCommentsPage(cursor)) }
    }

    fun loadLatestComments() = runner.run("comments") {
        repository.loadLatestComments()
        refreshCounts(force = true)
    }

    /** Numbers on Home and on the Comments menu item. */
    fun refreshCounts(force: Boolean = false) =
        runner.run("counts", notify = false) { repository.refreshCounts(force, age(force, 2)) }

    fun refreshPost(id: String) = runner.run("post:$id", notify = false) { repository.refreshPost(id) }

    fun recheckComment(id: String) = runner.run("comment:$id:load", notify = false) { repository.recheckComment(id) }

    fun updatePost(post: Post, edit: PostEdit, onDone: () -> Unit) =
        runner.run("manage:${post.id}", MessageKey.PostUpdated) {
            repository.updatePost(post, edit)
            onDone()
        }

    fun cancelPost(id: String) = runner.run("manage:$id", MessageKey.PostCanceled) { repository.cancelPost(id) }

    fun retryPost(id: String) = runner.run("manage:$id", MessageKey.RetryStarted) { repository.retryPost(id) }

    fun reply(commentId: String, text: String, mediaIds: List<String>, onSent: () -> Unit) =
        runner.run("comment:$commentId") {
            val sent = if (mediaIds.isEmpty()) {
                repository.reply(commentId, text.trim())
                true
            } else {
                repository.replyWithMedia(commentId, text.trim(), mediaIds)
            }
            onSent()
            runner.notify(if (sent) MessageKey.ReplySent else MessageKey.ReplyQueued)
            refreshCounts(force = true)
        }

    fun setReplyStatus(id: String, status: String) =
        runner.run("comment:$id", MessageKey.ActionSaved) {
            repository.setReplyStatus(id, status)
            refreshCounts(force = true)
        }

    fun setHidden(id: String, hidden: Boolean) =
        runner.run("comment:$id", MessageKey.ActionSaved) { repository.setHidden(id, hidden) }

    fun setLiked(id: String, liked: Boolean) =
        runner.run("comment:$id", MessageKey.ActionSaved) { repository.setLiked(id, liked) }

    fun clearCache() = runner.run("clear", MessageKey.CacheCleared) {
        repository.clearCache()
        listedAt.clear()
        // Screens need the account list at once; offline it stays empty until a refresh.
        runner.run("accounts", notify = false) { repository.refreshAccounts(true) }
    }
}
