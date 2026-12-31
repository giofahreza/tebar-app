package us.qif.contentai.tebar.state

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import us.qif.contentai.tebar.data.ApiException

/**
 * Runs network work by key. A key that is already running is ignored, which
 * stops double taps from sending twice.
 */
class ActionRunner(
    private val scope: CoroutineScope,
    private val onUnauthorized: () -> Unit,
) {
    private val running = MutableStateFlow(emptySet<String>())
    val busy: StateFlow<Set<String>> = running.asStateFlow()

    private val failures = MutableStateFlow(emptyMap<String, UiMessage>())
    /** Last failure per key, cleared when that key succeeds. */
    val errors: StateFlow<Map<String, UiMessage>> = failures.asStateFlow()

    private val refused = MutableStateFlow(false)
    /** Set once Tebar says the user is suspended: only reading and deleting work then. */
    val suspended: StateFlow<Boolean> = refused.asStateFlow()

    private val denied = MutableStateFlow(false)
    /** Set once Tebar says the key may only read. */
    val readOnly: StateFlow<Boolean> = denied.asStateFlow()

    private val messageChannel = Channel<UiMessage>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    fun notify(message: MessageKey, arg: String = "") {
        messageChannel.trySend(UiMessage.Localized(message, arg))
    }

    fun run(key: String, success: MessageKey? = null, notify: Boolean = true, block: suspend () -> Unit) {
        if (key in running.getAndUpdate { it + key }) return
        scope.launch {
            try {
                block()
                failures.update { it - key }
                if (success != null) messageChannel.trySend(UiMessage.Localized(success))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val message = error.toUiMessage()
                failures.update { it + (key to message) }
                if (notify) messageChannel.trySend(message)
                if (error is ApiException && error.code == "account_suspended") refused.value = true
                if (error is ApiException && error.code == "insufficient_scope") denied.value = true
                if (error is ApiException && error.status == 401) onUnauthorized()
            } finally {
                running.update { it - key }
            }
        }
    }
}
