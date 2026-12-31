package us.qif.contentai.tebar.data

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.MusicTrack
import us.qif.contentai.tebar.model.OutgoingFile
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.model.Comment
import us.qif.contentai.tebar.model.ComposeDraft
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.Quota
import us.qif.contentai.tebar.model.parseQuota
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.model.SendMode
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.extraOptions

/** The reply request got no answer; [delivered] says whether the reply showed up on recheck (null: could not check). */
/** Tebar gave up on a queued reply: nothing was posted. */
class ReplyFailedException(val reason: String) : Exception("Reply failed")

class ReplyUnconfirmedException(val delivered: Boolean?) : Exception()

data class PostEdit(
    val content: String,
    /** Per-account text; null follows the shared text. */
    val targetContents: Map<String, String?>,
    val scheduledAt: Instant?,
)

private const val PHOTO_LIMIT_BYTES = 8L * 1024 * 1024
private const val MAX_PAGES = 20
private const val REPLY_POLLS = 24
private val YOUTUBE_RETENTION = 30.days

/**
 * Writes go to the API and then to the cache; screens read only the cache.
 * A failed or partial refresh never deletes anything.
 */
/** Refused on the phone, before anything is sent. */
class PhotoTooLargeException : Exception()

class TebarRepository(
    private val api: TebarApi,
    private val store: LocalStore,
    private val files: MediaFiles,
    private val background: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
    private val gate: SyncGate = SyncGate(store, now),
) {
    private val sendMutex = Mutex()

    val accounts: Flow<List<Account>> = store.accounts().map { rows -> rows.map { it.toModel() } }

    val posts: Flow<List<Post>> = store.posts().map { rows -> rows.map { it.toModel() }.sortedByDescending(Post::effectiveAt) }

    val comments: Flow<List<Comment>> =
        store.comments().map { rows -> rows.sortedByDescending(CommentRow::commentedAt).map { it.toModel() } }

    val canWrite: Flow<Boolean> = store.meta(META_SCOPES).map { it?.split(',')?.contains("write") == true }

    val userLabel: Flow<String> = store.meta(META_USER).map { it.orEmpty() }

    val scheduledCount: Flow<Int?> = store.meta(META_SCHEDULED_COUNT).map { it?.toIntOrNull() }

    val openCommentCount: Flow<Int?> = store.meta(META_OPEN_COUNT).map { it?.toIntOrNull() }

    fun lastSync(resource: String): Flow<Instant?> = store.meta("sync:$resource").map { parseInstant(it) }

    fun thumbnailPath(mediaId: String): String? = files.thumbnailPath(mediaId)

    private suspend fun sync(resource: String, maxAge: Duration, force: Boolean, block: suspend () -> Unit) =
        gate.sync(resource, maxAge, force, block)

    // region session

    /** Stores who is signed in. A different user never sees the previous user's cache. */
    suspend fun startSession(me: MeDto) {
        val owner = store.getMeta(META_OWNER)
        if (owner != null && owner != me.user.id) wipe()
        store.setMeta(META_OWNER, me.user.id)
        store.setMeta(META_SCOPES, me.auth.scopes.joinToString(","))
        store.setMeta(META_USER, me.user.name?.takeIf(String::isNotBlank) ?: me.user.email)
        purgeExpired()
    }

    suspend fun refreshSession() {
        startSession(api.me())
    }

    suspend fun wipe() {
        store.clear(everything = true)
        files.deleteAllThumbnails()
        files.deleteAllPicked()
    }

    suspend fun clearCache() {
        gate.locked {
            store.clear(everything = false)
            files.deleteAllThumbnails()
        }
    }

    /** YouTube data that was not refreshed for 30 days must not be kept. */
    suspend fun purgeExpired() {
        val cutoff = (now() - YOUTUBE_RETENTION).toEpochMilliseconds()
        val oldPosts = store.postSnapshot().filter { row ->
            row.fetchedAt < cutoff && row.toDto().targets.any { it.platform == "youtube" }
        }
        removePosts(oldPosts)
        val listed = parseInstant(store.getMeta("sync:accounts"))
        if (listed != null && listed.toEpochMilliseconds() < cutoff) {
            val accounts = store.accountSnapshot()
            val kept = accounts.filterNot { it.toModel().platform == "youtube" }
            if (kept.size != accounts.size) store.replaceAccounts(kept)
        }
        // Statistics can hold YouTube numbers, so they age out the same way.
        listOf(Kinds.INSIGHTS, Kinds.POST_INSIGHTS).forEach { kind ->
            store.deleteItems(kind, store.itemSnapshot(kind).filter { it.fetchedAt < cutoff }.map(ItemRow::id))
        }
        store.deleteComments(
            store.commentSnapshot()
                .filter { it.fetchedAt < cutoff && it.toDto().account.platform == "youtube" }
                .map(CommentRow::id),
        )
    }

    // endregion

    // region refresh

    suspend fun refreshAccounts(force: Boolean, maxAge: Duration = Duration.ZERO) = sync("accounts", maxAge, force) {
        val previous = store.accountSnapshot().map(AccountRow::id).toSet()
        val rows = api.accounts().map { json -> AccountRow(json.id(), json.toString()) }
        store.replaceAccounts(rows)
        val removed = previous - rows.map(AccountRow::id).toSet()
        if (removed.isNotEmpty()) forgetAccounts(removed)
    }

    private suspend fun forgetAccounts(removed: Set<String>) {
        store.deleteComments(store.commentSnapshot().filter { it.accountId in removed }.map(CommentRow::id))
        forgetItems(store, removed)
        val affected = store.postSnapshot().map { it to it.toDto() }
            .filter { (_, dto) -> dto.targets.any { it.accountId in removed } }
        removePosts(affected.filter { (_, dto) -> dto.targets.all { it.accountId in removed } }.map { it.first })
        store.upsertPosts(
            affected.filter { (_, dto) -> dto.targets.any { it.accountId !in removed } }.map { (row, dto) ->
                val kept = dto.copy(targets = dto.targets.filterNot { it.accountId in removed })
                row.copy(json = tebarJson.encodeToString(PostDto.serializer(), kept))
            },
        )
    }

    suspend fun refreshRange(from: Instant, to: Instant, force: Boolean, maxAge: Duration) =
        sync("range:$from:$to", maxAge, force) {
            val fetched = fetchRange(from, to)
            savePosts(fetched)
            val seen = fetched.map { it.id() }.toSet()
            val window = from.toEpochMilliseconds() until to.toEpochMilliseconds()
            // Missing from the answer does not prove deletion, so each one is checked.
            store.postSnapshot()
                .filter { it.effectiveAt in window && it.id !in seen }
                .forEach { recheckPost(it) }
        }

    private suspend fun fetchRange(from: Instant, to: Instant): List<JsonObject> {
        val page = api.postsInRange(from.toString(), to.toString())
        val span = to - from
        if (page.size < TebarApi.RANGE_LIMIT || span <= 1.days) return page
        val middle = from + span / 2
        return (fetchRange(from, middle) + fetchRange(middle, to)).distinctBy { it.id() }
    }

    private suspend fun recheckPost(row: PostRow) {
        try {
            savePosts(listOf(api.post(row.id)))
        } catch (error: ApiException) {
            if (error.status == 404) removePosts(listOf(row)) else throw error
        }
    }

    suspend fun refreshPost(id: String) {
        val cached = store.postSnapshot().firstOrNull { it.id == id }
        if (cached != null) recheckPost(cached) else savePosts(listOf(api.post(id)))
    }

    /** One page of a Posts filter. Returns the cursor for the next page. */
    suspend fun postsPage(status: String, cursor: String?): String? {
        val sort = if (status == "scheduled") "scheduled" else null
        val (items, next) = api.posts(status = status, sort = sort, cursor = cursor)
        savePosts(items)
        if (cursor == null) {
            // Cached posts that claim this status but were not listed may have moved on or been deleted.
            val seen = items.map { it.id() }.toSet()
            val times = times(items)
            recheckMissing(seen) { row ->
                row.status == status && when {
                    next == null -> true
                    times.isEmpty() -> false
                    // The first page of scheduled posts is the soonest ones, of the rest the newest.
                    sort != null -> row.effectiveAt <= times.max()
                    else -> row.effectiveAt >= times.min()
                }
            }
            store.setMeta("sync:posts:$status", now().toString())
        }
        return next
    }

    suspend fun historyPage(cursor: String?): String? {
        val (items, next) = api.posts(excludeStatus = "scheduled", cursor = cursor)
        savePosts(items)
        if (cursor == null) {
            val times = times(items)
            recheckMissing(items.map { it.id() }.toSet()) { row ->
                row.status != "scheduled" && (next == null || times.isNotEmpty() && row.effectiveAt >= times.min())
            }
        }
        return next
    }

    /** The newest posts of every status, for Home. */
    suspend fun refreshRecent(force: Boolean, maxAge: Duration) = sync("recent", maxAge, force) {
        val (items, next) = api.posts()
        savePosts(items)
        val times = times(items)
        recheckMissing(items.map { it.id() }.toSet()) { row ->
            next == null || times.isNotEmpty() && row.effectiveAt >= times.min()
        }
    }

    private fun times(items: List<JsonObject>) = items.map { json ->
        tebarJson.decodeFromJsonElement(PostDto.serializer(), json).toModel().effectiveAt.toEpochMilliseconds()
    }

    /**
     * A cached post that a listing should have held may have been deleted on the web. A few are
     * checked each time, the longest unseen first, to stay within the rate limit.
     */
    private suspend fun recheckMissing(seen: Set<String>, expected: (PostRow) -> Boolean) {
        store.postSnapshot()
            .filter { it.id !in seen && expected(it) }
            .sortedBy(PostRow::fetchedAt)
            .take(RECHECK_LIMIT)
            .forEach { recheckPost(it) }
    }

    suspend fun refreshOpenComments(force: Boolean, maxAge: Duration) = sync("comments", maxAge, force) {
        val seen = mutableSetOf<String>()
        var cursor: String? = null
        var pages = 0
        do {
            val (items, next) = api.comments("open", cursor)
            saveComments(items)
            seen += items.map { it.id() }
            cursor = next
        } while (cursor != null && ++pages < MAX_PAGES)
        // Only a complete listing says anything about what is missing.
        if (cursor == null) {
            store.commentSnapshot()
                .filter { it.replyStatus == "unreplied" && it.id !in seen }
                .forEach { recheckComment(it.id) }
        }
    }

    suspend fun doneCommentsPage(cursor: String?): String? {
        val (items, next) = api.comments("done", cursor)
        saveComments(items)
        return next
    }

    suspend fun recheckComment(id: String) {
        try {
            saveComments(listOf(api.comment(id)))
        } catch (error: ApiException) {
            if (error.status == 404) store.deleteComments(listOf(id)) else throw error
        }
    }

    /** Asks Tebar to read the platforms, waits for it, then reloads open comments. */
    suspend fun loadLatestComments() {
        if (!api.startCommentSync()) {
            var attempts = 0
            while (api.commentSyncState().status == "running" && attempts++ < 30) delay(2_000)
        }
        refreshOpenComments(force = true, maxAge = Duration.ZERO)
    }

    suspend fun refreshCounts(force: Boolean, maxAge: Duration) = sync("counts", maxAge, force) {
        store.setMeta(META_SCHEDULED_COUNT, api.postCounts().total.toString())
        store.setMeta(META_OPEN_COUNT, api.commentCounts().total.toString())
    }

    // endregion

    // region compose

    suspend fun loadDraft(): ComposeDraft? = store.getMeta(META_DRAFT)?.let {
        runCatching { tebarJson.decodeFromString(ComposeDraft.serializer(), it) }.getOrNull()
    }

    suspend fun saveDraft(draft: ComposeDraft?) {
        val value = draft?.takeUnless(ComposeDraft::isBlank)?.let { tebarJson.encodeToString(ComposeDraft.serializer(), it) }
        store.setMeta(META_DRAFT, value)
    }

    suspend fun discardDraft() {
        saveDraft(null)
        files.deleteAllPicked()
    }

    suspend fun pinterestBoards(accountId: String) = api.pinterestBoards(accountId)

    suspend fun tiktokCreatorInfo(accountId: String) = api.tiktokCreatorInfo(accountId)

    suspend fun tiktokMusic(accountId: String, query: String): List<MusicTrack> =
        api.tiktokMusic(accountId, query).mapNotNull { json ->
            val id = json.str("id") ?: return@mapNotNull null
            MusicTrack(id, json.str("title").orEmpty(), json.str("artist").orEmpty())
        }

    /** null when the platform has no quota to report. */
    suspend fun publishingQuota(accountId: String): Quota? = try {
        parseQuota(api.publishingLimit(accountId))
    } catch (error: ApiException) {
        if (error.code != "not_supported") throw error
        null
    }

    /**
     * Uploads what is not uploaded yet and creates the post. The idempotency key is
     * saved with the exact body before sending, so trying again cannot post twice.
     */
    suspend fun send(draft: ComposeDraft): Unit = sendMutex.withLock {
        var current = draft
        saveDraft(current)
        current.media.indices.forEach { index ->
            val item = current.media[index]
            if (item.mediaId == null) {
                val mediaId = upload(item.path, item.name, item.mimeType, item.size)
                current = current.copy(media = current.media.toMutableList().also { it[index] = item.copy(mediaId = mediaId) })
                saveDraft(current)
            }
        }
        val body = createBody(current).toString()
        if (current.idempotencyKey == null || current.idempotencyBody != body) {
            current = current.copy(idempotencyKey = newKey(), idempotencyBody = body)
            saveDraft(current)
        }
        val key = checkNotNull(current.idempotencyKey)
        val created = try {
            api.createPost(body, key)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            throw error
        } catch (_: Exception) {
            // No answer: the same key and body make the second try safe.
            api.createPost(body, key)
        }
        savePosts(listOf(created))
        saveDraft(null)
        files.deleteAllPicked()
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun newKey(): String = Uuid.random().toString()

    private suspend fun upload(path: String, name: String, mimeType: String, size: Long): String {
        if (!mimeType.startsWith("video/")) {
            if (size > PHOTO_LIMIT_BYTES) throw PhotoTooLargeException()
            return api.uploadPhoto(name, mimeType, files.read(path, 0, size.toInt())).id
        }
        val upload = api.startUpload(name, mimeType, size)
        for (part in 1..upload.partCount) {
            val offset = (part - 1) * upload.partSize
            api.uploadPart(upload.id, part, files.read(path, offset, minOf(upload.partSize, size - offset).toInt()))
        }
        var attempts = 0
        while (true) {
            try {
                return api.completeUpload(upload.id).id
            } catch (error: ApiException) {
                if (error.code != "media_processing" || ++attempts > 5) throw error
                delay(5_000)
            }
        }
    }

    // endregion

    // region post management

    suspend fun updatePost(post: Post, edit: PostEdit) {
        savePosts(listOf(api.updatePost(post.id, updateBody(post, edit))))
    }

    suspend fun cancelPost(id: String) {
        savePosts(listOf(api.cancelPost(id)))
    }

    suspend fun retryPost(id: String) {
        savePosts(listOf(api.retryPost(id)))
    }

    // endregion

    // region comment actions

    /** Never retried automatically: the API documents no duplicate protection for text replies. */
    suspend fun reply(commentId: String, text: String) {
        val updated = try {
            api.reply(commentId, text)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            // A server-side failure can happen after the platform accepted the reply.
            if (error.status < 500) throw error
            throw ReplyUnconfirmedException(wasDelivered(commentId, text))
        } catch (_: Exception) {
            throw ReplyUnconfirmedException(wasDelivered(commentId, text))
        }
        saveComments(listOf(updated))
    }

    /** Has Tebar fetch a file from a web link. Returns its id and file type. */
    suspend fun importMedia(url: String): Pair<String, String> {
        val media = api.importMedia(url)
        return media.id to (media.mimeType ?: if (media.type == "video") "video/mp4" else "image/jpeg")
    }

    /** Uploads a file picked on the phone for a reply or a message. */
    suspend fun uploadAttachment(picked: PickedMedia): OutgoingFile = try {
        val id = upload(picked.path, picked.name, picked.mimeType, picked.size)
        OutgoingFile(id, picked.name, picked.mimeType.startsWith("video/"))
    } finally {
        // A failed upload is picked again, so the copy is of no further use either way.
        files.delete(picked.path)
    }

    suspend fun deletePicked(path: String) = files.delete(path)

    /**
     * Tebar queues a reply with files and posts it later. Sending the same text and files
     * again within ten minutes returns the queued one, so it is not posted twice.
     * Returns false while it is still on its way.
     */
    suspend fun replyWithMedia(commentId: String, text: String, mediaIds: List<String>): Boolean {
        var reply = api.replyWithMedia(commentId, text, mediaIds)
        // From here Tebar has the reply. Reporting an error would invite a second, public copy.
        try {
            var attempts = 0
            while (reply.str("status") in setOf("pending", "sending") && attempts++ < REPLY_POLLS) {
                delay(5_000)
                reply = api.queuedReply(checkNotNull(reply.str("id")))
            }
            if (reply.str("status") == "sent") recheckComment(commentId)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (reply.str("status") != "sent") return false
        }
        if (reply.str("status") == "failed") throw ReplyFailedException(reply.str("error_message").orEmpty())
        return reply.str("status") == "sent"
    }

    private suspend fun wasDelivered(commentId: String, text: String): Boolean? = try {
        val latest = api.comment(commentId)
        saveComments(listOf(latest))
        tebarJson.decodeFromJsonElement(CommentDto.serializer(), latest).replies.any { it.text?.trim() == text.trim() }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    suspend fun setReplyStatus(id: String, status: String) = saveComments(listOf(api.setReplyStatus(id, status)))

    suspend fun setHidden(id: String, hidden: Boolean) = saveComments(listOf(api.hide(id, hidden)))

    suspend fun setLiked(id: String, liked: Boolean) = saveComments(listOf(api.like(id, liked)))

    // endregion

    private suspend fun savePosts(items: List<JsonObject>) {
        if (items.isEmpty()) return
        val fetchedAt = now().toEpochMilliseconds()
        val rows = items.map { json ->
            val dto = tebarJson.decodeFromJsonElement(PostDto.serializer(), json)
            val model = dto.toModel()
            PostRow(dto.id, json.toString(), dto.status, model.effectiveAt.toEpochMilliseconds(), fetchedAt)
        }
        store.upsertPosts(rows)
        keepThumbnails(rows.map { it.toModel() })
    }

    /** Tebar removes media after publishing, so published posts keep a small local copy. */
    private fun keepThumbnails(posts: List<Post>) {
        val wanted = posts
            .filter { it.status == PostStatus.Published || it.status == PostStatus.Partial }
            .flatMap { it.media }
            .filter { it.previewUrl != null && !it.removed && files.thumbnailPath(it.id) == null }
        if (wanted.isEmpty()) return
        background.launch {
            wanted.forEach { media ->
                try {
                    files.saveThumbnail(media.id, checkNotNull(media.previewUrl))
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // A missing thumbnail only costs a picture.
                }
            }
        }
    }

    private suspend fun removePosts(rows: List<PostRow>) {
        if (rows.isEmpty()) return
        files.deleteThumbnails(rows.flatMap { row -> row.toDto().media.map(PostMediaDto::id) })
        store.deletePosts(rows.map(PostRow::id))
    }

    private suspend fun saveComments(items: List<JsonObject>) {
        if (items.isEmpty()) return
        val fetchedAt = now().toEpochMilliseconds()
        store.upsertComments(
            items.map { json ->
                val dto = tebarJson.decodeFromJsonElement(CommentDto.serializer(), json)
                CommentRow(
                    id = dto.id,
                    accountId = dto.account.id,
                    json = json.toString(),
                    replyStatus = dto.replyStatus,
                    commentedAt = dto.toModel().commentedAt.toEpochMilliseconds(),
                    fetchedAt = fetchedAt,
                )
            },
        )
    }

    private fun AccountRow.toModel() = tebarJson.decodeFromString(AccountDto.serializer(), json).toModel()
    private fun PostRow.toDto() = tebarJson.decodeFromString(PostDto.serializer(), json)
    private fun PostRow.toModel() = toDto().toModel()
    private fun CommentRow.toDto() = tebarJson.decodeFromString(CommentDto.serializer(), json)
    private fun CommentRow.toModel() = toDto().toModel()

    private fun JsonObject.id(): String =
        checkNotNull((get("id") as? kotlinx.serialization.json.JsonPrimitive)?.content) { "Item without id" }

    private companion object {
        const val RECHECK_LIMIT = 10
        const val META_OWNER = "owner"
        const val META_SCOPES = "scopes"
        const val META_USER = "user"
        const val META_DRAFT = "compose_draft"
        const val META_SCHEDULED_COUNT = "count:scheduled"
        const val META_OPEN_COUNT = "count:open"
    }
}

/** Removes what the later phases cached for disconnected accounts. */
private suspend fun forgetItems(store: LocalStore, removed: Set<String>) {
    val conversations = store.itemSnapshot(Kinds.CONVERSATION)
        .filter { row -> row.str("account", "id") in removed }.map(ItemRow::id)
    store.deleteItems(Kinds.CONVERSATION, conversations)
    conversations.forEach { store.replaceItems(Kinds.MESSAGE, it, emptyList()) }
    val automations = store.itemSnapshot(Kinds.AUTOMATION).filter { it.str("account_id") in removed }.map(ItemRow::id)
    store.deleteItems(Kinds.AUTOMATION, automations)
    // Runs name the people who triggered them.
    automations.forEach { store.replaceItems(Kinds.AUTOMATION_RUN, it, emptyList()) }
    // Summaries mix accounts, so all of them go.
    listOf(Kinds.INSIGHTS, Kinds.POST_INSIGHTS).forEach { kind ->
        store.deleteItems(kind, store.itemSnapshot(kind).map(ItemRow::id))
    }
}

internal fun createBody(draft: ComposeDraft): JsonObject = buildJsonObject {
    put("content", draft.content)
    if (draft.media.isNotEmpty()) {
        putJsonArray("media_ids") { draft.media.forEach { add(checkNotNull(it.mediaId)) } }
    }
    putJsonArray("targets") {
        draft.targets.forEach { target -> add(targetBody(target)) }
    }
    // Without scheduled_at the API publishes immediately.
    if (draft.mode == SendMode.Schedule) put("scheduled_at", checkNotNull(draft.scheduledAt))
    draft.ideaId?.let { put("idea_id", it) }
}

private fun targetBody(target: TargetDraft): JsonObject = buildJsonObject {
    put("account_id", target.accountId)
    target.content?.let { put("content", it) }
    val options = buildJsonObject {
        when (target.platform) {
            "youtube" -> {
                put("title", target.youtubeTitle.trim())
                target.youtubeMadeForKids?.let { put("made_for_kids", it) }
            }
            "pinterest" -> put("board_id", target.pinterestBoardId)
            "tiktok" -> if (target.tiktokPrivacy.isNotBlank()) put("privacy_level", target.tiktokPrivacy)
        }
        target.extraOptions().forEach { (key, value) -> put(key, value) }
    }
    if (options.isNotEmpty()) put("options", options)
}

/** Only the fields the API lets this kind of post change. */
internal fun updateBody(post: Post, edit: PostEdit): JsonObject = buildJsonObject {
    val partly = post.status == PostStatus.Partial
    if (!partly) {
        put("content", edit.content)
        edit.scheduledAt?.let { put("scheduled_at", it.toString()) }
    }
    val editable = post.targets.filter { !partly || it.status == "failed" }
    if (editable.isNotEmpty()) {
        putJsonArray("targets") {
            editable.forEach { target ->
                add(
                    buildJsonObject {
                        put("account_id", target.accountId)
                        val text = edit.targetContents[target.accountId]
                        // An explicit null makes the account follow the shared text again.
                        if (text == null) put("content", JsonNull) else put("content", text)
                    },
                )
            }
        }
    }
}
