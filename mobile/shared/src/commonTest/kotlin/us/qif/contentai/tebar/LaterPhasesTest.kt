package us.qif.contentai.tebar

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.BackgroundCheck
import us.qif.contentai.tebar.data.BackgroundNews
import us.qif.contentai.tebar.data.GrowthRepository
import us.qif.contentai.tebar.data.InboxRepository
import us.qif.contentai.tebar.data.ItemCache
import us.qif.contentai.tebar.data.Kinds
import us.qif.contentai.tebar.data.LibraryRepository
import us.qif.contentai.tebar.data.SyncGate
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.data.createBody
import us.qif.contentai.tebar.data.toAutomation
import us.qif.contentai.tebar.model.AutomationDraft
import us.qif.contentai.tebar.model.AutomationKind
import us.qif.contentai.tebar.model.AutomationProblem
import us.qif.contentai.tebar.model.ComposeDraft
import us.qif.contentai.tebar.model.DraftMedia
import us.qif.contentai.tebar.model.DraftProblem
import us.qif.contentai.tebar.model.SendMode
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.problems
import us.qif.contentai.tebar.model.toDraft
import us.qif.contentai.tebar.model.trigger

private val NOW = Instant.parse("2026-12-30T00:00:00Z")

private fun conversationJson(id: String, status: String = "open", account: String = "a1") =
    """{"id":"$id","account":{"id":"$account","platform":"instagram","username":"shop"},
    "contact":{"platform_id":"c","username":"ana"},"status":"$status","unread_count":0,
    "last_message_at":"2026-12-29T00:00:00Z"}"""

private fun messageJson(id: String, status: String = "pending") =
    """{"id":"$id","conversation_id":"t1","direction":"out","status":"$status","text":"Hi","attachments":[],
    "sent_at":"2026-12-29T00:00:00Z"}"""

private fun linkJson(id: String) =
    """{"id":"$id","short_url":"https://tbr.ink/$id","url":"https://example.com","status":"active","clicks":0}"""

private const val AUTOMATION = """{"id":"au1","account_id":"a1","kind":"comment_to_dm","name":"Price","enabled":true,
    "trigger":{"scope":"post","platform_post_ids":["p9"],"keywords":["price"],"match":"contains","include_replies":true},
    "actions":{"message":{"text":"Hi","buttons":[{"type":"web_url","title":"Shop","url":"https://x.y"}]},"follow_gate":{"ask_text":"f","button_title":"b"}}}"""

class LaterPhasesTest {
    private val store = FakeStore()
    private val server = FakeServer()
    private val api = TebarApi("tb_live_test", "https://tebar.test", server.engine)
    private val cache = ItemCache(store) { NOW }
    private val gate = SyncGate(store) { NOW }
    private val inbox = InboxRepository(api, cache, gate)
    private val growth = GrowthRepository(api, cache, gate)
    private val library = LibraryRepository(api, cache, gate)

    private val posts get() = server.requests.filter { it.method == HttpMethod.Post.value }

    private suspend fun ids(kind: String) = store.itemSnapshot(kind).map { it.id }.toSet()

    @Test
    fun aMessageWithoutAnAnswerKeepsItsKeyUntilItIsAccepted() = runTest {
        server.handle = { throw IllegalStateException("offline") }
        assertFailsWith<Exception> { inbox.send("t1", "Hi") }
        assertFailsWith<Exception> { inbox.send("t1", "Hi") }
        assertEquals(4, posts.size)
        assertEquals(1, posts.map { it.idempotencyKey to it.body }.distinct().size)

        server.handle = { json(list(messageJson("m1")), 202) }
        inbox.send("t1", "Hi")
        assertEquals(1, posts.map { it.idempotencyKey }.distinct().size)
        assertEquals(setOf("m1"), ids(Kinds.MESSAGE))

        // The same words later are a new message.
        inbox.send("t1", "Hi")
        assertNotEquals(posts.first().idempotencyKey, posts.last().idempotencyKey)
    }

    @Test
    fun aRefusedMessageIsNotRetried() = runTest {
        server.handle = { json("""{"error":{"code":"messaging_window_closed","message":"Closed"}}""", 422) }

        assertFailsWith<ApiException> { inbox.send("t1", "Hi") }

        assertEquals(1, posts.size)
    }

