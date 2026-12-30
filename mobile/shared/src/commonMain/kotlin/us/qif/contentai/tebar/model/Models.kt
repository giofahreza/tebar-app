package us.qif.contentai.tebar.model

import kotlin.time.Instant

data class Account(
    val id: String,
    val platform: String,
    val name: String,
    val avatarUrl: String?,
    val needsReconnect: Boolean,
)

enum class PostStatus { Draft, Scheduled, Publishing, Published, Partial, Failed, Canceled, Unknown }

data class PostTarget(
    val accountId: String,
    val platform: String,
    val name: String,
    val status: String,
    val content: String?,
    val permalink: String?,
    val errorMessage: String?,
    /** Set while the platform limit is being waited out: not a failure. */
    val waitingUntil: Instant?,
)

data class PostMedia(
    val id: String,
    val isVideo: Boolean,
    val previewUrl: String?,
    val removed: Boolean,
)

data class Post(
    val id: String,
    val content: String,
    val status: PostStatus,
    val scheduledAt: Instant?,
    val queuedAt: Instant?,
    val createdAt: Instant,
    val targets: List<PostTarget>,
    val media: List<PostMedia>,
) {
    val effectiveAt: Instant get() = scheduledAt ?: queuedAt ?: createdAt
    val canEdit: Boolean get() = status in setOf(PostStatus.Draft, PostStatus.Scheduled, PostStatus.Failed, PostStatus.Partial)
    val canCancel: Boolean get() = status == PostStatus.Draft || status == PostStatus.Scheduled
    val canRetry: Boolean get() = status == PostStatus.Failed || status == PostStatus.Partial
}

enum class ReplyStatus { Unreplied, Replied, Ignored }

data class Comment(
    val id: String,
    val accountId: String,
    val accountName: String,
    val platform: String,
    val author: String,
    val avatarUrl: String?,
    val text: String,
    val postText: String?,
    val permalink: String?,
    val replyStatus: ReplyStatus,
    val hidden: Boolean,
    val liked: Boolean,
    val canLike: Boolean,
    val likeCount: Int?,
    val commentedAt: Instant,
    val replies: List<String>,
)

data class PickedMedia(
    val path: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    /** Set once uploaded so a retried send does not upload twice. */
    val mediaId: String? = null,
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
}
