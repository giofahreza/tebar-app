package us.qif.contentai.tebar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.AutomationDraft
import us.qif.contentai.tebar.model.DraftButton
import us.qif.contentai.tebar.model.DraftCard
import us.qif.contentai.tebar.model.canGate
import us.qif.contentai.tebar.model.repliesPublicly
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.GrowthStateHolder
import us.qif.contentai.tebar.state.LibraryStateHolder

/** The posts to watch, when the automation is limited to chosen ones. */
@Composable
internal fun PostChooser(growth: GrowthStateHolder, draft: AutomationDraft, enabled: Boolean, onChange: (List<String>) -> Unit) {
    val found by growth.platformPosts.collectAsState()
    val busy by growth.busy.collectAsState()
    val errors by growth.errors.collectAsState()
    val key = "posts-of:${draft.accountId}"
    if (draft.accountId.isEmpty()) {
        Hint(stringResource(Res.string.problem_no_account))
        return
    }
    LaunchedEffect(growth, draft.accountId) { growth.loadPlatformPosts(draft.accountId) }
    if (key in busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    errors[key]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
    val posts = found[draft.accountId].orEmpty()
    // Posts chosen earlier that are no longer in the newest page stay chosen and removable.
    val older = draft.postIds.filter { id -> posts.none { it.id == id } }.map { it to it }
    val rows = posts.map { it.id to it.text } + older
    if (rows.isEmpty() && key !in busy) Hint(stringResource(Res.string.posts_to_watch_empty))
    rows.forEach { (id, text) ->
        val chosen = id in draft.postIds
        fun toggle() {
            if (enabled) onChange(if (chosen) draft.postIds - id else draft.postIds + id)
        }
        Row(modifier = Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(chosen, onCheckedChange = { toggle() }, enabled = enabled)
            Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Everything about an automation beyond its name, trigger and message text. */
@Composable
internal fun AutomationExtras(
    draft: AutomationDraft,
    enabled: Boolean,
    library: LibraryStateHolder,
    change: (AutomationDraft) -> Unit,
) {
    val kind = draft.kind
    if (kind.sendsMessage) {
        Area(stringResource(Res.string.message_variants), draft.variants, enabled) { change(draft.copy(variants = it)) }
        Text(stringResource(Res.string.buttons), style = MaterialTheme.typography.titleSmall)
        ButtonsEditor(draft.buttons, enabled) { change(draft.copy(buttons = it)) }
        Text(stringResource(Res.string.cards), style = MaterialTheme.typography.titleSmall)
        draft.cards.forEachIndexed { index, card ->
            fun update(next: DraftCard) = change(draft.copy(cards = draft.cards.toMutableList().also { it[index] = next }))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Line(stringResource(Res.string.card_title), card.title, enabled) { update(card.copy(title = it.take(80))) }
                    Line(stringResource(Res.string.card_subtitle), card.subtitle, enabled) {
                        update(card.copy(subtitle = it.take(80)))
                    }
                    CardPicture(library, "card:$index", card.imageMediaId, enabled) { update(card.copy(imageMediaId = it)) }
                    if (card.imageMediaId.isEmpty()) {
                        Line(stringResource(Res.string.card_image_url), card.imageUrl, enabled) { update(card.copy(imageUrl = it)) }
                    }
                    Line(stringResource(Res.string.card_link), card.link, enabled) { update(card.copy(link = it)) }
                    ButtonsEditor(card.buttons, enabled, linksOnly = true) { update(card.copy(buttons = it)) }
                    if (enabled) {
                        IconTextButton(stringResource(Res.string.card_remove), Icons.Filled.Delete, {
                            // Slots are by position, so forget them all when positions move.
                            draft.cards.indices.forEach { library.clearAttachments("card:$it") }
                            change(draft.copy(cards = draft.cards.filterIndexed { i, _ -> i != index }))
                        })
                    }
                }
            }
        }
        if (enabled && draft.cards.size < 10) {
            IconTextButton(stringResource(Res.string.card_add), Icons.Filled.Add, { change(draft.copy(cards = draft.cards + DraftCard())) })
        }
    }
    if (kind.canGate) {
        Toggle(stringResource(Res.string.follow_gate), draft.followGate, enabled) { change(draft.copy(followGate = it)) }
        if (draft.followGate) {
            Area(stringResource(Res.string.follow_ask), draft.askText, enabled) { change(draft.copy(askText = it)) }
            Line(stringResource(Res.string.follow_button), draft.askButton, enabled) { change(draft.copy(askButton = it.take(20))) }
            Area(stringResource(Res.string.follow_retry), draft.retryText, enabled) { change(draft.copy(retryText = it)) }
            Area(stringResource(Res.string.follow_variants), draft.askVariants, enabled) { change(draft.copy(askVariants = it)) }
        }
        Toggle(stringResource(Res.string.track_clicks), draft.trackClicks, enabled) { change(draft.copy(trackClicks = it)) }
    }
    if (kind.watchesComments) {
        Toggle(stringResource(Res.string.include_replies), draft.includeReplies, enabled) { change(draft.copy(includeReplies = it)) }
    }
    if (kind.repliesPublicly) {
        Toggle(stringResource(Res.string.mention_author), draft.mentionAuthor, enabled) { change(draft.copy(mentionAuthor = it)) }
    }
    Toggle(stringResource(Res.string.once_per_person), draft.oncePerPerson, enabled) { change(draft.copy(oncePerPerson = it)) }
}

@Composable
private fun ButtonsEditor(
    buttons: List<DraftButton>,
    enabled: Boolean,
    linksOnly: Boolean = false,
    onChange: (List<DraftButton>) -> Unit,
) {
    buttons.forEachIndexed { index, button ->
        fun update(next: DraftButton) = onChange(buttons.toMutableList().also { it[index] = next })
        Line(stringResource(Res.string.button_title), button.title, enabled) { update(button.copy(title = it.take(20))) }
        Line(
            stringResource(if (linksOnly) Res.string.card_link else Res.string.button_target),
            button.target,
            enabled,
        ) { update(button.copy(target = it)) }
        if (enabled) {
            IconTextButton(stringResource(Res.string.button_remove), Icons.Filled.Delete, {
                onChange(buttons.filterIndexed { i, _ -> i != index })
            })
        }
    }
    if (enabled && buttons.size < 3) {
        IconTextButton(stringResource(Res.string.button_add), Icons.Filled.Add, { onChange(buttons + DraftButton()) })
    }
}

@Composable
private fun CardPicture(library: LibraryStateHolder, slot: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    val attached by library.attached.collectAsState()
    LaunchedEffect(attached[slot]) { attached[slot]?.let { onChange(it.firstOrNull()?.id.orEmpty()) } }
    AttachSection(library, slot, enabled, stringResource(Res.string.card_picture), imagesOnly = true, single = true)
    if (value.isNotEmpty() && attached[slot] == null) {
        IconTextButton(stringResource(Res.string.option_remove, stringResource(Res.string.card_picture)), Icons.Filled.Delete, {
            if (enabled) onChange("")
        })
    }
}

@Composable
private fun Line(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Area(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, enabled = enabled, minLines = 2, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Toggle(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked, onChange, enabled = enabled)
    }
}