    @Test
    fun aConversationLeavingTheOpenListIsCheckedBeforeItIsRemoved() = runTest {
        server.handle = { json(list(conversationJson("kept"), conversationJson("done"), conversationJson("gone"))) }
        inbox.conversationsPage(done = false, cursor = null)

        server.handle = { request ->
            when (request.url.encodedPath) {
                "/v1/inbox/conversations" -> json(list(conversationJson("kept")))
                "/v1/inbox/conversations/done" -> json(conversationJson("done", status = "done"))
                else -> notFound()
            }
        }
        inbox.conversationsPage(done = false, cursor = null)

        assertEquals(setOf("kept", "done"), ids(Kinds.CONVERSATION))
        assertEquals(true, inbox.conversations.first().first { it.id == "done" }.done)
    }

    @Test
    fun aPartialOrFailedPageDeletesNothing() = runTest {
        server.handle = { json(list(linkJson("l1"), linkJson("l2"))) }
        growth.linksPage(null)

        server.handle = { json(list(linkJson("l3"), next = "more")) }
        growth.linksPage(null)
        assertEquals(setOf("l1", "l2", "l3"), ids(Kinds.LINK))

        server.handle = { json("""{"error":{"code":"internal","message":"Down"}}""", 500) }
        assertFailsWith<ApiException> { growth.linksPage(null) }
        assertEquals(3, ids(Kinds.LINK).size)
    }

    @Test
    fun aLinkIsNotCreatedTwiceWhenTheAnswerIsLost() = runTest {
        server.handle = { throw IllegalStateException("offline") }
        assertFailsWith<Exception> { growth.createLink("https://example.com", "", "") }
        server.handle = { json(linkJson("l1"), 201) }
        growth.createLink("https://example.com", "", "")

        assertEquals(1, posts.map { it.idempotencyKey }.distinct().size)
        assertEquals(setOf("l1"), ids(Kinds.LINK))
    }

    @Test
    fun editingAnAutomationKeepsWhatWasSetOnTheWeb() = runTest {
        server.handle = { json("""{"data":[$AUTOMATION]}""") }
        growth.refreshAutomations(force = true)
        val draft = Json.parseToJsonElement(AUTOMATION).jsonObject.toAutomation().toDraft()
        server.handle = { json(AUTOMATION) }

        growth.saveAutomation("au1", draft.copy(name = "New name"))
        assertEquals("""{"name":"New name","enabled":true}""", server.requests.last().body)

        growth.saveAutomation("au1", draft.copy(message = "Hello"))
        val body = server.requests.last().body
        assertEquals(false, "\"trigger\"" in body)
        assertEquals(true, "\"text\":\"Hello\"" in body)
        assertEquals(true, "\"buttons\"" in body && "\"follow_gate\"" in body)

        growth.saveAutomation("au1", draft.copy(keywords = "cost, price"))
        assertEquals(true, "\"platform_post_ids\":[\"p9\"]" in server.requests.last().body)
        assertEquals(true, "\"keywords\":[\"cost\",\"price\"]" in server.requests.last().body)
    }

    @Test
    fun automationsSendOnlyWhatTheirKindAllows() {
        val hide = AutomationDraft("a1", AutomationKind.CommentHide, "Spam", match = "any")
        assertEquals(listOf(AutomationProblem.NoKeywords), hide.problems())
        assertEquals("\"contains\"", hide.trigger()["match"].toString())

        val reply = AutomationDraft("a1", AutomationKind.CommentReply, "Thanks", match = "any", publicReplies = "a\nb")
        assertEquals(listOf(AutomationProblem.PublicReplies), reply.problems())
        assertEquals("{}", AutomationDraft(kind = AutomationKind.StoryMention).trigger().toString())
    }

    @Test
    fun chosenOptionsAreSentInTheApisShape() {
        val draft = ComposeDraft(
            content = "Hi",
            mode = SendMode.Now,
            targets = listOf(
                TargetDraft("t", "threads", extras = mapOf("poll" to "Yes\nNo", "thread" to "One\nstill one\n\nTwo")),
                TargetDraft("k", "tiktok", extras = mapOf("allow_comment" to "false", "commercial.your_brand" to "true")),
                TargetDraft("y", "youtube", youtubeTitle = "T", youtubeMadeForKids = false, extras = mapOf("tags" to "a, b")),
            ),
            ideaId = "i1",
        )

        assertEquals(
            """{"content":"Hi","targets":[{"account_id":"t","options":{"poll":{"options":["Yes","No"]},""" +
                """"thread":[{"text":"One\nstill one"},{"text":"Two"}]}},""" +
                """{"account_id":"k","options":{"allow_comment":false,"commercial":{"your_brand":true,"branded_content":false}}},""" +
                """{"account_id":"y","options":{"title":"T","made_for_kids":false,"tags":["a","b"]}}],"idea_id":"i1"}""",
            createBody(draft).toString(),
        )
        val onePollAnswer = draft.copy(targets = listOf(TargetDraft("t", "threads", extras = mapOf("poll" to "Yes"))))
        assertEquals(listOf(DraftProblem.InvalidOption), onePollAnswer.problems(NOW))
    }

