package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ContentStateHolder
import us.qif.contentai.tebar.state.PostFilter

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun PostsScreen(
    content: ContentStateHolder,
    onPost: (String) -> Unit,
    refreshTick: Int,
    canWrite: Boolean,
    search: String?,
    onSearch: (String?) -> Unit,
    onCreate: () -> Unit,
) {
    val posts by content.posts.collectAsState()
    val accounts by content.accounts.collectAsState()
    val busy by content.busy.collectAsState()
    val errors by content.errors.collectAsState()
    val cursors by content.cursors.collectAsState()
    var filter by rememberSaveable { mutableStateOf(PostFilter.All) }
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }

    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(content, filter, refreshTick) {
        val forced = refreshTick != lastTick.value
        lastTick.value = refreshTick
        content.refreshPosts(filter, forced)
    }

    val statuses = filter.statuses.map { status -> PostStatus.entries.first { it.name.equals(status, ignoreCase = true) } }
    val visible = posts.orEmpty()
        .filter { it.status in statuses || (filter == PostFilter.All && it.status == PostStatus.Publishing) }
        .filter { post -> accountId == null || post.targets.any { it.accountId == accountId } }
        .filter { post -> post.matches(search) }
        // Scheduled posts read soonest first, everything else newest first.
        .let { list -> if (filter == PostFilter.Scheduled) list.sortedBy(Post::effectiveAt) else list }
    val key = "posts:${filter.name}"
    // Statuses are fetched in order, so the last one carries the time of the last complete refresh.
    val updatedAt by remember(filter) { content.lastSync("posts:${filter.statuses.last()}") }.collectAsState(null)

    Column(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
            search?.let { SearchField(it, onSearch) { onSearch(null) } }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PostFilter.entries.forEach { option ->
                    Pill(option.label(), selected = option == filter, round = true) { filter = option }
                }
            }
            AccountPicker(
                accounts = accounts,
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                includeAll = true,
                onSelect = { accountId = it?.id },
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        PullToRefreshBox(
            isRefreshing = key in busy,
            onRefresh = { content.refreshPosts(filter, force = true) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                errors[key]?.let { error ->
                    item {
                        InlineActionNotice(
                            message = error.asText() + "\n" + lastUpdatedText(updatedAt),
                            actionLabel = stringResource(Res.string.retry),
                            actionIcon = Icons.Filled.Refresh,
                            onAction = { content.refreshPosts(filter, force = true) },
                        )
                    }
                }
                if (posts != null && visible.isEmpty() && key !in busy) {
                    item {
                        BigEmptyState(
                            LineIcons.File,
                            stringResource(Res.string.posts_none_title),
                            stringResource(Res.string.posts_none_body),
                            modifier = Modifier.fillParentMaxHeight(1f),
                        ) {
                            if (canWrite) {
                                Pill(
                                    stringResource(Res.string.create_post),
                                    modifier = Modifier.padding(top = 16.dp),
                                    filled = true,
                                    leading = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    onClick = onCreate,
                                )
                            }
                        }
                    }
                }
                items(visible, key = { it.id }) { post -> PostCard(post) { onPost(post.id) } }
                if (content.hasMore(filter, cursors)) {
                    item {
                        OutlinedButton(
                            onClick = { content.loadMorePosts(filter) },
                            enabled = key !in busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(Res.string.load_more)) }
                    }
                }
            }
        }
    }
}

private fun Post.matches(search: String?): Boolean =
    search.isNullOrBlank() || content.contains(search.trim(), ignoreCase = true) ||
        targets.any { it.name.contains(search.trim(), ignoreCase = true) }

@Composable
private fun PostFilter.label(): String = stringResource(
    when (this) {
        PostFilter.All -> Res.string.filter_all
        PostFilter.Scheduled -> Res.string.filter_scheduled
        PostFilter.Drafts -> Res.string.filter_drafts
        PostFilter.Published -> Res.string.filter_published
        PostFilter.Failed -> Res.string.filter_failed
    },
)

@Composable
internal fun PostDetailScreen(
    content: ContentStateHolder,
    postId: String,
    onEdit: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val posts by content.posts.collectAsState()
    val canWrite by content.canWrite.collectAsState()
    val busy by content.busy.collectAsState()
    val errors by content.errors.collectAsState()
    var confirmCancel by remember { mutableStateOf(false) }

    LaunchedEffect(content, postId) { content.refreshPost(postId) }

    val post = posts?.firstOrNull { it.id == postId }
    if (post == null) {
        if (posts != null && "post:$postId" !in busy) {
            Text(stringResource(Res.string.post_missing), modifier = Modifier.padding(20.dp))
        }
        return
    }
    val managing = "manage:$postId" in busy

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if ("post:$postId" in busy || managing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        errors["post:$postId"]?.let {
            InlineActionNotice(
                message = it.asText(),
                actionLabel = stringResource(Res.string.retry),
                actionIcon = Icons.Filled.Refresh,
                onAction = { content.refreshPost(postId) },
            )
        }
        Text(post.status.label(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(displayTime(post.effectiveAt), style = MaterialTheme.typography.labelMedium)
        Text(post.content.ifBlank { stringResource(Res.string.no_text) }, style = MaterialTheme.typography.bodyLarge)
        if (post.media.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                post.media.forEach { media -> MediaThumbnail(media, content.thumbnailPath(media.id), size = 96) }
            }
        }
        post.targets.forEach { target ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("${target.name} · ${target.platform}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (target.status == "pending") stringResource(Res.string.status_pending)
                        else PostStatus.entries.firstOrNull { it.name.equals(target.status, ignoreCase = true) }?.label()
                            ?: target.status,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (target.status == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    target.content?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (target.waitingUntil != null) {
                        Text(stringResource(Res.string.waiting_platform), style = MaterialTheme.typography.bodySmall)
                    } else {
                        target.errorMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    target.permalink?.let { url ->
                        IconTextButton(
                            label = stringResource(Res.string.open_post),
                            icon = Icons.AutoMirrored.Filled.OpenInNew,
                            onClick = { onOpenUrl(url) },
                        )
                    }
                }
            }
        }
        val canDelete = LocalCanDelete.current
        if (canWrite || canDelete) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canWrite && post.canEdit) {
                    ActionButton(stringResource(Res.string.edit), !managing, onEdit, Icons.Filled.Edit)
                }
                if (canWrite && post.canRetry) {
                    ActionButton(
                        stringResource(Res.string.retry_failed),
                        !managing,
                        { content.retryPost(post.id) },
                        Icons.Filled.Refresh,
                        outlined = true,
                    )
                }
                if (canDelete && post.canCancel) {
                    ActionButton(
                        stringResource(Res.string.cancel_post),
                        !managing,
                        { confirmCancel = true },
                        Icons.Filled.Delete,
                        outlined = true,
                    )
                }
            }
        }
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(stringResource(Res.string.cancel_post_title)) },
            text = { Text(stringResource(Res.string.cancel_post_body)) },
            confirmButton = {
                TextButton(onClick = { confirmCancel = false; content.cancelPost(post.id) }) {
                    Text(stringResource(Res.string.cancel_post))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancel = false }) { Text(stringResource(Res.string.keep_post)) }
            },
        )
    }
}
