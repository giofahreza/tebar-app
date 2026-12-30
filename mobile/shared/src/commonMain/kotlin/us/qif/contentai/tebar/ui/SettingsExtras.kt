package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.NotificationSetting

/** Asks for permission to show notifications; calls back with the answer. */
@Composable
expect fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit

/** The entries the later phases add to Settings. */
@Composable
internal fun SettingsExtras(
    notifications: NotificationSetting,
    onSavedReplies: () -> Unit,
    onAutomations: () -> Unit,
    onLinks: () -> Unit,
) {
    val enabled by notifications.enabled.collectAsState()
    var denied by remember { mutableStateOf(false) }
    val ask = rememberNotificationPermission { granted ->
        denied = !granted
        if (granted) notifications.set(true)
    }
    IconTextButton(stringResource(Res.string.saved_replies), Icons.AutoMirrored.Filled.Chat, onSavedReplies)
    IconTextButton(stringResource(Res.string.automations), Icons.Filled.SmartToy, onAutomations)
    IconTextButton(stringResource(Res.string.short_links), Icons.Filled.Link, onLinks)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.notifications), modifier = Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = { if (it) ask() else notifications.set(false) })
    }
    Text(
        stringResource(if (denied) Res.string.notifications_denied else Res.string.notifications_help),
        style = MaterialTheme.typography.bodySmall,
        color = if (denied) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
