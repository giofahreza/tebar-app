package us.qif.contentai.tebar.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the editor can change. Anything else an automation already has is kept as it is. */
data class AutomationDraft(
    val accountId: String = "",
    val kind: AutomationKind = AutomationKind.CommentToDm,
    val name: String = "",
    val enabled: Boolean = true,
    /** "any" post or the "next" one; other scopes set on the web are kept. */
    val scope: String = "any",
    /** One per line or separated by commas. */
    val keywords: String = "",
    val match: String = "contains",
    val cooldownHours: String = "24",
    /** Ice breaker questions, one per line. */
    val questions: String = "",
    val message: String = "",
    /** Public comment replies, one per line. */
    val publicReplies: String = "",
    /** Platform ids of the posts watched when [scope] is "post". */
    val postIds: List<String> = emptyList(),
    val includeReplies: Boolean = false,
    /** Other wordings of the message, separated by an empty line. */
    val variants: String = "",
    val buttons: List<DraftButton> = emptyList(),
    val cards: List<DraftCard> = emptyList(),
    val followGate: Boolean = false,
    val askText: String = "",
    val askButton: String = "",
    val retryText: String = "",
    val askVariants: String = "",
    val mentionAuthor: Boolean = false,
    val trackClicks: Boolean = false,
    val oncePerPerson: Boolean = true,
)

/** A button under a message: [target] is an https link, or the text sent back when tapped. */
data class DraftButton(val title: String = "", val target: String = "") {
    val isLink get() = target.startsWith("https://") || target.startsWith("http://")
}

data class DraftCard(
    val title: String = "",
    val subtitle: String = "",
    /** A library picture, or else [imageUrl]. */
    val imageMediaId: String = "",
    val imageUrl: String = "",
    val link: String = "",
    val buttons: List<DraftButton> = emptyList(),
)

enum class AutomationProblem {
    NoAccount, NoName, NoKeywords, NoMessage, PublicReplies, Questions, Cooldown,
    NoPost, Variants, Buttons, Cards, CardsWithButtons, FollowGate, MessageTooLong,
}

/** Kinds that can ask a person to follow before the message is sent. */
val AutomationKind.canGate get() = sendsMessage && this != AutomationKind.IceBreaker

/** Public replies go with these kinds. */
val AutomationKind.repliesPublicly get() = this == AutomationKind.CommentReply || this == AutomationKind.CommentToDm

private fun paragraphs(value: String) = value.split(Regex("\\n\\s*\\n")).map(String::trim).filter(String::isNotEmpty)

private fun DraftButton.valid() = title.trim().length in 1..20 && target.trim().length in 1..1000

private fun DraftCard.valid(): Boolean {
    val hasMore = subtitle.isNotBlank() || imageMediaId.isNotBlank() || imageUrl.isNotBlank() ||
        link.isNotBlank() || buttons.isNotEmpty()
    return title.trim().length in 1..80 && subtitle.length <= 80 && hasMore &&
        // With a library picture the link field is hidden and not sent.
        (imageMediaId.isNotBlank() || imageUrl.isBlank() || imageUrl.startsWith("https://")) &&
        (link.isBlank() || link.startsWith("https://")) &&
        // Automation cards may only have link buttons.
        buttons.size <= 3 && buttons.all { it.valid() && it.isLink }
}

fun AutomationDraft.keywordList() = keywords.split('\n', ',').map(String::trim).filter(String::isNotEmpty)

private fun lines(value: String) = value.lines().map(String::trim).filter(String::isNotEmpty)

private val AutomationDraft.needsKeywords: Boolean
    get() = kind.usesKeywords && when (kind) {
        AutomationKind.CommentHide, AutomationKind.DmKeyword, AutomationKind.StoryReply -> true
        else -> match != "any"
    }

