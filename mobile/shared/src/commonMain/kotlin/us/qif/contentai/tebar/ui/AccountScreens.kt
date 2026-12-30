package us.qif.contentai.tebar.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ContentStateHolder
import us.qif.contentai.tebar.state.SessionState

@Composable
internal fun ConnectionScreen(state: SessionState, onConnect: (String) -> Unit, onSignIn: (Boolean) -> Unit) {
    var allowWrite by rememberSaveable { mutableStateOf(true) }
    // Deliberately not saved across process death: it is a secret.
    var key by remember { mutableStateOf("") }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(
                stringResource(Res.string.app_title),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium,
            )
            ElevatedCard(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(Res.string.connect_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(Res.string.connect_description), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(Res.string.api_key)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(mask = '*'),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    state.error?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
                    Button(
                        onClick = { onConnect(key) },
                        enabled = key.isNotBlank() && !state.connecting,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(if (state.connecting) Res.string.connecting else Res.string.connect))
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .toggleable(value = allowWrite, role = Role.Checkbox, onValueChange = { allowWrite = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = allowWrite, onCheckedChange = null)
                        Text(stringResource(Res.string.sign_in_allow_write), modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(
                        onClick = { onSignIn(allowWrite) },
                        enabled = !state.connecting,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(Res.string.sign_in_tebar))
                    }
                    Text(stringResource(Res.string.sign_in_hint), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    content: ContentStateHolder,
    background: BackgroundControl,
    onSavedReplies: () -> Unit,
    onAutomations: () -> Unit,
    onLinks: () -> Unit,
) {
    val accounts by content.accounts.collectAsState()
    val user by content.userLabel.collectAsState()
    val canWrite by content.canWrite.collectAsState()
    val busy by content.busy.collectAsState()
    val updatedAt by remember { content.lastSync("accounts") }.collectAsState(null)

    LaunchedEffect(content) { content.refreshAccounts() }

    var checking by remember { mutableStateOf(background.isEnabled()) }
    var denied by remember { mutableStateOf(false) }
    val askPermission = rememberNotificationPermission { granted ->
        denied = !granted
        checking = granted
        background.setEnabled(granted)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(Res.string.signed_in_as, user), style = MaterialTheme.typography.titleMedium)
        if (!canWrite) Text(stringResource(Res.string.read_only), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(Res.string.connected_accounts), style = MaterialTheme.typography.titleSmall)
        if (accounts.isEmpty()) Text(stringResource(Res.string.no_accounts), style = MaterialTheme.typography.bodySmall)
        accounts.forEach { account ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(account.avatarUrl)
                    Column {
                        Text(account.label())
                        Text(
                            stringResource(if (account.needsReconnect) Res.string.needs_reconnect else Res.string.connected),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (account.needsReconnect) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        Text(
            lastUpdatedText(updatedAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconTextButton(stringResource(Res.string.saved_replies), Icons.Filled.Forum, onSavedReplies)
        IconTextButton(stringResource(Res.string.automations), Icons.Filled.Bolt, onAutomations)
        IconTextButton(stringResource(Res.string.short_links), Icons.Filled.Link, onLinks)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.background_checks), modifier = Modifier.weight(1f))
            Switch(
                checked = checking,
                onCheckedChange = { enable ->
                    if (enable) {
                        askPermission()
                    } else {
                        checking = false
                        background.setEnabled(false)
                    }
                },
            )
        }
        Text(
            stringResource(if (denied) Res.string.notifications_denied else Res.string.background_checks_help),
            style = MaterialTheme.typography.bodySmall,
        )
        ActionButton(
            stringResource(Res.string.clear_cache),
            "clear" !in busy,
            content::clearCache,
            Icons.Filled.Delete,
            outlined = true,
        )
        Text(stringResource(Res.string.clear_cache_help), style = MaterialTheme.typography.bodySmall)
    }
}
