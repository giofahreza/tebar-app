package us.qif.contentai.tebar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.Comment
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.model.ReplyStatus
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ContentStateHolder
import us.qif.contentai.tebar.state.ExtrasStateHolder

@Composable
internal fun CommentsScreen(
    content: ContentStateHolder,
    extras: ExtrasStateHolder,
    onComment: (String) -> Unit,
    onConversation: (String) -> Unit,
    refreshTick: Int,
) {
    var messages by rememberSaveable { mutableStateOf(false) }
    val accountList by content.accounts.collectAsState()
    val sections: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!messages, { messages = false }, { Text(stringResource(Res.string.comments)) })
            FilterChip(messages, { messages = true }, { Text(stringResource(Res.string.messages)) })
        }
    }
    // Ticks already handled by either side are not replayed after switching.
    val handledTick = remember { mutableStateOf(refreshTick) }
    if (messages) {
        SideEffect { handledTick.value = refreshTick }
        ConversationList(extras, accountList, onConversation, refreshTick, sections)
    } else {
        CommentList(content, onComment, refreshTick, handledTick, sections)
    }
}

@Composable
private fun CommentList(
    content: ContentStateHolder,
    onComment: (String) -> Unit,
    refreshTick: Int,
    lastTick: MutableState<Int>,
    sections: @Composable () -> Unit,
) {
    val comments by content.comments.collectAsState()
    val accounts by content.accounts.collectAsState()
    val busy by content.busy.collectAsState()
    val errors by content.errors.collectAsState()
    val cursors by content.cursors.collectAsState()
    var done by rememberSaveable { mutableStateOf(false) }
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    val updatedAt by remember { content.lastSync("comments") }.collectAsState(null)

    LaunchedEffect(content, done) { if (done) content.loadDoneComments() else content.refreshComments() }
    LaunchedEffect(refreshTick) {
        if (refreshTick != lastTick.value) {
            lastTick.value = refreshTick
            content.loadLatestComments()
        }
    }

    val visible = comments.orEmpty()
        .filter { (it.replyStatus != ReplyStatus.Unreplied) == done }
        .filter { accountId == null || it.accountId == accountId }
    val key = if (done) "done" else "comments"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { sections() }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!done, { done = false }, { Text(stringResource(Res.string.filter_needs_reply)) })
                FilterChip(done, { done = true }, { Text(stringResource(Res.string.filter_done)) })
            }
        }
        item {
            AccountPicker(
                accounts = accounts,
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                includeAll = true,
                onSelect = { accountId = it?.id },
            )
        }
        if (key in busy) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        errors[key]?.let { error ->
            item {
                InlineActionNotice(
                    message = error.asText(),
                    actionLabel = stringResource(Res.string.retry),
                    actionIcon = Icons.Filled.Refresh,
                    onAction = { if (done) content.loadDoneComments() else content.refreshComments(force = true) },
                )
            }
        }
        if (!done) {
            item {
                Text(
                    lastUpdatedText(updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (comments != null && visible.isEmpty() && key !in busy) {
            item {
                ActionEmptyState(
                    icon = Icons.Filled.Forum,
                    title = stringResource(if (done) Res.string.comments_empty_done else Res.string.comments_empty_open),
                )
            }
        }
        items(visible, key = { it.id }) { comment -> CommentCard(comment) { onComment(comment.id) } }
        if (done && "done" in cursors) {
            item {
                OutlinedButton(
                    onClick = { content.loadDoneComments(more = true) },
                    enabled = key !in busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(Res.string.load_more)) }
            }
        }
    }
}

@Composable
private fun CommentCard(comment: Comment, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(comment.avatarUrl)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(comment.author, style = MaterialTheme.typography.titleSmall)
                Text(comment.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(
                    "${comment.accountName} · ${comment.platform} · ${displayTime(comment.commentedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun CommentDetailScreen(
    content: ContentStateHolder,
    extras: ExtrasStateHolder,
    commentId: String,
    onOpenUrl: (String) -> Unit,
) {
    val comments by content.comments.collectAsState()
    val canWrite by content.canWrite.collectAsState()
    val busy by content.busy.collectAsState()
    val errors by content.errors.collectAsState()
    var reply by rememberSaveable(commentId) { mutableStateOf("") }
    var attached by remember(commentId) { mutableStateOf(emptyList<PickedMedia>()) }
    val pick = rememberMediaPicker { attached = (attached + it).take(20) }

    LaunchedEffect(content, commentId) { content.recheckComment(commentId) }

    val comment = comments?.firstOrNull { it.id == commentId }
    if (comment == null) {
        if (comments != null) Text(stringResource(Res.string.comment_missing), modifier = Modifier.padding(20.dp))
        return
    }
    val key = "comment:$commentId"
    val working = key in busy

    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (working || "$key:load" in busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        comment.postText?.let {
            Text(
                stringResource(Res.string.on_post, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(comment.avatarUrl, size = 40)
            Column {
                Text(comment.author, style = MaterialTheme.typography.titleMedium)
                Text(displayTime(comment.commentedAt), style = MaterialTheme.typography.labelSmall)
            }
        }
        // Written by other people: shown as plain text only.
        Text(comment.text, style = MaterialTheme.typography.bodyLarge)
        if (comment.hidden) Text(stringResource(Res.string.hidden_label), color = MaterialTheme.colorScheme.error)
        if (comment.replies.isNotEmpty()) {
            Text(stringResource(Res.string.your_replies), style = MaterialTheme.typography.titleSmall)
            comment.replies.forEach { text ->
                Card(modifier = Modifier.fillMaxWidth()) { Text(text, modifier = Modifier.padding(12.dp)) }
            }
        }
        comment.permalink?.let { url ->
            IconTextButton(
                label = stringResource(Res.string.open_post),
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                onClick = { onOpenUrl(url) },
            )
        }
        errors[key]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
        if (!canWrite) {
            Text(stringResource(Res.string.read_only), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        OutlinedTextField(
            value = reply,
            onValueChange = { reply = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.reply_hint)) },
            minLines = 2,
            enabled = !working,
        )
        // Only Threads takes photos and videos in a reply.
        if (comment.platform == "threads") {
            IconTextButton(stringResource(Res.string.add_media), Icons.Filled.AddPhotoAlternate, pick, enabled = !working)
            attached.forEach { media ->
                InputChip(
                    selected = false,
                    onClick = { attached = attached - media },
                    enabled = !working,
                    label = { Text(media.name) },
                    trailingIcon = {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.remove_media, media.name))
                    },
                )
            }
        }
        ActionButton(
            stringResource(Res.string.send_reply),
            !working && (reply.isNotBlank() || attached.isNotEmpty()),
            {
                if (attached.isEmpty()) {
                    content.reply(commentId, reply) { reply = "" }
                } else {
                    extras.replyWithMedia(commentId, reply, attached) {
                        reply = ""
                        attached = emptyList()
                    }
                }
            },
            Icons.AutoMirrored.Filled.Send,
            loading = working,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val open = comment.replyStatus == ReplyStatus.Unreplied
            ActionButton(
                stringResource(if (open) Res.string.mark_done else Res.string.reopen),
                !working,
                { content.setReplyStatus(commentId, if (open) "ignored" else "unreplied") },
                if (open) Icons.Filled.Check else Icons.Filled.Replay,
                outlined = true,
            )
            ActionButton(
                stringResource(if (comment.hidden) Res.string.unhide else Res.string.hide),
                !working,
                { content.setHidden(commentId, !comment.hidden) },
                if (comment.hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                outlined = true,
            )
            if (comment.canLike) {
                ActionButton(
                    stringResource(if (comment.liked) Res.string.unlike else Res.string.like),
                    !working,
                    { content.setLiked(commentId, !comment.liked) },
                    Icons.Filled.Favorite,
                    outlined = true,
                )
            }
        }
    }
}
