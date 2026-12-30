package us.qif.contentai.tebar.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import us.qif.contentai.tebar.model.Automation
import us.qif.contentai.tebar.model.AutomationRun
import us.qif.contentai.tebar.model.Conversation
import us.qif.contentai.tebar.model.Idea
import us.qif.contentai.tebar.model.LibraryMedia
import us.qif.contentai.tebar.model.LinkStats
import us.qif.contentai.tebar.model.Message
import us.qif.contentai.tebar.model.PostMedia
import us.qif.contentai.tebar.model.SavedReply
import us.qif.contentai.tebar.model.ShortLink

internal fun LibraryMediaDto.toModel(): LibraryMedia {
    val video = type == "video"
    return LibraryMedia(
        id = id,
        name = originalName?.takeIf(String::isNotBlank) ?: type,
        mimeType = mimeType.ifBlank { if (video) "video/mp4" else "image/jpeg" },
        size = sizeBytes ?: 0,
        previewUrl = posterUrl ?: publicUrl.takeIf { !video },
        altText = altText.orEmpty(),
        usedCount = usedCount,
    )
}

internal fun PostMediaDto.toPostMedia(): PostMedia {
    val video = type == "video"
    return PostMedia(id, video, posterUrl ?: publicUrl.takeIf { !video }, expired || missing)
}

internal fun IdeaDto.toModel() =
    Idea(id, columnId, text.orEmpty(), truncated, media.map(PostMediaDto::toPostMedia), usedInPosts)

internal fun ConversationDto.toModel(): Conversation {
    val windows = listOfNotNull(parseInstant(windowExpiresAt), parseInstant(humanAgentExpiresAt))
    return Conversation(
        id = id,
        accountId = account.id,
        accountName = account.username ?: account.displayName ?: account.platform,
        contactName = contact.name?.takeIf(String::isNotBlank) ?: contact.username.orEmpty(),
        avatarUrl = contact.avatarUrl,
        open = status != "done",
        unread = unreadCount,
        preview = preview.orEmpty(),
        lastMessageAt = parseInstant(lastMessageAt),
        replyUntil = windows.maxOrNull(),
    )
}

internal fun MessageDto.toModel() = Message(
    id = id,
    outgoing = direction == "out",
    kind = kind,
    status = status,
    text = text.orEmpty(),
    attachmentUrls = attachments.filter { it.type == "image" }.mapNotNull { it.url },
    attachmentCount = attachments.size,
    sentAt = parseInstant(sentAt),
)

internal fun SavedReplyDto.toModel() = SavedReply(id, title, text)

private fun JsonObject?.strings(key: String): List<String> =
    (this?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

internal fun AutomationDto.toModel() = Automation(
    id = id,
    accountId = accountId,
    kind = kind,
    name = name,
    enabled = enabled,
    keywords = trigger.strings("keywords"),
    message = ((actions?.get("message") as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty(),
    publicReplies = actions.strings("public_replies"),
    triggered = stats.triggered,
    sent = stats.sent,
    failed = stats.failed,
)

internal fun RunDto.toModel() = AutomationRun(
    id = id,
    status = status,
    reason = reason,
    person = username ?: name.orEmpty(),
    triggerText = triggerText,
    runAt = parseInstant(runAt),
)

internal fun LinkDto.toModel() =
    ShortLink(id, shortUrl, url, title.orEmpty(), status, clicks, uniqueVisitors)

private fun List<CountedDto>.top() = map { (it.key ?: "?") to it.clicks }.sortedByDescending { it.second }.take(5)

internal fun LinkStatsDto.toModel() =
    LinkStats(clicks, uniqueVisitors, sources.top(), countries.top(), devices.top())
