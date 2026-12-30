package us.qif.contentai.tebar.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How an optional posting setting is typed in and sent. */
enum class OptionType {
    Text,
    /** One of [PostOption.values]. */
    Choice,
    YesNo,
    /** Names separated by commas, sent as a list. */
    CommaList,
    /** One answer per line, sent as `{ "options": [...] }`. */
    Poll,
    /** Follow-up posts separated by an empty line. */
    Thread,
}

/**
 * An optional setting of one platform, beyond what the platform requires. Nothing is sent
 * until the user sets it, so the server's own defaults apply. A dot in [key] nests it.
 */
data class PostOption(
    val key: String,
    val type: OptionType,
    val values: List<String> = emptyList(),
    val maxLength: Int = 0,
)

private fun text(key: String, max: Int = 0) = PostOption(key, OptionType.Text, maxLength = max)
private fun yesNo(key: String) = PostOption(key, OptionType.YesNo)
private fun choice(key: String, vararg values: String) = PostOption(key, OptionType.Choice, values.toList())

val postOptions: Map<String, List<PostOption>> = mapOf(
    "threads" to listOf(
        text("topic_tag", 50),
        choice(
            "reply_control",
            "everyone", "accounts_you_follow", "mentioned_only", "parent_post_author_only", "followers_only",
        ),
        text("link_attachment"),
        PostOption("poll", OptionType.Poll),
        PostOption("thread", OptionType.Thread),
    ),
    "instagram" to listOf(
        choice("format", "feed", "story"),
        yesNo("share_to_feed"),
        PostOption("collaborators", OptionType.CommaList),
        text("first_comment", 2200),
        yesNo("is_ai_generated"),
    ),
    "facebook" to listOf(
        text("link"),
        choice("video_as", "reel", "video"),
        text("first_comment", 8000),
        yesNo("is_ai_generated"),
    ),
    "tiktok" to listOf(
        choice("post_mode", "direct", "draft"),
        yesNo("allow_comment"),
        yesNo("allow_duet"),
        yesNo("allow_stitch"),
        yesNo("commercial.your_brand"),
        yesNo("commercial.branded_content"),
        yesNo("is_aigc"),
        text("photo_title", 90),
        yesNo("auto_add_music"),
        text("first_comment", 150),
    ),
    "linkedin" to listOf(choice("visibility", "PUBLIC", "CONNECTIONS"), text("link")),
    "linkedin_page" to listOf(text("link")),
    "youtube" to listOf(
        choice("privacy", "public", "unlisted", "private"),
        PostOption("tags", OptionType.CommaList),
        yesNo("notify_subscribers"),
        yesNo("contains_synthetic_media"),
    ),
    "x" to listOf(yesNo("made_with_ai")),
    "telegram" to listOf(yesNo("silent"), yesNo("protect_content"), yesNo("no_link_preview")),
    "discord" to listOf(yesNo("silent"), yesNo("no_link_preview")),
    "pinterest" to listOf(text("title", 100), text("link", 2048)),
)

private fun commaList(value: String) = value.split(',').map(String::trim).filter(String::isNotEmpty)
private fun pollAnswers(value: String) = value.lines().map(String::trim).filter(String::isNotEmpty)
internal fun threadParts(value: String) =
    value.split(Regex("\\n\\s*\\n")).map(String::trim).filter(String::isNotEmpty)

/** True when a value breaks a limit of the API. */
fun TargetDraft.hasInvalidOption(): Boolean = postOptions[platform].orEmpty().any { option ->
    val value = extras[option.key]?.takeIf(String::isNotBlank) ?: return@any false
    when (option.type) {
        OptionType.Poll -> pollAnswers(value).let { answers -> answers.size !in 2..4 || answers.any { it.length > 25 } }
        OptionType.Thread -> threadParts(value).size > 10
        OptionType.CommaList -> option.key == "collaborators" && commaList(value).size > 3
        else -> false
    }
}

/** The chosen optional settings, as the fields of `targets[].options`. */
fun TargetDraft.extraOptions(): Map<String, kotlinx.serialization.json.JsonElement> {
    val result = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
    val nested = linkedMapOf<String, MutableMap<String, kotlinx.serialization.json.JsonElement>>()
    postOptions[platform].orEmpty().forEach { option ->
        val value = extras[option.key]?.trim()?.takeIf(String::isNotEmpty) ?: return@forEach
        val json = when (option.type) {
            OptionType.Text, OptionType.Choice -> JsonPrimitive(value)
            OptionType.YesNo -> JsonPrimitive(value == "true")
            OptionType.CommaList -> commaList(value).takeIf { it.isNotEmpty() }
                ?.let { names -> buildJsonArray { names.forEach { add(it) } } }
            OptionType.Poll -> buildJsonObject {
                put("options", buildJsonArray { pollAnswers(value).forEach { add(it) } })
            }
            OptionType.Thread -> buildJsonArray { threadParts(value).forEach { part -> addJsonObject { put("text", part) } } }
        } ?: return@forEach
        if ('.' in option.key) {
            nested.getOrPut(option.key.substringBefore('.')) { linkedMapOf() }[option.key.substringAfter('.')] = json
        } else {
            result[option.key] = json
        }
    }
    // TikTok wants both commercial flags once either is given.
    nested["commercial"]?.let { flags ->
        listOf("your_brand", "branded_content").forEach { flags.getOrPut(it) { JsonPrimitive(false) } }
    }
    nested.forEach { (key, fields) -> result[key] = JsonObject(fields) }
    return result
}