fun AutomationDraft.problems(): List<AutomationProblem> = buildList {
    if (accountId.isBlank()) add(AutomationProblem.NoAccount)
    if (name.isBlank()) add(AutomationProblem.NoName)
    if (needsKeywords && keywordList().isEmpty()) add(AutomationProblem.NoKeywords)
    if (kind.sendsMessage && message.isBlank()) add(AutomationProblem.NoMessage)
    if (kind == AutomationKind.CommentReply && lines(publicReplies).size !in 3..5) add(AutomationProblem.PublicReplies)
    if (kind == AutomationKind.IceBreaker && lines(questions).size !in 1..4) add(AutomationProblem.Questions)
    if (kind == AutomationKind.DefaultReply && cooldownHours.toIntOrNull() !in 1..168) add(AutomationProblem.Cooldown)
    if (kind.watchesComments && scope == "post" && postIds.isEmpty()) add(AutomationProblem.NoPost)
    if (kind.sendsMessage) {
        if (paragraphs(variants).size > 4) add(AutomationProblem.Variants)
        if (buttons.size > 3 || !buttons.all { it.valid() }) add(AutomationProblem.Buttons)
        if (buttons.isNotEmpty() && (listOf(message) + paragraphs(variants)).any { it.length > 640 }) {
            add(AutomationProblem.MessageTooLong)
        }
        if (cards.size > 10 || !cards.all { it.valid() }) add(AutomationProblem.Cards)
        if (cards.isNotEmpty() && buttons.isNotEmpty()) add(AutomationProblem.CardsWithButtons)
    }
    if (kind.canGate && followGate) {
        val asks = paragraphs(askVariants)
        if (askText.isBlank() || askButton.trim().length !in 1..20 || asks.size > 4 || asks.any { it.length > 640 }) {
            add(AutomationProblem.FollowGate)
        }
    }
}

/** The match to send: some kinds do not allow "any". */
private val AutomationDraft.sentMatch: String
    get() = if (match == "any" && !kind.watchesComments || match == "any" && kind == AutomationKind.CommentHide) {
        "contains"
    } else {
        match
    }

