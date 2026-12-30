package us.qif.contentai.tebar.model

import kotlin.time.Instant

data class Conversation(
    val id: String,
    val accountId: String,
    val accountName: String,
    val platform: String,
    val contactName: String,
    val avatarUrl: String?,
    val preview: String?,
    val lastMessageAt: Instant,
    val unreadCount: Int,
    val done: Boolean,
    /** Instagram and Messenger accept replies only until this time. */
    val replyUntil: Instant?,
)

data class Attachment(val type: String, val url: String?)

data class Message(
    val id: String,
    val outgoing: Boolean,
    val status: String,
    val text: String?,
    val attachments: List<Attachment>,
    val sentAt: Instant,
)

data class SavedReply(val id: String, val title: String, val text: String)

/** The API's limit for one message, counted in bytes. */
const val MESSAGE_LIMIT_BYTES = 1000
