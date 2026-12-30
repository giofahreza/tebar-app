package us.qif.contentai.tebar

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.BackgroundCheck
import us.qif.contentai.tebar.data.BackgroundNews
import us.qif.contentai.tebar.data.ExtrasRepository
import us.qif.contentai.tebar.data.Metric
import us.qif.contentai.tebar.data.ReplyQueuedException
import us.qif.contentai.tebar.data.ReplyUnconfirmedException
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.data.automationBody
import us.qif.contentai.tebar.data.createBody
import us.qif.contentai.tebar.data.parseInsights
import us.qif.contentai.tebar.model.AutomationKind
import us.qif.contentai.tebar.model.ComposeDraft
import us.qif.contentai.tebar.model.NewAutomation
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.model.SendMode
import us.qif.contentai.tebar.model.TargetDraft

private val NOW = Instant.parse("2026-12-30T00:00:00Z")

private fun linkJson(id: String, day: Int) =
    """{"id":"$id","short_url":"https://tbr.ink/$id","url":"https://example.com","created_at":"2026-12-${day}T00:00:00Z"}"""

private fun messageJson(id: String) =
    """{"id":"$id","conversation_id":"c","direction":"out","status":"pending","text":"Hi","sent_at":"2026-12-29T00:00:00Z"}"""

class ExtrasRepositoryTest {
    private val store = FakeStore()
    private val files = FakeFiles()
    private val server = FakeServer()
    private val api = TebarApi("tb_live_test", "https://tebar.test", server.engine)

    private fun TestScope.repository() = ExtrasRepository(
        api, store, files, server.repository(store, files, backgroundScope) { NOW }, { NOW }, pause = {},
    )

    private fun posts(method: String = "POST") = server.requests.filter { it.method == method }

    @Test
    fun aPartialListRemovesOnlyWhatItProvesIsGone() = runTest {
        val repository = repository()
        server.handle = { json(list(linkJson("new", 20), linkJson("deleted", 15), linkJson("old", 10), linkJson("older", 5))) }
        repository.linksPage(null)

        // The first page reaches back to "old"; "older" is beyond it and says nothing about it.
        server.handle = { json(list(linkJson("new", 20), linkJson("old", 10), next = "more")) }
        repository.linksPage(null)

        assertEquals(listOf("new", "old", "older"), repository.links.first().map { it.id })
    }

    @Test
    fun aMessageWithoutAnAnswerIsRepeatedWithTheSameKey() = runTest {
        val repository = repository()
        var sends = 0
        server.handle = { request ->
            if (request.method == HttpMethod.Post && ++sends == 1) throw IllegalStateException("no answer")
            json(list(messageJson("m1")), if (request.method == HttpMethod.Post) 202 else 200)
        }

        repository.sendMessage("c", "Hi")

        assertEquals(2, posts().size)
        assertEquals(1, posts().map { it.idempotencyKey }.distinct().size)

        // The same words sent again on purpose are a new message.
        repository.sendMessage("c", "Hi")
        assertEquals(2, posts().map { it.idempotencyKey }.distinct().size)
    }

    @Test
    fun aMessageThatWentOutIsNotReportedAsFailedWhenTheReloadFails() = runTest {
        val repository = repository()
        server.handle = { request ->
            if (request.method == HttpMethod.Post) json(list(messageJson("m1")), 202)
            else throw IllegalStateException("offline")
        }

        repository.sendMessage("c", "Hi")

        assertEquals(listOf("m1"), repository.messages("c").first().map { it.id })
    }

    @Test
    fun aMediaReplyWithoutAnAnswerIsNeverResent() = runTest {
        val repository = repository()
        files.content["photo"] = ByteArray(3)
        server.handle = { request ->
            if (request.url.encodedPath == "/v1/media/upload") json("""{"id":"m1"}""", 201)
            else throw IllegalStateException("no answer")
        }

        assertFailsWith<ReplyUnconfirmedException> {
            repository.replyWithMedia("c1", "Here", listOf(PickedMedia("photo", "p.jpg", "image/jpeg", 3)))
        }

        assertEquals(1, server.requests.count { it.path.endsWith("/reply") })
    }

    @Test
    fun aQueuedMediaReplyIsReportedAsStillSending() = runTest {
        val repository = repository()
        files.content["photo"] = ByteArray(3)
        server.handle = { request ->
            when {
                request.url.encodedPath == "/v1/media/upload" -> json("""{"id":"m1"}""", 201)
                request.url.encodedPath.endsWith("/reply") -> json("""{"id":"r1","status":"pending"}""", 202)
                else -> json("""{"id":"r1","status":"sending"}""")
            }
        }

        assertFailsWith<ReplyQueuedException> {
            repository.replyWithMedia("c1", "", listOf(PickedMedia("photo", "p.jpg", "image/jpeg", 3)))
        }
    }

