package us.qif.contentai.tebar

import io.ktor.http.HttpHeaders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import us.qif.contentai.tebar.data.OAuthAttempt
import us.qif.contentai.tebar.data.OAuthAuth
import us.qif.contentai.tebar.data.OAuthClient
import us.qif.contentai.tebar.data.OAuthTokens
import us.qif.contentai.tebar.data.ReplyFailedException
import us.qif.contentai.tebar.data.SecureCredentialStore
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.data.encodeTokens
import us.qif.contentai.tebar.data.parseTokens
import us.qif.contentai.tebar.data.toAutomation
import us.qif.contentai.tebar.model.AutomationDraft
import us.qif.contentai.tebar.model.AutomationProblem
import us.qif.contentai.tebar.model.DraftButton
import us.qif.contentai.tebar.model.DraftCard
import us.qif.contentai.tebar.model.Quota
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.actions
import us.qif.contentai.tebar.model.extraOptions
import us.qif.contentai.tebar.model.hasInvalidOption
import us.qif.contentai.tebar.model.parseQuota
import us.qif.contentai.tebar.model.problems
import us.qif.contentai.tebar.model.toDraft
import us.qif.contentai.tebar.model.trigger

private class Secret(var value: String?) : SecureCredentialStore {
    override fun read() = value
    override fun write(value: String): Boolean { this.value = value; return true }
    override fun clear(): Boolean { value = null; return true }
}

private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

class CompletionTest {
    private val server = FakeServer()

    @Test
    fun aQuotaIsShownOnlyWhenBothNumbersAreThere() {
        assertEquals(Quota(3, 250), parseQuota(obj("""{"used":3,"limit":250}""")))
        assertEquals(Quota(1, 50), parseQuota(obj("""{"data":[{"quota_usage":1,"config":{"quota_total":50}}]}""")))
        assertNull(parseQuota(obj("""{"remaining":4}""")))
        assertNull(parseQuota(obj("""{"data":[]}""")))
    }

    @Test
    fun nestedOptionsAreSentNestedAndHalfFilledGroupsAreRefused() {
        val target = TargetDraft(
            "a", "tiktok",
            extras = mapOf("music.id" to "12", "music.volume" to "40", "video_cover_timestamp_ms" to "900"),
        )
        val options = target.extraOptions()
        assertEquals("""{"id":"12","volume":40}""", options["music"].toString())
        assertEquals("900", options["video_cover_timestamp_ms"].toString())
        assertTrue(TargetDraft("a", "tiktok", extras = mapOf("music.volume" to "40")).hasInvalidOption())
        assertTrue(TargetDraft("a", "tiktok", extras = mapOf("music.id" to "1", "music.volume" to "101")).hasInvalidOption())
    }

    @Test
    fun anAutomationSurvivesEditingWithEverythingItHad() {
        val source = obj(
            """{"id":"au","account_id":"a","kind":"comment_to_dm","name":"n","enabled":true,"once_per_person":false,
            "trigger":{"scope":"post","platform_post_ids":["p1"],"keywords":["price"],"match":"contains","include_replies":true},
            "actions":{"react":true,"mention_author":true,"track_clicks":true,"public_replies":["ok"],
              "follow_gate":{"ask_text":"Follow us","button_title":"Done","ask_text_variants":["Please follow"]},
              "message":{"text":"Hi","text_variants":["Hello"],"cards":[{"title":"T","subtitle":"S","image_url":"https://i/x.png",
                "default_action":{"url":"https://x"},"buttons":[{"type":"web_url","title":"Buy","url":"https://x/buy"}]}]}}}""",
        ).toAutomation()
        val draft = source.toDraft()

        assertEquals(source.trigger, draft.trigger(source.trigger))
        assertEquals(source.actions, draft.actions(source.actions))
        assertEquals(false, draft.oncePerPerson)
        assertEquals(emptyList(), draft.problems())

        // Leaving "chosen posts" drops the post list, which the API would otherwise refuse.
        assertNull(draft.copy(scope = "any").trigger(source.trigger)["platform_post_ids"])
        assertNull(draft.copy(followGate = false).actions(source.actions)["follow_gate"])
    }

