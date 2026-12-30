package us.qif.contentai.tebar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.Message
import us.qif.contentai.tebar.model.SavedReply
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ExtrasStateHolder

/** The "Messages" side of the Comments page. */
@Composable
internal fun ConversationList(
    extras: ExtrasStateHolder,
    accounts: List<Account>,
    onConversation: (String) -> Unit,
    refreshTick: Int,
    header: @Composable () -> Unit,
) {
    val conversations by extras.conversations.collectAsState()
    val busy by extras.busy.collectAsState()
    var done by rememberSaveable { mutableStateOf(false) }
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    val status = if (done) "done" else "open"
    val key = "dm:$status"
    LaunchedEffect(extras, done, refreshTick) { extras.loadConversations(status) }

    val visible = conversations
        .filter { it.open != done }
        .filter { accountId == null || it.accountId == accountId }

    ScreenList {
        item { header() }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!done, { done = false }, { Text(stringResource(Res.string.filter_open)) })
                FilterChip(done, { done = true }, { Text(stringResource(Res.string.filter_done)) })
            }
        }
        item {
            AccountPicker(
                accounts = accounts.filter { it.platform == "instagram" || it.platform == "facebook" },
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                includeAll = true,
                onSelect = { accountId = it?.id },
            )
        }
        item { ListStatus(extras, key) { extras.loadConversations(status) } }
        if (visible.isEmpty() && key !in busy) item { Text(stringResource(Res.string.messages_empty)) }
        items(visible, key = { it.id }) { conversation ->
            Card(modifier = Modifier.fillMaxWidth().clickable { onConversation(conversation.id) }) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Avatar(conversation.avatarUrl)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            conversation.contactName + if (conversation.unread > 0) " (${conversation.unread})" else "",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (conversation.unread > 0) FontWeight.Bold else null,
                        )
                        Text(conversation.preview, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                conversation.accountName,
                                conversation.lastMessageAt?.let { displayTime(it) },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item { LoadMore(extras, key) { extras.loadConversations(status, more = true) } }
    }
}

@Composable
internal fun ConversationScreen(extras: ExtrasStateHolder, canWrite: Boolean, conversationId: String) {
    val conversations by extras.conversations.collectAsState()
    val messages by remember(conversationId) { extras.messages(conversationId) }.collectAsState(emptyList())
    val savedReplies by extras.savedReplies.collectAsState()
    val busy by extras.busy.collectAsState()
    val errors by extras.errors.collectAsState()
    var text by rememberSaveable(conversationId) { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    var retrying by remember { mutableStateOf<Message?>(null) }
    val conversation = conversations.firstOrNull { it.id == conversationId }
    val listKey = "messages:$conversationId"
    val sendKey = "send:$conversationId"
    val sending = sendKey in busy

    LaunchedEffect(extras, conversationId) {
        extras.loadMessages(conversationId)
        extras.refreshSavedReplies()
    }
    LaunchedEffect(conversation?.unread, canWrite) {
        if (canWrite && (conversation?.unread ?: 0) > 0) extras.markRead(conversationId)
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        // Newest at the bottom: the list is laid out backwards.
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(messages.asReversed(), key = { it.id }) { message ->
                MessageBubble(message, canWrite && !sending) { retrying = message }
            }
            item { LoadMore(extras, listKey) { extras.loadMessages(conversationId, more = true) } }
            item { ListStatus(extras, listKey) { extras.loadMessages(conversationId) } }
        }
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val until = conversation?.replyUntil
            if (until != null && until <= Clock.System.now()) {
                Text(stringResource(Res.string.window_closed), style = MaterialTheme.typography.bodySmall)
            }
            errors[sendKey]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
            if (!canWrite) {
                Text(stringResource(Res.string.read_only))
                return@Column
            }
            OutlinedTextField(
                value = text,
                // The platforms limit a message to 1,000 bytes.
                onValueChange = { if (it.encodeToByteArray().size <= 1000) text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.message_hint)) },
                enabled = !sending,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    stringResource(Res.string.send_message),
                    !sending && text.isNotBlank(),
                    { extras.sendMessage(conversationId, text) { text = "" } },
                    Icons.AutoMirrored.Filled.Send,
                    loading = sending,
                )
                if (savedReplies.isNotEmpty()) {
                    TextButton(onClick = { choosing = true }) { Text(stringResource(Res.string.saved_replies)) }
                    DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                        savedReplies.forEach { saved ->
                            DropdownMenuItem(
                                text = { Text(saved.title) },
                                onClick = { text = saved.text; choosing = false },
                            )
                        }
                    }
                }
                if (conversation != null) {
                    IconTextButton(
                        stringResource(if (conversation.open) Res.string.mark_done else Res.string.reopen),
                        if (conversation.open) Icons.Filled.Check else Icons.Filled.Replay,
                        { extras.setConversationStatus(conversationId, if (conversation.open) "done" else "open") },
                        enabled = "dm:$conversationId" !in busy,
                    )
                }
                IconTextButton(stringResource(Res.string.refresh), Icons.Filled.Refresh, { extras.loadMessages(conversationId) })
            }
        }
    }

    retrying?.let { message ->
        ConfirmDialog(
            stringResource(Res.string.retry_message_title),
            stringResource(Res.string.retry_message_body),
            stringResource(Res.string.retry),
            { extras.retryMessage(conversationId, message.id) },
            { retrying = null },
        )
    }
}

