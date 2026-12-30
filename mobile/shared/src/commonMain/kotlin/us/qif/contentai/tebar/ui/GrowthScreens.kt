package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.data.Metric
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.Automation
import us.qif.contentai.tebar.model.AutomationKind
import us.qif.contentai.tebar.model.NewAutomation
import us.qif.contentai.tebar.model.ShortLink
import us.qif.contentai.tebar.model.splitList
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ExtrasStateHolder

@Composable
private fun automationKindLabel(kind: String): String = when (kind) {
    "comment_to_dm" -> stringResource(Res.string.kind_comment_to_dm)
    "dm_keyword" -> stringResource(Res.string.kind_dm_keyword)
    "default_reply" -> stringResource(Res.string.kind_default_reply)
    "comment_reply" -> stringResource(Res.string.kind_comment_reply)
    else -> kind.replace('_', ' ')
}

/** One reply per line, so commas stay part of the sentence. */
private fun lines(value: String) = value.lines().map(String::trim).filter(String::isNotEmpty)

@Composable
internal fun AutomationsScreen(
    extras: ExtrasStateHolder,
    accounts: List<Account>,
    canWrite: Boolean,
    onRuns: (String) -> Unit,
) {
    val automations by extras.automations.collectAsState()
    val busy by extras.busy.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Automation?>(null) }
    var deleting by remember { mutableStateOf<Automation?>(null) }
    LaunchedEffect(extras) { extras.refreshAutomations() }

    ScreenList {
        item { ListStatus(extras, "automations") { extras.refreshAutomations() } }
        if (canWrite) {
            item { ActionButton(stringResource(Res.string.add_automation), true, { creating = true }, Icons.Filled.Add) }
        }
        if (automations.isEmpty() && "automations" !in busy) item { Text(stringResource(Res.string.automations_empty)) }
        items(automations, key = { it.id }) { automation ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(automation.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOfNotNull(
                                    automationKindLabel(automation.kind),
                                    accounts.firstOrNull { it.id == automation.accountId }?.label(),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Switch(
                            checked = automation.enabled,
                            onCheckedChange = { extras.setAutomationEnabled(automation.id, it) },
                            enabled = canWrite && "automation:${automation.id}" !in busy,
                        )
                    }
                    if (automation.keywords.isNotEmpty()) {
                        Text(automation.keywords.joinToString(), style = MaterialTheme.typography.bodySmall)
                    }
                    if (automation.message.isNotBlank()) Text(automation.message)
                    automation.publicReplies.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Text(
                        stringResource(Res.string.automation_stats, automation.triggered, automation.sent, automation.failed),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconTextButton(stringResource(Res.string.runs), Icons.AutoMirrored.Filled.List, { onRuns(automation.id) })
                        if (canWrite) {
                            IconTextButton(stringResource(Res.string.edit), Icons.Filled.Edit, { editing = automation })
                            IconTextButton(stringResource(Res.string.delete), Icons.Filled.Delete, { deleting = automation })
                        }
                    }
                }
            }
        }
    }

    if (creating) CreateAutomation(extras, accounts) { creating = false }
    editing?.let { automation ->
        var name by remember(automation.id) { mutableStateOf(automation.name) }
        var message by remember(automation.id) { mutableStateOf(automation.message) }
        var replies by remember(automation.id) { mutableStateOf(automation.publicReplies.joinToString("\n")) }
        val valid = name.isNotBlank() &&
            (automation.message.isEmpty() || message.isNotBlank()) &&
            (automation.publicReplies.isEmpty() || lines(replies).size in 3..5)
        FormDialog(
            stringResource(Res.string.edit),
            valid && "automation:save" !in busy,
            { extras.editAutomation(automation.id, name.trim(), message, lines(replies)) { editing = null } },
            { editing = null },
        ) {
            Field(name, stringResource(Res.string.name), { name = it })
            if (automation.message.isNotEmpty()) {
                Field(message, stringResource(Res.string.dm_message), { message = it }, lines = 3)
            }
            if (automation.publicReplies.isNotEmpty()) {
                Field(replies, stringResource(Res.string.public_replies), { replies = it }, lines = 4)
            }
        }
    }
    deleting?.let { automation ->
        ConfirmDialog(
            stringResource(Res.string.delete_automation_title),
            automation.name,
            stringResource(Res.string.delete),
            { extras.deleteAutomation(automation.id) },
            { deleting = null },
        )
    }
}

