package us.qif.contentai.tebar.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/* Wire models for what came after version 1. Same rules as Dtos.kt. */

@Serializable
data class LibraryMediaDto(
    val id: String,
    val type: String = "image",
    @SerialName("mime_type") val mimeType: String = "",
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    val status: String = "ready",
    @SerialName("public_url") val publicUrl: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
    @SerialName("alt_text") val altText: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("used_count") val usedCount: Int = 0,
)

@Serializable
data class MediaUsageDto(
    @SerialName("used_bytes") val usedBytes: Long = 0,
    @SerialName("limit_bytes") val limitBytes: Long = 0,
    val count: Int = 0,
)

@Serializable
data class IdeaColumnDto(val id: String, val name: String = "")

@Serializable
data class IdeaDto(
    val id: String,
    @SerialName("column_id") val columnId: String,
    val text: String? = null,
    val truncated: Boolean = false,
    val media: List<PostMediaDto> = emptyList(),
    @SerialName("used_in_posts") val usedInPosts: Int = 0,
)

@Serializable
data class ContactDto(
    val username: String? = null,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class ConversationDto(
    val id: String,
    val account: CommentAccountDto,
    val contact: ContactDto = ContactDto(),
    val status: String = "open",
    @SerialName("unread_count") val unreadCount: Int = 0,
    @SerialName("last_message_at") val lastMessageAt: String? = null,
    @SerialName("last_message_preview") val preview: String? = null,
    @SerialName("window_expires_at") val windowExpiresAt: String? = null,
    @SerialName("human_agent_expires_at") val humanAgentExpiresAt: String? = null,
)

@Serializable
data class AttachmentDto(val type: String = "", val url: String? = null)

@Serializable
data class MessageDto(
    val id: String,
    @SerialName("conversation_id") val conversationId: String = "",
    val direction: String = "in",
    val kind: String = "text",
    val status: String = "received",
    val text: String? = null,
    val attachments: List<AttachmentDto> = emptyList(),
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("sent_at") val sentAt: String? = null,
)

@Serializable
data class SavedReplyDto(val id: String, val title: String = "", val text: String = "")

@Serializable
data class AutomationStatsDto(val triggered: Int = 0, val sent: Int = 0, val failed: Int = 0)

@Serializable
data class AutomationDto(
    val id: String,
    @SerialName("account_id") val accountId: String,
    val kind: String,
    val name: String = "",
    val enabled: Boolean = false,
    val trigger: JsonObject? = null,
    val actions: JsonObject? = null,
    val stats: AutomationStatsDto = AutomationStatsDto(),
)

@Serializable
data class RunDto(
    val id: String,
    val status: String = "",
    val reason: String? = null,
    @SerialName("participant_username") val username: String? = null,
    @SerialName("participant_name") val name: String? = null,
    @SerialName("trigger_text") val triggerText: String? = null,
    @SerialName("run_at") val runAt: String? = null,
)

@Serializable
data class LinkDto(
    val id: String,
    @SerialName("short_url") val shortUrl: String,
    val url: String,
    val title: String? = null,
    val status: String = "active",
    val clicks: Int = 0,
    @SerialName("unique_visitors") val uniqueVisitors: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class CountedDto(val key: String? = null, val clicks: Int = 0)

@Serializable
data class LinkStatsDto(
    val clicks: Int = 0,
    @SerialName("unique_visitors") val uniqueVisitors: Int = 0,
    val sources: List<CountedDto> = emptyList(),
    val countries: List<CountedDto> = emptyList(),
    val devices: List<CountedDto> = emptyList(),
)

/** A reply with media that Tebar sends in the background. */
@Serializable
data class QueuedReplyDto(
    val id: String,
    val status: String = "pending",
    @SerialName("error_message") val errorMessage: String? = null,
)
