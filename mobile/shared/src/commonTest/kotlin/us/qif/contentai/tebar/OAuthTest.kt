package us.qif.contentai.tebar

import io.ktor.client.HttpClient
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.OAuthClient
import us.qif.contentai.tebar.data.OAuthTokens
import us.qif.contentai.tebar.data.PendingSignIn
import us.qif.contentai.tebar.data.Redirect
import us.qif.contentai.tebar.data.SecureCredentialStore
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.state.AppGraph

private const val ME = """{"user":{"id":"u"},"auth":{"type":"oauth","scopes":["read"]}}"""

private class FakeCredentials(var value: String?) : SecureCredentialStore {
    override fun read() = value
    override fun write(value: String): Boolean {
        this.value = value
        return true
    }
    override fun clear(): Boolean {
        value = null
        return true
    }
}

class OAuthTest {
    private val server = FakeServer()
    private val tokens = OAuthTokens("client", "old", "refresh-1")
    private val store = FakeCredentials(tokens.encode())

    private fun api() = TebarApi(tokens.encode(), "https://tebar.test", server.engine, store)

    @Test
    fun theConsentPageCarriesTheChallengeAndOnlyTheMatchingAnswerCounts() {
        val oauth = OAuthClient(HttpClient(server.engine), "https://tebar.test")
        // The verifier and challenge from RFC 7636, appendix B.
        val pending = PendingSignIn("client", "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", "s1")

        val query = Url(oauth.authorizeUrl(pending, write = false)).parameters

        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", query["code_challenge"])
        assertEquals("read", query["scope"])
        assertEquals("c", Redirect.parse("us.qif.contentai.tebar://oauth?code=c&state=s1", pending)?.code)
        assertNull(Redirect.parse("us.qif.contentai.tebar://oauth?code=c&state=other", pending))
        assertNull(Redirect.parse("https://example.com/?code=c&state=s1", pending))
    }

    @Test
    fun anExpiredTokenIsRenewedAndStored() = runTest {
        server.handle = { request ->
            when {
                request.url.encodedPath == "/oauth/token" -> json("""{"access_token":"new","refresh_token":"refresh-2"}""")
                request.headers[HttpHeaders.Authorization] == "Bearer new" -> json(ME)
                else -> json("{}", 401)
            }
        }

        assertEquals("u", api().me().user.id)

        assertEquals(tokens.copy(access = "new", refresh = "refresh-2").encode(), store.value)
    }

    @Test
    fun aRefusedRenewalLeavesTheRequestUnauthorized() = runTest {
        server.handle = { request ->
            if (request.url.encodedPath == "/oauth/token") json("""{"error":"invalid_grant"}""", 400) else json("{}", 401)
        }

        assertEquals(401, assertFailsWith<ApiException> { api().me() }.status)

        assertEquals(listOf("/v1/me", "/oauth/token"), server.requests.map { it.path })
    }

    @Test
    fun aTokenAnotherPartOfTheAppRenewedIsUsedWithoutRenewingAgain() = runTest {
        store.value = tokens.copy(access = "new").encode()
        server.handle = { request ->
            if (request.headers[HttpHeaders.Authorization] == "Bearer new") json(ME) else json("{}", 401)
        }

        api().me()

        assertEquals(listOf("/v1/me", "/v1/me"), server.requests.map { it.path })
    }

    @Test
    fun signingInThroughTheBrowserStoresTheTokens() = runTest {
        store.value = null
        server.handle = { request ->
            when (request.url.encodedPath) {
                "/oauth/register" -> json("""{"client_id":"registered"}""", 201)
                "/oauth/token" -> json("""{"access_token":"a","refresh_token":"r"}""")
                "/v1/me" -> json(ME)
                else -> notFound()
            }
        }
        val graph = AppGraph(backgroundScope, store, FakeStore(), FakeFiles(), "https://tebar.test") { server.engine }
        var opened = ""

        graph.startOAuth(write = true) { opened = it }
        val state = Url(graph.session.first { opened.isNotEmpty() && !it.connecting }.let { opened }).parameters["state"]
        graph.completeOAuth("us.qif.contentai.tebar://oauth?code=c&state=$state")
        graph.signedIn.first { it != null }

        assertEquals(OAuthTokens("registered", "a", "r").encode(), store.value)
    }
}