@Composable
private fun CreateAutomation(extras: ExtrasStateHolder, accounts: List<Account>, onClose: () -> Unit) {
    val busy by extras.busy.collectAsState()
    val errors by extras.errors.collectAsState()
    var kind by remember { mutableStateOf(AutomationKind.CommentToDm) }
    var accountId by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var replies by remember { mutableStateOf("") }

    // Public replies also work outside Instagram; the DM kinds do not.
    val platforms = if (kind == AutomationKind.CommentReply) {
        setOf("instagram", "threads", "facebook", "tiktok")
    } else {
        setOf("instagram")
    }
    val usable = accounts.filter { it.platform in platforms }
    val replyKind = kind == AutomationKind.CommentReply
    val valid = name.isNotBlank() && usable.any { it.id == accountId } &&
        (if (replyKind) lines(replies).size in 3..5 else message.isNotBlank()) &&
        (kind != AutomationKind.DmKeyword || splitList(keywords).isNotEmpty())

    FormDialog(
        stringResource(Res.string.add_automation),
        valid && "automation:save" !in busy,
        {
            val new = NewAutomation(accountId, kind, name.trim(), splitList(keywords), message.trim(), lines(replies))
            extras.createAutomation(new, onClose)
        },
        onClose,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AutomationKind.entries.forEach {
                FilterChip(kind == it, { kind = it }, { Text(automationKindLabel(it.api)) })
            }
        }
        ChoiceDropdown(
            label = stringResource(Res.string.account),
            options = usable.map { it.id to it.label() },
            selectedValue = accountId,
            onSelected = { accountId = it },
        )
        Field(name, stringResource(Res.string.name), { name = it })
        if (kind != AutomationKind.DefaultReply) {
            Field(keywords, stringResource(Res.string.keywords), { keywords = it })
        }
        if (replyKind) {
            Field(replies, stringResource(Res.string.public_replies), { replies = it }, lines = 4)
        } else {
            Field(message, stringResource(Res.string.dm_message), { message = it }, lines = 3)
        }
        errors["automation:save"]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun RunsScreen(extras: ExtrasStateHolder, automationId: String) {
    val runs by remember(automationId) { extras.runs(automationId) }.collectAsState(emptyList())
    val busy by extras.busy.collectAsState()
    val key = "runs:$automationId"
    LaunchedEffect(extras, automationId) { extras.loadRuns(automationId) }
    ScreenList {
        item { ListStatus(extras, key) { extras.loadRuns(automationId) } }
        if (runs.isEmpty() && key !in busy) item { Text(stringResource(Res.string.runs_empty)) }
        items(runs, key = { it.id }) { run ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("${run.person} · ${run.status}", style = MaterialTheme.typography.titleSmall)
                    run.triggerText?.let { Text(it) }
                    run.reason?.let { Text(it.replace('_', ' '), style = MaterialTheme.typography.bodySmall) }
                    run.runAt?.let { Text(displayTime(it), style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
        item { LoadMore(extras, key) { extras.loadRuns(automationId, more = true) } }
    }
}

@Composable
internal fun LinksScreen(extras: ExtrasStateHolder, canWrite: Boolean, onOpenUrl: (String) -> Unit) {
    val links by extras.links.collectAsState()
    val busy by extras.busy.collectAsState()
    val errors by extras.errors.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ShortLink?>(null) }
    var opened by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(extras) { extras.loadLinks() }

    ScreenList {
        item { ListStatus(extras, "links") { extras.loadLinks() } }
        if (canWrite) item { ActionButton(stringResource(Res.string.add_link), true, { creating = true }, Icons.Filled.Add) }
        if (links.isEmpty() && "links" !in busy) item { Text(stringResource(Res.string.links_empty)) }
        items(links, key = { it.id }) { link ->
            val clipboard = LocalClipboardManager.current
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(link.title.ifBlank { link.shortUrl }, style = MaterialTheme.typography.titleSmall)
                            Text(link.shortUrl, color = MaterialTheme.colorScheme.primary)
                            Text(link.url, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        Switch(
                            checked = link.status == "active",
                            onCheckedChange = { extras.setLinkEnabled(link.id, it) },
                            enabled = canWrite && link.status != "blocked" && "link:${link.id}" !in busy,
                        )
                    }
                    Text(
                        stringResource(Res.string.link_clicks, link.clicks, link.uniqueVisitors),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconTextButton(stringResource(Res.string.copy), Icons.Filled.ContentCopy, {
                            clipboard.setText(AnnotatedString(link.shortUrl))
                        })
                        IconTextButton(stringResource(Res.string.open_link), Icons.AutoMirrored.Filled.OpenInNew, {
                            onOpenUrl(link.shortUrl)
                        })
                        IconTextButton(stringResource(Res.string.statistics), Icons.AutoMirrored.Filled.List, {
                            opened = if (opened == link.id) null else link.id
                        })
                        if (canWrite) {
                            IconTextButton(stringResource(Res.string.delete), Icons.Filled.Delete, { deleting = link })
                        }
                    }
                    if (opened == link.id) LinkStatsBlock(extras, link.id)
                }
            }
        }
        item { LoadMore(extras, "links") { extras.loadLinks(more = true) } }
    }

    if (creating) {
        var url by remember { mutableStateOf("") }
        var title by remember { mutableStateOf("") }
        var alias by remember { mutableStateOf("") }
        FormDialog(
            stringResource(Res.string.add_link),
            url.isNotBlank() && "link:save" !in busy,
            { extras.createLink(url, title, alias) { creating = false } },
            { creating = false },
        ) {
            Field(url, stringResource(Res.string.destination_url), { url = it })
            Field(title, stringResource(Res.string.option_title), { title = it })
            Field(alias, stringResource(Res.string.alias), { alias = it })
            errors["link:save"]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
        }
    }
    deleting?.let { link ->
        ConfirmDialog(
            stringResource(Res.string.delete_link_title),
            stringResource(Res.string.delete_link_body, link.shortUrl),
            stringResource(Res.string.delete),
            { extras.deleteLink(link.id) },
            { deleting = null },
        )
    }
}

@Composable
private fun LinkStatsBlock(extras: ExtrasStateHolder, id: String) {
    val stats by remember(id) { extras.linkStats(id) }.collectAsState(null)
    LaunchedEffect(id) { extras.refreshLinkStats(id) }
    ListStatus(extras, "linkstats:$id") { extras.refreshLinkStats(id) }
    val current = stats ?: return
    Text(stringResource(Res.string.link_period, current.clicks, current.uniqueVisitors))
    listOf(
        Res.string.sources to current.sources,
        Res.string.countries to current.countries,
        Res.string.devices to current.devices,
    ).forEach { (label, entries) ->
        if (entries.isNotEmpty()) {
            Text(
                "${stringResource(label)}: ${entries.joinToString { "${it.first} ${it.second}" }}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun metricText(metrics: List<Metric>) =
    metrics.joinToString("\n") { "${it.name.replace('_', ' ')}: ${it.value}" }

@Composable
internal fun StatisticsScreen(extras: ExtrasStateHolder, accounts: List<Account>, onOpenUrl: (String) -> Unit) {
    val insights by extras.insights.collectAsState()
    val busy by extras.busy.collectAsState()
    // The request needs the account ids, which may still be loading.
    LaunchedEffect(extras, accounts.size) { if (accounts.isNotEmpty()) extras.refreshInsights() }

    ScreenList {
        item { ListStatus(extras, "insights") { extras.refreshInsights() } }
        item {
            ActionButton(
                stringResource(Res.string.sync_insights),
                "insights" !in busy,
                { extras.syncInsights() },
                Icons.Filled.Sync,
                outlined = true,
            )
        }
        item { Text(stringResource(Res.string.statistics_period), style = MaterialTheme.typography.bodySmall) }
        item { Text(lastUpdatedText(insights?.second), style = MaterialTheme.typography.labelSmall) }
        val summary = insights?.first
        if (summary != null && summary.accounts.isEmpty() && summary.topPosts.isEmpty()) {
            item { Text(stringResource(Res.string.statistics_empty)) }
        }
        items(summary?.accounts.orEmpty(), key = { "account-${it.accountId}" }) { stats ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        accounts.firstOrNull { it.id == stats.accountId }?.label() ?: stats.accountId,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(if (stats.metrics.isEmpty()) "—" else metricText(stats.metrics))
                }
            }
        }
        if (!summary?.topPosts.isNullOrEmpty()) {
            item { Text(stringResource(Res.string.top_posts), style = MaterialTheme.typography.titleMedium) }
        }
        items(summary?.topPosts.orEmpty()) { post ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(post.text.ifBlank { stringResource(Res.string.no_text) }, maxLines = 3)
                    Text(metricText(post.metrics), style = MaterialTheme.typography.bodySmall)
                    post.url?.let { url ->
                        IconTextButton(stringResource(Res.string.open_post), Icons.AutoMirrored.Filled.OpenInNew, { onOpenUrl(url) })
                    }
                }
            }
        }
    }
}
