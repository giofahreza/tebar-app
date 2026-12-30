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

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material3.LinearProgressIndicator
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.ContentScale
import us.qif.contentai.tebar.model.MediaItem
import us.qif.contentai.tebar.state.LibraryStateHolder

@Composable
internal fun MediaScreen(
    library: LibraryStateHolder,
    canWrite: Boolean,
    refreshTick: Int,
    onUse: (MediaItem) -> Unit,
) {
    val media by library.media.collectAsState()
    val usage by library.usage.collectAsState()
    val busy by library.busy.collectAsState()
    val errors by library.errors.collectAsState()
    val cursors by library.cursors.all.collectAsState()
    val updatedAt by library.mediaUpdatedAt.collectAsState()
    var deleting by remember { mutableStateOf<MediaItem?>(null) }

    LaunchedEffect(library, refreshTick) { library.loadMedia() }

    ScreenList("media" in busy, errors["media"], { library.loadMedia() }, updatedAt, showUpdated = true) {
        usage?.let { used ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.media_usage, sizeText(used.usedBytes), sizeText(used.limitBytes), used.count))
                    if (used.limitBytes > 0) {
                        LinearProgressIndicator(
                            progress = { (used.usedBytes.toFloat() / used.limitBytes).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        if (media.isEmpty() && "media" !in busy) {
            item { ActionEmptyState(icon = Icons.Filled.PermMedia, title = stringResource(Res.string.media_empty)) }
        }
        items(media.size, key = { media[it].id }) { index ->
            val item = media[index]
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = item.previewUrl,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp),
                            contentScale = ContentScale.Crop,
                        )
                        Column {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Hint(
                                listOfNotNull(
                                    if (item.isVideo) stringResource(Res.string.video) else null,
                                    sizeText(item.sizeBytes),
                                    stringResource(Res.string.media_used, item.usedCount),
                                ).joinToString(" · "),
                            )
                            item.deletesAt?.let { Hint(stringResource(Res.string.media_deletes, displayTime(it))) }
                            errors["media:${item.id}"]?.let {
                                Text(it.asText(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    val canDelete = LocalCanDelete.current
                    if (canWrite || canDelete) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (canWrite && item.ready) {
                                ActionButton(stringResource(Res.string.media_add_to_post), true, { onUse(item) }, Icons.Filled.Add)
                            }
                            if (canDelete) {
                                ActionButton(
                                    stringResource(Res.string.delete),
                                    "media:${item.id}" !in busy,
                                    { deleting = item },
                                    Icons.Filled.Delete,
                                    outlined = true,
                                )
                            }
                        }
                    }
                }
            }
        }
        if ("media" in cursors) item { LoadMoreButton("media" !in busy) { library.loadMedia(more = true) } }
    }

    deleting?.let { item ->
        ConfirmDialog(
            title = stringResource(Res.string.media_delete_title),
            body = stringResource(Res.string.media_delete_body),
            confirm = stringResource(Res.string.delete),
            onConfirm = { library.deleteMedia(item.id) },
            onDismiss = { deleting = null },
        )
    }
}
