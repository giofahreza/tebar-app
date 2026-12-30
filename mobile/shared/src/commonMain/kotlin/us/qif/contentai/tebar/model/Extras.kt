package us.qif.contentai.tebar.model

import kotlin.time.Instant

data class LibraryMedia(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val previewUrl: String?,
    val altText: String,
    val usedCount: Int,
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")

    /** Already uploaded, so sending a post with it uploads nothing. */
    fun asDraftMedia() = DraftMedia("library:$id", name, mimeType, size, mediaId = id)
}

data class MediaUsage(val usedBytes: Long, val limitBytes: Long, val count: Int)

data class IdeaColumn(val id: String, val name: String, val ideas: List<Idea>)

data class Idea(
    val id: String,
    val columnId: String,
    val text: String,
    /** The board cuts long text; the whole idea has to be fetched before editing. */
    val truncated: Boolean,
    val media: List<PostMedia>,
    val usedInPosts: Int,
)

data class Conversation(
    val id: String,
    val accountId: String,
    val accountName: String,
    val contactName: String,
    val avatarUrl: String?,
    val open: Boolean,
    val unread: Int,
    val preview: String,
    val lastMessageAt: Instant?,
    /** After this the platform refuses new messages. */
    val replyUntil: Instant?,
)

data class Message(
    val id: String,
    val outgoing: Boolean,
    val kind: String,
    val status: String,
    val text: String,
    val attachmentUrls: List<String>,
    val attachmentCount: Int,
    val sentAt: Instant?,
) {
    val canRetry: Boolean get() = outgoing && (status == "failed" || status == "unknown")
}

data class SavedReply(val id: String, val title: String, val text: String)

data class Automation(
    val id: String,
    val accountId: String,
    val kind: String,
    val name: String,
    val enabled: Boolean,
    val keywords: List<String>,
    val message: String,
    val publicReplies: List<String>,
    val triggered: Int,
    val sent: Int,
    val failed: Int,
)

data class AutomationRun(
    val id: String,
    val status: String,
    val reason: String?,
    val person: String,
    val triggerText: String?,
    val runAt: Instant?,
)

data class ShortLink(
    val id: String,
    val shortUrl: String,
    val url: String,
    val title: String,
    val status: String,
    val clicks: Int,
    val uniqueVisitors: Int,
)

data class LinkStats(
    val clicks: Int,
    val uniqueVisitors: Int,
    val sources: List<Pair<String, Int>>,
    val countries: List<Pair<String, Int>>,
    val devices: List<Pair<String, Int>>,
)

/** The automation kinds the app can create. */
enum class AutomationKind(val api: String) {
    CommentToDm("comment_to_dm"),
    DmKeyword("dm_keyword"),
    DefaultReply("default_reply"),
    CommentReply("comment_reply"),
}

data class NewAutomation(
    val accountId: String,
    val kind: AutomationKind,
    val name: String,
    val keywords: List<String>,
    val message: String,
    val publicReplies: List<String>,
)
