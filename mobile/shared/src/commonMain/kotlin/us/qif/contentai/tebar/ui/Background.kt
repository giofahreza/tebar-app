package us.qif.contentai.tebar.ui

import androidx.compose.runtime.Composable

/** Turns the periodic check for new comments and failed posts on and off. */
interface BackgroundControl {
    fun isEnabled(): Boolean
    fun setEnabled(enabled: Boolean)
}

/** Returns a request for permission to notify; the answer arrives in [onResult]. */
@Composable
expect fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit
