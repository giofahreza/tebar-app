package us.qif.contentai.tebar.ui

import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.PostStatus

internal enum class CalendarViewMode {
    Schedule,
    Day,
    ThreeDays,
    Week,
    Month,
    History,
}

internal enum class CalendarEventKind {
    Published,
    Scheduled,
    Failed,
}

internal data class CalendarDateRange(
    val start: LocalDate,
    val endExclusive: LocalDate,
) {
    init {
        require(start < endExclusive)
    }

    fun contains(date: LocalDate): Boolean = date >= start && date < endExclusive
}

internal data class CalendarEvent(
    val postId: String,
    val date: LocalDate,
    val time: LocalTime,
    val title: String,
    val detail: String,
    val kind: CalendarEventKind,
)

internal fun calendarDateRange(anchor: LocalDate, mode: CalendarViewMode): CalendarDateRange = when (mode) {
    CalendarViewMode.Schedule -> CalendarDateRange(anchor, anchor.plus(DatePeriod(days = 30)))
    CalendarViewMode.Day -> CalendarDateRange(anchor, anchor.plus(DatePeriod(days = 1)))
    CalendarViewMode.ThreeDays -> CalendarDateRange(anchor, anchor.plus(DatePeriod(days = 3)))
    CalendarViewMode.Week -> {
        val daysSinceSunday = anchor.dayOfWeek.isoDayNumber % 7
        val weekStart = anchor.minus(DatePeriod(days = daysSinceSunday))
        CalendarDateRange(weekStart, weekStart.plus(DatePeriod(days = 7)))
    }
    CalendarViewMode.Month -> {
        val monthStart = LocalDate(anchor.year, anchor.month.number, 1)
        CalendarDateRange(monthStart, monthStart.plus(DatePeriod(months = 1)))
    }
    // History is every post that is no longer waiting, whatever day the other views show.
    CalendarViewMode.History -> CalendarDateRange(LocalDate(1, 1, 1), LocalDate(9999, 12, 31))
}

/** The days on screen. A month shows six weeks, with days of the months next to it. */
internal fun calendarShownRange(anchor: LocalDate, mode: CalendarViewMode): CalendarDateRange =
    if (mode == CalendarViewMode.Month) {
        val grid = calendarMonthGrid(anchor)
        CalendarDateRange(grid.first().first(), grid.last().last().plus(DatePeriod(days = 1)))
    } else {
        calendarDateRange(anchor, mode)
    }

/** What to fetch for a view: six weeks fit the API's 45 day limit. */
internal fun calendarFetchRange(anchor: LocalDate, mode: CalendarViewMode, zone: TimeZone): Pair<Instant, Instant> {
    val range = calendarShownRange(anchor, mode)
    return range.start.atStartOfDayIn(zone) to range.endExclusive.atStartOfDayIn(zone)
}

internal fun moveCalendarAnchor(anchor: LocalDate, mode: CalendarViewMode, direction: Int): LocalDate {
    require(direction != 0)
    return when (mode) {
        CalendarViewMode.Schedule, CalendarViewMode.Week -> anchor.plus(DatePeriod(days = 7 * direction))
        CalendarViewMode.Day -> anchor.plus(DatePeriod(days = direction))
        CalendarViewMode.ThreeDays -> anchor.plus(DatePeriod(days = 3 * direction))
        // Adding a month clamps to the last day of shorter months.
        CalendarViewMode.Month -> anchor.plus(DatePeriod(months = direction))
        CalendarViewMode.History -> anchor
    }
}

internal fun calendarMonthGrid(anchor: LocalDate): List<List<LocalDate>> {
    val monthStart = LocalDate(anchor.year, anchor.month.number, 1)
    val daysBeforeSunday = monthStart.dayOfWeek.isoDayNumber % 7
    val gridStart = monthStart.minus(DatePeriod(days = daysBeforeSunday))
    return List(6) { week ->
        List(7) { day -> gridStart.plus(DatePeriod(days = week * 7 + day)) }
    }
}

/** Drafts have no date and canceled posts will not happen, so neither is shown. */
internal fun projectCalendarEvents(
    posts: List<Post>,
    range: CalendarDateRange,
    selectedAccountId: String?,
    zone: TimeZone,
): List<CalendarEvent> = posts.mapNotNull { post ->
    if (post.status == PostStatus.Draft || post.status == PostStatus.Canceled) return@mapNotNull null
    if (selectedAccountId != null && post.targets.none { it.accountId == selectedAccountId }) return@mapNotNull null
    val local = post.effectiveAt.toLocalDateTime(zone)
    if (!range.contains(local.date)) return@mapNotNull null
    CalendarEvent(
        postId = post.id,
        date = local.date,
        time = local.time,
        title = post.content.lineSequence().firstOrNull().orEmpty(),
        detail = post.targets.joinToString { it.platform },
        kind = when (post.status) {
            PostStatus.Scheduled, PostStatus.Publishing -> CalendarEventKind.Scheduled
            PostStatus.Failed, PostStatus.Partial -> CalendarEventKind.Failed
            else -> CalendarEventKind.Published
        },
    )
}.sortedWith(compareBy<CalendarEvent> { it.date }.thenBy { it.time }.thenBy { it.title.lowercase() })

internal fun orderCalendarAgendaEvents(events: List<CalendarEvent>, mode: CalendarViewMode): List<CalendarEvent> =
    if (mode == CalendarViewMode.History) events.asReversed() else events
