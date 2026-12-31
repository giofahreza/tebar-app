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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.Automation
import us.qif.contentai.tebar.model.AutomationDraft
import us.qif.contentai.tebar.model.AutomationKind
import us.qif.contentai.tebar.model.AutomationProblem
import us.qif.contentai.tebar.model.problems
import us.qif.contentai.tebar.model.toDraft
import us.qif.contentai.tebar.state.GrowthStateHolder
import us.qif.contentai.tebar.state.LibraryStateHolder

@Composable
internal fun AutomationKind.label(): String = stringResource(
    when (this) {
        AutomationKind.CommentToDm -> Res.string.automation_comment_to_dm
        AutomationKind.DmKeyword -> Res.string.automation_dm_keyword
        AutomationKind.DefaultReply -> Res.string.automation_default_reply
        AutomationKind.StoryMention -> Res.string.automation_story_mention
        AutomationKind.StoryReply -> Res.string.automation_story_reply
        AutomationKind.IceBreaker -> Res.string.automation_ice_breaker
        AutomationKind.CommentReply -> Res.string.automation_comment_reply
        AutomationKind.CommentHide -> Res.string.automation_comment_hide
        AutomationKind.CommentLike -> Res.string.automation_comment_like
    },
)

@Composable
internal fun AutomationsScreen(
    growth: GrowthStateHolder,
    accounts: List<Account>,
    canWrite: Boolean,
    refreshTick: Int,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
) {
    val automations by growth.automations.collectAsState()
    val busy by growth.busy.collectAsState()
    val errors by growth.errors.collectAsState()
    val updatedAt by growth.automationsUpdatedAt.collectAsState()

    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(growth, refreshTick) {
        val forced = refreshTick != lastTick.value
        lastTick.value = refreshTick
        growth.refreshAutomations(forced)
    }

    ScreenList(
        "automations" in busy,
        errors["automations"],
        { growth.refreshAutomations(true) },
        updatedAt,
        showUpdated = true,
    ) {
        if (canWrite) item { ActionButton(stringResource(Res.string.automation_new), true, onNew, Icons.Filled.Add) }
        if (automations.isEmpty() && "automations" !in busy) {
            item { ActionEmptyState(icon = Icons.Filled.SmartToy, title = stringResource(Res.string.automations_empty)) }
        }
        items(automations.size, key = { automations[it].id }) { index ->
            val automation = automations[index]
            val account = accounts.firstOrNull { it.id == automation.accountId }
            Card(modifier = Modifier.fillMaxWidth().clickable { onOpen(automation.id) }) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(automation.name, style = MaterialTheme.typography.titleSmall)
                        Hint(listOfNotNull(automation.kind?.label(), account?.label()).joinToString(" · "))
                        Hint(stringResource(Res.string.automation_stats, automation.triggered, automation.sent, automation.failed))
                        errors["automation:${automation.id}"]?.let {
                            Text(it.asText(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Switch(
                        checked = automation.enabled,
                        enabled = canWrite && "automation:${automation.id}" !in busy,
                        onCheckedChange = { growth.setAutomationEnabled(automation.id, it) },
                    )
                }
            }
        }
    }
}

/** A new automation when [automationId] is empty; otherwise its editor and recent runs. */
@Composable
internal fun AutomationScreen(
    growth: GrowthStateHolder,
    accounts: List<Account>,
    canWrite: Boolean,
    automationId: String,
    library: LibraryStateHolder,
    onDone: () -> Unit,
) {
    val automations by growth.automations.collectAsState()
    val existing = automations.firstOrNull { it.id == automationId }
    if (automationId.isNotEmpty() && existing == null) {
        Text(stringResource(Res.string.automation_missing), modifier = Modifier.padding(20.dp))
        return
    }
    AutomationForm(growth, accounts, canWrite, existing, library, onDone)
}

@Composable
private fun AutomationForm(
    growth: GrowthStateHolder,
    accounts: List<Account>,
    canWrite: Boolean,
    existing: Automation?,
    library: LibraryStateHolder,
    onDone: () -> Unit,
) {
    val busy by growth.busy.collectAsState()
    val errors by growth.errors.collectAsState()
    val cursors by growth.cursors.all.collectAsState()
    var draft by remember(existing?.id) { mutableStateOf(existing?.toDraft() ?: AutomationDraft()) }
    var problems by remember { mutableStateOf(emptyList<AutomationProblem>()) }
    var deleting by remember { mutableStateOf(false) }
    val saving = "automation:save" in busy
    val editable = canWrite && !saving && (existing == null || existing.kind != null)
    val runs by remember(existing?.id) {
        existing?.let { growth.runs(it.id) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(emptyList())

    LaunchedEffect(existing?.id) { existing?.let { growth.loadRuns(it.id) } }
    DisposableEffect(library, existing?.id) { onDispose { library.clearAttachmentsStarting("card:") } }

    fun change(next: AutomationDraft) {
        draft = next
        problems = emptyList()
    }

    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (existing == null) {
            ChoiceDropdown(
                label = stringResource(Res.string.automation_kind),
                options = AutomationKind.entries.map { it.name to it.label() },
                selectedValue = draft.kind.name,
                onSelected = { change(draft.copy(kind = AutomationKind.valueOf(it), accountId = "")) },
            )
            val eligible = accounts.filter { it.platform in draft.kind.platforms }
            if (eligible.isEmpty()) Hint(stringResource(Res.string.automation_no_account))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                eligible.forEach { account ->
                    FilterChip(
                        selected = draft.accountId == account.id,
                        onClick = { change(draft.copy(accountId = account.id)) },
                        label = { Text(account.label()) },
                    )
                }
            }
        } else {
            Hint(listOfNotNull(existing.kind?.label(), accounts.firstOrNull { it.id == existing.accountId }?.label()).joinToString(" · "))
            if (existing.kind == null) Hint(stringResource(Res.string.automation_unknown_kind))
        }
        DraftField(stringResource(Res.string.name), draft.name, editable) { change(draft.copy(name = it.take(100))) }
        val kind = draft.kind
        if (kind.watchesComments) {
            Text(stringResource(Res.string.automation_posts), style = MaterialTheme.typography.labelMedium)
            val scopes = listOf("any" to Res.string.scope_any, "next" to Res.string.scope_next, "post" to Res.string.scope_post)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                scopes.forEach { (value, label) ->
                    FilterChip(draft.scope == value, { change(draft.copy(scope = value)) }, { Text(stringResource(label)) }, enabled = editable)
                }
            }
            if (draft.scope !in scopes.map { it.first }) Hint(stringResource(Res.string.scope_other))
            if (draft.scope == "post") PostChooser(growth, draft, editable) { change(draft.copy(postIds = it)) }
        }
        if (kind.usesKeywords) {
            val matches = buildList {
                if (kind.watchesComments && kind != AutomationKind.CommentHide) add("any" to Res.string.match_any)
                add("contains" to Res.string.match_contains)
                add("exact" to Res.string.match_exact)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                matches.forEach { (value, label) ->
                    FilterChip(draft.match == value, { change(draft.copy(match = value)) }, { Text(stringResource(label)) }, enabled = editable)
                }
            }
            if (draft.match != "any" || !kind.watchesComments) {
                DraftField(stringResource(Res.string.keywords), draft.keywords, editable, lines = 2) { change(draft.copy(keywords = it)) }
            }
        }
        if (kind == AutomationKind.DefaultReply) {
            DraftField(stringResource(Res.string.cooldown_hours), draft.cooldownHours, editable) {
                change(draft.copy(cooldownHours = it.filter(Char::isDigit).take(3)))
            }
        }
        if (kind == AutomationKind.IceBreaker) {
            DraftField(stringResource(Res.string.questions), draft.questions, editable, lines = 4) { change(draft.copy(questions = it)) }
        }
        if (kind.sendsMessage) {
            DraftField(stringResource(Res.string.automation_message), draft.message, editable, lines = 4) { change(draft.copy(message = it)) }
        }
        if (kind == AutomationKind.CommentReply || kind == AutomationKind.CommentToDm) {
            DraftField(
                stringResource(
                    if (kind == AutomationKind.CommentReply) Res.string.public_replies_required else Res.string.public_replies,
                ),
                draft.publicReplies,
                editable,
                lines = 3,
            ) { change(draft.copy(publicReplies = it)) }
        }
        AutomationExtras(draft, editable, library, ::change)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.enabled), modifier = Modifier.weight(1f))
            Switch(draft.enabled, { change(draft.copy(enabled = it)) }, enabled = editable)
        }
        problems.forEach { Text(it.label(), color = MaterialTheme.colorScheme.error) }
        errors["automation:save"]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
        if (saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        val canDelete = LocalCanDelete.current
        if (canWrite || (canDelete && existing != null)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canWrite) ActionButton(
                    stringResource(Res.string.save),
                    editable,
                    {
                        problems = draft.problems()
                        if (problems.isEmpty()) growth.saveAutomation(existing?.id, draft, onDone)
                    },
                    Icons.Filled.Check,
                    loading = saving,
                )
                if (canDelete && existing != null) {
                    ActionButton(stringResource(Res.string.delete), !saving, { deleting = true }, Icons.Filled.Delete, outlined = true)
                }
            }
        }
        if (existing != null) {
            Text(stringResource(Res.string.automation_runs), style = MaterialTheme.typography.titleSmall)
            val runsKey = "runs:${existing.id}"
            errors[runsKey]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
            if (runs.isEmpty() && runsKey !in busy) Hint(stringResource(Res.string.automation_runs_empty))
            runs.forEach { run ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("${run.who} · ${readable(run.status)}", style = MaterialTheme.typography.labelLarge)
                        run.triggerText?.let { Text(it, maxLines = 2) }
                        run.reason?.let { Hint(readable(it)) }
                        Hint(displayTime(run.runAt))
                    }
                }
            }
            if (runsKey in cursors) LoadMoreButton(runsKey !in busy) { growth.loadRuns(existing.id, more = true) }
        }
    }

    if (deleting && existing != null) {
        ConfirmDialog(
            title = stringResource(Res.string.automation_delete),
            body = existing.name,
            confirm = stringResource(Res.string.delete),
            onConfirm = {
                growth.deleteAutomation(existing.id)
                onDone()
            },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun DraftField(label: String, value: String, enabled: Boolean, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        enabled = enabled,
        singleLine = lines == 1,
        minLines = lines,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AutomationProblem.label(): String = stringResource(
    when (this) {
        AutomationProblem.NoAccount -> Res.string.problem_no_account
        AutomationProblem.NoName -> Res.string.problem_no_name
        AutomationProblem.NoKeywords -> Res.string.problem_no_keywords
        AutomationProblem.NoMessage -> Res.string.problem_no_message
        AutomationProblem.PublicReplies -> Res.string.problem_public_replies
        AutomationProblem.Questions -> Res.string.problem_questions
        AutomationProblem.Cooldown -> Res.string.problem_cooldown
        AutomationProblem.NoPost -> Res.string.problem_no_post
        AutomationProblem.Variants -> Res.string.problem_variants
        AutomationProblem.Buttons -> Res.string.problem_buttons
        AutomationProblem.Cards -> Res.string.problem_cards
        AutomationProblem.CardsWithButtons -> Res.string.problem_cards_buttons
        AutomationProblem.FollowGate -> Res.string.problem_follow_gate
        AutomationProblem.MessageTooLong -> Res.string.problem_message_long
    },
)
