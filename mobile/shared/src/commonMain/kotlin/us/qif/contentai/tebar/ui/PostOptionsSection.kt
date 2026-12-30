package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.input.KeyboardType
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
import us.qif.contentai.tebar.state.ComposeStateHolder
import us.qif.contentai.tebar.state.LibraryStateHolder

/** The optional settings of one account's platform, closed until asked for. */
@Composable
internal fun PostOptionsSection(
    target: TargetDraft,
    enabled: Boolean,
    library: LibraryStateHolder,
    compose: ComposeStateHolder,
    onChange: (Map<String, String>) -> Unit,
) {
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
            OptionType.Image -> ImageOption(library, "option:${target.accountId}:${option.key}", option.label(), value, enabled) {
                set(option.key, it)
            }
            OptionType.Music -> MusicOption(compose, target.accountId, option.label(), value, enabled) { set(option.key, it) }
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
                onValueChange = {
                    val typed = if (option.type == OptionType.Number) it.filter(Char::isDigit).take(9) else it
                    set(option.key, if (option.maxLength > 0) typed.take(option.maxLength) else typed)
                },
                keyboardOptions = if (option.type == OptionType.Number) {
                    KeyboardOptions(keyboardType = KeyboardType.Number)
                } else {
                    KeyboardOptions.Default
                },
                label = { Text(option.label()) },
                enabled = enabled,
                singleLine = option.type != OptionType.Poll && option.type != OptionType.Thread &&
                    option.key != "text_attachment.text",
                minLines = if (option.type == OptionType.Poll || option.type == OptionType.Thread) 3 else 1,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ImageOption(
    library: LibraryStateHolder,
    slot: String,
    label: String,
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    val attached by library.attached.collectAsState()
    // Only a choice made now is copied; an earlier one saved with the draft stays.
    LaunchedEffect(attached[slot]) {
        attached[slot]?.let { onChange(it.firstOrNull()?.id.orEmpty()) }
    }
    AttachSection(library, slot, enabled, label, imagesOnly = true, single = true)
    if (value.isNotEmpty() && attached[slot] == null) {
        IconTextButton(stringResource(Res.string.option_remove, label), Icons.Filled.Close, { onChange("") })
    }
}

@Composable
private fun MusicOption(
    compose: ComposeStateHolder,
    accountId: String,
    label: String,
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    val state by compose.state.collectAsState()
    val errors by compose.errors.collectAsState()
    val busy by compose.busy.collectAsState()
    var query by rememberSaveable(accountId) { mutableStateOf("") }
    val key = "music:$accountId"
    Text(label, style = MaterialTheme.typography.labelMedium)
    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(100) },
        label = { Text(stringResource(Res.string.music_search)) },
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
    IconTextButton(stringResource(Res.string.music_find), Icons.Filled.Search, { compose.searchMusic(accountId, query) })
    if (key in busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    errors[key]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
    val tracks = state.music[accountId]
    if (tracks != null && tracks.isEmpty()) Hint(stringResource(Res.string.music_none))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tracks.orEmpty().take(12).forEach { track ->
            FilterChip(
                selected = value == track.id,
                onClick = { onChange(if (value == track.id) "" else track.id) },
                label = { Text("${track.title} · ${track.artist}") },
                enabled = enabled,
            )
        }
    }
    if (value.isNotEmpty() && tracks.orEmpty().none { it.id == value }) {
        IconTextButton(stringResource(Res.string.option_remove, label), Icons.Filled.Close, { onChange("") })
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
        "trial" -> Res.string.option_trial
        "cover_media_id" -> Res.string.option_cover
        "thumb_offset_ms", "video_cover_timestamp_ms" -> Res.string.option_cover_time
        "music.id" -> Res.string.option_music
        "music.volume" -> Res.string.option_music_volume
        "music.original_volume" -> Res.string.option_original_volume
        "music.start_ms" -> Res.string.option_music_start
        "thread_interval_minutes" -> Res.string.option_thread_interval
        "text_attachment.text" -> Res.string.option_long_text
        "text_attachment.link_url" -> Res.string.option_long_text_link
        "is_made_with_ai" -> Res.string.option_ai
        "document.title" -> Res.string.option_document_title
        "category_id" -> Res.string.option_category
        "silent" -> Res.string.option_silent
        "protect_content" -> Res.string.option_protect
        "no_link_preview" -> Res.string.option_no_preview
        else -> Res.string.title
    },
)
