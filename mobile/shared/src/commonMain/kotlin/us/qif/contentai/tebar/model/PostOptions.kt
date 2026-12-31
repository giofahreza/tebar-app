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
    /** A whole number between [PostOption.min] and [PostOption.max]. */
    Number,
    /** A picture already on Tebar, sent as its media id. */
    Image,
    /** A track of TikTok's commercial music library. */
    Music,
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
    val min: Long = 0,
    val max: Long = Long.MAX_VALUE,
)

private fun text(key: String, max: Int = 0) = PostOption(key, OptionType.Text, maxLength = max)
private fun yesNo(key: String) = PostOption(key, OptionType.YesNo)
private fun choice(key: String, vararg values: String) = PostOption(key, OptionType.Choice, values.toList())
private fun number(key: String, max: Long = Long.MAX_VALUE) = PostOption(key, OptionType.Number, max = max)
private fun image(key: String) = PostOption(key, OptionType.Image)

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
        number("thread_interval_minutes", 60),
        text("text_attachment.text", 10_000),
        text("text_attachment.link_url"),
        yesNo("is_made_with_ai"),
    ),
    "instagram" to listOf(
        choice("format", "feed", "story"),
        yesNo("share_to_feed"),
        choice("trial", "manual", "auto"),
        image("cover_media_id"),
        number("thumb_offset_ms"),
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
        number("video_cover_timestamp_ms"),
        image("cover_media_id"),
        PostOption("music.id", OptionType.Music),
        number("music.volume", 100),
        number("music.original_volume", 100),
        number("music.start_ms", 3_600_000),
        text("first_comment", 150),
    ),
    "linkedin" to listOf(choice("visibility", "PUBLIC", "CONNECTIONS"), text("link"), text("document.title", 200)),
    "linkedin_page" to listOf(text("link"), text("document.title", 200)),
    "youtube" to listOf(
        choice("privacy", "public", "unlisted", "private"),
        PostOption("tags", OptionType.CommaList),
        yesNo("notify_subscribers"),
        yesNo("contains_synthetic_media"),
        number("category_id", 999),
        image("cover_media_id"),
    ),
    "x" to listOf(yesNo("made_with_ai")),
    "telegram" to listOf(yesNo("silent"), yesNo("protect_content"), yesNo("no_link_preview")),
    "discord" to listOf(yesNo("silent"), yesNo("no_link_preview")),
    "pinterest" to listOf(text("title", 100), text("link", 2048), image("cover_media_id")),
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
        OptionType.Number -> value.toLongOrNull()?.let { it !in option.min..option.max } ?: true
        else -> false
    }
} || incompleteGroups()

/** A nested setting that was filled in only partly, which the API would reject. */
private fun TargetDraft.incompleteGroups(): Boolean {
    fun set(key: String) = !extras[key].isNullOrBlank()
    val musicWithoutTrack = platform == "tiktok" && !set("music.id") &&
        listOf("music.volume", "music.original_volume", "music.start_ms").any(::set)
    val linkWithoutText = platform == "threads" && set("text_attachment.link_url") && !set("text_attachment.text")
    return musicWithoutTrack || linkWithoutText
}

/** The chosen optional settings, as the fields of `targets[].options`. */
fun TargetDraft.extraOptions(): Map<String, kotlinx.serialization.json.JsonElement> {
    val result = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
    val nested = linkedMapOf<String, MutableMap<String, kotlinx.serialization.json.JsonElement>>()
    postOptions[platform].orEmpty().forEach { option ->
        val value = extras[option.key]?.trim()?.takeIf(String::isNotEmpty) ?: return@forEach
        val json = when (option.type) {
            OptionType.Text, OptionType.Choice, OptionType.Image, OptionType.Music -> JsonPrimitive(value)
            // The category is a number typed in but sent as text.
            OptionType.Number -> if (option.key == "category_id") {
                JsonPrimitive(value)
            } else {
                value.toLongOrNull()?.let { JsonPrimitive(it) }
            }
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
