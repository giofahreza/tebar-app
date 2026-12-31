package us.qif.contentai.tebar.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.isoDayNumber
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import kotlinx.datetime.number
import us.qif.contentai.tebar.model.Account
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.ContentStateHolder

private val calendarViewOptions = listOf(
    CalendarViewMode.Schedule,
    CalendarViewMode.History,
    CalendarViewMode.ThreeDays,
    CalendarViewMode.Day,
)

/** Kept by the app so that opening a post and coming back keeps the view and date. */
internal class CalendarViewState(today: LocalDate) {
    var anchorDate by mutableStateOf(today)
    var viewMode by mutableStateOf(CalendarViewMode.Month)
    var accountId by mutableStateOf<String?>(null)
}

internal fun today(): LocalDate = Clock.System.now().toLocalDateTime(deviceTimeZone).date

@Composable
@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class)
internal fun CalendarScreen(
    content: ContentStateHolder,
    view: CalendarViewState,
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
    val today = today()
    val anchorDate = view.anchorDate
    val viewMode = view.viewMode
    val zone = deviceTimeZone

    BackHandler(enabled = viewMode == CalendarViewMode.Day) {
        view.viewMode = CalendarViewMode.Month
    }

    val fetch = remember(anchorDate, viewMode, zone) {
        if (viewMode == CalendarViewMode.History) null else calendarFetchRange(anchorDate, viewMode, zone)
    }
    val lastTick = remember { mutableStateOf(refreshTick) }
    LaunchedEffect(content, fetch, refreshTick) {
        val forced = refreshTick != lastTick.value
        lastTick.value = refreshTick
        if (fetch == null) content.loadHistory() else content.refreshRange(fetch.first, fetch.second, forced)
    }
    val key = fetch?.let { "calendar:${it.first}:${it.second}" } ?: "history"
    val updatedAt by remember(fetch) { content.lastSync("range:${fetch?.first}:${fetch?.second}") }.collectAsState(null)

    val range = remember(anchorDate, viewMode) { calendarDateRange(anchorDate, viewMode) }
    val events = remember(posts, range, view.accountId, zone, search) {
        val found = posts.orEmpty().filter { search.isNullOrBlank() || it.content.contains(search.trim(), ignoreCase = true) }
        projectCalendarEvents(found, range, view.accountId, zone)
    }
    val eventsByDate = remember(events) { events.groupBy(CalendarEvent::date) }

    val refresh = {
        if (fetch == null) content.loadHistory() else content.refreshRange(fetch.first, fetch.second, true)
    }
    val accountPicker: @Composable (Boolean, Modifier) -> Unit = { compact, modifier ->
        AccountPicker(
            accounts = accounts,
            selectedAccount = accounts.firstOrNull { it.id == view.accountId },
            includeAll = true,
            compact = compact,
            onSelect = { account -> view.accountId = account?.id },
            modifier = modifier,
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        search?.let { SearchField(it, onSearch) { onSearch(null) } }
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tabs = listOf(CalendarViewMode.Month, CalendarViewMode.Week)
                SegmentedTabs(
                    tabs.map { calendarViewLabel(it) },
                    selected = tabs.indexOf(viewMode),
                ) { view.viewMode = tabs[it] }
                Spacer(Modifier.weight(1f))
                CalendarViewPicker(viewMode = viewMode, onSelect = { view.viewMode = it })
                accountPicker(true, Modifier)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        if (viewMode == CalendarViewMode.Month) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CalendarEventKind.entries.forEach { kind ->
                    CalendarMonthLegendItem(color = kind.color(), label = kind.label())
                }
            }
        }
        if (viewMode != CalendarViewMode.Month) Spacer(Modifier.height(8.dp))
        if (viewMode != CalendarViewMode.History) {
            CalendarDateToolbar(
                anchorDate = anchorDate,
                viewMode = viewMode,
                onPrevious = { view.anchorDate = moveCalendarAnchor(anchorDate, viewMode, -1) },
                onNext = { view.anchorDate = moveCalendarAnchor(anchorDate, viewMode, 1) },
                onToday = { view.anchorDate = today },
                onBackToMonth = { view.viewMode = CalendarViewMode.Month },
                onCreate = onCreate.takeIf { canWrite },
            )
        }
        accountPicker(false, Modifier.padding(horizontal = 14.dp, vertical = 4.dp))

        errors[key]?.let { error ->
            val updated = if (fetch != null) "\n" + lastUpdatedText(updatedAt) else ""
            InlineActionNotice(
                message = error.asText() + updated,
                actionLabel = stringResource(Res.string.retry),
                actionIcon = Icons.Filled.Refresh,
                onAction = { refresh() },
            )
        }

        if (viewMode == CalendarViewMode.ThreeDays || viewMode == CalendarViewMode.Week) {
            CalendarDateStrip(
                range = range,
                selectedDate = anchorDate,
                today = today,
                eventDates = eventsByDate.keys,
                onSelect = { view.anchorDate = it },
            )
        }

        val swipeThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
        PullToRefreshBox(
            isRefreshing = key in busy,
            onRefresh = { refresh() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(anchorDate, viewMode, swipeThresholdPx) {
                    var horizontalDrag = 0f
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            when {
                                horizontalDrag <= -swipeThresholdPx -> {
                                    view.anchorDate = moveCalendarAnchor(anchorDate, viewMode, 1)
                                }
                                horizontalDrag >= swipeThresholdPx -> {
                                    view.anchorDate = moveCalendarAnchor(anchorDate, viewMode, -1)
                                }
                            }
                            horizontalDrag = 0f
                        },
                        onDragCancel = { horizontalDrag = 0f },
                        onHorizontalDrag = { _, amount -> horizontalDrag += amount },
                    )
                },
        ) {
            if (posts == null) {
                androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (viewMode == CalendarViewMode.Month) {
                // The grid does not scroll, but it must report a pull so that it can be refreshed.
                BoxWithConstraints {
                    val height = maxHeight
                    Box(Modifier.verticalScroll(rememberScrollState()).height(height)) {
                        CalendarMonthGrid(
                            anchorDate = anchorDate,
                            today = today,
                            eventsByDate = eventsByDate,
                            onSelectDate = {
                                view.anchorDate = it
                                view.viewMode = CalendarViewMode.Day
                            },
                        )
                    }
                }
            } else {
                CalendarAgenda(
                    mode = viewMode,
                    events = events,
                    onPost = onPost,
                    onLoadMore = if (viewMode == CalendarViewMode.History && "history" in cursors) {
                        { content.loadHistory(more = true) }
                    } else {
                        null
                    },
                )
            }
        }
        }
    }
}

