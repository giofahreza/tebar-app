package us.qif.contentai.tebar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.OutgoingFile
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.LibraryStateHolder

/**
 * The chosen files of one [slot] with a way to add more, from the media library or
 * the phone. With [imagesOnly], videos cannot be chosen.
 */
@Composable
internal fun AttachSection(
    library: LibraryStateHolder,
    slot: String,
    enabled: Boolean,
    label: String,
    imagesOnly: Boolean = false,
    single: Boolean = false,
) {
    val attached by library.attached.collectAsState()
    val busy by library.busy.collectAsState()
    val errors by library.errors.collectAsState()
    val chosen = attached[slot].orEmpty()
    var choosing by remember { mutableStateOf(false) }
    val uploading = "attach:$slot" in busy

    fun choose(attachment: OutgoingFile) {
        if (single && chosen.none { it.id == attachment.id }) library.clearAttachments(slot)
        library.toggleAttachment(slot, attachment)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        IconTextButton(label, Icons.Filled.AttachFile, { if (enabled) choosing = true })
        if (chosen.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chosen.forEach { file ->
                    InputChip(
                        selected = false,
                        onClick = { library.toggleAttachment(slot, file) },
                        enabled = enabled,
                        label = { Text(file.name) },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.remove_media, file.name))
                        },
                    )
                }
            }
        }
        if (uploading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        errors["attach:$slot"]?.let { Text(it.asText(), color = MaterialTheme.colorScheme.error) }
    }

    if (choosing) {
        val media by library.media.collectAsState()
        val cursors by library.cursors.all.collectAsState()
        val pick = rememberMediaPicker(library::reportSkipped) { picked ->
            val wanted = picked.filter { !imagesOnly || !it.mimeType.startsWith("video/") }
            library.attachPicked(slot, if (single) wanted.take(1) else wanted)
            // Copies that are not wanted here would otherwise stay on the phone.
            library.deletePicked((picked - (if (single) wanted.take(1) else wanted).toSet()).map { it.path })
            choosing = false
        }
        LaunchedEffect(library) { library.loadMedia() }
        val choices = media.filter { it.ready && (!imagesOnly || !it.isVideo) }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(label) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    item { TextButton(onClick = pick) { Text(stringResource(Res.string.attach_from_phone)) } }
                    if ("media" in busy) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                    if (choices.isEmpty() && "media" !in busy) item { Hint(stringResource(Res.string.media_empty)) }
                    items(choices, key = { it.id }) { item ->
                        val file = OutgoingFile(item.id, item.name, item.isVideo)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { choose(file) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(chosen.any { it.id == item.id }, onCheckedChange = { choose(file) })
                            Text(item.name)
                        }
                    }
                    if ("media" in cursors) item { LoadMoreButton("media" !in busy) { library.loadMedia(more = true) } }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(Res.string.ok)) } },
        )
    }
}
