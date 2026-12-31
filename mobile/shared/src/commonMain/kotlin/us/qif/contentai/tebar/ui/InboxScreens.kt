package us.qif.contentai.tebar.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.resources.*

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.style.TextOverflow
import kotlin.time.Clock
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.Conversation
import us.qif.contentai.tebar.model.MESSAGE_LIMIT_BYTES
import us.qif.contentai.tebar.model.Message
import us.qif.contentai.tebar.model.SavedReply
import us.qif.contentai.tebar.state.InboxStateHolder
import us.qif.contentai.tebar.state.LibraryStateHolder

/** The "Messages" side of the Comments page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessagesList(
    inbox: InboxStateHolder,
    accounts: List<Account>,
    refreshTick: Int,
    header: @Composable () -> Unit,
    onOpen: (String) -> Unit,
) {
    val conversations by inbox.conversations.collectAsState()
    val busy by inbox.busy.collectAsState()
    val errors by inbox.errors.collectAsState()
    val cursors by inbox.cursors.all.collectAsState()
    val updatedAt by inbox.updatedAt.collectAsState()
    var done by rememberSaveable { mutableStateOf(false) }
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }

    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(inbox, done, refreshTick) {
        val forced = refreshTick != lastTick.value
        lastTick.value = refreshTick
        inbox.refresh(done, forced)
    }

    val key = inbox.listKey(done)
    val visible = conversations.filter { it.done == done && (accountId == null || it.accountId == accountId) }

    Column(modifier = Modifier.fillMaxSize()) {
        InboxFilters(header, stringResource(Res.string.filter_open), done, { done = it }) { modifier ->
            AccountPicker(
                accounts = accounts,
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                onSelect = { accountId = it?.id },
                modifier = modifier,
            )
        }
        PullToRefreshBox(
            isRefreshing = key in busy,
            onRefresh = { inbox.refresh(done, true) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            ScreenList(key in busy, errors[key], { inbox.refresh(done, true) }, updatedAt, showUpdated = !done && errors[key] != null) {
                if (visible.isEmpty() && key !in busy) {
                    item {
                        BigEmptyState(
                            Icons.Filled.Forum,
                            stringResource(Res.string.messages_empty),
                            modifier = Modifier.fillParentMaxHeight(0.9f),
                        )
                    }
                }
                items(visible.size, key = { visible[it].id }) { index ->
                    ConversationCard(visible[index]) { onOpen(visible[index].id) }
                }
                if (key in cursors) item { LoadMoreButton(key !in busy) { inbox.loadMore(done) } }
            }
        }
    }
}

@Composable
private fun ConversationCard(conversation: Conversation, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(conversation.avatarUrl)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    if (conversation.unreadCount > 0) {
                        "${conversation.contactName} (${conversation.unreadCount})"
                    } else {
                        conversation.contactName
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (conversation.unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                conversation.preview?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                Hint("${conversation.accountName} · ${conversation.platform} · ${displayTime(conversation.lastMessageAt)}")
            }
        }
    }
}

@Composable
internal fun ConversationScreen(
    inbox: InboxStateHolder,
    conversationId: String,
    canWrite: Boolean,
    library: LibraryStateHolder,
    onOpenUrl: (String) -> Unit,
) {
    val conversations by inbox.conversations.collectAsState()
    val messages by remember(conversationId) { inbox.messages(conversationId) }.collectAsState(emptyList())
    val saved by inbox.savedReplies.collectAsState()
    val busy by inbox.busy.collectAsState()
    val errors by inbox.errors.collectAsState()
    val cursors by inbox.cursors.all.collectAsState()
    var text by rememberSaveable(conversationId) { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var unsure by remember { mutableStateOf<String?>(null) }
    val attached by library.attached.collectAsState()
    val libraryBusy by library.busy.collectAsState()

    LaunchedEffect(inbox, conversationId) {
        inbox.open(conversationId)
        inbox.refreshSavedReplies()
    }

    val conversation = conversations.firstOrNull { it.id == conversationId }
    val key = "dm:$conversationId"
    val sending = key in busy
    val closed = conversation?.replyUntil?.let { it < Clock.System.now() } == true
    val tooLong = text.encodeToByteArray().size > MESSAGE_LIMIT_BYTES

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        if ("$key:load" in busy || sending) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        // Newest first, anchored to the bottom like a chat.
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(messages, key = { it.id }) { message ->
                val retry: (() -> Unit)? = if (!canWrite || !message.outgoing || sending) {
                    null
                } else {
                    when (message.status) {
                        "failed" -> ({ inbox.retry(conversationId, message.id) })
                        // It may have gone out, so ask first.
                        "unknown" -> ({ unsure = message.id })
                        else -> null
                    }
                }
                MessageBubble(message, onOpenUrl, retry)
            }
            if (key in cursors) item { LoadMoreButton("$key:load" !in busy) { inbox.loadOlder(conversationId) } }
        }
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (errors[key] ?: errors["$key:load"])?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
            conversation?.replyUntil?.let {
                Hint(stringResource(if (closed) Res.string.reply_window_closed else Res.string.reply_window_until, displayTime(it)))
            }
            if (!canWrite) {
                Hint(readOnlyText())
                return@Column
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(Res.string.message_hint)) },
                isError = tooLong,
                enabled = !sending,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            if (tooLong) Text(stringResource(Res.string.message_too_long), color = MaterialTheme.colorScheme.error)
            val files = attached[key].orEmpty()
            val uploading = "attach:$key" in libraryBusy
            AttachSection(library, key, !sending && !closed, stringResource(Res.string.attach_media))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    stringResource(Res.string.send_reply),
                    !sending && !closed && !tooLong && !uploading && (text.isNotBlank() || files.isNotEmpty()),
                    {
                        inbox.send(conversationId, text, files.map { it.id }) {
                            text = ""
                            library.clearAttachments(key)
                        }
                    },
                    Icons.AutoMirrored.Filled.Send,
                    loading = sending,
                )
                if (saved.isNotEmpty()) {
                    androidx.compose.foundation.layout.Box {
                        ActionButton(stringResource(Res.string.saved_replies), !sending, { menu = true }, Icons.Filled.Add, outlined = true)
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            saved.forEach { reply ->
                                DropdownMenuItem(
                                    text = { Text(reply.title) },
                                    onClick = {
                                        menu = false
                                        text = if (text.isBlank()) reply.text else "$text\n${reply.text}"
                                    },
                                )
                            }
                        }
                    }
                }
                conversation?.let {
                    ActionButton(
                        stringResource(if (it.done) Res.string.reopen else Res.string.mark_done),
                        !sending,
                        { inbox.setDone(conversationId, !it.done) },
                        if (it.done) Icons.Filled.Replay else Icons.Filled.Check,
                        outlined = true,
                    )
                }
            }
        }
    }
    unsure?.let { id ->
        ConfirmDialog(
            title = stringResource(Res.string.message_retry_title),
            body = stringResource(Res.string.message_retry_body),
            confirm = stringResource(Res.string.retry),
            onConfirm = { inbox.retry(conversationId, id) },
            onDismiss = { unsure = null },
        )
    }
}

@Composable
private fun MessageBubble(message: Message, onOpenUrl: (String) -> Unit, onRetry: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(0.85f),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = if (message.outgoing) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ),
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Written by other people: shown as plain text only.
                message.text?.let { Text(it) }
                message.attachments.forEach { attachment ->
                    val url = attachment.url?.takeIf { it.startsWith("https://") }
                    if (url == null) {
                        Hint(stringResource(Res.string.attachment, readable(attachment.type)))
                    } else {
                        androidx.compose.material3.TextButton(onClick = { onOpenUrl(url) }) {
                            Text(stringResource(Res.string.attachment, readable(attachment.type)))
                        }
                    }
                }
                val status = if (message.outgoing && message.status != "sent") " · ${readable(message.status)}" else ""
                Hint(displayTime(message.sentAt) + status)
                onRetry?.let { IconTextButton(stringResource(Res.string.retry), Icons.Filled.Replay, it) }
            }
        }
    }
}

@Composable
internal fun SavedRepliesScreen(inbox: InboxStateHolder, canWrite: Boolean, refreshTick: Int) {
    val replies by inbox.savedReplies.collectAsState()
    val busy by inbox.busy.collectAsState()
    val errors by inbox.errors.collectAsState()
    var form by remember { mutableStateOf<SavedReply?>(null) }
    var deleting by remember { mutableStateOf<SavedReply?>(null) }

    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(inbox, refreshTick) {
        val forced = refreshTick != lastTick.value
        lastTick.value = refreshTick
        inbox.refreshSavedReplies(forced)
    }
    val working = "saved_replies" in busy

    ScreenList(working, errors["saved_replies"], { inbox.refreshSavedReplies(true) }) {
        if (canWrite) {
            item {
                ActionButton(stringResource(Res.string.saved_reply_new), !working, { form = SavedReply("", "", "") }, Icons.Filled.Add)
            }
        }
        if (replies.isEmpty() && !working) item { Hint(stringResource(Res.string.saved_replies_empty)) }
        items(replies.size, key = { replies[it].id }) { index ->
            val reply = replies[index]
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(reply.title, style = MaterialTheme.typography.titleSmall)
                    Text(reply.text)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canWrite) IconTextButton(stringResource(Res.string.edit), Icons.Filled.Edit, { form = reply })
                        if (LocalCanDelete.current) {
                            IconTextButton(stringResource(Res.string.delete), Icons.Filled.Delete, { deleting = reply })
                        }
                    }
                }
            }
        }
    }

    form?.let { reply ->
        FormDialog(
            title = stringResource(if (reply.id.isEmpty()) Res.string.saved_reply_new else Res.string.edit),
            fields = listOf(
                Field(stringResource(Res.string.title), reply.title, maxLength = 100),
                Field(stringResource(Res.string.text), reply.text, lines = 3),
            ),
            saving = working,
            onSave = { inbox.saveReply(reply.id.ifEmpty { null }, it[0], it[1]) { form = null } },
            onDismiss = { form = null },
            error = errors["saved_replies"]?.asText(),
        )
    }
    deleting?.let { reply ->
        ConfirmDialog(
            title = stringResource(Res.string.saved_reply_delete),
            body = reply.title,
            confirm = stringResource(Res.string.delete),
            onConfirm = { inbox.deleteReply(reply.id) },
            onDismiss = { deleting = null },
        )
    }
}