    @Test
    fun mediaFromTheLibraryIsNotUploadedAgain() = runTest {
        val files = FakeFiles()
        val repository = server.repository(store, files, backgroundScope) { NOW }
        server.handle = { json(postJson("new"), 201) }

        repository.send(
            ComposeDraft(
                targets = listOf(TargetDraft("a1", "instagram")),
                media = listOf(DraftMedia("library:m1", "a.jpg", "image/jpeg", 0, mediaId = "m1")),
                mode = SendMode.Now,
            ),
        )

        assertEquals(listOf("/v1/posts"), server.requests.map { it.path })
    }

    @Test
    fun aDisconnectedAccountTakesItsConversationsAndAutomationsWithIt() = runTest {
        val repository = server.repository(store, FakeFiles(), backgroundScope) { NOW }
        server.handle = { json(list("""{"id":"a1","platform":"instagram"}""")) }
        repository.refreshAccounts(force = true)
        server.handle = { json(list(conversationJson("t1"), conversationJson("t2", account = "a2"))) }
        inbox.conversationsPage(done = false, cursor = null)
        server.handle = { json("""{"data":[$AUTOMATION]}""") }
        growth.refreshAutomations(force = true)

        server.handle = { json(list()) }
        repository.refreshAccounts(force = true)

        assertEquals(setOf("t2"), ids(Kinds.CONVERSATION))
        assertEquals(emptySet(), ids(Kinds.AUTOMATION))
    }

    @Test
    fun clearingEverythingRemovesTheLaterCaches() = runTest {
        server.handle = { json("""{"columns":[{"id":"c","name":"Ideas","ideas":[]}]}""") }
        library.refreshBoard(force = true)
        assertEquals("Ideas", library.board.first()?.single()?.name)

        store.clear(everything = true)

        assertEquals(null, library.board.first())
    }

    @Test
    fun statisticsForAllAccountsAskForNoPostList() = runTest {
        server.handle = {
            json("""{"accounts":[{"account":{"id":"a1","platform":"tiktok"},"metrics":[{"metric":"views","value":3,
                "change_ratio":null,"series":[{"date":"2026-12-29","value":3}]}],"posts":{"value":1}}],"top_posts":[]}""")
        }

        growth.refreshInsights("7:all", listOf("a1", "a2"), null, 7, TimeZone.UTC, force = false)
        growth.refreshInsights("7:all", listOf("a1", "a2"), null, 7, TimeZone.UTC, force = false)

        assertEquals(listOf("/v1/insights/summary"), server.requests.map { it.path })
        assertEquals(3.0, growth.summary("7:all").first()?.accounts?.single()?.metrics?.single()?.value)
    }

    @Test
    fun theBackgroundCheckReportsOnlyWhatIsNewSinceTheFirstLook() = runTest {
        var open = 4
        var failed = arrayOf(postJson("old", "failed"))
        server.handle = { request ->
            when {
                request.url.encodedPath == "/v1/comments/counts" -> json("""{"total":$open}""")
                request.url.parameters["status"] == "failed" -> json(list(*failed))
                else -> json(list())
            }
        }
        val check = BackgroundCheck(api, store)

        assertEquals(BackgroundNews(), check.run { true })

        open = 6
        failed = arrayOf(postJson("old", "failed"), postJson("new", "failed"))
        assertEquals(BackgroundNews(newComments = 2, newFailedPosts = 1), check.run { true })
        assertEquals(BackgroundNews(), check.run { true })
        assertEquals(emptyList(), posts)
    }

    @Test
    fun theBackgroundCheckWritesNothingAfterSignOut() = runTest {
        server.handle = { request ->
            if (request.url.encodedPath == "/v1/comments/counts") json("""{"total":1}""") else json(list())
        }

        BackgroundCheck(api, store).run { false }

        assertEquals(null, store.getMeta("background:comments"))
    }
}
