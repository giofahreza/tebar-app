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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.resources.*

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import kotlin.time.Instant
import us.qif.contentai.tebar.state.UiMessage

/** The list layout every screen uses: progress, a retry notice, when it was last updated, then content. */
@Composable
internal fun ScreenList(
    loading: Boolean,
    error: UiMessage?,
    onRetry: () -> Unit,
    updatedAt: Instant? = null,
    showUpdated: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val errorText = error?.asText()
    val updatedText = if (showUpdated) lastUpdatedText(updatedAt) else null
    val retry = stringResource(Res.string.retry)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (loading) item(key = "progress") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        errorText?.let { message ->
            item(key = "error") {
                InlineActionNotice(message = message, actionLabel = retry, actionIcon = Icons.Filled.Refresh, onAction = onRetry)
            }
        }
        updatedText?.let { item(key = "updated") { Hint(it) } }
        content()
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun LoadMoreButton(enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(Res.string.load_more))
    }
}

@Composable
internal fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

data class Field(
    val label: String,
    val initial: String = "",
    val lines: Int = 1,
    val required: Boolean = true,
    val maxLength: Int = Int.MAX_VALUE,
)

/** A small form in a dialog. It stays open until [onDismiss], so a failed save keeps the text. */
@Composable
internal fun FormDialog(
    title: String,
    fields: List<Field>,
    saving: Boolean,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
) {
    var values by rememberSaveable { mutableStateOf(ArrayList(fields.map { it.initial })) }
    val complete = fields.indices.all { !fields[it].required || values[it].isNotBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields.forEachIndexed { index, field ->
                    OutlinedTextField(
                        value = values[index],
                        onValueChange = { new ->
                            values = ArrayList(values).also { it[index] = new.take(field.maxLength) }
                        },
                        label = { Text(field.label) },
                        singleLine = field.lines == 1,
                        minLines = field.lines,
                        maxLines = if (field.lines == 1) 1 else 8,
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(values) }, enabled = complete && !saving) { Text(stringResource(Res.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

internal fun sizeText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "${oneDecimal(bytes.toDouble() / (1L shl 30))} GB"
    bytes >= 1L shl 20 -> "${oneDecimal(bytes.toDouble() / (1L shl 20))} MB"
    else -> "${(bytes + 1023) / 1024} KB"
}

internal fun oneDecimal(value: Double): String {
    val tenths = kotlin.math.round(value * 10).toLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${kotlin.math.abs(tenths % 10)}"
}

/** "followers_count" reads as "Followers count". */
internal fun readable(apiName: String): String =
    apiName.lowercase().replace('_', ' ').replace('.', ' ').replaceFirstChar(Char::uppercase)

/** Whether this key may delete. A suspended user can delete but not create or change. */
internal val LocalCanDelete = staticCompositionLocalOf { false }

/** Why writing is off. A user who may still delete is suspended, not holding a read-only key. */
@Composable
internal fun readOnlyText() =
    stringResource(if (LocalCanDelete.current) Res.string.suspended_hint else Res.string.read_only)
