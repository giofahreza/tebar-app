package us.qif.contentai.tebar.model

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
)

enum class AutomationProblem { NoAccount, NoName, NoKeywords, NoMessage, PublicReplies, Questions, Cooldown }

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
}

/** The match to send: some kinds do not allow "any". */
private val AutomationDraft.sentMatch: String
    get() = if (match == "any" && !kind.watchesComments || match == "any" && kind == AutomationKind.CommentHide) {
        "contains"
    } else {
        match
    }

fun AutomationDraft.trigger(existing: JsonObject = JsonObject(emptyMap())): JsonObject = JsonObject(
    existing + buildJsonObject {
        if (kind.watchesComments) put("scope", scope)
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

fun AutomationDraft.actions(existing: JsonObject = JsonObject(emptyMap())): JsonObject {
    if (kind == AutomationKind.CommentHide || kind == AutomationKind.CommentLike) return JsonObject(emptyMap())
    val result = existing.toMutableMap()
    if (kind.sendsMessage) {
        val previous = existing["message"] as? JsonObject ?: JsonObject(emptyMap())
        result["message"] = JsonObject(previous + ("text" to JsonPrimitive(message.trim())))
    }
    if (kind == AutomationKind.CommentReply || kind == AutomationKind.CommentToDm) {
        val replies = lines(publicReplies)
        if (replies.isEmpty()) {
            result.remove("public_replies")
        } else {
            result["public_replies"] = buildJsonArray { replies.forEach { add(it) } }
        }
    }
    return JsonObject(result)
}

fun Automation.toDraft(): AutomationDraft {
    fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.content
    fun JsonObject.strings(key: String) =
        (get(key) as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    val questions = (trigger["questions"] as? kotlinx.serialization.json.JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.text("question") }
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
        message = (actions["message"] as? JsonObject)?.text("text").orEmpty(),
        publicReplies = actions.strings("public_replies").joinToString("\n"),
    )
}
