package us.qif.contentai.tebar.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.TimeZone
import us.qif.contentai.tebar.data.ExtrasRepository
import us.qif.contentai.tebar.data.ReplyQueuedException
import us.qif.contentai.tebar.model.Idea
import us.qif.contentai.tebar.model.NewAutomation
import us.qif.contentai.tebar.model.PickedMedia

/** State and actions for everything after version 1. Keys in [busy] and [errors] name the list or item. */
class ExtrasStateHolder(
    private val repository: ExtrasRepository,
    private val runner: ActionRunner,
    private val scope: CoroutineScope,
) {
    private fun <T> Flow<T>.asState(initial: T): StateFlow<T> = stateIn(scope, SharingStarted.WhileSubscribed(5_000), initial)

    val media = repository.media.asState(emptyList())
    val mediaUsage = repository.mediaUsage.asState(null)
    val board = repository.board.asState(emptyList())
    val conversations = repository.conversations.asState(emptyList())
    val savedReplies = repository.savedReplies.asState(emptyList())
    val automations = repository.automations.asState(emptyList())
    val links = repository.links.asState(emptyList())
    val insights = repository.insights.asState(null)

    fun messages(conversationId: String) = repository.messages(conversationId)
    fun runs(automationId: String) = repository.runs(automationId)
    fun linkStats(id: String) = repository.linkStats(id)

    val busy get() = runner.busy
    val errors get() = runner.errors

    private val nextPages = MutableStateFlow(emptyMap<String, String>())
    val cursors: StateFlow<Map<String, String>> = nextPages.asStateFlow()

    /** Loads the first page, or with [more] the next one; [key] names both the list and the work. */
    private fun page(key: String, more: Boolean, load: suspend (cursor: String?) -> String?) {
        val cursor = if (more) nextPages.value[key] ?: return else null
        runner.run(key, notify = more) {
            val next = load(cursor)
            nextPages.update { if (next == null) it - key else it + (key to next) }
        }
    }

    private fun act(key: String, success: MessageKey? = MessageKey.ActionSaved, onDone: () -> Unit = {}, block: suspend () -> Unit) =
        runner.run(key, success) {
            block()
            onDone()
        }

    fun loadMedia(more: Boolean = false) = page("media", more, repository::mediaPage)

    fun upload(items: List<PickedMedia>) {
        if (items.isEmpty()) return
        act("media:upload", MessageKey.Uploaded) { repository.uploadToLibrary(items) }
    }

    fun setAltText(id: String, text: String) = act("media:$id") { repository.setAltText(id, text) }
    fun deleteMedia(id: String) = act("media:$id", MessageKey.Deleted) { repository.deleteMedia(id) }

    fun refreshBoard() = runner.run("ideas", notify = false) { repository.refreshBoard() }

    fun openIdea(id: String, onLoaded: (Idea) -> Unit) =
        act("idea:$id", success = null) { onLoaded(repository.fullIdea(id)) }

    fun saveIdea(id: String?, text: String, columnId: String, onDone: () -> Unit) =
        act("idea:save", onDone = onDone) { repository.saveIdea(id, text, columnId) }

    fun moveIdea(id: String, columnId: String) = act("idea:$id") { repository.moveIdea(id, columnId) }
    fun deleteIdea(id: String) = act("idea:$id", MessageKey.Deleted) { repository.deleteIdea(id) }
    fun saveColumn(id: String?, name: String, onDone: () -> Unit) =
        act("column:save", onDone = onDone) { repository.saveColumn(id, name) }
    fun deleteColumn(id: String, moveTo: String?) =
        act("column:$id", MessageKey.Deleted) { repository.deleteColumn(id, moveTo) }

    fun loadConversations(status: String, more: Boolean = false) =
        page("dm:$status", more) { repository.conversationsPage(status, it) }

    fun loadMessages(conversationId: String, more: Boolean = false) =
        page("messages:$conversationId", more) { repository.messagesPage(conversationId, it) }

    fun markRead(conversationId: String) = runner.run("read:$conversationId", notify = false) {
        repository.markRead(conversationId)
    }

    fun setConversationStatus(conversationId: String, status: String) =
        act("dm:$conversationId") { repository.setConversationStatus(conversationId, status) }

    fun sendMessage(conversationId: String, text: String, onSent: () -> Unit) =
        act("send:$conversationId", MessageKey.MessageSent, onSent) { repository.sendMessage(conversationId, text.trim()) }

    fun retryMessage(conversationId: String, messageId: String) =
        act("send:$conversationId") { repository.retryMessage(conversationId, messageId) }

    fun refreshSavedReplies() = runner.run("saved", notify = false) { repository.refreshSavedReplies() }
    fun saveSavedReply(id: String?, title: String, text: String, onDone: () -> Unit) =
        act("saved:save", onDone = onDone) { repository.saveSavedReply(id, title.trim(), text.trim()) }
    fun deleteSavedReply(id: String) = act("saved:$id", MessageKey.Deleted) { repository.deleteSavedReply(id) }

    fun refreshAutomations() = runner.run("automations", notify = false) { repository.refreshAutomations() }
    fun createAutomation(new: NewAutomation, onDone: () -> Unit) =
        act("automation:save", onDone = onDone) { repository.createAutomation(new) }
    fun editAutomation(id: String, name: String, message: String, publicReplies: List<String>, onDone: () -> Unit) =
        act("automation:save", onDone = onDone) { repository.editAutomation(id, name, message, publicReplies) }
    fun setAutomationEnabled(id: String, enabled: Boolean) =
        act("automation:$id") { repository.setAutomationEnabled(id, enabled) }
    fun deleteAutomation(id: String) = act("automation:$id", MessageKey.Deleted) { repository.deleteAutomation(id) }
    fun loadRuns(automationId: String, more: Boolean = false) =
        page("runs:$automationId", more) { repository.runsPage(automationId, it) }

    fun loadLinks(more: Boolean = false) = page("links", more, repository::linksPage)
    fun createLink(url: String, title: String, alias: String, onDone: () -> Unit) =
        act("link:save", onDone = onDone) { repository.createLink(url.trim(), title, alias) }
    fun setLinkEnabled(id: String, enabled: Boolean) = act("link:$id") { repository.setLinkEnabled(id, enabled) }
    fun deleteLink(id: String) = act("link:$id", MessageKey.Deleted) { repository.deleteLink(id) }
    fun refreshLinkStats(id: String) = runner.run("linkstats:$id", notify = false) { repository.refreshLinkStats(id) }

    private val timeZone get() = TimeZone.currentSystemDefault().id

    fun refreshInsights() = runner.run("insights", notify = false) { repository.refreshInsights(timeZone) }
    fun syncInsights() = runner.run("insights") { repository.syncInsights(timeZone) }

    fun replyWithMedia(commentId: String, text: String, items: List<PickedMedia>, onSent: () -> Unit) =
        act("comment:$commentId", MessageKey.ReplySent, onSent) {
            try {
                repository.replyWithMedia(commentId, text.trim(), items)
            } catch (error: ReplyQueuedException) {
                // Tebar has it, so the box is cleared to discourage sending twice.
                onSent()
                throw error
            }
        }
}
