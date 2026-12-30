package us.qif.contentai.tebar.data

import kotlin.time.Instant
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.Comment
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.PostMedia
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.model.PostTarget
import us.qif.contentai.tebar.model.ReplyStatus

internal fun parseInstant(value: String?): Instant? =
    value?.let { runCatching { Instant.parse(it) }.getOrNull() }

internal fun AccountDto.toModel() = Account(
    id = id,
    platform = platform,
    name = username?.takeIf(String::isNotBlank) ?: displayName?.takeIf(String::isNotBlank) ?: platform,
    avatarUrl = avatarUrl,
    needsReconnect = status != "active" || planSuspended,
)

internal fun PostDto.toModel() = Post(
    id = id,
    content = content.orEmpty(),
    status = PostStatus.entries.firstOrNull { it.name.equals(status, ignoreCase = true) } ?: PostStatus.Unknown,
    scheduledAt = parseInstant(scheduledAt),
    queuedAt = parseInstant(queuedAt),
    createdAt = parseInstant(createdAt) ?: Instant.fromEpochMilliseconds(0),
    targets = targets.map { target ->
        PostTarget(
            accountId = target.accountId,
            platform = target.platform,
            name = target.username ?: target.displayName ?: target.platform,
            status = target.status,
            content = target.content,
            permalink = target.permalink,
            errorMessage = target.errorMessage,
            waitingUntil = parseInstant(target.retryAfter).takeIf { target.status == "pending" },
        )
    },
    media = media.map { item ->
        val isVideo = item.type == "video"
        PostMedia(
            id = item.id,
            isVideo = isVideo,
            previewUrl = item.posterUrl ?: item.publicUrl.takeIf { !isVideo },
            removed = item.expired || item.missing,
        )
    },
)

internal fun CommentDto.toModel() = Comment(
    id = id,
    accountId = account.id,
    accountName = account.username ?: account.displayName ?: account.platform,
    platform = account.platform,
    author = author.orEmpty(),
    avatarUrl = avatarUrl,
    text = text.orEmpty(),
    postText = post?.text,
    permalink = permalink,
    replyStatus = when (replyStatus) {
        "replied" -> ReplyStatus.Replied
        "ignored" -> ReplyStatus.Ignored
        else -> ReplyStatus.Unreplied
    },
    hidden = hidden,
    liked = liked,
    canLike = canLike,
    likeCount = likeCount,
    commentedAt = parseInstant(commentedAt) ?: Instant.fromEpochMilliseconds(0),
    replies = replies.mapNotNull { it.text },
)
