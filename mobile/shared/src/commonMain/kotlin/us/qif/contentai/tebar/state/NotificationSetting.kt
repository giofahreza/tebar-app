package us.qif.contentai.tebar.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import us.qif.contentai.tebar.data.BackgroundScheduler
import us.qif.contentai.tebar.data.LocalStore
import us.qif.contentai.tebar.data.META_NOTIFY

/** Whether the background check runs. Off until the user turns it on. */
class NotificationSetting(
    private val store: LocalStore,
    private val scheduler: BackgroundScheduler,
    private val scope: CoroutineScope,
) {
    val enabled = store.meta(META_NOTIFY).map { it == "true" }.asState(scope, false)

    fun set(enabled: Boolean) {
        scope.launch {
            store.setMeta(META_NOTIFY, enabled.toString())
            scheduler.setEnabled(enabled)
        }
    }

    /** Signing in again as the same user brings the saved choice back. */
    internal fun restore() {
        scope.launch { if (store.getMeta(META_NOTIFY) == "true") scheduler.setEnabled(true) }
    }
}