fun AutomationDraft.trigger(existing: JsonObject = JsonObject(emptyMap())): JsonObject = JsonObject(
    // A post list left from an earlier scope would be rejected.
    (if (scope == "post") existing else existing - "platform_post_ids") + buildJsonObject {
        if (kind.watchesComments) {
            put("scope", scope)
            if (scope == "post") put("platform_post_ids", strings(postIds))
            if (includeReplies || existing["include_replies"] != null) put("include_replies", includeReplies)
        }
        if (kind.usesKeywords) {
            put("keywords", buildJsonArray { if (sentMatch != "any") keywordList().forEach { add(it) } })
            put("match", sentMatch)
        }
        if (kind == AutomationKind.DefaultReply) put("cooldown_hours", cooldownHours.toInt())
        if (kind == AutomationKind.IceBreaker) {
            val payloads = (existing["questions"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
                .associate { (it["question"] as? JsonPrimitive)?.content to it["payload"] }
            put(
                "questions",
                buildJsonArray {
                    lines(questions).forEach { question ->
                        addJsonObject {
                            put("question", question)
                            put("payload", payloads[question] ?: JsonPrimitive(question))
                        }
                    }
                },
            )
        }
    },
)

private fun buttonsJson(buttons: List<DraftButton>) = buildJsonArray {
    buttons.forEach { button ->
        addJsonObject {
            put("title", button.title.trim())
            if (button.isLink) {
                put("type", "web_url")
                put("url", button.target.trim())
            } else {
                put("type", "postback")
                put("payload", button.target.trim())
            }
        }
    }
}

private fun strings(values: List<String>) = buildJsonArray { values.forEach { add(it) } }

private fun MutableMap<String, JsonElement>.setOrRemove(key: String, value: JsonElement?) {
    if (value == null) remove(key) else put(key, value)
}

private fun cardsJson(cards: List<DraftCard>) = buildJsonArray {
    cards.forEach { card ->
        addJsonObject {
            put("title", card.title.trim())
            if (card.subtitle.isNotBlank()) put("subtitle", card.subtitle.trim())
            if (card.imageMediaId.isNotBlank()) {
                put("media_id", card.imageMediaId)
            } else if (card.imageUrl.isNotBlank()) {
                put("image_url", card.imageUrl.trim())
            }
            if (card.link.isNotBlank()) put("default_action", buildJsonObject { put("url", card.link.trim()) })
            if (card.buttons.isNotEmpty()) put("buttons", buttonsJson(card.buttons))
        }
    }
}

/** Tebar's "Natural" pace: it waits 30 s to 2 min before it replies. */
private val naturalTiming = buildJsonObject {
    put("delay_min_seconds", 30)
    put("delay_max_seconds", 120)
    put("dm_gap_min_seconds", 20)
    put("dm_gap_max_seconds", 60)
}

private fun minimumDelay(actions: JsonObject) =
    ((actions["timing"] as? JsonObject)?.get("delay_min_seconds") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

fun AutomationDraft.actions(existing: JsonObject = JsonObject(emptyMap())): JsonObject {
    if (kind == AutomationKind.CommentHide || kind == AutomationKind.CommentLike) return JsonObject(emptyMap())
    val result = existing.toMutableMap()
    if (kind.sendsMessage) {
        val message = (existing["message"] as? JsonObject).orEmpty().toMutableMap()
        message["text"] = JsonPrimitive(this.message.trim())
        message.setOrRemove("text_variants", paragraphs(variants).takeIf { it.isNotEmpty() }?.let(::strings))
        message.setOrRemove("buttons", buttons.takeIf { it.isNotEmpty() }?.let(::buttonsJson))
        message.setOrRemove("cards", cards.takeIf { it.isNotEmpty() }?.let(::cardsJson))
        result["message"] = JsonObject(message)
    }
    if (kind.canGate) {
        result.setOrRemove(
            "follow_gate",
            if (!followGate) {
                null
            } else {
                buildJsonObject {
                    put("ask_text", askText.trim())
                    put("button_title", askButton.trim())
                    if (retryText.isNotBlank()) put("retry_text", retryText.trim())
                    paragraphs(askVariants).takeIf { it.isNotEmpty() }?.let { put("ask_text_variants", strings(it)) }
                }
            },
        )
        result.setOrRemove("track_clicks", JsonPrimitive(true).takeIf { trackClicks })
    }
    if (kind.repliesPublicly) {
        result.setOrRemove("public_replies", lines(publicReplies).takeIf { it.isNotEmpty() }?.let(::strings))
        result.setOrRemove("mention_author", JsonPrimitive(true).takeIf { mentionAuthor })
    }
    // Tebar refuses a comment reply sent sooner than 30 s. A slower pace set on the web is kept.
    if (kind == AutomationKind.CommentReply && minimumDelay(existing) < 30) result["timing"] = naturalTiming
    return JsonObject(result)
}

fun Automation.toDraft(): AutomationDraft {
    fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.content
    fun JsonObject.strings(key: String) =
        (get(key) as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    val questions = (trigger["questions"] as? kotlinx.serialization.json.JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.text("question") }
    val message = (actions["message"] as? JsonObject).orEmpty().let(::JsonObject)
    val gate = actions["follow_gate"] as? JsonObject
    fun JsonObject.objects(key: String) =
        (get(key) as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    fun JsonObject.buttons() = objects("buttons").map {
        DraftButton(it.text("title").orEmpty(), it.text("url") ?: it.text("payload").orEmpty())
    }
    return AutomationDraft(
        accountId = accountId,
        kind = kind ?: AutomationKind.CommentToDm,
        name = name,
        enabled = enabled,
        scope = trigger.text("scope") ?: "any",
        keywords = trigger.strings("keywords").joinToString("\n"),
        match = trigger.text("match") ?: "contains",
        cooldownHours = trigger.text("cooldown_hours") ?: "24",
        questions = questions.joinToString("\n"),
        message = message.text("text").orEmpty(),
        publicReplies = actions.strings("public_replies").joinToString("\n"),
        postIds = trigger.strings("platform_post_ids"),
        includeReplies = trigger.text("include_replies") == "true",
        variants = message.strings("text_variants").joinToString("\n\n"),
        buttons = message.buttons(),
        cards = message.objects("cards").map { card ->
            DraftCard(
                title = card.text("title").orEmpty(),
                subtitle = card.text("subtitle").orEmpty(),
                imageMediaId = card.text("media_id").orEmpty(),
                imageUrl = card.text("image_url").orEmpty(),
                link = (card["default_action"] as? JsonObject)?.text("url").orEmpty(),
                buttons = card.buttons(),
            )
        },
        followGate = gate != null,
        askText = gate?.text("ask_text").orEmpty(),
        askButton = gate?.text("button_title").orEmpty(),
        retryText = gate?.text("retry_text").orEmpty(),
        askVariants = gate?.strings("ask_text_variants").orEmpty().joinToString("\n\n"),
        mentionAuthor = actions.text("mention_author") == "true",
        trackClicks = actions.text("track_clicks") == "true",
        oncePerPerson = oncePerPerson,
    )
}
