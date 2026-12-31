package us.qif.contentai.tebar.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
internal fun ConnectionScreen(state: SessionState, onConnect: (String) -> Unit, onSignIn: () -> Unit) {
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
                    OutlinedButton(onClick = onSignIn, enabled = !state.connecting, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(Res.string.sign_in_browser))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsScreen(content: ContentStateHolder, onConnectAccount: () -> Unit, extras: @Composable () -> Unit) {
    val accounts by content.accounts.collectAsState()
    val user by content.userLabel.collectAsState()
    val canWrite by content.canWrite.collectAsState()
    val busy by content.busy.collectAsState()

    LaunchedEffect(content) { content.refreshAccounts() }

    val accountsAt by remember(content) { content.lastSync("accounts") }.collectAsState(null)
    val postsAt by remember(content) { content.lastSync("recent") }.collectAsState(null)
    val commentsAt by remember(content) { content.lastSync("comments") }.collectAsState(null)
    val syncedAt = listOfNotNull(accountsAt, postsAt, commentsAt).maxOrNull()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Panel {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(46.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Person, contentDescription = null)
                    Avatar(accounts.firstNotNullOfOrNull { it.avatarUrl }, 46)
                }
                Column {
                    Text(user, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(Res.string.primary_account),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (!canWrite) Text(readOnlyText(), style = MaterialTheme.typography.bodySmall)
        Hint(
            stringResource(if (canWrite) Res.string.access_read_write else Res.string.access_read_only) +
                "\n" + lastUpdatedText(syncedAt),
        )
        Panel {
            if (accounts.isEmpty()) {
                Text(stringResource(Res.string.no_accounts), modifier = Modifier.padding(16.dp), fontSize = 13.sp)
                PanelDivider()
            }
            accounts.forEach { account ->
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 17.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlatformLogo(account.platform, 32.dp)
                    Column {
                        Text(
                            stringResource(Res.string.account_line, account.name, platformName(account.platform)),
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                        )
                        val color = if (account.needsReconnect) MaterialTheme.colorScheme.error else SuccessColor
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(7.dp).background(color, CircleShape))
                            Text(
                                stringResource(
                                    if (account.needsReconnect) Res.string.needs_reconnect else Res.string.connected,
                                ),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = color,
                            )
                        }
                    }
                }
                PanelDivider()
            }
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onConnectAccount).padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = muted)
                Text(stringResource(Res.string.connect_account), fontSize = 13.sp, color = muted)
            }
        }
        extras()
        Panel {
            SettingsRow(
                LineIcons.Trash,
                stringResource(Res.string.clear_cache),
                supporting = stringResource(Res.string.clear_cache_help),
                iconTint = MaterialTheme.colorScheme.error,
                enabled = "clear" !in busy,
                onClick = content::clearCache,
            )
        }
    }
}
