package us.qif.contentai.tebar.data

import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import us.qif.contentai.tebar.model.AccountInsights
import us.qif.contentai.tebar.model.Attachment
import us.qif.contentai.tebar.model.Automation
import us.qif.contentai.tebar.model.AutomationKind
import us.qif.contentai.tebar.model.AutomationRun
import us.qif.contentai.tebar.model.Conversation
import us.qif.contentai.tebar.model.Idea
import us.qif.contentai.tebar.model.IdeaColumn
import us.qif.contentai.tebar.model.InsightsSummary
import us.qif.contentai.tebar.model.LinkStats
import us.qif.contentai.tebar.model.MediaItem
import us.qif.contentai.tebar.model.MediaUsage
import us.qif.contentai.tebar.model.Message
import us.qif.contentai.tebar.model.Metric
import us.qif.contentai.tebar.model.PostMedia
import us.qif.contentai.tebar.model.PostStat
import us.qif.contentai.tebar.model.SavedReply
import us.qif.contentai.tebar.model.ShortLink

private fun time(value: String?): Instant = parseInstant(value) ?: Instant.fromEpochMilliseconds(0)

internal fun JsonObject.toMediaItem(): MediaItem {
    val isVideo = str("type") == "video"
    return MediaItem(
        id = str("id").orEmpty(),
        isVideo = isVideo,
        mimeType = str("mime_type") ?: if (isVideo) "video/mp4" else "image/jpeg",
        name = str("original_name") ?: str("type").orEmpty(),
        previewUrl = str("poster_url") ?: str("public_url").takeIf { !isVideo },
        sizeBytes = long("size_bytes") ?: 0,
        ready = str("status") == "ready" && bool("missing") != true,
        usedCount = long("used_count")?.toInt() ?: 0,
        deletesAt = parseInstant(str("deletes_at")),
    )
}

internal fun JsonObject.toMediaUsage() =
    MediaUsage(long("used_bytes") ?: 0, long("limit_bytes") ?: 0, long("count")?.toInt() ?: 0)

internal fun JsonObject.toIdea(): Idea = Idea(
    id = str("id").orEmpty(),
    columnId = str("column_id").orEmpty(),
    text = str("text").orEmpty(),
    truncated = bool("truncated") == true,
    media = list("media").map { item ->
        val isVideo = item.str("type") == "video"
        PostMedia(
            id = item.str("id").orEmpty(),
            isVideo = isVideo,
            previewUrl = item.str("poster_url") ?: item.str("public_url").takeIf { !isVideo },
            removed = item.bool("expired") == true || item.bool("missing") == true,
        )
    },
    usedInPosts = long("used_in_posts")?.toInt() ?: 0,
)

internal fun JsonObject.toIdeaColumns(): List<IdeaColumn> = list("columns").map { column ->
    IdeaColumn(
        id = column.str("id").orEmpty(),
        name = column.str("name").orEmpty(),
        ideas = column.list("ideas").mapNotNull { (it as? JsonObject)?.toIdea() },
    )
}

internal fun JsonObject.toConversation() = Conversation(
    id = str("id").orEmpty(),
    accountId = str("account", "id").orEmpty(),
    accountName = str("account", "username") ?: str("account", "display_name") ?: str("account", "platform").orEmpty(),
    platform = str("account", "platform").orEmpty(),
    contactName = str("contact", "name") ?: str("contact", "username") ?: str("contact", "platform_id").orEmpty(),
    avatarUrl = str("contact", "avatar_url"),
    preview = str("last_message_preview"),
    lastMessageAt = time(str("last_message_at")),
    unreadCount = long("unread_count")?.toInt() ?: 0,
    done = str("status") == "done",
    // A person answering may have longer than an automated reply.
    replyUntil = listOfNotNull(parseInstant(str("window_expires_at")), parseInstant(str("human_agent_expires_at")))
        .maxOrNull(),
)

internal fun JsonObject.toMessage() = Message(
    id = str("id").orEmpty(),
    outgoing = str("direction") == "out",
    status = str("status").orEmpty(),
    text = str("text"),
    attachments = list("attachments").map { Attachment(it.str("type").orEmpty(), it.str("url")) },
    sentAt = time(str("sent_at")),
)

