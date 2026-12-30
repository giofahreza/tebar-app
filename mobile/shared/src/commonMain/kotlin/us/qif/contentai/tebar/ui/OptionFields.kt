package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.OptionType
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.optionSpecs
import us.qif.contentai.tebar.resources.*

@Composable
private fun optionLabel(key: String): String = stringResource(
    when (key) {
        "topic_tag" -> Res.string.option_topic_tag
        "reply_control" -> Res.string.option_reply_control
        "link_attachment" -> Res.string.option_link_attachment
        "poll" -> Res.string.option_poll
        "is_made_with_ai", "is_ai_generated", "is_aigc", "made_with_ai", "contains_synthetic_media" -> Res.string.option_ai
        "format" -> Res.string.option_format
        "share_to_feed" -> Res.string.option_share_to_feed
        "collaborators" -> Res.string.option_collaborators
        "first_comment" -> Res.string.option_first_comment
        "link" -> Res.string.option_link
        "video_as" -> Res.string.option_video_as
        "post_mode" -> Res.string.option_post_mode
        "allow_comment" -> Res.string.option_allow_comment
        "allow_duet" -> Res.string.option_allow_duet
        "allow_stitch" -> Res.string.option_allow_stitch
        "photo_title" -> Res.string.option_photo_title
        "auto_add_music" -> Res.string.option_auto_music
        "visibility", "privacy" -> Res.string.option_visibility
        "tags" -> Res.string.option_tags
        "notify_subscribers" -> Res.string.option_notify_subscribers
        "title" -> Res.string.option_title
        "silent" -> Res.string.option_silent
        "protect_content" -> Res.string.option_protect
        else -> Res.string.option_no_preview
    },
)

private fun readable(value: String) = value.lowercase().replace('_', ' ')

/** The optional settings of one account. Nothing chosen means the server's default. */
@Composable
internal fun OptionFields(target: TargetDraft, enabled: Boolean, onChange: (key: String, value: String) -> Unit) {
    val specs = optionSpecs(target.platform)
    if (specs.isEmpty()) return
    var expanded by rememberSaveable(target.accountId) { mutableStateOf(target.extra.isNotEmpty()) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) Res.string.fewer_options else Res.string.more_options))
    }
    if (!expanded) return
    specs.forEach { spec ->
        val value = target.extra[spec.key].orEmpty()
        val label = optionLabel(spec.key)
        when (spec.type) {
            OptionType.Text, OptionType.List, OptionType.Poll ->
                Field(value, label, { if (enabled) onChange(spec.key, it) }, lines = if (spec.type == OptionType.Poll) 2 else 1)
            OptionType.Bool, OptionType.Choice -> {
                Text(label, style = MaterialTheme.typography.labelMedium)
                val choices = if (spec.type == OptionType.Bool) {
                    listOf("true" to stringResource(Res.string.yes), "false" to stringResource(Res.string.no))
                } else {
                    spec.choices.map { it to readable(it) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { (choice, text) ->
                        FilterChip(
                            selected = value == choice,
                            // Tapping the chosen one again goes back to the default.
                            onClick = { onChange(spec.key, if (value == choice) "" else choice) },
                            enabled = enabled,
                            label = { Text(text) },
                        )
                    }
                }
            }
        }
    }
}
