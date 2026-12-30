package us.qif.contentai.tebar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.resources.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import us.qif.contentai.tebar.model.ShortLink
import us.qif.contentai.tebar.state.GrowthStateHolder

@Composable
internal fun LinksScreen(
    growth: GrowthStateHolder,
    canWrite: Boolean,
    refreshTick: Int,
    onOpen: (String) -> Unit,
) {
    val links by growth.links.collectAsState()
    val busy by growth.busy.collectAsState()
    val errors by growth.errors.collectAsState()
    val cursors by growth.cursors.all.collectAsState()
    val updatedAt by growth.linksUpdatedAt.collectAsState()
    var adding by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(growth, refreshTick) { growth.loadLinks() }

    ScreenList("links" in busy, errors["links"], { growth.loadLinks() }, updatedAt, showUpdated = true) {
        if (canWrite) {
            item { ActionButton(stringResource(Res.string.link_new), true, { adding = true }, Icons.Filled.Add) }
        }
        if (links.isEmpty() && "links" !in busy) {
            item { ActionEmptyState(icon = Icons.Filled.Link, title = stringResource(Res.string.links_empty)) }
        }
        items(links.size, key = { links[it].id }) { index ->
            val link = links[index]
            Card(modifier = Modifier.fillMaxWidth().clickable { onOpen(link.id) }) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(link.title ?: link.shortUrl, style = MaterialTheme.typography.titleSmall)
                    Text(link.shortUrl, color = MaterialTheme.colorScheme.primary)
                    Text(link.url, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                    Hint(stringResource(Res.string.link_clicks, link.clicks, link.visitors) + " · " + link.stateLabel())
                }
            }
        }
        if ("links" in cursors) item { LoadMoreButton("links" !in busy) { growth.loadLinks(more = true) } }
    }

    if (adding) {
        FormDialog(
            title = stringResource(Res.string.link_new),
            fields = listOf(
                Field(stringResource(Res.string.link_url), maxLength = 2048),
                Field(stringResource(Res.string.title), required = false, maxLength = 120),
                Field(stringResource(Res.string.link_alias), required = false),
            ),
            saving = "link:save" in busy,
            onSave = { growth.createLink(it[0], it[1], it[2]) { adding = false } },
            onDismiss = { adding = false },
            error = errors["link:save"]?.asText(),
        )
    }
}

@Composable
private fun ShortLink.stateLabel(): String = stringResource(
    when {
        active -> Res.string.link_active
        blocked -> Res.string.link_blocked
        else -> Res.string.link_disabled
    },
)

@Composable
internal fun LinkScreen(
    growth: GrowthStateHolder,
    linkId: String,
    canWrite: Boolean,
    onOpenUrl: (String) -> Unit,
    onDeleted: () -> Unit,
) {
    val links by growth.links.collectAsState()
    val busy by growth.busy.collectAsState()
    val errors by growth.errors.collectAsState()
    val stats by remember(linkId) { growth.linkStats(linkId) }.collectAsState(null)
    val clipboard = LocalClipboardManager.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(growth, linkId) { growth.refreshLinkStats(linkId) }

    val link = links.firstOrNull { it.id == linkId }
    if (link == null) {
        Text(stringResource(Res.string.link_missing), modifier = Modifier.padding(20.dp))
        return
    }
    val key = "link:$linkId"

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (key in busy || "$key:stats" in busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        link.title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Text(link.shortUrl, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(link.url)
        Hint(stringResource(Res.string.link_clicks, link.clicks, link.visitors) + " · " + link.stateLabel())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(
                stringResource(Res.string.copy),
                true,
                {
                    clipboard.setText(AnnotatedString(link.shortUrl))
                    growth.copied()
                },
                Icons.Filled.ContentCopy,
            )
            if (link.url.startsWith("https://")) {
                IconTextButton(stringResource(Res.string.open_destination), Icons.Filled.Link, { onOpenUrl(link.url) })
            }
            if (canWrite && !link.blocked) {
                ActionButton(stringResource(Res.string.edit), key !in busy, { editing = true }, Icons.Filled.Edit, outlined = true)
            }
            if (LocalCanDelete.current) {
                ActionButton(stringResource(Res.string.delete), key !in busy, { deleting = true }, Icons.Filled.Delete, outlined = true)
            }
        }
        if (canWrite && !link.blocked) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.enabled), modifier = Modifier.weight(1f))
                Switch(link.active, { growth.setLinkEnabled(linkId, it) }, enabled = key !in busy)
            }
        }
        (errors[key] ?: errors["$key:stats"])?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
        stats?.let { data ->
            Text(stringResource(Res.string.link_last_30_days), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(Res.string.link_clicks, data.clicks, data.visitors))
            Bars(data.daily.map { it.second.toDouble() }, stringResource(Res.string.statistics_chart, link.shortUrl))
            data.breakdowns.forEach { (name, rows) ->
                Text(readable(name), style = MaterialTheme.typography.labelLarge)
                rows.take(5).forEach { (value, clicks) ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(value, modifier = Modifier.weight(1f))
                        Text(clicks.toString())
                    }
                }
            }
        }
    }

    if (editing) {
        FormDialog(
            title = stringResource(Res.string.edit),
            fields = listOf(
                Field(stringResource(Res.string.link_url), link.url, maxLength = 2048),
                Field(stringResource(Res.string.title), link.title.orEmpty(), required = false, maxLength = 120),
            ),
            saving = "link:save" in busy,
            onSave = { growth.updateLink(linkId, it[0], it[1]) { editing = false } },
            onDismiss = { editing = false },
            error = errors["link:save"]?.asText(),
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(Res.string.link_delete),
            body = stringResource(Res.string.link_delete_body),
            confirm = stringResource(Res.string.delete),
            onConfirm = {
                growth.deleteLink(linkId)
                onDeleted()
            },
            onDismiss = { deleting = false },
        )
    }
}