@Composable
private fun CalendarEventKind.color() = when (this) {
    CalendarEventKind.Published -> SuccessColor
    CalendarEventKind.Scheduled -> MaterialTheme.colorScheme.tertiary
    CalendarEventKind.Failed -> MaterialTheme.colorScheme.error
}

/** The month grid's dots are muted; on today's violet cell they are pale violet. */
private fun CalendarEventKind.dotColor(onToday: Boolean) = when {
    onToday -> Color(0xFFB9A6FF)
    this == CalendarEventKind.Failed -> Color(0xFFA8938A)
    else -> Color(0xFF7D8794)
}

@Composable
private fun CalendarEventKind.label() = stringResource(
    when (this) {
        CalendarEventKind.Published -> Res.string.calendar_legend_published
        CalendarEventKind.Scheduled -> Res.string.calendar_legend_scheduled
        CalendarEventKind.Failed -> Res.string.calendar_legend_failed
    },
)

@Composable
private fun CalendarMonthLegendItem(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CalendarDateToolbar(
    anchorDate: LocalDate,
    viewMode: CalendarViewMode,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onBackToMonth: () -> Unit,
    onCreate: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (viewMode == CalendarViewMode.Day) {
            IconButton(onClick = onBackToMonth) {
                Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(Res.string.calendar_back_to_month))
            }
        }
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = stringResource(Res.string.calendar_previous_period))
            }
            val todayLabel = stringResource(Res.string.calendar_today)
            Text(
                text = calendarPeriodLabel(anchorDate, viewMode),
                // Tapping the month or day name goes back to today.
                modifier = Modifier.weight(1f, fill = false).clickable(onClickLabel = todayLabel, onClick = onToday),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.ChevronRight, contentDescription = stringResource(Res.string.calendar_next_period))
            }
        }
        if (onCreate != null) {
            Pill(
                stringResource(Res.string.create),
                leading = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = onCreate,
            )
        }
    }
}

@Composable
private fun CalendarViewPicker(
    viewMode: CalendarViewMode,
    onSelect: (CalendarViewMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    // Month and week have their own tabs; this chip holds the other views.
    val other = viewMode != CalendarViewMode.Month && viewMode != CalendarViewMode.Week
    Box {
        Pill(
            if (other) calendarViewLabel(viewMode) else stringResource(Res.string.filter_scheduled),
            selected = other,
        ) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        calendarViewOptions.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(calendarViewLabel(mode)) },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Event,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = if (mode == viewMode) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(mode)
                    },
                )
            }
        }
    }
}

