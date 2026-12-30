package us.qif.contentai.tebar.state

import kotlinx.coroutines.CoroutineScope
import us.qif.contentai.tebar.data.LibraryRepository
import us.qif.contentai.tebar.model.Idea

class LibraryStateHolder(
    private val repository: LibraryRepository,
    private val runner: ActionRunner,
    scope: CoroutineScope,
) {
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
