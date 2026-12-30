package us.qif.contentai.tebar.state

import io.ktor.client.HttpClient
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
import us.qif.contentai.tebar.data.ExtrasRepository
import us.qif.contentai.tebar.data.LocalStore
import us.qif.contentai.tebar.data.MediaFiles
import us.qif.contentai.tebar.data.OAuthClient
import us.qif.contentai.tebar.data.OAuthException
import us.qif.contentai.tebar.data.PendingSignIn
import us.qif.contentai.tebar.data.Redirect
import us.qif.contentai.tebar.data.isSignInCredential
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
    extrasRepository: ExtrasRepository,
) {
    val runner = ActionRunner(scope, onUnauthorized)
    val content = ContentStateHolder(repository, runner, scope)
    val compose = ComposeStateHolder(repository, runner, scope)
    val extras = ExtrasStateHolder(extrasRepository, runner, scope)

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
) {
    private val mutableSession = MutableStateFlow(SessionState())
    val session: StateFlow<SessionState> = mutableSession.asStateFlow()

    private val mutableSignedIn = MutableStateFlow<SignedIn?>(null)
    val signedIn: StateFlow<SignedIn?> = mutableSignedIn.asStateFlow()

    private var wiping: Job? = null

    init {
        scope.launch {
            val key = credentials.read()
            if (key != null && isSignInCredential(key)) {
                // Opens from cache without waiting for the network.
                val active = open(key)
                active.repository.purgeExpired()
                mutableSignedIn.value = active
                active.runner.run("session", notify = false) { active.repository.refreshSession() }
            }
            mutableSession.update { it.copy(restoring = false) }
        }
    }

    private fun open(key: String): SignedIn {
        val childScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        val api = TebarApi(key, baseUrl, engine(), credentials)
        val repository = TebarRepository(api, store, files, childScope)
        return SignedIn(repository, childScope, ::requireKey, api, ExtrasRepository(api, store, files, repository))
    }

    fun connect(apiKey: String) {
        val key = apiKey.trim()
        if (key.isNotEmpty()) signInStep { signIn(key) }
    }

    /** Checks [credential] with Tebar and keeps it. Returns what went wrong, or null. */
    private suspend fun signIn(credential: String): UiMessage? {
        wiping?.join()
        val candidate = open(credential)
        try {
            candidate.repository.startSession(candidate.api.me())
            if (!credentials.write(credential)) {
                candidate.close()
                return UiMessage.Localized(MessageKey.CredentialsStoreFailed)
            }
            mutableSignedIn.value = candidate
            return null
        } catch (error: Exception) {
            candidate.close()
            throw error
        }
    }

    /** Registers the app with Tebar and hands [openUrl] the consent page. */
    fun startOAuth(write: Boolean, openUrl: (String) -> Unit) = signInStep {
        wiping?.join()
        withOAuth { oauth ->
            // A retry reuses the client, so failed tries do not pile up registrations.
            val clientId = PendingSignIn.decode(credentials.read())?.clientId ?: oauth.register()
            val pending = oauth.newSignIn(clientId)
            if (credentials.write(pending.encode())) {
                openUrl(oauth.authorizeUrl(pending, write))
                null
            } else {
                UiMessage.Localized(MessageKey.CredentialsStoreFailed)
            }
        }
    }

    /** The browser came back with [link]. Anything that does not match the pending sign-in is ignored. */
    fun completeOAuth(link: String) {
        val pending = PendingSignIn.decode(credentials.read()) ?: return
        val redirect = Redirect.parse(link, pending) ?: return
        val code = redirect.code
        if (code == null) {
            mutableSession.update { it.copy(error = UiMessage.Localized(MessageKey.SignInFailed)) }
            return
        }
        signInStep { signIn(withOAuth { it.exchange(pending, code) }.encode()) }
    }

    private suspend fun <T> withOAuth(block: suspend (OAuthClient) -> T): T {
        val client = HttpClient(engine()) {
            expectSuccess = false
            followRedirects = false
        }
        return try {
            block(OAuthClient(client, baseUrl))
        } finally {
            client.close()
        }
    }

    /** Runs one sign-in step, showing whatever message it ends with. */
    private fun signInStep(step: suspend () -> UiMessage?) {
        if (mutableSession.value.connecting) return
        mutableSession.update { it.copy(connecting = true, error = null) }
        scope.launch {
            val error = try {
                step()
            } catch (error: CancellationException) {
                throw error
            } catch (error: OAuthException) {
                error.description.takeIf(String::isNotBlank)?.let(UiMessage::Remote)
                    ?: UiMessage.Localized(MessageKey.SignInFailed)
            } catch (error: Exception) {
                error.toUiMessage()
            }
            mutableSession.update { it.copy(connecting = false, error = error) }
        }
    }

    /** The key stopped working: ask again but keep the cache for when the same user returns. */
    private fun requireKey() {
        val active = mutableSignedIn.value ?: return
        mutableSignedIn.value = null
        credentials.clear()
        mutableSession.update { it.copy(error = UiMessage.Localized(MessageKey.KeyInvalid)) }
        active.close()
    }

    fun signOut() {
        val active = mutableSignedIn.value ?: return
        mutableSignedIn.value = null
        mutableSession.update { it.copy(error = null) }
        credentials.clear()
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
