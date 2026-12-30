package us.qif.contentai.tebar.model

import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject

data class Metric(val name: String, val value: Double, val changeRatio: Double?, val series: List<Double>)

data class AccountInsights(
    val accountId: String,
    val name: String,
    val platform: String,
    val metrics: List<Metric>,
    val posts: Long?,
    val engagementRate: Double?,
)

/** A post with its numbers. The spec does not type these, so whatever numbers come are shown. */
data class PostStat(val title: String, val permalink: String?, val numbers: List<Pair<String, String>>)

data class InsightsSummary(val accounts: List<AccountInsights>, val topPosts: List<PostStat>)

enum class AutomationKind(val api: String) {
    CommentToDm("comment_to_dm"),
    DmKeyword("dm_keyword"),
    DefaultReply("default_reply"),
    StoryMention("story_mention"),
    StoryReply("story_reply"),
    IceBreaker("ice_breaker"),
    CommentReply("comment_reply"),
    CommentHide("comment_hide"),
    CommentLike("comment_like"),
    ;

    val watchesComments get() = this == CommentToDm || this == CommentReply || this == CommentHide || this == CommentLike
    val usesKeywords get() = watchesComments || this == DmKeyword || this == StoryReply
    val sendsMessage get() = this in setOf(CommentToDm, DmKeyword, DefaultReply, StoryMention, StoryReply, IceBreaker)

    /** Platforms the API accepts for this kind. */
    val platforms: Set<String>
        get() = when (this) {
            CommentReply -> setOf("instagram", "threads", "facebook", "tiktok")
            CommentHide -> setOf("instagram", "threads", "facebook", "tiktok")
            CommentLike -> setOf("facebook", "tiktok")
            else -> setOf("instagram")
        }

    companion object {
        fun of(value: String?) = entries.firstOrNull { it.api == value }
    }
}

data class Automation(
    val id: String,
    val accountId: String,
    /** null for a kind this version does not know. */
    val kind: AutomationKind?,
    val name: String,
    val enabled: Boolean,
    val trigger: JsonObject,
    val actions: JsonObject,
    val triggered: Long,
    val sent: Long,
    val skipped: Long,
    val failed: Long,
    val clicked: Long,
    val oncePerPerson: Boolean = true,
)

/** A post on the platform an automation can watch. */
data class PlatformPost(val id: String, val text: String)

data class AutomationRun(
    val id: String,
    val status: String,
    val reason: String?,
    val who: String,
    val triggerText: String?,
    val runAt: Instant,
)

data class ShortLink(
    val id: String,
    val shortUrl: String,
    val url: String,
    val title: String?,
    val status: String,
    val clicks: Long,
    val visitors: Long,
) {
    val active get() = status == "active"
    val blocked get() = status == "blocked"
}

data class LinkStats(
    val clicks: Long,
    val visitors: Long,
    val daily: List<Pair<String, Long>>,
    val breakdowns: List<Pair<String, List<Pair<String, Long>>>>,
)
