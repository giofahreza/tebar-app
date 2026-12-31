package us.qif.contentai.tebar.ui

import us.qif.contentai.tebar.state.TiktokSettings
import us.qif.contentai.tebar.model.mediaDownloadUrl
import androidx.compose.material.icons.filled.Link
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.data.PostEdit
import us.qif.contentai.tebar.model.DraftProblem
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.model.SendMode
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ComposeStateHolder
import us.qif.contentai.tebar.state.ContentStateHolder
import us.qif.contentai.tebar.state.LibraryStateHolder

/** Opens the system picker and hands back copies the app may keep. */
@Composable
expect fun rememberMediaPicker(
    onSkipped: (Int) -> Unit,
    onPicked: (List<PickedMedia>) -> Unit,
): () -> Unit

@Composable
internal fun ComposeScreen(
    compose: ComposeStateHolder,
    content: ContentStateHolder,
    library: LibraryStateHolder,
    onSent: () -> Unit,
) {
    val state by compose.state.collectAsState()
    val accounts by content.accounts.collectAsState()
    val canWrite by content.canWrite.collectAsState()
    val busy by compose.busy.collectAsState()
    val errors by compose.errors.collectAsState()
    val pick = rememberMediaPicker(compose::reportSkipped) { compose.addMedia(it) }
    val accountsListed by remember(content) { content.lastSync("accounts") }.collectAsState(null)
    // The draft keeps what was chosen; the pickers themselves must not carry into another post.
    DisposableEffect(library) { onDispose { library.clearAttachmentsStarting("option:") } }
    val draft = state.draft
    val sending = "send" in busy

    LaunchedEffect(content) { content.refreshAccounts() }
    LaunchedEffect(compose, draft.targets.map { it.accountId }) {
        draft.targets.forEach(compose::loadPlatformOptions)
    }
    if (!state.loaded) return

    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!canWrite) Text(readOnlyText(), color = MaterialTheme.colorScheme.error)
        OutlinedTextField(
            value = draft.content,
            onValueChange = { text -> compose.edit { it.copy(content = text) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.text)) },
            minLines = 4,
            enabled = !sending,
        )

        Text(stringResource(Res.string.accounts), style = MaterialTheme.typography.titleSmall)
        if (accounts.isEmpty()) Text(stringResource(Res.string.no_accounts), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            accounts.forEach { account ->
                val selected = draft.targets.any { it.accountId == account.id }
                FilterChip(
                    selected = selected,
                    onClick = { compose.toggleAccount(account) },
                    enabled = !sending && (selected || !account.needsReconnect),
                    label = { Text(account.label()) },
                    leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                )
            }
            // A disconnected account can still be in the unsent post; it must be possible to take it out.
            if (accountsListed != null) {
                draft.targets.filter { target -> accounts.none { it.id == target.accountId } }.forEach { target ->
                    FilterChip(
                        selected = true,
                        onClick = { compose.editRemove(target.accountId) },
                        enabled = !sending,
                        label = { Text(stringResource(Res.string.removed_account, platformName(target.platform))) },
                        leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                    )
                }
            }
        }

        draft.targets.forEach { target ->
            val account = accounts.firstOrNull { it.id == target.accountId }
            TargetOptions(compose, library, target, account?.label() ?: target.platform)
        }

        if (draft.ideaId != null) Hint(stringResource(Res.string.from_idea))

        ActionButton(
            stringResource(Res.string.add_media),
            !sending && "link" !in busy,
            pick,
            Icons.Filled.AddPhotoAlternate,
            outlined = true,
        )
        LinkImport(compose, enabled = !sending)
        draft.media.forEach { media ->
            InputChip(
                selected = false,
                onClick = { compose.removeMedia(media.path) },
                enabled = !sending,
                label = { Text(media.name) },
                trailingIcon = {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.remove_media, media.name))
                },
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SendMode.entries.forEach { mode ->
                FilterChip(
                    selected = draft.mode == mode,
                    onClick = { compose.edit { it.copy(mode = mode) } },
                    enabled = !sending,
                    label = {
                        Text(stringResource(if (mode == SendMode.Now) Res.string.mode_now else Res.string.mode_schedule))
                    },
                )
            }
        }
        if (draft.mode == SendMode.Schedule) {
            DateTimeField(
                value = draft.scheduledAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
                enabled = !sending,
                onChange = { at -> compose.edit { it.copy(scheduledAt = at.toString()) } },
            )
        }

        state.problems.forEach { Text(it.label(), color = MaterialTheme.colorScheme.error) }
        errors["send"]?.takeIf { state.failedAccountId == null || draft.targets.none { t -> t.accountId == state.failedAccountId } }
            ?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
        if (state.failedAccountId != null && errors["send"] != null) {
            Text(stringResource(Res.string.see_account_error), color = MaterialTheme.colorScheme.error)
        }
        if (sending) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(
                stringResource(if (draft.mode == SendMode.Now) Res.string.send_now else Res.string.send_schedule),
                canWrite && !sending,
                { compose.send(onSent) },
                if (draft.mode == SendMode.Now) Icons.AutoMirrored.Filled.Send else Icons.Filled.Schedule,
                loading = sending,
            )
            TextButton(onClick = { library.clearAttachmentsStarting("option:"); compose.discard() }, enabled = !sending && !draft.isBlank) {
                Text(stringResource(Res.string.discard))
            }
        }
        Text(
            stringResource(Res.string.saved_on_phone),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TargetOptions(compose: ComposeStateHolder, library: LibraryStateHolder, target: TargetDraft, name: String) {
    val state by compose.state.collectAsState()
    val errors by compose.errors.collectAsState()
    val busy by compose.busy.collectAsState()
    val sending = "send" in busy
    val id = target.accountId
    // The default card colour is the same as the outlines, which would hide every border inside.
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            if (state.failedAccountId == id) {
                errors["send"]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
            }
            state.quotas[id]?.let { Hint(stringResource(Res.string.quota_used, it.used, it.limit)) }
            FilterChip(
                selected = target.content != null,
                onClick = {
                    compose.editTarget(id) { it.copy(content = if (it.content == null) state.draft.content else null) }
                },
                label = { Text(stringResource(Res.string.custom_text)) },
            )
            target.content?.let { text ->
                OutlinedTextField(
                    value = text,
                    onValueChange = { value -> compose.editTarget(id) { it.copy(content = value) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.account_text, name)) },
                    minLines = 2,
                )
            }
            errors["options:$id"]?.let {
                InlineActionNotice(
                    message = it.asText(),
                    actionLabel = stringResource(Res.string.retry),
                    actionIcon = Icons.Filled.Schedule,
                    onAction = { compose.loadPlatformOptions(target) },
                )
            }
            when (target.platform) {
                "youtube" -> {
                    OutlinedTextField(
                        value = target.youtubeTitle,
                        onValueChange = { value -> compose.editTarget(id) { it.copy(youtubeTitle = value.take(100)) } },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(Res.string.youtube_title)) },
                        singleLine = true,
                    )
                    Text(stringResource(Res.string.made_for_kids), style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(true to Res.string.yes, false to Res.string.no).forEach { (value, label) ->
                            FilterChip(
                                selected = target.youtubeMadeForKids == value,
                                onClick = { compose.editTarget(id) { it.copy(youtubeMadeForKids = value) } },
                                label = { Text(stringResource(label)) },
                            )
                        }
                    }
                }
                "pinterest" -> ChoiceDropdown(
                    label = stringResource(Res.string.pinterest_board),
                    options = state.boards[id].orEmpty().map { it.id to it.name },
                    selectedValue = target.pinterestBoardId,
                    onSelected = { value -> compose.editTarget(id) { it.copy(pinterestBoardId = value) } },
                )
                "tiktok" -> ChoiceDropdown(
                    label = stringResource(Res.string.tiktok_privacy),
                    options = state.tiktok[id]?.privacyOptions.orEmpty().map { it to it.lowercase().replace('_', ' ') },
                    selectedValue = target.tiktokPrivacy,
                    onSelected = { value -> compose.editTarget(id) { it.copy(tiktokPrivacy = value) } },
                ).also { state.tiktok[id]?.let { TiktokLimits(it) } }
                "x" -> Text(stringResource(Res.string.x_charge), style = MaterialTheme.typography.bodySmall)
            }
            PostOptionsSection(target, !sending, library, compose) { extras ->
                compose.editTarget(id) { it.copy(extras = extras) }
            }
        }
    }
}

