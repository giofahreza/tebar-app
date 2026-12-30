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

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import us.qif.contentai.tebar.model.Idea
import us.qif.contentai.tebar.model.IdeaColumn
import us.qif.contentai.tebar.state.LibraryStateHolder

/** The ideas board, one column at a time so it fits a phone. */
@Composable
internal fun IdeasScreen(
    library: LibraryStateHolder,
    canWrite: Boolean,
    refreshTick: Int,
    hasUnsentPost: () -> Boolean,
    onWritePost: (Idea) -> Unit,
) {
    val board by library.board.collectAsState()
    val busy by library.busy.collectAsState()
    val errors by library.errors.collectAsState()
    val updatedAt by library.boardUpdatedAt.collectAsState()
    var columnId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Idea?>(null) }
    var deleting by remember { mutableStateOf<Idea?>(null) }
    var replacing by remember { mutableStateOf<Idea?>(null) }
    var columnForm by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingColumn by rememberSaveable { mutableStateOf(false) }

    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(library, refreshTick) {
        val forced = refreshTick != lastTick.value
        lastTick.value = refreshTick
        library.refreshBoard(forced)
    }

    val columns = board.orEmpty()
    val column = columns.firstOrNull { it.id == columnId } ?: columns.firstOrNull()
    val working = "ideas" in busy
    val write = { idea: Idea ->
        library.whenComplete(idea) { if (hasUnsentPost()) replacing = it else onWritePost(it) }
    }

    val mayDelete = LocalCanDelete.current
    ScreenList(working, errors["ideas"], { library.refreshBoard(true) }, updatedAt, showUpdated = true) {
        if (column != null) {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    columns.forEach { option ->
                        FilterChip(
                            selected = option.id == column.id,
                            onClick = { columnId = option.id },
                            label = { Text("${option.name} (${option.ideas.size})") },
                        )
                    }
                }
            }
            if (!canWrite && mayDelete && columns.size > 1) {
                item { IconTextButton(stringResource(Res.string.column_delete), Icons.Filled.Delete, { deletingColumn = true }) }
            }
            if (canWrite) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(stringResource(Res.string.idea_new), !working, { adding = true }, Icons.Filled.Add)
                        IconTextButton(stringResource(Res.string.column_new), Icons.Filled.Add, { columnForm = "" })
                        IconTextButton(stringResource(Res.string.column_rename), Icons.Filled.Edit, { columnForm = column.id })
                        if (columns.size > 1) {
                            IconTextButton(stringResource(Res.string.column_delete), Icons.Filled.Delete, { deletingColumn = true })
                        }
                    }
                }
            }
            if (column.ideas.isEmpty()) {
                item { ActionEmptyState(icon = Icons.Filled.Lightbulb, title = stringResource(Res.string.ideas_empty)) }
            }
            items(column.ideas.size, key = { column.ideas[it].id }) { index ->
                val idea = column.ideas[index]
                IdeaCard(
                    idea = idea,
                    canWrite = canWrite && !working,
                    columns = columns.filter { it.id != column.id },
                    onWrite = { write(idea) },
                    onEdit = { library.whenComplete(idea) { editing = it } },
                    onDelete = { deleting = idea },
                    onMove = { target -> library.moveIdea(idea.id, columnId = target) },
                    onUp = if (index > 0) ({ library.moveIdea(idea.id, beforeId = column.ideas[index - 1].id) }) else null,
                    onDown = if (index < column.ideas.lastIndex) {
                        { library.moveIdea(idea.id, afterId = column.ideas[index + 1].id) }
                    } else {
                        null
                    },
                )
            }
        }
    }

    val error = errors["ideas"]?.asText()
    if (adding && column != null) {
        FormDialog(
            title = stringResource(Res.string.idea_new),
            fields = listOf(Field(stringResource(Res.string.text), lines = 4, maxLength = 5000)),
            saving = working,
            onSave = { library.createIdea(it[0], column.id) { adding = false } },
            onDismiss = { adding = false },
            error = error,
        )
    }
    editing?.let { idea ->
        FormDialog(
            title = stringResource(Res.string.idea_edit),
            fields = listOf(Field(stringResource(Res.string.text), idea.text, lines = 4, required = idea.media.isEmpty(), maxLength = 5000)),
            saving = working,
            onSave = { library.updateIdea(idea.id, it[0]) { editing = null } },
            onDismiss = { editing = null },
            error = error,
        )
    }
    columnForm?.let { id ->
        FormDialog(
            title = stringResource(if (id.isEmpty()) Res.string.column_new else Res.string.column_rename),
            fields = listOf(
                Field(stringResource(Res.string.name), columns.firstOrNull { it.id == id }?.name.orEmpty(), maxLength = 50),
            ),
            saving = working,
            onSave = {
                if (id.isEmpty()) library.createColumn(it[0]) else library.renameColumn(id, it[0])
                columnForm = null
            },
            onDismiss = { columnForm = null },
        )
    }
    deleting?.let { idea ->
        ConfirmDialog(
            title = stringResource(Res.string.idea_delete_title),
            body = idea.text.take(200),
            confirm = stringResource(Res.string.delete),
            onConfirm = { library.deleteIdea(idea.id) },
            onDismiss = { deleting = null },
        )
    }
    replacing?.let { idea ->
        ConfirmDialog(
            title = stringResource(Res.string.replace_post_title),
            body = stringResource(Res.string.replace_post_body),
            confirm = stringResource(Res.string.replace),
            onConfirm = { onWritePost(idea) },
            onDismiss = { replacing = null },
        )
    }
    if (deletingColumn && column != null) {
        if (column.ideas.isEmpty()) {
            ConfirmDialog(
                title = stringResource(Res.string.column_delete),
                body = column.name,
                confirm = stringResource(Res.string.delete),
                onConfirm = { library.deleteColumn(column.id, null) },
                onDismiss = { deletingColumn = false },
            )
        } else {
            // A column with cards can only go if they move elsewhere.
            AlertDialog(
                onDismissRequest = { deletingColumn = false },
                title = { Text(stringResource(Res.string.column_delete_move)) },
                text = {
                    Column {
                        columns.filter { it.id != column.id }.forEach { target ->
                            TextButton(onClick = {
                                deletingColumn = false
                                library.deleteColumn(column.id, target.id)
                            }) { Text(target.name) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { deletingColumn = false }) { Text(stringResource(Res.string.cancel)) } },
            )
        }
    }
}

@Composable
private fun IdeaCard(
    idea: Idea,
    canWrite: Boolean,
    columns: List<IdeaColumn>,
    onWrite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: (String) -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (idea.text.isNotBlank()) Text(idea.text, style = MaterialTheme.typography.bodyMedium, maxLines = 6)
            if (idea.media.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    idea.media.forEach { MediaThumbnail(it, localPath = null, size = 72) }
                }
            }
            if (idea.usedInPosts > 0) Hint(stringResource(Res.string.media_used, idea.usedInPosts))
            val mayDelete = LocalCanDelete.current
            if (!canWrite && mayDelete) {
                IconTextButton(stringResource(Res.string.delete), Icons.Filled.Delete, onDelete)
            }
            if (canWrite) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTextButton(stringResource(Res.string.idea_write_post), Icons.AutoMirrored.Filled.Send, onWrite)
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    onUp?.let { IconButton(onClick = it) { Icon(Icons.Filled.ArrowUpward, stringResource(Res.string.move_up)) } }
                    onDown?.let { IconButton(onClick = it) { Icon(Icons.Filled.ArrowDownward, stringResource(Res.string.move_down)) } }
                    androidx.compose.foundation.layout.Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(Res.string.more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(Res.string.edit)) }, onClick = { menu = false; onEdit() })
                            columns.forEach { column ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.move_to, column.name)) },
                                    onClick = { menu = false; onMove(column.id) },
                                )
                            }
                            DropdownMenuItem(text = { Text(stringResource(Res.string.delete)) }, onClick = { menu = false; onDelete() })
                        }
                    }
                }
            }
        }
    }
}