    @Test
    fun aRejectedLibraryUploadLeavesNoCopyBehind() = runTest {
        val repository = repository()
        files.content["photo"] = ByteArray(3)
        server.handle = { json("""{"error":{"code":"storage_limit_reached","message":"Full"}}""", 413) }

        assertFailsWith<ApiException> {
            repository.uploadToLibrary(listOf(PickedMedia("photo", "p.jpg", "image/jpeg", 3)))
        }

        assertNull(files.content["photo"])
    }

    @Test
    fun theFirstBackgroundCheckIsSilentAndLaterOnesReportWhatIsNew() = runTest {
        var comments = 2
        var failed = arrayOf(postJson("old", status = "failed"))
        server.handle = { request ->
            if (request.url.encodedPath == "/v1/comments/counts") json("""{"total":$comments}""") else json(list(*failed))
        }
        val check = BackgroundCheck(api, store)

        assertEquals(BackgroundNews(0, 0), check.run())

        comments = 5
        failed = arrayOf(postJson("new", status = "failed"), *failed)
        assertEquals(BackgroundNews(3, 1), check.run())
        assertEquals(BackgroundNews(0, 0), check.run())
    }

    @Test
    fun optionsAreSentWithTheTypesTheApiExpects() {
        val draft = ComposeDraft(
            content = "Hi",
            mode = SendMode.Now,
            targets = listOf(
                TargetDraft(
                    "t", "threads",
                    extra = mapOf("poll" to "Yes\nNo", "is_made_with_ai" to "false", "topic_tag" to " "),
                ),
                TargetDraft("i", "instagram", extra = mapOf("collaborators" to "ana, budi", "format" to "story")),
                // Left over from another platform: unknown keys are rejected by the API.
                TargetDraft("x", "x", extra = mapOf("format" to "story")),
            ),
        )

        assertEquals(
            """{"content":"Hi","targets":[""" +
                """{"account_id":"t","options":{"poll":{"options":["Yes","No"]},"is_made_with_ai":false}},""" +
                """{"account_id":"i","options":{"format":"story","collaborators":["ana","budi"]}},""" +
                """{"account_id":"x"}]}""",
            createBody(draft).toString(),
        )
    }

    @Test
    fun eachAutomationKindSendsOnlyItsOwnFields() {
        fun body(kind: AutomationKind) =
            automationBody(NewAutomation("a", kind, "n", listOf("price"), "Hi", listOf("1", "2", "3")))

        assertEquals("{}", body(AutomationKind.DefaultReply)["trigger"].toString())
        assertEquals("""{"keywords":["price"],"match":"contains"}""", body(AutomationKind.DmKeyword)["trigger"].toString())
        assertEquals("""{"public_replies":["1","2","3"]}""", body(AutomationKind.CommentReply)["actions"].toString())
        assertEquals("""{"message":{"text":"Hi"}}""", body(AutomationKind.CommentToDm)["actions"].toString())
    }

    @Test
    fun statisticsSkipWhatThePlatformDidNotReport() {
        val root = Json.parseToJsonElement(
            """{"accounts":[{"account_id":"a","totals":{"views":10,"reach":null,"followers_count":{"value":7}}}],
            "top_posts":[{"content":"Hello","permalink":"https://p","metrics":{"likes":3}}]}""",
        ).jsonObject

        val summary = parseInsights(root)

        assertEquals(listOf(Metric("views", 10), Metric("followers_count", 7)), summary.accounts.single().metrics)
        assertEquals("Hello", summary.topPosts.single().text)
        assertEquals(listOf(Metric("likes", 3)), summary.topPosts.single().metrics)
    }

    /** The shape the service really sends, with made-up numbers. */
    @Test
    fun statisticsReadTheListedMetricsAndThePostCount() {
        val root = Json.parseToJsonElement(
            """{"accounts":[{"account":{"id":"a"},"metrics":[
                {"metric":"views","kind":"daily","value":10,"previous":4,"series":[{"date":"2026-01-01","value":10}]},
                {"metric":"likes","kind":"daily","value":null}],
                "posts":{"value":2,"previous":1},"engagement_rate":{"value":null}}],"top_posts":[]}""",
        ).jsonObject

        val account = parseInsights(root).accounts.single()

        assertEquals("a", account.accountId)
        assertEquals(listOf(Metric("views", 10), Metric("posts", 2)), account.metrics)
    }
}