@Composable
private fun TiktokLimits(settings: TiktokSettings) {
    if (!settings.canPost) {
        Text(
            settings.reason ?: stringResource(Res.string.problem_tiktok_blocked),
            color = MaterialTheme.colorScheme.error,
        )
    }
    val off = listOfNotNull(
        stringResource(Res.string.tiktok_comments).takeIf { settings.commentOff },
        stringResource(Res.string.tiktok_duet).takeIf { settings.duetOff },
        stringResource(Res.string.tiktok_stitch).takeIf { settings.stitchOff },
    )
    if (off.isNotEmpty()) Hint(stringResource(Res.string.tiktok_turned_off, off.joinToString()))
    settings.maxVideoSeconds?.let { Hint(stringResource(Res.string.tiktok_max_video, (it / 60).toString())) }
}

@Composable
private fun DraftProblem.label(): String = stringResource(
    when (this) {
        DraftProblem.NoAccount -> Res.string.problem_no_account
        DraftProblem.Empty -> Res.string.problem_empty
        DraftProblem.NoTime -> Res.string.problem_no_time
        DraftProblem.PastTime -> Res.string.problem_past_time
        DraftProblem.YoutubeTitle -> Res.string.problem_youtube_title
        DraftProblem.YoutubeKids -> Res.string.problem_youtube_kids
        DraftProblem.PinterestBoard -> Res.string.problem_pinterest_board
        DraftProblem.PinterestPhoto -> Res.string.problem_pinterest_photo
        DraftProblem.TiktokPrivacy -> Res.string.problem_tiktok_privacy
        DraftProblem.TiktokBlocked -> Res.string.problem_tiktok_blocked
        DraftProblem.TiktokInteraction -> Res.string.problem_tiktok_interaction
        DraftProblem.InvalidOption -> Res.string.problem_invalid_option
    },
)

