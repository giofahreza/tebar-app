package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.DraftMedia
import us.qif.contentai.tebar.model.Idea
import us.qif.contentai.tebar.model.IdeaColumn
import us.qif.contentai.tebar.model.LibraryMedia
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ExtrasStateHolder

/** Starting a post from somewhere else: text, already uploaded media, and the idea it came from. */
internal class PostSeed(val content: String, val media: List<DraftMedia>, val ideaId: String? = null)

/** The progress bar and failure notice every list screen shows for its [key]. */
@Composable
internal fun ListStatus(extras: ExtrasStateHolder, key: String, onRetry: () -> Unit) {
    val busy by extras.busy.collectAsState()
    val errors by extras.errors.collectAsState()
    if (key in busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    errors[key]?.let {
        InlineActionNotice(
            message = it.asText(),
            actionLabel = stringResource(Res.string.retry),
            actionIcon = Icons.Filled.Refresh,
            onAction = onRetry,
        )
    }
}

@Composable
internal fun LoadMore(extras: ExtrasStateHolder, key: String, onMore: () -> Unit) {
    val cursors by extras.cursors.collectAsState()
    val busy by extras.busy.collectAsState()
    if (key in cursors) {
        OutlinedButton(onClick = onMore, enabled = key !in busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.load_more))
        }
    }
}

@Composable
internal fun ScreenList(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

private fun sizeText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "${(bytes * 10 / (1L shl 30)) / 10.0} GB"
    bytes >= 1L shl 20 -> "${bytes / (1L shl 20)} MB"
    else -> "${bytes / 1024} KB"
}

@Composable
internal fun MediaScreen(extras: ExtrasStateHolder, canWrite: Boolean, onUse: (PostSeed) -> Unit) {
    val media by extras.media.collectAsState()
    val usage by extras.mediaUsage.collectAsState()
    val busy by extras.busy.collectAsState()
    val pick = rememberMediaPicker { extras.upload(it) }
    var editing by remember { mutableStateOf<LibraryMedia?>(null) }
    var deleting by remember { mutableStateOf<LibraryMedia?>(null) }
    LaunchedEffect(extras) { extras.loadMedia() }

    ScreenList {
        item { ListStatus(extras, "media") { extras.loadMedia() } }
        item { ListStatus(extras, "media:upload", pick) }
        usage?.let { item { Text(stringResource(Res.string.media_usage, sizeText(it.usedBytes), sizeText(it.limitBytes), it.count)) } }
        if (canWrite) {
            item {
                ActionButton(
                    stringResource(Res.string.upload_media),
                    "media:upload" !in busy,
                    pick,
                    Icons.Filled.AddPhotoAlternate,
                    loading = "media:upload" in busy,
                )
            }
        }
        if (media.isEmpty() && "media" !in busy) item { Text(stringResource(Res.string.media_empty)) }
        items(media, key = { it.id }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item.previewUrl?.let {
                            AsyncImage(model = it, contentDescription = item.altText, modifier = Modifier.size(72.dp))
                        }
                        Column {
                            Text(item.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOfNotNull(
                                    if (item.isVideo) stringResource(Res.string.video) else null,
                                    sizeText(item.size),
                                    stringResource(Res.string.media_used, item.usedCount),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            if (item.altText.isNotBlank()) Text(item.altText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (canWrite) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconTextButton(stringResource(Res.string.use_in_post), Icons.Filled.Add, {
                                onUse(PostSeed("", listOf(item.asDraftMedia())))
                            })
                            IconTextButton(stringResource(Res.string.alt_text), Icons.Filled.Edit, { editing = item })
                            IconTextButton(stringResource(Res.string.delete), Icons.Filled.Delete, { deleting = item })
                        }
                    }
                }
            }
        }
        item { LoadMore(extras, "media") { extras.loadMedia(more = true) } }
    }

    editing?.let { item ->
        var text by remember(item.id) { mutableStateOf(item.altText) }
        FormDialog(stringResource(Res.string.alt_text), true, { extras.setAltText(item.id, text); editing = null }, { editing = null }) {
            Field(text, stringResource(Res.string.alt_text), { text = it }, lines = 3)
        }
    }
    deleting?.let { item ->
        ConfirmDialog(
            stringResource(Res.string.delete_media_title),
            stringResource(Res.string.delete_media_body),
            stringResource(Res.string.delete),
            { extras.deleteMedia(item.id) },
            { deleting = null },
        )
    }
}

/** What the idea editor is working on: an existing idea, or a new one in [columnId]. */
private class IdeaEdit(val id: String?, val columnId: String, val text: String)

