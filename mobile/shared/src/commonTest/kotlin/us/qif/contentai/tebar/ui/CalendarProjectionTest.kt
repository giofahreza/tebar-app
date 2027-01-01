package us.qif.contentai.tebar.ui

import kotlin.test.assertFalse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.PostStatus

class CalendarProjectionTest {
    private fun post(id: String, status: PostStatus, at: String) =
        Post(id, id, status, Instant.parse(at), null, Instant.parse(at), emptyList(), emptyList())

    @Test
    fun theMonthFetchCoversTheGridWithinTheApiLimit() {
        (1..12).forEach { month ->
            val (from, to) = calendarFetchRange(LocalDate(2027, month, 15), CalendarViewMode.Month, TimeZone.UTC)
            assertEquals(42.days, to - from)
            assertTrue(to - from <= 45.days)
        }
    }

    @Test
    fun movingByMonthClampsToTheShorterMonth() {
        assertEquals(LocalDate(2027, 2, 28), moveCalendarAnchor(LocalDate(2027, 1, 31), CalendarViewMode.Month, 1))
    }

    @Test
    fun draftsAndCanceledPostsAreNotShownAndDaysFollowThePhoneZone() {
        val posts = listOf(
            post("late", PostStatus.Scheduled, "2027-01-01T20:00:00Z"),
            post("draft", PostStatus.Draft, "2027-01-02T01:00:00Z"),
            post("gone", PostStatus.Canceled, "2027-01-02T01:00:00Z"),
            post("bad", PostStatus.Partial, "2027-01-02T03:00:00Z"),
        )
        val day = calendarDateRange(LocalDate(2027, 1, 2), CalendarViewMode.Day)

        val events = projectCalendarEvents(posts, day, null, TimeZone.of("Asia/Jakarta"))

        assertEquals(listOf("late", "bad"), events.map { it.postId })
        assertEquals(listOf(CalendarEventKind.Scheduled, CalendarEventKind.Failed), events.map { it.kind })
    }

    @Test
    fun aMonthShowsTheDaysOfTheMonthsBesideIt() {
        val shown = calendarShownRange(LocalDate(2027, 1, 1), CalendarViewMode.Month)
        assertTrue(shown.contains(LocalDate(2026, 12, 30)))
        assertTrue(shown.contains(LocalDate(2027, 2, 6)))
        assertFalse(shown.contains(LocalDate(2027, 2, 7)))
    }
}
