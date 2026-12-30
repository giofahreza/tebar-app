package us.qif.contentai.tebar

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.AuthDto
import us.qif.contentai.tebar.data.MeDto
import us.qif.contentai.tebar.data.ReplyUnconfirmedException
import us.qif.contentai.tebar.data.UserDto
import us.qif.contentai.tebar.model.ComposeDraft
import us.qif.contentai.tebar.model.DraftMedia
import us.qif.contentai.tebar.model.SendMode
import us.qif.contentai.tebar.model.TargetDraft

private val NOW = Instant.parse("2026-12-30T00:00:00Z")
private val FROM = Instant.parse("2027-01-01T00:00:00Z")
private val TO = Instant.parse("2027-02-01T00:00:00Z")

class TebarRepositoryTest {
    private val store = FakeStore()
    private val files = FakeFiles()
    private val server = FakeServer()

    private fun TestScope.repository() = server.repository(store, files, backgroundScope) { NOW }

    private fun me(id: String, vararg scopes: String) = MeDto(UserDto(id, "a@b.c"), AuthDto("api_key", scopes.toList()))

    private suspend fun postIds() = store.postSnapshot().map { it.id }.toSet()

    @Test
    fun aDifferentUserNeverSeesTheCachedData() = runTest {
        val repository = repository()
        repository.startSession(me("first", "read", "write"))
        server.handle = { json(list(postJson("p1"))) }
        repository.refreshRange(FROM, TO, true, Duration.ZERO)

        repository.startSession(me("first", "read"))
        assertEquals(setOf("p1"), postIds())
        assertEquals(false, repository.canWrite.first())

        repository.startSession(me("second", "read", "write"))
        assertEquals(emptySet(), postIds())
    }

    @Test
    fun aPostMissingFromTheRangeIsDeletedOnlyWhenTheServerSaysItIsGone() = runTest {
        val repository = repository()
        server.handle = { json(list(postJson("kept"), postJson("moved"), postJson("deleted"))) }
        repository.refreshRange(FROM, TO, true, Duration.ZERO)

        server.handle = { request ->
            when (request.url.encodedPath) {
                "/v1/posts" -> json(list(postJson("kept")))
                "/v1/posts/moved" -> json(postJson("moved", at = "2027-03-01T10:00:00Z"))
                else -> notFound()
            }
        }
        repository.refreshRange(FROM, TO, true, Duration.ZERO)

        assertEquals(setOf("kept", "moved"), postIds())
    }

    @Test
    fun aFailedRefreshDeletesNothing() = runTest {
        val repository = repository()
        server.handle = { json(list(postJson("p1"))) }
        repository.refreshRange(FROM, TO, true, Duration.ZERO)

        server.handle = { json("""{"error":{"code":"internal","message":"Down"}}""", 500) }
        assertFailsWith<ApiException> { repository.refreshRange(FROM, TO, true, Duration.ZERO) }

        assertEquals(setOf("p1"), postIds())
    }

    @Test
    fun aFreshRangeIsNotFetchedAgain() = runTest {
        val repository = repository()
        server.handle = { json(list()) }
        repository.refreshRange(FROM, TO, false, Duration.INFINITE)
        repository.refreshRange(FROM, TO, false, Duration.INFINITE)

        assertEquals(1, server.requests.size)
    }

    @Test
    fun openCommentsKeepEverythingWhenALaterPageFails() = runTest {
        val repository = repository()
        server.handle = { json(list(commentJson("c1"), commentJson("c2"))) }
        repository.refreshOpenComments(true, Duration.ZERO)

        server.handle = { request ->
            if (request.url.parameters["cursor"] == null) json(list(commentJson("c1"), next = "more"))
            else json("""{"error":{"code":"rate_limited","message":"Slow"}}""", 429)
        }
        assertFailsWith<ApiException> { repository.refreshOpenComments(true, Duration.ZERO) }

        assertEquals(setOf("c1", "c2"), store.commentSnapshot().map { it.id }.toSet())
    }

    @Test
    fun aPostWithoutAnAnswerIsSentAgainWithTheSameKeyAndBody() = runTest {
        val repository = repository()
        var attempts = 0
        server.handle = { if (++attempts == 1) throw IllegalStateException("no answer") else json(postJson("new"), 201) }

        repository.send(draft())

        val creates = server.requests.filter { it.path == "/v1/posts" && it.method == HttpMethod.Post.value }
        assertEquals(2, creates.size)
        assertEquals(creates[0].idempotencyKey, creates[1].idempotencyKey)
        assertEquals(creates[0].body, creates[1].body)
        assertNull(repository.loadDraft())
        assertEquals(setOf("new"), postIds())
    }

    @Test
    fun theKeyIsKeptAcrossTriesAndReplacedWhenThePostChanges() = runTest {
        val repository = repository()
        server.handle = { throw IllegalStateException("offline") }
        assertFailsWith<Exception> { repository.send(draft()) }
        val saved = checkNotNull(repository.loadDraft())
        assertFailsWith<Exception> { repository.send(saved) }
        assertEquals(1, server.requests.map { it.idempotencyKey }.distinct().size)

        assertFailsWith<Exception> { repository.send(saved.copy(content = "Changed")) }
        assertNotEquals(server.requests.first().idempotencyKey, server.requests.last().idempotencyKey)
    }

    @Test
    fun aRejectedPostIsNotRetried() = runTest {
        val repository = repository()
        server.handle = { json("""{"error":{"code":"validation_failed","message":"Too long"}}""", 422) }

        assertFailsWith<ApiException> { repository.send(draft()) }

        assertEquals(1, server.requests.size)
        assertEquals("Hello", repository.loadDraft()?.content)
    }

    @Test
    fun aVideoIsUploadedInPartsOnceEvenWhenPublishingFails() = runTest {
        val repository = repository()
        files.content["clip"] = ByteArray(25)
        server.handle = { request ->
            val path = request.url.encodedPath
            when {
                path == "/v1/media/uploads" -> json("""{"id":"m1","part_size":10,"part_count":3}""", 201)
                path.contains("/parts/") -> json("{}")
                path.endsWith("/complete") -> json("""{"id":"m1","status":"ready"}""")
                else -> json("""{"error":{"code":"validation_failed","message":"No"}}""", 422)
            }
        }
        val video = draft().copy(media = listOf(DraftMedia("clip", "clip.mp4", "video/mp4", 25)))

        assertFailsWith<ApiException> { repository.send(video) }
        assertEquals(listOf(10L, 10L, 5L), server.requests.filter { "/parts/" in it.path }.map { it.size })

        server.requests.clear()
        assertFailsWith<ApiException> { repository.send(checkNotNull(repository.loadDraft())) }
        assertEquals(listOf("/v1/posts"), server.requests.map { it.path })
    }

    @Test
    fun aReplyWithoutAnAnswerIsNeverResentAndIsLookedUp() = runTest {
        val repository = repository()
        server.handle = { request ->
            if (request.method == HttpMethod.Post) throw IllegalStateException("no answer")
            else json(commentJson("c1", replies = """[{"id":"r1","text":"Rp10.000"}]""", status = "replied"))
        }

        val error = assertFailsWith<ReplyUnconfirmedException> { repository.reply("c1", "Rp10.000") }

        assertEquals(true, error.delivered)
        assertEquals(1, server.requests.count { it.method == HttpMethod.Post.value })
    }

    private fun draft() = ComposeDraft(
        content = "Hello",
        targets = listOf(TargetDraft("a1", "instagram")),
        mode = SendMode.Now,
    )
}