    @Test
    fun automationLimitsAreChecked() {
        val base = AutomationDraft(accountId = "a", name = "n", keywords = "k", message = "m")
        assertEquals(
            listOf(AutomationProblem.CardsWithButtons),
            base.copy(buttons = listOf(DraftButton("Go", "yes")), cards = listOf(DraftCard("T", "S"))).problems(),
        )
        assertEquals(listOf(AutomationProblem.Cards), base.copy(cards = listOf(DraftCard("Only a title"))).problems())
        assertEquals(listOf(AutomationProblem.NoPost), base.copy(scope = "post").problems())
        assertEquals(listOf(AutomationProblem.FollowGate), base.copy(followGate = true).problems())
    }

    @Test
    fun anExpiredTokenIsRenewedOnceAndStored() = runTest {
        val credentials = Secret(encodeTokens(OAuthTokens("old", "r1", "c")))
        server.handle = { request ->
            when {
                request.url.encodedPath == "/oauth/token" -> json("""{"access_token":"new","refresh_token":"r2"}""")
                request.headers[HttpHeaders.Authorization] == "Bearer new" -> json(list())
                else -> json("""{"error":{"code":"unauthorized","message":"expired"}}""", 401)
            }
        }
        val auth = OAuthAuth(OAuthTokens("old", "r1", "c"), credentials, OAuthClient("https://tebar.test") { server.engine })

        TebarApi(auth, "https://tebar.test", server.engine).accounts()

        assertEquals("new", auth.token())
        assertEquals("r2", parseTokens(assertNotNull(credentials.value))?.refresh)
        assertEquals(1, server.requests.count { it.path == "/oauth/token" })
    }

    @Test
    fun theRedirectMustCarryTheSameState() {
        val client = OAuthClient("https://tebar.test") { server.engine }
        val (attempt, url) = client.begin("c1")

        assertTrue("code_challenge_method=S256" in url)
        assertEquals("abc", client.codeFrom("us.qif.contentai.tebar://oauth?code=abc&state=${attempt.state}", attempt))
        assertNull(client.codeFrom("us.qif.contentai.tebar://oauth?code=abc&state=other", attempt))
        assertNull(client.codeFrom("https://evil.example/?code=abc&state=${attempt.state}", attempt))
        assertNull(client.codeFrom("us.qif.contentai.tebar://oauth?error=access_denied&state=${attempt.state}", OAuthAttempt("c1", attempt.state, "v")))
    }

    @Test
    fun aQueuedReplyThatFailsSaysSo() = runTest {
        val files = FakeFiles()
        val repository = server.repository(FakeStore(), files, this) { Instant.parse("2026-12-30T00:00:00Z") }
        server.handle = { request ->
            if (request.url.encodedPath.startsWith("/v1/replies/")) {
                json("""{"id":"q1","status":"failed","error_message":"Too long a video"}""")
            } else {
                json("""{"id":"q1","status":"pending"}""", 202)
            }
        }

        val failure = assertFailsWith<ReplyFailedException> { repository.replyWithMedia("c1", "", listOf("m1")) }

        assertEquals("Too long a video", failure.reason)
        assertEquals("""{"media_ids":["m1"]}""", server.requests.first().body)
    }

    @Test
    fun anAcceptedReplyIsNeverReportedAsAnError() = runTest {
        val repository = server.repository(FakeStore(), FakeFiles(), this) { Instant.parse("2026-12-30T00:00:00Z") }
        server.handle = { request ->
            if (request.method.value == "POST") json("""{"id":"q1","status":"pending"}""", 202)
            else throw IllegalStateException("offline")
        }

        assertEquals(false, repository.replyWithMedia("c1", "", listOf("m1")))
    }

    @Test
    fun aHiddenPictureLinkDoesNotBlockACardWithALibraryPicture() {
        val base = AutomationDraft(accountId = "a", name = "n", keywords = "k", message = "m")
        val card = DraftCard("T", imageMediaId = "m1", imageUrl = "not a link")

        assertEquals(emptyList(), base.copy(cards = listOf(card)).problems())
    }
}
