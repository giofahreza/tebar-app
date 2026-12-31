package us.qif.contentai.tebar.state

import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import us.qif.contentai.tebar.data.BoardDto
import us.qif.contentai.tebar.data.TebarRepository
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.ComposeDraft
import us.qif.contentai.tebar.model.DraftMedia
import us.qif.contentai.tebar.model.DraftProblem
import us.qif.contentai.tebar.model.Idea
import us.qif.contentai.tebar.model.MediaItem
import us.qif.contentai.tebar.model.MusicTrack
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.model.Quota
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.needsTiktokPrivacy
import us.qif.contentai.tebar.model.problems

data class TiktokSettings(val privacyOptions: List<String>, val publicOnly: Boolean)

data class ComposeUiState(
    val loaded: Boolean = false,
    val draft: ComposeDraft = ComposeDraft(),
    /** Shown only after the first send attempt. */
    val problems: List<DraftProblem> = emptyList(),
    val boards: Map<String, List<BoardDto>> = emptyMap(),
    val tiktok: Map<String, TiktokSettings> = emptyMap(),
    val quotas: Map<String, Quota> = emptyMap(),
    /** TikTok tracks found per account. */
    val music: Map<String, List<MusicTrack>> = emptyMap(),
)

/** The one unsent post. Every edit is saved so it survives the app being closed. */
class ComposeStateHolder(
    private val repository: TebarRepository,
    private val runner: ActionRunner,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(ComposeUiState())
    val state: StateFlow<ComposeUiState> = mutableState.asStateFlow()

    val busy get() = runner.busy
    val errors get() = runner.errors

    private var saving: kotlinx.coroutines.Job? = null

    init {
        scope.launch {
            val saved = repository.loadDraft()
            mutableState.update { it.copy(loaded = true, draft = saved ?: it.draft) }
        }
    }

    private val sending get() = "send" in runner.busy.value

    fun edit(change: (ComposeDraft) -> ComposeDraft) {
        if (sending) return
        mutableState.update { it.copy(draft = change(it.draft), problems = emptyList()) }
        persist()
    }

    private fun persist() {
        val previous = saving
        saving = scope.launch {
            previous?.join()
            repository.saveDraft(mutableState.value.draft)
        }
    }

    /** Adds a file by its web address; [url] comes from [us.qif.contentai.tebar.model.mediaDownloadUrl]. */
    fun addFromLink(url: String, onAdded: () -> Unit) = runner.run("link") {
        val (id, mimeType) = repository.importMedia(url)
        addUploaded(id, if (mimeType.startsWith("video/")) "Linked video" else "Linked photo", mimeType)
        onAdded()
    }

    fun toggleAccount(account: Account) = edit { draft ->
        if (draft.targets.any { it.accountId == account.id }) {
            draft.copy(targets = draft.targets.filterNot { it.accountId == account.id })
        } else {
            draft.copy(targets = draft.targets + TargetDraft(account.id, account.platform))
        }
    }

    fun editTarget(accountId: String, change: (TargetDraft) -> TargetDraft) = edit { draft ->
        draft.copy(targets = draft.targets.map { if (it.accountId == accountId) change(it) else it })
    }

    fun addMedia(items: List<PickedMedia>) = edit { draft ->
        draft.copy(media = draft.media + items.map { DraftMedia(it.path, it.name, it.mimeType, it.size) })
    }

    /** Media already on Tebar is not uploaded again. */
    fun addUploaded(mediaId: String, name: String, mimeType: String) = edit { draft ->
        if (draft.media.any { it.mediaId == mediaId }) {
            draft
        } else {
            draft.copy(media = draft.media + DraftMedia("library:$mediaId", name, mimeType, 0, mediaId))
        }
    }

    fun addFromLibrary(item: MediaItem) {
        addUploaded(item.id, item.name, item.mimeType)
        runner.notify(MessageKey.AddedToPost)
    }

    /** Replaces the unsent post with one written from an idea. */
    fun startFromIdea(idea: Idea) {
        if (sending) return
        edit { ComposeDraft(content = idea.text, ideaId = idea.id) }
        idea.media.filterNot { it.removed }.forEachIndexed { index, media ->
            addUploaded(media.id, "idea-${index + 1}", if (media.isVideo) "video/mp4" else "image/jpeg")
        }
    }

    fun removeMedia(path: String) = edit { draft -> draft.copy(media = draft.media.filterNot { it.path == path }) }

    fun loadPlatformOptions(target: TargetDraft) {
        val id = target.accountId
        // Only a hint, so a failure to read it stays quiet.
        if (id !in state.value.quotas) {
            runner.run("quota:$id", notify = false) {
                val quota = repository.publishingQuota(id) ?: return@run
                mutableState.update { it.copy(quotas = it.quotas + (id to quota)) }
            }
        }
        when (target.platform) {
            "pinterest" -> if (id !in state.value.boards) {
                runner.run("options:$id") {
                    val boards = repository.pinterestBoards(id)
                    mutableState.update { it.copy(boards = it.boards + (id to boards)) }
                }
            }
            "tiktok" -> if (id !in state.value.tiktok) {
                runner.run("options:$id") {
                    val settings = parseTiktok(repository.tiktokCreatorInfo(id))
                    mutableState.update { it.copy(tiktok = it.tiktok + (id to settings)) }
                }
            }
        }
    }

    fun searchMusic(accountId: String, query: String) = runner.run("music:$accountId", notify = false) {
        val tracks = repository.tiktokMusic(accountId, query.trim())
        mutableState.update { it.copy(music = it.music + (accountId to tracks)) }
    }

    fun discard() {
        if (sending) return
        mutableState.update { ComposeUiState(loaded = true) }
        val previous = saving
        saving = scope.launch {
            previous?.join()
            repository.discardDraft()
        }
    }

    fun send(onSent: () -> Unit) {
        val draft = state.value.draft
        val problems = draft.problems(Clock.System.now()).toMutableList()
        if (draft.targets.any { it.platform == "tiktok" && it.tiktokPrivacy.isBlank() && it.extras["post_mode"] != "draft" && draft.needsTiktokPrivacy(state.value.tiktok[it.accountId]?.publicOnly == true) }) {
            problems += DraftProblem.TiktokPrivacy
        }
        mutableState.update { it.copy(problems = problems) }
        if (problems.isNotEmpty()) return
        runner.run("send", MessageKey.PostSent) {
            saving?.join()
            try {
                repository.send(draft)
            } catch (error: Exception) {
                // Keep the uploaded media ids and idempotency key for the next try.
                repository.loadDraft()?.let { saved -> mutableState.update { it.copy(draft = saved) } }
                throw error
            }
            mutableState.update { ComposeUiState(loaded = true) }
            onSent()
        }
    }
}

internal fun parseTiktok(info: JsonObject): TiktokSettings {
    val root = info["data"] as? JsonObject ?: info
    return TiktokSettings(
        privacyOptions = (root["privacy_level_options"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content }
            .orEmpty(),
        publicOnly = (root["video_public_only"] as? JsonPrimitive)?.booleanOrNull == true,
    )
}