@Composable
private fun CalendarDateStrip(
    range: CalendarDateRange,
    selectedDate: LocalDate,
    today: LocalDate,
    eventDates: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
) {
    val dates = remember(range) { calendarDates(range) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        dates.forEach { date ->
            val selected = date == selectedDate
            val dateDescription = "${weekdayLabel(date)}, ${calendarDateLabel(date)}"
            Surface(
                modifier = Modifier.weight(1f)
                    .height(52.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = dateDescription
                    }
                    .clickable(onClick = { onSelect(date) }),
                shape = RoundedCornerShape(12.dp),
                color = when {
                    selected -> MaterialTheme.colorScheme.primaryContainer
                    date == today -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surface
                },
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(weekdayLabel(date), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Text(
                        date.day.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected || date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    if (date in eventDates) {
                        Box(Modifier.size(4.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape))
                    } else {
                        Spacer(Modifier.size(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarMonthGrid(
    anchorDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    onSelectDate: (LocalDate) -> Unit,
) {
    val weeks = remember(anchorDate.year, anchorDate.month) { calendarMonthGrid(anchorDate) }
    Column(
        modifier = Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            (0..6).forEach { day ->
                Text(
                    weekdayLabel(day),
                    modifier = Modifier.weight(1f).padding(vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        weeks.forEach { week ->
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                week.forEach { date ->
                    val outsideMonth = date.month != anchorDate.month || date.year != anchorDate.year
                    val dateEvents = eventsByDate[date].orEmpty()
                    val dateDescription = stringResource(
                        Res.string.calendar_select_day,
                        "${weekdayLabel(date)}, ${calendarDateLabel(date)}",
                    )
                    Surface(
                        modifier = Modifier.weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                role = Role.Button
                                contentDescription = "$dateDescription, ${dateEvents.size} events"
                            }
                            .clickable(onClick = { onSelectDate(date) }),
                        shape = RoundedCornerShape(8.dp),
                        color = when {
                            date == today -> MaterialTheme.colorScheme.primaryContainer
                            outsideMonth -> MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                            else -> MaterialTheme.colorScheme.surface
                        },
                        border = if (date == today) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(start = 6.dp, top = 5.dp, end = 4.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                date.day.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    date == today -> MaterialTheme.colorScheme.onPrimaryContainer
                                    outsideMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                            )
                            if (dateEvents.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                                ) {
                                    dateEvents.take(3).forEach { event ->
                                        Box(
                                            Modifier.size(6.dp).background(
                                                event.kind.dotColor(onToday = date == today),
                                                CircleShape,
                                            ),
                                        )
                                    }
                                    if (dateEvents.size > 3) {
                                        Text("+${dateEvents.size - 3}", fontSize = 9.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarAgenda(
    mode: CalendarViewMode,
    events: List<CalendarEvent>,
    onPost: (String) -> Unit,
    onLoadMore: (() -> Unit)?,
) {
    if (events.isEmpty() && onLoadMore == null) {
        CalendarEmptyState(
            stringResource(
                when (mode) {
                    CalendarViewMode.Schedule -> Res.string.calendar_empty_schedule
                    CalendarViewMode.Day -> Res.string.calendar_empty_day
                    CalendarViewMode.History -> Res.string.calendar_empty_history
                    else -> Res.string.calendar_empty_period
                },
            ),
        )
        return
    }

    val groups = remember(events, mode) {
        orderCalendarAgendaEvents(events, mode).groupBy(CalendarEvent::date).entries
            .map { (date, dateEvents) -> CalendarEventGroup(date, dateEvents) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(groups, key = { it.date.toString() }) { group ->
            CalendarDaySection(
                group = group,
                showDateHeader = mode != CalendarViewMode.Day,
                includeYear = mode == CalendarViewMode.History,
                onPost = onPost,
            )
        }
        if (onLoadMore != null) {
            item {
                OutlinedButton(onClick = onLoadMore, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.load_more))
                }
            }
        }
    }
}

private data class CalendarEventGroup(val date: LocalDate, val events: List<CalendarEvent>)

@Composable
private fun CalendarDaySection(
    group: CalendarEventGroup,
    showDateHeader: Boolean,
    includeYear: Boolean,
    onPost: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (showDateHeader) {
            Text(
                "${weekdayLabel(group.date)}, ${calendarDateLabel(group.date, includeYear)}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 2.dp, top = 3.dp),
            )
        }
        group.events.forEach { event -> CalendarEventCard(event = event, onClick = { onPost(event.postId) }) }
    }
}

@Composable
private fun CalendarEventCard(event: CalendarEvent, onClick: () -> Unit) {
    val eventKind = event.kind.label()
    val timeLabel = calendarTimeLabel(event.time)
    val title = event.title.ifBlank { stringResource(Res.string.no_text) }
    val description = listOf(timeLabel, eventKind, title, event.detail).joinToString(", ")
    Card(
        modifier = Modifier.fillMaxWidth()
            .semantics {
                role = Role.Button
                contentDescription = description
            }
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = when (event.kind) {
                CalendarEventKind.Published -> MaterialTheme.colorScheme.tertiaryContainer
                CalendarEventKind.Scheduled -> MaterialTheme.colorScheme.primaryContainer
                CalendarEventKind.Failed -> MaterialTheme.colorScheme.errorContainer
            },
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(timeLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(
                if (event.kind == CalendarEventKind.Scheduled) Icons.Filled.Schedule else Icons.Filled.Event,
                contentDescription = null,
                tint = event.kind.color(),
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "$eventKind · ${event.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CalendarEmptyState(message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.CalendarMonth,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Text(message, modifier = Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun calendarViewLabel(mode: CalendarViewMode): String = when (mode) {
    CalendarViewMode.Schedule -> stringResource(Res.string.calendar_view_schedule)
    CalendarViewMode.Day -> stringResource(Res.string.calendar_view_day)
    CalendarViewMode.ThreeDays -> stringResource(Res.string.calendar_view_three_days)
    CalendarViewMode.Week -> stringResource(Res.string.calendar_view_week)
    CalendarViewMode.Month -> stringResource(Res.string.calendar_view_month)
    CalendarViewMode.History -> stringResource(Res.string.calendar_view_history)
}

@Composable
private fun calendarPeriodLabel(anchor: LocalDate, mode: CalendarViewMode): String {
    val range = calendarDateRange(anchor, mode)
    val lastDate = range.endExclusive.minus(DatePeriod(days = 1))
    return when (mode) {
        CalendarViewMode.Month -> "${monthLabel(anchor.month.number)} ${anchor.year}"
        CalendarViewMode.Day -> "${weekdayLabel(anchor)}, ${calendarDateLabel(anchor)}"
        CalendarViewMode.History -> stringResource(Res.string.calendar_view_history)
        CalendarViewMode.Schedule,
        CalendarViewMode.ThreeDays,
        CalendarViewMode.Week -> {
            val firstDate = if (mode == CalendarViewMode.Week) range.start else anchor
            if (firstDate.month == lastDate.month && firstDate.year == lastDate.year) {
                "${monthLabel(firstDate.month.number)} ${firstDate.day}–${lastDate.day}"
            } else {
                val yearSuffix = if (firstDate.year != lastDate.year) ", ${lastDate.year}" else ""
                "${monthLabel(firstDate.month.number).take(3)} ${firstDate.day} – " +
                    "${monthLabel(lastDate.month.number).take(3)} ${lastDate.day}$yearSuffix"
            }
        }
    }
}

@Composable
private fun calendarDateLabel(date: LocalDate, includeYear: Boolean = false): String =
    if (includeYear) "${monthLabel(date.month.number)} ${date.day}, ${date.year}"
    else "${monthLabel(date.month.number)} ${date.day}"


@Composable
private fun weekdayLabel(date: LocalDate): String = weekdayLabel(date.dayOfWeek.isoDayNumber % 7)

@Composable
private fun weekdayLabel(sundayFirstIndex: Int): String = when (sundayFirstIndex) {
    0 -> stringResource(Res.string.calendar_weekday_sun)
    1 -> stringResource(Res.string.calendar_weekday_mon)
    2 -> stringResource(Res.string.calendar_weekday_tue)
    3 -> stringResource(Res.string.calendar_weekday_wed)
    4 -> stringResource(Res.string.calendar_weekday_thu)
    5 -> stringResource(Res.string.calendar_weekday_fri)
    else -> stringResource(Res.string.calendar_weekday_sat)
}

private fun calendarTimeLabel(time: LocalTime): String =
    "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"

private fun calendarDates(range: CalendarDateRange): List<LocalDate> {
    val dates = mutableListOf<LocalDate>()
    var date = range.start
    while (date < range.endExclusive) {
        dates += date
        date = date.plus(DatePeriod(days = 1))
    }
    return dates
}
