package us.qif.contentai.tebar.state

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import us.qif.contentai.tebar.data.InboxRepository
import us.qif.contentai.tebar.data.TebarRepository

class InboxStateHolder(
    private val repository: InboxRepository,
    private val session: TebarRepository,
    private val runner: ActionRunner,
    scope: CoroutineScope,
) {
    val conversations = repository.conversations.asState(scope, emptyList())
    val savedReplies = repository.savedReplies.asState(scope, emptyList())
    val updatedAt = repository.conversationsUpdatedAt.asState(scope, null)
    val cursors = Cursors()
    val busy get() = runner.busy
    val errors get() = runner.errors

    fun messages(conversationId: String) = repository.messages(conversationId)

    fun listKey(done: Boolean) = if (done) "dm:done" else "dm:open"

    fun refresh(done: Boolean, force: Boolean = false) = runner.run(listKey(done), notify = force) {
        session.refreshAccounts(false, 5.minutes)
        val next = repository.refreshConversations(done, force, if (force) Duration.ZERO else 2.minutes)
        if (next != null) cursors.remember(listKey(done), next)
    }

    fun loadMore(done: Boolean) {
        val cursor = cursors[listKey(done)] ?: return
        runner.run(listKey(done)) { cursors.remember(listKey(done), repository.conversationsPage(done, cursor)) }
    }

    fun open(conversationId: String) = runner.run("dm:$conversationId:load", notify = false) {
        repository.recheckConversation(conversationId)
        cursors.remember("dm:$conversationId", repository.messagesPage(conversationId, null))
        val unread = repository.conversations.first().firstOrNull { it.id == conversationId }?.unreadCount ?: 0
        if (unread > 0 && session.canWrite.first()) repository.markRead(conversationId)
    }

    fun loadOlder(conversationId: String) {
        val key = "dm:$conversationId"
        val cursor = cursors[key] ?: return
        runner.run("$key:load") { cursors.remember(key, repository.messagesPage(conversationId, cursor)) }
    }

    fun send(conversationId: String, text: String, mediaIds: List<String>, onSent: () -> Unit) =
        runner.run("dm:$conversationId") {
            repository.send(conversationId, text.trim(), mediaIds)
            onSent()
        }

    fun retry(conversationId: String, messageId: String) =
        runner.run("dm:$conversationId") { repository.retry(conversationId, messageId) }

    fun setDone(conversationId: String, done: Boolean) =
        runner.run("dm:$conversationId", MessageKey.ActionSaved) { repository.setDone(conversationId, done) }

    fun refreshSavedReplies(force: Boolean = false) = runner.run("saved_replies", notify = force) {
        repository.refreshSavedReplies(force, if (force) Duration.ZERO else 5.minutes)
    }

    fun saveReply(id: String?, title: String, text: String, onDone: () -> Unit) =
        runner.run("saved_replies", MessageKey.Saved) {
            repository.saveReply(id, title.trim(), text.trim())
            onDone()
        }

    fun deleteReply(id: String) = runner.run("saved_replies", MessageKey.Deleted) { repository.deleteReply(id) }
}
