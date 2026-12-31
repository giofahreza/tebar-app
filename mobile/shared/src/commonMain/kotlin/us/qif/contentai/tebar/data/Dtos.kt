package us.qif.contentai.tebar.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/*
 * Wire models. Unknown fields are ignored and statuses stay strings so that
 * new API values never break decoding. These never reach the UI.
 */

@Serializable
data class MeDto(val user: UserDto, val auth: AuthDto)

@Serializable
data class UserDto(val id: String, val email: String = "", val name: String? = null)

@Serializable
data class AuthDto(val type: String = "", val scopes: List<String> = emptyList())

@Serializable
data class ListDto<T>(val data: List<T> = emptyList(), @SerialName("next_cursor") val nextCursor: String? = null)

@Serializable
data class AccountDto(
    val id: String,
    val platform: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val status: String = "active",
    @SerialName("plan_suspended") val planSuspended: Boolean = false,
)

@Serializable
data class PostDto(
    val id: String,
    val content: String? = null,
    val status: String,
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("queued_at") val queuedAt: String? = null,
    @SerialName("created_at") val createdAt: String,
    val media: List<PostMediaDto> = emptyList(),
    val targets: List<PostTargetDto> = emptyList(),
)

@Serializable
data class PostTargetDto(
    @SerialName("account_id") val accountId: String,
    val platform: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val status: String = "pending",
    val content: String? = null,
    val options: JsonObject? = null,
    val permalink: String? = null,
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("retry_after") val retryAfter: String? = null,
)

@Serializable
data class PostMediaDto(
    val id: String,
    val type: String = "image",
    val expired: Boolean = false,
    val missing: Boolean = false,
    @SerialName("public_url") val publicUrl: String? = null,
    @SerialName("poster_url") val posterUrl: String? = null,
)

@Serializable
data class CommentDto(
    val id: String,
    val account: CommentAccountDto,
    val post: CommentPostDto? = null,
    @SerialName("author_username") val author: String? = null,
    @SerialName("author_avatar_url") val avatarUrl: String? = null,
    val text: String? = null,
    @SerialName("is_hidden") val hidden: Boolean = false,
    @SerialName("is_liked") val liked: Boolean = false,
    @SerialName("can_like") val canLike: Boolean = false,
    @SerialName("like_count") val likeCount: Int? = null,
    @SerialName("reply_status") val replyStatus: String = "unreplied",
    @SerialName("commented_at") val commentedAt: String,
    val replies: List<ReplyDto> = emptyList(),
    val permalink: String? = null,
)

@Serializable
data class CommentAccountDto(
    val id: String,
    val platform: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
)

@Serializable
data class CommentPostDto(val text: String? = null)

@Serializable
data class ReplyDto(val id: String, val text: String? = null)

@Serializable
data class CountsDto(val total: Int = 0)

@Serializable
data class BoardDto(val id: String, val name: String = "")

@Serializable
data class MediaDto(
    val id: String,
    val status: String = "ready",
    val type: String = "image",
    @SerialName("mime_type") val mimeType: String? = null,
)

@Serializable
data class UploadDto(
    val id: String,
    @SerialName("part_size") val partSize: Long,
    @SerialName("part_count") val partCount: Int,
)

@Serializable
data class SyncStateDto(val status: String = "done")

@Serializable
data class ErrorEnvelopeDto(val error: ErrorDto? = null)

@Serializable
data class ErrorDto(val code: String = "", val message: String = "", val details: JsonElement? = null)
