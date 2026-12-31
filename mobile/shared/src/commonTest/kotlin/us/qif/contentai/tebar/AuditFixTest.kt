package us.qif.contentai.tebar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import us.qif.contentai.tebar.data.createBody
import us.qif.contentai.tebar.state.ActionRunner
import us.qif.contentai.tebar.state.ComposeStateHolder
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.ItemRow
import us.qif.contentai.tebar.data.Kinds
import us.qif.contentai.tebar.data.PhotoTooLargeException
import us.qif.contentai.tebar.data.PostRow
import us.qif.contentai.tebar.model.ComposeDraft
import us.qif.contentai.tebar.model.DraftMedia
import us.qif.contentai.tebar.model.DraftProblem
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.model.SendMode
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.problems
import us.qif.contentai.tebar.state.parseTiktok
import us.qif.contentai.tebar.ui.CalendarViewMode
import us.qif.contentai.tebar.ui.calendarDateRange
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

private val NOW = Instant.parse("2026-12-30T00:00:00Z")

class AuditFixTest {
    private val store = FakeStore()
    private val files = FakeFiles()
    private val server = FakeServer()

    private fun TestScope.repository() = server.repository(store, files, backgroundScope) { NOW }

    private suspend fun postIds() = store.postSnapshot().map { it.id }.toSet()

    @Test
    fun aPostDeletedOnTheWebGoesOnAHomeRefresh() = runTest {
        val repository = repository()
        server.handle = { json(list(postJson("kept", "published"), postJson("gone", "published"))) }
        repository.refreshRecent(true, Duration.ZERO)

        server.handle = { request ->
            if (request.url.encodedPath == "/v1/posts") json(list(postJson("kept", "published"))) else notFound()
        }
        repository.refreshRecent(true, Duration.ZERO)

        assertEquals(setOf("kept"), postIds())
    }

    @Test
    fun removingAnAccountRemovesTheRunsOfItsAutomations() = runTest {
        val repository = repository()
        store.replaceAccounts(listOf(us.qif.contentai.tebar.data.AccountRow("a1", """{"id":"a1","platform":"instagram"}""")))
        store.upsertItems(listOf(ItemRow(Kinds.AUTOMATION, "au", """{"id":"au","account_id":"a1"}""")))
        store.upsertItems(listOf(ItemRow(Kinds.AUTOMATION_RUN, "r1", """{"id":"r1"}""", parent = "au")))
        server.handle = { json(list()) }

        repository.refreshAccounts(true)

        assertTrue(store.itemSnapshot(Kinds.AUTOMATION_RUN).isEmpty())
    }

    @Test
    fun oldYoutubeAccountsAreNotKept() = runTest {
        val repository = repository()
        store.replaceAccounts(listOf(us.qif.contentai.tebar.data.AccountRow("y", """{"id":"y","platform":"youtube"}""")))
        store.setMeta("sync:accounts", "2026-11-01T00:00:00Z")

        repository.purgeExpired()

        assertTrue(store.accountSnapshot().isEmpty())
    }

    @Test
    fun aTooLargePhotoIsReportedAsSuchAndItsCopyRemoved() = runTest {
        files.content["p"] = ByteArray(1)
        assertFailsWith<PhotoTooLargeException> {
            repository().uploadAttachment(PickedMedia("p", "a.jpg", "image/jpeg", 9L * 1024 * 1024))
        }
        assertTrue(files.content.isEmpty())
    }

    @Test
    fun theServerErrorKeepsTheAccountItNames() = runTest {
        server.handle = {
            json("""{"error":{"code":"caption_too_long","message":"Too long","details":{"account_id":"a2"}}}""", 400)
        }
        val error = assertFailsWith<ApiException> { repository().refreshPost("x") }
        assertEquals("a2", error.accountId)
    }

    @Test
    fun pinterestNeedsAPictureNotAVideo() {
        val draft = ComposeDraft(
            targets = listOf(TargetDraft("p", "pinterest", pinterestBoardId = "b")),
            media = listOf(DraftMedia("v", "v.mp4", "video/mp4", 1)),
            mode = SendMode.Now,
        )
        assertEquals(listOf(DraftProblem.PinterestPhoto), draft.problems(NOW))
    }

    @Test
    fun historyIsNotCutOffAtTheDayBeingViewed() {
        val range = calendarDateRange(LocalDate(2020, 1, 1), CalendarViewMode.History)
        assertTrue(range.contains(LocalDate(2026, 12, 30)))
    }

    @Test
    fun tiktokSettingsAreRead() {
        val settings = parseTiktok(
            Json.parseToJsonElement(
                """{"privacy_level_options":["SELF_ONLY"],"comment_disabled":false,"duet_disabled":true,
                "stitch_disabled":true,"max_video_post_duration_sec":3600,"video_public_only":true,"can_post":true,"reason":null}""",
            ).jsonObject,
        )
        assertEquals(listOf(false, true, true, true), listOf(settings.commentOff, settings.duetOff, settings.stitchOff, settings.canPost))
        assertEquals(3600, settings.maxVideoSeconds)
        assertEquals(null, settings.reason)
    }

    @Test
    fun anUnansweredSendCanBeRepeatedAfterItsTimeHasPassed() = runTest {
        val repository = repository()
        val draft = ComposeDraft(
            content = "Hi",
            targets = listOf(TargetDraft("a", "threads")),
            mode = SendMode.Schedule,
            scheduledAt = "2020-01-01T00:00:00Z",
        )
        repository.saveDraft(draft.copy(idempotencyKey = "key-1", idempotencyBody = createBody(draft).toString()))
        val keys = mutableListOf<String?>()
        server.handle = { request ->
            keys += request.headers["Idempotency-Key"]
            json(postJson("made", "published"), 201)
        }
        val compose = ComposeStateHolder(repository, ActionRunner(backgroundScope) {}, backgroundScope)
        runCurrent()

        compose.send {}
        runCurrent()

        assertEquals(listOf<String?>("key-1"), keys)
        assertTrue(compose.state.value.problems.isEmpty())

        // The first holder may still be busy, so the fresh post gets its own.
        val other = ComposeStateHolder(repository, ActionRunner(backgroundScope) {}, backgroundScope)
        runCurrent()
        other.edit { draft }
        other.send {}
        assertEquals(listOf(DraftProblem.PastTime), other.state.value.problems)
    }
}