internal fun JsonObject.toSavedReply() = SavedReply(str("id").orEmpty(), str("title").orEmpty(), str("text").orEmpty())

private fun JsonObject.toAccountInsights() = AccountInsights(
    accountId = str("account", "id").orEmpty(),
    name = str("account", "username") ?: str("account", "display_name") ?: str("account", "platform").orEmpty(),
    platform = str("account", "platform").orEmpty(),
    metrics = list("metrics").mapNotNull { metric ->
        val value = metric.double("value") ?: return@mapNotNull null
        Metric(
            name = metric.str("metric").orEmpty(),
            value = value,
            changeRatio = metric.double("change_ratio"),
            series = metric.list("series").mapNotNull { it.double("value") },
        )
    },
    posts = long("posts", "value"),
    engagementRate = double("engagement_rate"),
)

private val statTitleKeys = listOf("content", "text", "caption", "title")
private val statSkippedKeys = setOf("id", "post_id", "account_id", "profile_id", "platform_post_id")

/** Reads a post with numbers without relying on a typed shape. */
internal fun JsonObject.toPostStat(): PostStat {
    val post = obj("post")
    val title = statTitleKeys.firstNotNullOfOrNull { str(it) ?: post.str(it) }.orEmpty()
    val numbers = (listOfNotNull(this, obj("metrics"), obj("totals"), obj("insights")))
        .flatMap { source ->
            source.entries.mapNotNull { (key, value) ->
                val primitive = value as? JsonPrimitive
                if (key in statSkippedKeys || primitive == null || primitive.isString) {
                    null
                } else {
                    primitive.content.toDoubleOrNull()?.let { key to primitive.content }
                }
            }
        }
    return PostStat(title, str("permalink") ?: str("url") ?: post.str("permalink"), numbers)
}

internal fun JsonObject.toInsightsSummary() = InsightsSummary(
    accounts = list("accounts").mapNotNull { (it as? JsonObject)?.toAccountInsights() },
    topPosts = list("top_posts").mapNotNull { (it as? JsonObject)?.toPostStat() },
)

internal fun JsonObject.toPostStats(): List<PostStat> = list("posts").mapNotNull { (it as? JsonObject)?.toPostStat() }

internal fun JsonObject.toAutomation() = Automation(
    id = str("id").orEmpty(),
    accountId = str("account_id").orEmpty(),
    kind = AutomationKind.of(str("kind")),
    name = str("name").orEmpty(),
    enabled = bool("enabled") == true,
    trigger = obj("trigger") ?: JsonObject(emptyMap()),
    actions = obj("actions") ?: JsonObject(emptyMap()),
    triggered = long("stats", "triggered") ?: 0,
    sent = long("stats", "sent") ?: 0,
    skipped = long("stats", "skipped") ?: 0,
    failed = long("stats", "failed") ?: 0,
    clicked = long("stats", "clicked") ?: 0,
        oncePerPerson = str("once_per_person") != "false",
)

internal fun JsonObject.toAutomationRun() = AutomationRun(
    id = str("id").orEmpty(),
    status = str("status").orEmpty(),
    reason = str("reason"),
    who = str("participant_username") ?: str("participant_name") ?: str("participant_platform_id").orEmpty(),
    triggerText = str("trigger_text"),
    runAt = time(str("run_at")),
)

internal fun JsonObject.toShortLink() = ShortLink(
    id = str("id").orEmpty(),
    shortUrl = str("short_url").orEmpty(),
    url = str("url").orEmpty(),
    title = str("title"),
    status = str("status").orEmpty(),
    clicks = long("clicks") ?: 0,
    visitors = long("unique_visitors") ?: 0,
)

internal fun JsonObject.toLinkStats() = LinkStats(
    clicks = long("clicks") ?: 0,
    visitors = long("unique_visitors") ?: 0,
    daily = list("daily").map { (it.str("date").orEmpty()) to (it.long("clicks") ?: 0) },
    breakdowns = listOf("sources", "countries", "cities", "devices", "os").map { key ->
        key to list(key).map { (it.str("key").orEmpty()) to (it.long("clicks") ?: 0) }
    }.filter { it.second.isNotEmpty() },
)