@Composable
private fun MessageBubble(message: Message, canRetry: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(0.85f),
            colors = CardDefaults.cardColors(
                containerColor = if (message.outgoing) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ),
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                message.attachmentUrls.forEach {
                    AsyncImage(model = it, contentDescription = stringResource(Res.string.attachment), modifier = Modifier.size(160.dp))
                }
                // Written by other people: shown as plain text only.
                val body = when {
                    message.status == "deleted" -> stringResource(Res.string.message_deleted)
                    message.text.isNotBlank() -> message.text
                    message.attachmentUrls.isNotEmpty() -> ""
                    else -> "[${message.kind.replace('_', ' ')}]"
                }
                if (body.isNotEmpty()) Text(body)
                val meta = listOfNotNull(
                    message.sentAt?.let { displayTime(it) },
                    message.status.takeIf { message.outgoing },
                ).joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.labelSmall)
                if (message.canRetry && canRetry) {
                    TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
                }
            }
        }
    }
}

@Composable
internal fun SavedRepliesScreen(extras: ExtrasStateHolder, canWrite: Boolean) {
    val replies by extras.savedReplies.collectAsState()
    val busy by extras.busy.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedReply?>(null) }
    var deleting by remember { mutableStateOf<SavedReply?>(null) }
    LaunchedEffect(extras) { extras.refreshSavedReplies() }

    ScreenList {
        item { ListStatus(extras, "saved") { extras.refreshSavedReplies() } }
        if (canWrite) {
            item { ActionButton(stringResource(Res.string.add_saved_reply), true, { adding = true }, Icons.Filled.Add) }
        }
        if (replies.isEmpty() && "saved" !in busy) item { Text(stringResource(Res.string.saved_replies_empty)) }
        items(replies, key = { it.id }) { reply ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(reply.title, style = MaterialTheme.typography.titleSmall)
                    Text(reply.text)
                    if (canWrite) {
                        Row {
                            IconTextButton(stringResource(Res.string.edit), Icons.Filled.Edit, { editing = reply })
                            IconTextButton(stringResource(Res.string.delete), Icons.Filled.Delete, { deleting = reply })
                        }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        val current = editing
        var title by remember(current) { mutableStateOf(current?.title.orEmpty()) }
        var body by remember(current) { mutableStateOf(current?.text.orEmpty()) }
        val close = { adding = false; editing = null }
        FormDialog(
            stringResource(if (current == null) Res.string.add_saved_reply else Res.string.edit),
            title.isNotBlank() && body.isNotBlank() && "saved:save" !in busy,
            { extras.saveSavedReply(current?.id, title, body, close) },
            close,
        ) {
            Field(title, stringResource(Res.string.name), { title = it })
            Field(body, stringResource(Res.string.text), { body = it }, lines = 3)
        }
    }
    deleting?.let { reply ->
        ConfirmDialog(
            stringResource(Res.string.delete_saved_reply_title),
            reply.title,
            stringResource(Res.string.delete),
            { extras.deleteSavedReply(reply.id) },
            { deleting = null },
        )
    }
}
