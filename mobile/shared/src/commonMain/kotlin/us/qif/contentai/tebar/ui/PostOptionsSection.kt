package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.OptionType
import us.qif.contentai.tebar.model.PostOption
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.postOptions
import us.qif.contentai.tebar.resources.*

/** The optional settings of one account's platform, closed until asked for. */
@Composable
internal fun PostOptionsSection(target: TargetDraft, enabled: Boolean, onChange: (Map<String, String>) -> Unit) {
    val options = postOptions[target.platform] ?: return
    var open by rememberSaveable(target.accountId) { mutableStateOf(target.extras.isNotEmpty()) }
    IconTextButton(
        label = stringResource(Res.string.more_options),
        icon = if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
        onClick = { open = !open },
    )
    if (!open) return
    fun set(key: String, value: String) =
        onChange(if (value.isEmpty()) target.extras - key else target.extras + (key to value))

    options.forEach { option ->
        val value = target.extras[option.key].orEmpty()
        when (option.type) {
            OptionType.YesNo, OptionType.Choice -> {
                Text(option.label(), style = MaterialTheme.typography.labelMedium)
                val choices = if (option.type == OptionType.YesNo) {
                    listOf("true" to stringResource(Res.string.yes), "false" to stringResource(Res.string.no))
                } else {
                    option.values.map { it to readable(it) }
                }
                // Tapping the selected chip again goes back to the server's default.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { (choice, label) ->
                        FilterChip(
                            selected = value == choice,
                            onClick = { set(option.key, if (value == choice) "" else choice) },
                            label = { Text(label) },
                            enabled = enabled,
                        )
                    }
                }
            }
            else -> OutlinedTextField(
                value = value,
                onValueChange = { set(option.key, if (option.maxLength > 0) it.take(option.maxLength) else it) },
                label = { Text(option.label()) },
                enabled = enabled,
                singleLine = option.type == OptionType.Text || option.type == OptionType.CommaList,
                minLines = if (option.type == OptionType.Poll || option.type == OptionType.Thread) 3 else 1,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PostOption.label(): String = stringResource(
    when (key) {
        "topic_tag" -> Res.string.option_topic_tag
        "reply_control" -> Res.string.option_reply_control
        "link_attachment" -> Res.string.option_link
        "link" -> Res.string.option_link
        "poll" -> Res.string.option_poll
        "thread" -> Res.string.option_thread
        "format" -> Res.string.option_format
        "share_to_feed" -> Res.string.option_share_to_feed
        "collaborators" -> Res.string.option_collaborators
        "first_comment" -> Res.string.option_first_comment
        "is_ai_generated", "is_aigc", "made_with_ai" -> Res.string.option_ai
        "video_as" -> Res.string.option_video_as
        "post_mode" -> Res.string.option_post_mode
        "allow_comment" -> Res.string.option_allow_comment
        "allow_duet" -> Res.string.option_allow_duet
        "allow_stitch" -> Res.string.option_allow_stitch
        "commercial.your_brand" -> Res.string.option_your_brand
        "commercial.branded_content" -> Res.string.option_branded
        "photo_title" -> Res.string.option_photo_title
        "auto_add_music" -> Res.string.option_auto_music
        "visibility", "privacy" -> Res.string.option_visibility
        "tags" -> Res.string.option_tags
        "notify_subscribers" -> Res.string.option_notify_subscribers
        "contains_synthetic_media" -> Res.string.option_synthetic
        "silent" -> Res.string.option_silent
        "protect_content" -> Res.string.option_protect
        "no_link_preview" -> Res.string.option_no_preview
        else -> Res.string.title
    },
)
