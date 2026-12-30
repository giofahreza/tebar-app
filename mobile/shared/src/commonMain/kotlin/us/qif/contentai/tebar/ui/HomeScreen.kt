package us.qif.contentai.tebar.ui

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
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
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
internal fun HomeScreen(
    content: ContentStateHolder,
    onPost: (String) -> Unit,
    onStatistics: () -> Unit,
    onCalendar: () -> Unit,
) {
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if ("home" in busy) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        errors["home"]?.let { error ->
            item {
                InlineActionNotice(
                    message = error.asText(),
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
        item { IconTextButton(stringResource(Res.string.statistics), Icons.Filled.BarChart, onStatistics) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.home_recent_posts),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                IconTextButton(
                    label = stringResource(Res.string.calendar),
                    icon = Icons.Filled.CalendarMonth,
                    onClick = onCalendar,
                )
            }
        }
        item {
            AccountPicker(
                accounts = accounts,
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                includeAll = true,
                onSelect = { accountId = it?.id },
            )
        }
        if (posts != null && recent.isEmpty()) {
            item { Text(stringResource(Res.string.home_no_recent_posts), modifier = Modifier.padding(8.dp)) }
        }
        items(recent, key = { it.id }) { post -> PostCard(post) { onPost(post.id) } }
        item {
            Text(
                lastUpdatedText(updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(Res.string.home_status), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatisticCard(stringResource(Res.string.home_scheduled), scheduledCount?.toString() ?: "—", Modifier.weight(1f))
                StatisticCard(stringResource(Res.string.home_need_reply), needReply?.toString() ?: "—", Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.home_total_cached),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(total.toString(), style = MaterialTheme.typography.labelLarge)
            }
            val segments = listOf(
                Triple(Res.string.status_published, published, MaterialTheme.colorScheme.primary),
                Triple(Res.string.status_scheduled, scheduled, MaterialTheme.colorScheme.tertiary),
                Triple(Res.string.status_failed, failed, MaterialTheme.colorScheme.error),
            )
            Row(
                modifier = Modifier.fillMaxWidth()
                    .height(10.dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                    .semantics { contentDescription = chartDescription },
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                segments.forEach { (_, count, color) -> Segment(count, color) }
                Segment(other, MaterialTheme.colorScheme.outline)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                segments.forEach { (label, count, color) ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(7.dp).background(color, CircleShape))
                        Text("${stringResource(label)} $count", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Segment(count: Int, color: Color) {
    if (count > 0) {
        Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(color, RoundedCornerShape(8.dp)))
    }
}