/** Date and time in the phone's time zone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeField(value: Instant?, enabled: Boolean, onChange: (Instant) -> Unit) {
    val local = value?.toLocalDateTime(deviceTimeZone)
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    var date by remember(local) { mutableStateOf(local?.date) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton(
            local?.date?.toString() ?: stringResource(Res.string.pick_date),
            enabled,
            { pickingDate = true },
            Icons.Filled.CalendarToday,
            outlined = true,
        )
        ActionButton(
            local?.let { timeText(it.hour, it.minute) } ?: stringResource(Res.string.pick_time),
            enabled && date != null,
            { pickingTime = true },
            Icons.Filled.Schedule,
            outlined = true,
        )
    }

    if (pickingDate) {
        // The picker works in UTC midnights, independent of the phone's zone.
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (local?.date ?: today()).let {
                LocalDateTime(it, LocalTime(0, 0)).toInstant(TimeZone.UTC).toEpochMilliseconds()
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickingDate = false
                    picker.selectedDateMillis?.let {
                        val picked = Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date
                        date = picked
                        onChange(LocalDateTime(picked, local?.time ?: LocalTime(9, 0)).toInstant(deviceTimeZone))
                    }
                }) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingDate = false }) { Text(stringResource(Res.string.cancel)) }
            },
        ) { DatePicker(state = picker) }
    }

    if (pickingTime) {
        val picker = rememberTimePickerState(local?.hour ?: 9, local?.minute ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            confirmButton = {
                TextButton(onClick = {
                    pickingTime = false
                    date?.let { onChange(LocalDateTime(it, LocalTime(picker.hour, picker.minute)).toInstant(deviceTimeZone)) }
                }) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingTime = false }) { Text(stringResource(Res.string.cancel)) }
            },
            text = { TimePicker(state = picker) },
        )
    }
}

/** "Add from link": the file stays wherever it is kept, such as Google Drive, until Tebar fetches it. */
@Composable
private fun LinkImport(compose: ComposeStateHolder, enabled: Boolean) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    val busy by compose.busy.collectAsState()
    val errors by compose.errors.collectAsState()
    ActionButton(
        stringResource(Res.string.add_link),
        enabled && "link" !in busy,
        { invalid = false; asking = true },
        Icons.Filled.Link,
        outlined = true,
        loading = "link" in busy,
    )
    Hint(stringResource(if ("link" in busy) Res.string.link_fetching else Res.string.link_help))
    val failed = errors["link"]?.asText()
    if (!asking) {
        failed?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        return
    }
    val wrong = stringResource(Res.string.link_invalid)
    FormDialog(
        title = stringResource(Res.string.add_link),
        fields = listOf(Field(stringResource(Res.string.link_field), maxLength = 2000)),
        saving = "link" in busy,
        onSave = { values ->
            val url = mediaDownloadUrl(values.first())
            invalid = url == null
            if (url != null) compose.addFromLink(url) { asking = false }
        },
        onDismiss = { asking = false },
        error = if (invalid) wrong else failed,
    )
}

