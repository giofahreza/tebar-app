package us.qif.contentai.tebar.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ContentStateHolder

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun HomeScreen(content: ContentStateHolder, onPost: (String) -> Unit, canWrite: Boolean, onCreate: () -> Unit) {
    val posts by content.posts.collectAsState()
    val accounts by content.accounts.collectAsState()
    val scheduled by content.scheduledCount.collectAsState()
    val needReply by content.openCommentCount.collectAsState()
    val busy by content.busy.collectAsState()
    val errors by content.errors.collectAsState()
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    val updatedAt by remember { content.lastSync("counts") }.collectAsState(null)

    LaunchedEffect(content) { content.refreshHome() }

    val recent = posts.orEmpty()
        .filter { it.status !in setOf(PostStatus.Draft, PostStatus.Scheduled, PostStatus.Canceled) }
        .filter { post -> accountId == null || post.targets.any { it.accountId == accountId } }
        .take(3)

    PullToRefreshBox(
        isRefreshing = "home" in busy,
        onRefresh = { content.refreshHome(force = true) },
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        errors["home"]?.let { error ->
            item {
                InlineActionNotice(
                    message = error.asText() + "\n" + lastUpdatedText(updatedAt),
                    actionLabel = stringResource(Res.string.retry),
                    actionIcon = Icons.Filled.Refresh,
                    onAction = { content.refreshHome(force = true) },
                )
            }
        }
        items(accounts.filter { it.needsReconnect }, key = { "reconnect-${it.id}" }) { account ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Text(
                    stringResource(Res.string.home_reconnect, account.label()),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item {
            val statuses = posts.orEmpty().map { it.status }
            StatusCard(
                scheduledCount = scheduled,
                needReply = needReply,
                published = statuses.count { it == PostStatus.Published },
                scheduled = statuses.count { it == PostStatus.Scheduled },
                failed = statuses.count { it == PostStatus.Failed || it == PostStatus.Partial },
                total = statuses.size,
            )
        }
        item {
            AccountPicker(
                accounts = accounts,
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                includeAll = true,
                onSelect = { accountId = it?.id },
            )
        }
        item { Text(stringResource(Res.string.home_recent_posts), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        if (posts != null && recent.isEmpty()) {
            item {
                Panel {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CalendarIllustration()
                        Text(stringResource(Res.string.home_no_recent_title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        if (canWrite) {
                            Pill(
                                stringResource(Res.string.home_first_post),
                                leading = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = onCreate,
                            )
                        }
                    }
                }
            }
        }
        items(recent, key = { it.id }) { post -> PostCard(post) { onPost(post.id) } }
    }
    }
}

@Composable
private fun StatusCard(
    scheduledCount: Int?,
    needReply: Int?,
    published: Int,
    scheduled: Int,
    failed: Int,
    total: Int,
) {
    val other = (total - published - scheduled - failed).coerceAtLeast(0)
    val chartDescription = stringResource(Res.string.home_chart_description, published, scheduled, failed, other, total)
    Panel {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(Res.string.overview), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                OverviewTile(Icons.Outlined.Schedule, stringResource(Res.string.home_scheduled), scheduledCount, Modifier.weight(1f))
                OverviewTile(Icons.Outlined.ChatBubbleOutline, stringResource(Res.string.home_need_reply), needReply, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.home_posts_on_phone, total),
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                )
                // How much of what is on the phone has been published.
                CircularProgressIndicator(
                    progress = { if (total == 0) 0.75f else published.toFloat() / total },
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeWidth = 3.dp,
                    gapSize = 0.dp,
                )
            }
            val segments = listOf(
                Triple(Res.string.status_published, published, SuccessColor),
                Triple(Res.string.status_scheduled, scheduled, MaterialTheme.colorScheme.tertiary),
                Triple(Res.string.status_failed, failed, MaterialTheme.colorScheme.error),
            )
            Row(
                modifier = Modifier.fillMaxWidth()
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .semantics { contentDescription = chartDescription },
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                segments.forEach { (_, count, color) -> Segment(count, color) }
                Segment(other, MaterialTheme.colorScheme.outline)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                segments.forEach { (label, count, color) ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).background(color, CircleShape))
                        Text("${stringResource(label)} $count", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewTile(icon: ImageVector, label: String, value: Int?, modifier: Modifier) {
    Row(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant, ControlShape).padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value?.toString() ?: "—", fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Segment(count: Int, color: Color) {
    if (count > 0) {
        Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(color, RoundedCornerShape(8.dp)))
    }
}
