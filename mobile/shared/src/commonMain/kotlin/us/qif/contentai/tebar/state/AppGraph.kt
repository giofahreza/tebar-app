package us.qif.contentai.tebar.state

import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.BackgroundScheduler
import us.qif.contentai.tebar.data.GrowthRepository
import us.qif.contentai.tebar.data.InboxRepository
import us.qif.contentai.tebar.data.ItemCache
import us.qif.contentai.tebar.data.LibraryRepository
import us.qif.contentai.tebar.data.SyncGate
import us.qif.contentai.tebar.data.LocalStore
import us.qif.contentai.tebar.data.MediaFiles
import us.qif.contentai.tebar.data.SecureCredentialStore
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.data.TebarRepository

data class SessionState(
    val restoring: Boolean = true,
    val connecting: Boolean = false,
    val error: UiMessage? = null,
)

/** Everything that exists only while signed in. */
class SignedIn internal constructor(
    val repository: TebarRepository,
    val scope: CoroutineScope,
    onUnauthorized: () -> Unit,
    internal val api: TebarApi,
    store: LocalStore,
    gate: SyncGate,
    scheduler: BackgroundScheduler,
    /** True right after a key was entered, as opposed to a stored one. */
    val justConnected: Boolean,
) {
    val runner = ActionRunner(scope, onUnauthorized)
    val content = ContentStateHolder(repository, runner, scope)
    val compose = ComposeStateHolder(repository, runner, scope)
    private val cache = ItemCache(store)
    val library = LibraryStateHolder(LibraryRepository(api, cache, gate), runner, scope)
    val inbox = InboxStateHolder(InboxRepository(api, cache, gate), repository, runner, scope)
    val growth = GrowthStateHolder(GrowthRepository(api, cache, gate), runner, scope)
    val notifications = NotificationSetting(store, scheduler, scope)

    internal fun close() {
        scope.cancel()
        api.close()
    }
}

/** Lives as long as the process, so state survives rotation. */
class AppGraph(
    private val scope: CoroutineScope,
    private val credentials: SecureCredentialStore,
    private val store: LocalStore,
    private val files: MediaFiles,
    private val baseUrl: String,
    private val engine: () -> HttpClientEngine,
    private val scheduler: BackgroundScheduler = BackgroundScheduler.None,
) {
    private val mutableSession = MutableStateFlow(SessionState())
    val session: StateFlow<SessionState> = mutableSession.asStateFlow()

    private val mutableSignedIn = MutableStateFlow<SignedIn?>(null)
    val signedIn: StateFlow<SignedIn?> = mutableSignedIn.asStateFlow()

    private var wiping: Job? = null

    init {
        scope.launch {
            val key = credentials.read()
            if (key != null) {
                // Opens from cache without waiting for the network.
                val active = open(key, justConnected = false)
                active.repository.purgeExpired()
                mutableSignedIn.value = active
                active.runner.run("session", notify = false) { active.repository.refreshSession() }
            }
            mutableSession.update { it.copy(restoring = false) }
        }
    }

    private fun open(key: String, justConnected: Boolean): SignedIn {
        val childScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        val api = TebarApi(key, baseUrl, engine())
        val gate = SyncGate(store)
        val repository = TebarRepository(api, store, files, childScope, gate = gate)
        return SignedIn(repository, childScope, ::requireKey, api, store, gate, scheduler, justConnected)
    }

    fun connect(apiKey: String) {
        val key = apiKey.trim()
        if (key.isEmpty() || mutableSession.value.connecting) return
        mutableSession.update { it.copy(connecting = true, error = null) }
        scope.launch {
            wiping?.join()
            val candidate = open(key, justConnected = true)
            try {
                candidate.repository.startSession(candidate.api.me())
                if (!credentials.write(key)) {
                    candidate.close()
                    mutableSession.update { it.copy(connecting = false, error = UiMessage.Localized(MessageKey.CredentialsStoreFailed)) }
                    return@launch
                }
                mutableSignedIn.value = candidate
                candidate.content.refreshAccounts()
                candidate.notifications.restore()
                mutableSession.update { it.copy(connecting = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                candidate.close()
                mutableSession.update { it.copy(connecting = false, error = error.toUiMessage()) }
            }
        }
    }

    /** The key stopped working: ask again but keep the cache for when the same user returns. */
    private fun requireKey() {
        val active = mutableSignedIn.value ?: return
        mutableSignedIn.value = null
        credentials.clear()
        scheduler.setEnabled(false)
        mutableSession.update { it.copy(error = UiMessage.Localized(MessageKey.KeyInvalid)) }
        active.close()
    }

    fun signOut() {
        val active = mutableSignedIn.value ?: return
        mutableSignedIn.value = null
        mutableSession.update { it.copy(error = null) }
        credentials.clear()
        scheduler.setEnabled(false)
        wiping = scope.launch {
            // Stop in-flight refreshes first so none of them writes into the wiped cache.
            active.scope.coroutineContext[Job]?.let {
                it.cancel()
                it.join()
            }
            active.repository.wipe()
            active.api.close()
        }
    }
}
