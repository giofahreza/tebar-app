package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ChatBubbleOutline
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import us.qif.contentai.tebar.model.ReplyStatus
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ContentStateHolder
import us.qif.contentai.tebar.state.LibraryStateHolder

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun CommentsScreen(
    content: ContentStateHolder,
    onComment: (String) -> Unit,
    refreshTick: Int,
    header: @Composable () -> Unit,
    search: String?,
    onSearch: (String?) -> Unit,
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
    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(refreshTick) {
        if (refreshTick != lastTick.value) {
            lastTick.value = refreshTick
            content.loadLatestComments()
        }
    }

    val visible = comments.orEmpty()
        .filter { (it.replyStatus != ReplyStatus.Unreplied) == done }
        .filter { accountId == null || it.accountId == accountId }
        .filter {
            val text = search?.trim().orEmpty()
            it.text.contains(text, ignoreCase = true) || it.author.contains(text, ignoreCase = true)
        }
    val key = if (done) "done" else "comments"
    val reload = { if (done) content.loadDoneComments() else content.refreshComments(force = true) }

    Column(modifier = Modifier.fillMaxSize()) {
        search?.let { SearchField(it, onSearch) { onSearch(null) } }
        InboxFilters(header, stringResource(Res.string.filter_needs_reply), done, { done = it }) { modifier ->
            AccountPicker(
                accounts = accounts,
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                includeAll = true,
                onSelect = { accountId = it?.id },
                modifier = modifier,
            )
        }
        PullToRefreshBox(isRefreshing = key in busy, onRefresh = { reload() }, modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                errors[key]?.let { error ->
                    item {
                        val updated = if (done) "" else "\n" + lastUpdatedText(updatedAt)
                        InlineActionNotice(
                            message = error.asText() + updated,
                            actionLabel = stringResource(Res.string.retry),
                            actionIcon = Icons.Filled.Refresh,
                            onAction = { reload() },
                        )
                    }
                }
                if (comments != null && visible.isEmpty() && key !in busy) {
                    item {
                        BigEmptyState(
                            Icons.Outlined.ChatBubbleOutline,
                            stringResource(if (done) Res.string.comments_empty_done else Res.string.caught_up),
                            if (done) null else stringResource(Res.string.caught_up_body),
                            modifier = Modifier.fillParentMaxHeight(0.93f),
                        ) {
                            if (!done) {
                                IconButton(onClick = { reload() }, modifier = Modifier.padding(top = 2.dp).size(40.dp)) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(Res.string.refresh))
                                }
                                TextButton(onClick = { done = true }) {
                                    Text(stringResource(Res.string.view_post_comments), color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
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
    library: LibraryStateHolder,
    commentId: String,
    onOpenUrl: (String) -> Unit,
) {
    val comments by content.comments.collectAsState()
    val canWrite by content.canWrite.collectAsState()
    val busy by content.busy.collectAsState()
    val errors by content.errors.collectAsState()
    var reply by rememberSaveable(commentId) { mutableStateOf("") }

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
            Text(readOnlyText(), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        val attached by library.attached.collectAsState()
        val files = attached[key].orEmpty()
        // Only Threads takes files in a reply.
        if (comment.platform == "threads") {
            AttachSection(library, key, !working, stringResource(Res.string.attach_media))
        }
        ActionButton(
            stringResource(Res.string.send_reply),
            !working && (reply.isNotBlank() || files.isNotEmpty()) && "attach:$key" !in busy + library.busy.value,
            {
                content.reply(commentId, reply, files.map { it.id }) {
                    reply = ""
                    library.clearAttachments(key)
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
