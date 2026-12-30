package us.qif.contentai.tebar.model

/** How an option is typed in and sent. */
enum class OptionType { Text, Bool, Choice, List, Poll }

data class OptionSpec(val key: String, val type: OptionType, val choices: List<String> = emptyList())

private fun text(key: String) = OptionSpec(key, OptionType.Text)
private fun bool(key: String) = OptionSpec(key, OptionType.Bool)
private fun choice(key: String, vararg values: String) = OptionSpec(key, OptionType.Choice, values.toList())

/**
 * Optional settings per platform, from the *Options schemas of the OpenAPI spec.
 * The required ones (YouTube title and audience, Pinterest board, TikTok privacy) have their own fields.
 */
fun optionSpecs(platform: String): List<OptionSpec> = when (platform) {
    "threads" -> listOf(
        text("topic_tag"),
        choice("reply_control", "everyone", "accounts_you_follow", "mentioned_only", "parent_post_author_only", "followers_only"),
        text("link_attachment"),
        OptionSpec("poll", OptionType.Poll),
        bool("is_made_with_ai"),
    )
    "instagram" -> listOf(
        choice("format", "feed", "story"),
        bool("share_to_feed"),
        OptionSpec("collaborators", OptionType.List),
        text("first_comment"),
        bool("is_ai_generated"),
    )
    "facebook" -> listOf(text("link"), choice("video_as", "reel", "video"), text("first_comment"), bool("is_ai_generated"))
    "tiktok" -> listOf(
        choice("post_mode", "direct", "draft"),
        bool("allow_comment"),
        bool("allow_duet"),
        bool("allow_stitch"),
        text("photo_title"),
        bool("auto_add_music"),
        text("first_comment"),
        bool("is_aigc"),
    )
    "linkedin" -> listOf(choice("visibility", "PUBLIC", "CONNECTIONS"), text("link"))
    "linkedin_page" -> listOf(text("link"))
    "youtube" -> listOf(
        choice("privacy", "public", "unlisted", "private"),
        OptionSpec("tags", OptionType.List),
        bool("notify_subscribers"),
        bool("contains_synthetic_media"),
    )
    "pinterest" -> listOf(text("title"), text("link"))
    "x" -> listOf(bool("made_with_ai"))
    "telegram" -> listOf(bool("silent"), bool("protect_content"), bool("no_link_preview"))
    "discord" -> listOf(bool("silent"), bool("no_link_preview"))
    else -> emptyList()
}

/** Commas or new lines separate the entries of a list option. */
fun splitList(value: String): List<String> = value.split(',', '\n').map(String::trim).filter(String::isNotEmpty)