/** Changes text and time. Accounts cannot be changed by the API, and media stays as it is. */
@Composable
internal fun EditPostScreen(content: ContentStateHolder, postId: String, onDone: () -> Unit) {
    val posts by content.posts.collectAsState()
    val post = posts?.firstOrNull { it.id == postId } ?: return
    EditPostForm(content, post, onDone)
}

@Composable
private fun EditPostForm(content: ContentStateHolder, post: Post, onDone: () -> Unit) {
    val busy by content.busy.collectAsState()
    val errors by content.errors.collectAsState()
    val saving = "manage:${post.id}" in busy
    val canWrite by content.canWrite.collectAsState()
    val partly = post.status == PostStatus.Partial
    var text by rememberSaveable(post.id) { mutableStateOf(post.content) }
    var overrides by rememberSaveable(post.id) {
        mutableStateOf(HashMap(post.targets.mapNotNull { t -> t.content?.let { t.accountId to it } }.toMap()))
    }
    var changedTime by rememberSaveable(post.id) { mutableStateOf<String?>(null) }
    val time = changedTime?.let { Instant.parse(it) } ?: post.scheduledAt

    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (partly) {
            Text(stringResource(Res.string.partial_edit_help), style = MaterialTheme.typography.bodySmall)
        } else {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.text)) },
                minLines = 4,
                enabled = !saving,
            )
        }
        post.targets.filter { !partly || it.status == "failed" }.forEach { target ->
            val id = target.accountId
            FilterChip(
                selected = id in overrides,
                onClick = {
                    overrides = HashMap(overrides).also { if (id in it) it.remove(id) else it[id] = text }
                },
                label = { Text("${target.name}: ${stringResource(Res.string.custom_text)}") },
            )
            overrides[id]?.let { value ->
                OutlinedTextField(
                    value = value,
                    onValueChange = { new -> overrides = HashMap(overrides).also { it[id] = new } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.account_text, target.name)) },
                    minLines = 2,
                )
            }
        }
        if (!partly) DateTimeField(time, !saving) { changedTime = it.toString() }
        if (!canWrite) Text(readOnlyText(), color = MaterialTheme.colorScheme.error)
        errors["manage:${post.id}"]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
        if (saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        ActionButton(
            stringResource(
                if (partly || post.status == PostStatus.Failed) Res.string.save_and_send else Res.string.save_changes,
            ),
            canWrite && !saving,
            {
                content.updatePost(
                    post,
                    PostEdit(
                        content = text,
                        targetContents = post.targets.associate { it.accountId to overrides[it.accountId] },
                        // An untouched time is not sent, so an old one cannot be rejected.
                        scheduledAt = changedTime?.let { Instant.parse(it) },
                    ),
                    onDone,
                )
            },
            Icons.Filled.Check,
            loading = saving,
        )
    }
}
