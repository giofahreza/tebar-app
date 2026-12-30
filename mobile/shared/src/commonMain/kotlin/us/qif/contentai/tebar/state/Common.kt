package us.qif.contentai.tebar.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal fun <T> Flow<T>.asState(scope: CoroutineScope, initial: T): StateFlow<T> =
    stateIn(scope, SharingStarted.WhileSubscribed(5_000), initial)

/** The next-page cursors of lists, by list key. */
class Cursors {
    private val next = MutableStateFlow(emptyMap<String, String>())
    val all: StateFlow<Map<String, String>> = next.asStateFlow()

    operator fun get(key: String) = next.value[key]

    fun remember(key: String, cursor: String?) {
        next.update { if (cursor == null) it - key else it + (key to cursor) }
    }
}