@Composable
internal fun IdeasScreen(extras: ExtrasStateHolder, canWrite: Boolean, onUse: (PostSeed) -> Unit) {
    val board by extras.board.collectAsState()
    val busy by extras.busy.collectAsState()
    var ideaEdit by remember { mutableStateOf<IdeaEdit?>(null) }
    var columnEdit by remember { mutableStateOf<IdeaColumn?>(null) }
    var newColumn by remember { mutableStateOf(false) }
    var deletingIdea by remember { mutableStateOf<Idea?>(null) }
    var deletingColumn by remember { mutableStateOf<IdeaColumn?>(null) }
    LaunchedEffect(extras) { extras.refreshBoard() }

    ScreenList {
        item { ListStatus(extras, "ideas") { extras.refreshBoard() } }
        if (canWrite) {
            item {
                ActionButton(stringResource(Res.string.add_column), true, { newColumn = true }, Icons.Filled.Add, outlined = true)
            }
        }
        board.forEach { column ->
            item(key = "column-${column.id}") {
                Row {
                    Text(
                        "${column.name} (${column.ideas.size})",
                        modifier = Modifier.weight(1f).padding(top = 12.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (canWrite) {
                        TextButton(onClick = { columnEdit = column }) { Text(stringResource(Res.string.rename)) }
                        if (board.size > 1) {
                            TextButton(onClick = { deletingColumn = column }) { Text(stringResource(Res.string.delete)) }
                        }
                    }
                }
            }
            items(column.ideas, key = { "idea-${it.id}" }) { idea ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(idea.text.ifBlank { stringResource(Res.string.no_text) })
                        if (idea.media.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                idea.media.forEach { MediaThumbnail(it, null, size = 64) }
                            }
                        }
                        if (idea.usedInPosts > 0) {
                            Text(
                                stringResource(Res.string.media_used, idea.usedInPosts),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (canWrite) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconTextButton(stringResource(Res.string.use_in_post), Icons.Filled.Add, {
                                    // The board may hold only the start of the text.
                                    extras.openIdea(idea.id) { full -> onUse(full.asSeed()) }
                                }, enabled = "idea:${idea.id}" !in busy)
                                IconTextButton(stringResource(Res.string.edit), Icons.Filled.Edit, {
                                    extras.openIdea(idea.id) { full -> ideaEdit = IdeaEdit(full.id, full.columnId, full.text) }
                                })
                                IconTextButton(stringResource(Res.string.delete), Icons.Filled.Delete, { deletingIdea = idea })
                            }
                            ChoiceDropdown(
                                label = stringResource(Res.string.move_to),
                                options = board.map { it.id to it.name },
                                selectedValue = column.id,
                                onSelected = { if (it != column.id) extras.moveIdea(idea.id, it) },
                            )
                        }
                    }
                }
            }
            if (canWrite) {
                item(key = "add-${column.id}") {
                    TextButton(onClick = { ideaEdit = IdeaEdit(null, column.id, "") }) {
                        Text(stringResource(Res.string.add_idea))
                    }
                }
            }
        }
    }

    ideaEdit?.let { edit ->
        var text by remember(edit) { mutableStateOf(edit.text) }
        FormDialog(
            stringResource(if (edit.id == null) Res.string.add_idea else Res.string.edit),
            text.isNotBlank() && "idea:save" !in busy,
            { extras.saveIdea(edit.id, text, edit.columnId) { ideaEdit = null } },
            { ideaEdit = null },
        ) { Field(text, stringResource(Res.string.text), { text = it }, lines = 4) }
    }
    if (newColumn || columnEdit != null) {
        val column = columnEdit
        var name by remember(column) { mutableStateOf(column?.name.orEmpty()) }
        val close = { newColumn = false; columnEdit = null }
        FormDialog(
            stringResource(if (column == null) Res.string.add_column else Res.string.rename),
            name.isNotBlank() && "column:save" !in busy,
            { extras.saveColumn(column?.id, name.trim(), close) },
            close,
        ) { Field(name, stringResource(Res.string.name), { name = it }) }
    }
    deletingIdea?.let { idea ->
        ConfirmDialog(
            stringResource(Res.string.delete_idea_title),
            stringResource(Res.string.delete_idea_body),
            stringResource(Res.string.delete),
            { extras.deleteIdea(idea.id) },
            { deletingIdea = null },
        )
    }
    deletingColumn?.let { column ->
        // Ideas in a deleted column move to its neighbour rather than being lost.
        val target = board.firstOrNull { it.id != column.id }
        ConfirmDialog(
            stringResource(Res.string.delete_column_title, column.name),
            if (column.ideas.isEmpty()) {
                stringResource(Res.string.delete_column_empty)
            } else {
                stringResource(Res.string.delete_column_move, target?.name.orEmpty())
            },
            stringResource(Res.string.delete),
            { extras.deleteColumn(column.id, target?.id.takeIf { column.ideas.isNotEmpty() }) },
            { deletingColumn = null },
        )
    }
}

private fun Idea.asSeed() = PostSeed(
    content = text,
    media = media.filterNot { it.removed }.map {
        val mimeType = if (it.isVideo) "video/mp4" else "image/jpeg"
        DraftMedia("library:${it.id}", if (it.isVideo) "video" else "photo", mimeType, 0, mediaId = it.id)
    },
    ideaId = id,
)
