package us.qif.contentai.tebar.state

import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import us.qif.contentai.tebar.data.TebarRepository
import us.qif.contentai.tebar.model.OutgoingFile
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.data.LibraryRepository
import us.qif.contentai.tebar.model.Idea

class LibraryStateHolder(
    private val repository: LibraryRepository,
    private val runner: ActionRunner,
    private val scope: CoroutineScope,
    private val session: TebarRepository,
) {
    private val chosen = MutableStateFlow(emptyMap<String, List<OutgoingFile>>())
    /** Files waiting to go with a reply or message, by the place they were attached. */
    val attached: StateFlow<Map<String, List<OutgoingFile>>> = chosen.asStateFlow()

    fun toggleAttachment(slot: String, attachment: OutgoingFile) = chosen.update { all ->
        val current = all[slot].orEmpty()
        val next = if (current.any { it.id == attachment.id }) {
            current.filterNot { it.id == attachment.id }
        } else {
            current + attachment
        }
        all + (slot to next)
    }

    fun clearAttachments(slot: String) = chosen.update { it - slot }

    /** For places named by position, which mean something else in the next form. */
    fun clearAttachmentsStarting(prefix: String) = chosen.update { all -> all.filterKeys { !it.startsWith(prefix) } }

    fun reportSkipped(count: Int) = runner.notify(MessageKey.FilesSkipped, count.toString())

    fun deletePicked(paths: List<String>) {
        scope.launch { paths.forEach { session.deletePicked(it) } }
    }

    fun attachPicked(slot: String, items: List<PickedMedia>) = runner.run("attach:$slot") {
        items.forEach { toggleAttachment(slot, session.uploadAttachment(it)) }
    }

    val media = repository.media.asState(scope, emptyList())
    val usage = repository.usage.asState(scope, null)
    val board = repository.board.asState(scope, null)
    val mediaUpdatedAt = repository.mediaUpdatedAt.asState(scope, null)
    val boardUpdatedAt = repository.boardUpdatedAt.asState(scope, null)
    val cursors = Cursors()
    val busy get() = runner.busy
    val errors get() = runner.errors

    fun loadMedia(more: Boolean = false) {
        val cursor = if (more) cursors["media"] ?: return else null
        runner.run("media", notify = more) { cursors.remember("media", repository.mediaPage(cursor)) }
    }

    fun deleteMedia(id: String) = runner.run("media:$id", MessageKey.Deleted) { repository.deleteMedia(id) }

    fun refreshBoard(force: Boolean = false) = runner.run("ideas", notify = force) { repository.refreshBoard(force) }

    private fun change(onDone: () -> Unit = {}, success: MessageKey = MessageKey.Saved, block: suspend () -> Unit) =
        runner.run("ideas", success) {
            block()
            onDone()
        }

    /** Reads the whole idea, because the board may hold only its beginning. */
    fun whenComplete(idea: Idea, use: (Idea) -> Unit) {
        if (!idea.truncated) {
            use(idea)
        } else {
            runner.run("ideas") { use(repository.idea(idea.id)) }
        }
    }

    fun createIdea(text: String, columnId: String, onDone: () -> Unit) =
        change(onDone) { repository.createIdea(text, columnId) }

    fun updateIdea(id: String, text: String, onDone: () -> Unit) = change(onDone) { repository.updateIdea(id, text) }

    fun moveIdea(id: String, columnId: String? = null, beforeId: String? = null, afterId: String? = null) =
        change { repository.moveIdea(id, columnId, beforeId, afterId) }

    fun deleteIdea(id: String) = change(success = MessageKey.Deleted) { repository.deleteIdea(id) }

    fun createColumn(name: String) = change { repository.createColumn(name.trim()) }

    fun renameColumn(id: String, name: String) = change { repository.renameColumn(id, name.trim()) }

    fun deleteColumn(id: String, moveTo: String?) =
        change(success = MessageKey.Deleted) { repository.deleteColumn(id, moveTo) }
}
