package us.qif.contentai.tebar.ui

import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.PostMedia
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.resources.*

internal fun Account.label(): String = "$name · $platform"

@Composable
internal fun InlineActionNotice(
    message: String,
    actionLabel: String,
    actionIcon: ImageVector,
    onAction: () -> Unit,
    loading: Boolean = false,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(
                message,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodySmall,
            )
            IconButton(onClick = onAction, enabled = !loading) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(actionIcon, contentDescription = actionLabel)
                }
            }
        }
    }
}

@Composable
internal fun AccountPicker(
    accounts: List<Account>,
    selectedAccount: Account?,
    onSelect: (Account?) -> Unit,
    includeAll: Boolean = true,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(modifier = modifier) {
        val shown = if (selectedAccount != null) listOf(selectedAccount.platform) else accounts.map { it.platform }.distinct().take(3)
        Row(
            modifier = Modifier.then(if (compact) Modifier else Modifier.fillMaxWidth())
                .clip(ControlShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, ControlShape)
                .clickable(role = Role.Button) { expanded = true }
                .height(36.dp)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (compact) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            } else {
                shown.forEach { PlatformLogo(it) }
            }
            Text(
                selectedAccount?.label() ?: stringResource(Res.string.all_accounts),
                modifier = if (compact) Modifier else Modifier.weight(1f).padding(start = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (!compact) Icon(Icons.Filled.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (includeAll) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.all_accounts)) },
                    leadingIcon = { Icon(Icons.Filled.FilterList, contentDescription = null) },
                    onClick = { expanded = false; onSelect(null) },
                )
            }
            accounts.forEach { account ->
                DropdownMenuItem(
                    text = { Text(account.label()) },
                    leadingIcon = { PlatformLogo(account.platform) },
                    onClick = { expanded = false; onSelect(account) },
                )
            }
        }
    }
}

@Composable
internal fun StatisticCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    progressDescription: String? = null,
    progressColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = valueColor)
            progress?.let { progressValue ->
                LinearProgressIndicator(
                    progress = { progressValue.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).then(
                        progressDescription?.let { description ->
                            Modifier.semantics { contentDescription = description }
                        } ?: Modifier,
                    ),
                    color = progressColor,
                )
            }
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
internal fun ActionButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    outlined: Boolean = false,
    loading: Boolean = false,
) {
    if (outlined) {
        OutlinedButton(onClick = onClick, enabled = enabled) {
            if (loading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.size(7.dp))
            Text(label)
        }
    } else {
        Button(onClick = onClick, enabled = enabled) {
            if (loading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.size(7.dp))
            Text(label)
        }
    }
}

@Composable
internal fun ActionEmptyState(
    icon: ImageVector,
    title: String,
    description: String? = null,
    actionLabel: String? = null,
    actionIcon: ImageVector? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(title, style = MaterialTheme.typography.titleMedium)
            description?.takeIf(String::isNotBlank)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            if (actionLabel != null && actionIcon != null && onAction != null) {
                ActionButton(
                    label = actionLabel,
                    enabled = true,
                    onClick = onAction,
                    icon = actionIcon,
                )
            }
        }
    }
}

@Composable
internal fun IconTextButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        Text(label, maxLines = 1)
    }
}

@Composable
internal fun ChoiceDropdown(
    label: String,
    options: List<Pair<String, String>>,
    selectedValue: String,
    onSelected: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    options.firstOrNull { it.first == selectedValue }?.second ?: selectedValue.ifBlank { label },
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                    maxLines = 1,
                )
                Icon(Icons.Filled.ExpandMore, contentDescription = null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { expanded = false; onSelected(value) },
                )
            }
        }
    }
}

@Composable
internal fun Avatar(url: String?, size: Int = 32) {
    AsyncImage(
        model = url,
        contentDescription = null,
        modifier = Modifier.size(size.dp).clip(CircleShape),
        contentScale = ContentScale.Crop,
    )
}

/** Prefers the copy kept on the phone, because Tebar removes published media. */
@Composable
internal fun MediaThumbnail(media: PostMedia, localPath: String?, size: Int) {
    val model = localPath ?: media.previewUrl?.takeUnless { media.removed }
    if (model != null) {
        AsyncImage(
            model = model,
            contentDescription = if (media.isVideo) stringResource(Res.string.video) else null,
            modifier = Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
    } else {
        Text(
            stringResource(if (media.removed) Res.string.media_removed else Res.string.video),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun PostCard(post: Post, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    post.targets.joinToString { it.name },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    post.status.label(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (post.status == PostStatus.Failed || post.status == PostStatus.Partial) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
            Text(
                post.content.ifBlank { stringResource(Res.string.no_text) },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                displayTime(post.effectiveAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
