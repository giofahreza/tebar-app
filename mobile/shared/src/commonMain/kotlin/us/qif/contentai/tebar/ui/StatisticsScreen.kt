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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.model.AccountInsights
import us.qif.contentai.tebar.model.Metric
import us.qif.contentai.tebar.model.PostStat
import us.qif.contentai.tebar.state.GrowthStateHolder
import us.qif.contentai.tebar.state.InsightsQuery

private val ranges = listOf(7, 30, 90)

@Composable
internal fun StatisticsScreen(
    growth: GrowthStateHolder,
    accounts: List<Account>,
    refreshTick: Int,
    onOpenUrl: (String) -> Unit,
) {
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    var days by rememberSaveable { mutableStateOf(30) }
    val query = InsightsQuery(accountId, days)
    val summary by remember(query) { growth.summary(query) }.collectAsState(null)
    val posts by remember(query) { growth.postStats(query) }.collectAsState(null)
    val updatedAt by remember(query) { growth.insightsUpdatedAt(query) }.collectAsState(null)
    val busy by growth.busy.collectAsState()
    val errors by growth.errors.collectAsState()
    val key = "insights:${query.key}"
    val ids = accounts.map { it.id }

    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(growth, query, ids, refreshTick) {
        val forced = refreshTick != lastTick.value
        lastTick.value = refreshTick
        if (ids.isNotEmpty()) growth.refreshInsights(query, ids, forced)
    }

    ScreenList(key in busy, errors[key], { growth.refreshInsights(query, ids, true) }, updatedAt, showUpdated = true) {
        item {
            AccountPicker(
                accounts = accounts,
                selectedAccount = accounts.firstOrNull { it.id == accountId },
                onSelect = { accountId = it?.id },
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ranges.forEach { range ->
                    FilterChip(days == range, { days = range }, { Text(stringResource(Res.string.last_days, range)) })
                }
            }
        }
        val shown = summary?.accounts.orEmpty()
        if (shown.isEmpty() && key !in busy) item { Hint(stringResource(Res.string.statistics_empty)) }
        items(shown.size, key = { shown[it].accountId }) { AccountStatistics(shown[it]) }
        val top = summary?.topPosts.orEmpty()
        if (top.isNotEmpty()) {
            item { Text(stringResource(Res.string.top_posts), style = MaterialTheme.typography.titleMedium) }
            items(top.size) { PostStatCard(top[it], onOpenUrl) }
        }
        if (accountId != null && !posts.isNullOrEmpty()) {
            val list = posts.orEmpty()
            item { Text(stringResource(Res.string.account_posts), style = MaterialTheme.typography.titleMedium) }
            items(list.size) { PostStatCard(list[it], onOpenUrl) }
        }
    }
}

@Composable
private fun AccountStatistics(insights: AccountInsights) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${insights.name} · ${insights.platform}", style = MaterialTheme.typography.titleSmall)
            insights.posts?.let { Text(stringResource(Res.string.statistics_posts, it.toString())) }
            insights.engagementRate?.let { Text(stringResource(Res.string.statistics_engagement, oneDecimal(it))) }
            if (insights.metrics.isEmpty()) Hint(stringResource(Res.string.statistics_no_metrics))
            insights.metrics.forEach { MetricRow(it) }
        }
    }
}

@Composable
private fun MetricRow(metric: Metric) {
    val change = metric.changeRatio?.let { ratio -> (if (ratio >= 0) "+" else "") + oneDecimal(ratio * 100) + "%" }
    val label = readable(metric.name)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(
                listOfNotNull(oneDecimal(metric.value), change).joinToString("  "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Bars(metric.series, stringResource(Res.string.statistics_chart, label))
    }
}

/** A small bar chart of daily values. Nothing is drawn while every day is zero. */
@Composable
internal fun Bars(values: List<Double>, description: String) {
    val max = values.maxOrNull() ?: 0.0
    if (values.size < 2 || max <= 0) return
    Row(
        modifier = Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEach { value ->
            Box(
                Modifier.weight(1f)
                    .fillMaxHeight((value / max).toFloat().coerceIn(0.02f, 1f))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun PostStatCard(post: PostStat, onOpenUrl: (String) -> Unit) {
    val link = post.permalink?.takeIf { it.startsWith("https://") }
    Card(modifier = Modifier.fillMaxWidth().then(if (link == null) Modifier else Modifier.clickable { onOpenUrl(link) })) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(post.title.ifBlank { stringResource(Res.string.no_text) }, maxLines = 2)
            if (post.numbers.isNotEmpty()) Hint(post.numbers.joinToString(" · ") { "${readable(it.first)} ${it.second}" })
        }
    }
}
