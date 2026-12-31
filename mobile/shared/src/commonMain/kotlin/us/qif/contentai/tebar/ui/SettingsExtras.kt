package us.qif.contentai.tebar.ui

import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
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
    Panel {
        SettingsRow(Icons.Outlined.ChatBubbleOutline, stringResource(Res.string.saved_replies), onClick = onSavedReplies)
        PanelDivider()
        SettingsRow(Icons.Outlined.Bolt, stringResource(Res.string.automations), onClick = onAutomations)
        PanelDivider()
        SettingsRow(Icons.Outlined.Link, stringResource(Res.string.short_links), onClick = onLinks)
    }
    Panel {
        SettingsRow(
            Icons.Outlined.Notifications,
            stringResource(Res.string.notifications),
            supporting = stringResource(if (denied) Res.string.notifications_denied else Res.string.notifications_help),
            supportingColor = if (denied) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Switch(
                checked = enabled,
                onCheckedChange = { if (it) ask() else notifications.set(false) },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = Color(0xFFAEB6C2),
                    checkedThumbColor = MaterialTheme.colorScheme.surface,
                ),
            )
        }
    }
}

@Composable
internal fun PanelDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** One line of a settings panel: an icon, a title, maybe a second line, and something at the end. */
@Composable
internal fun SettingsRow(
    icon: ImageVector,
    title: String,
    supporting: String? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    supportingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .then(onClick?.let { Modifier.clickable(enabled = enabled, onClick = it) } ?: Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = iconTint)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 14.sp)
            supporting?.let { Text(it, fontSize = 12.sp, lineHeight = 16.sp, color = supportingColor) }
        }
        when {
            end != null -> end()
            supporting == null -> Icon(Icons.Filled.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}
