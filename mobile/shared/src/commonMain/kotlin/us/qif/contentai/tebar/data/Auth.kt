package us.qif.contentai.tebar.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Secure random bytes and SHA-256 from the platform. */
expect fun secureRandomBytes(count: Int): ByteArray

expect fun sha256(bytes: ByteArray): ByteArray

/** What proves who is calling. */
interface ApiAuth {
    fun token(): String

    /** Called when [used] was refused; true if a new token is ready to try. */
    suspend fun renew(used: String): Boolean = false
}

class KeyAuth(private val key: String) : ApiAuth {
    override fun token() = key
}

/** What is stored after signing in with OAuth, in the same secure place as an API key. */
@Serializable
data class OAuthTokens(val access: String, val refresh: String? = null, val clientId: String)

/** One refresh at a time, for the app and the background check alike. */
private val renewing = Mutex()

class OAuthAuth(
    private var tokens: OAuthTokens,
    private val credentials: SecureCredentialStore,
    private val oauth: OAuthClient,
) : ApiAuth {
    override fun token() = tokens.access

    override suspend fun renew(used: String): Boolean = renewing.withLock {
        val stored = credentials.read()?.let(::parseTokens)
        // Someone else may have renewed already; a refresh token can only be used once.
        if (stored != null && stored.access != used) {
            tokens = stored
            return true
        }
        val refresh = tokens.refresh ?: return false
        val renewed = oauth.refresh(tokens.clientId, refresh) ?: return false
        val before = tokens
        tokens = renewed.copy(refresh = renewed.refresh ?: before.refresh)
        if (stored?.refresh == before.refresh) credentials.write(encodeTokens(tokens))
        true
    }
}

fun encodeTokens(tokens: OAuthTokens): String = tebarJson.encodeToString(OAuthTokens.serializer(), tokens)

fun parseTokens(secret: String): OAuthTokens? =
    if (!secret.startsWith("{")) {
        null
    } else {
        runCatching { tebarJson.decodeFromString(OAuthTokens.serializer(), secret) }.getOrNull()
    }

/** The stored secret is either a pasted API key or the OAuth tokens. */
fun authFor(
    secret: String,
    credentials: SecureCredentialStore,
    baseUrl: String,
    engine: () -> HttpClientEngine,
): ApiAuth = parseTokens(secret)?.let { OAuthAuth(it, credentials, OAuthClient(baseUrl, engine)) } ?: KeyAuth(secret)

const val OAUTH_REDIRECT = "us.qif.contentai.tebar://oauth"

/** A sign-in that is waiting for the browser to come back. */
@Serializable
data class OAuthAttempt(val clientId: String, val state: String, val verifier: String)

/** The authorization code flow with PKCE for a public client. */
class OAuthClient(private val baseUrl: String, private val engine: () -> HttpClientEngine) {

    private suspend fun <T> http(block: suspend (HttpClient) -> T): T {
        val client = HttpClient(engine()) {
            expectSuccess = false
            followRedirects = false
        }
        return try {
            block(client)
        } finally {
            client.close()
        }
    }

    suspend fun register(): String = http { client ->
        val body = buildJsonObject {
            put("client_name", "Content AI (Tebar client)")
            putJsonArray("redirect_uris") { add(OAUTH_REDIRECT) }
            putJsonArray("grant_types") {
                add("authorization_code")
                add("refresh_token")
            }
            putJsonArray("response_types") { add("code") }
            put("token_endpoint_auth_method", "none")
        }
        val response = client.post("$baseUrl/oauth/register") {
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw ApiException(response.status.value, "oauth_failed", "", null)
        checkNotNull(tebarJson.parseToJsonElement(text).jsonObject.str("client_id"))
    }

    /** A new attempt and the page the user signs in on. */
    @OptIn(ExperimentalEncodingApi::class)
    fun begin(clientId: String): Pair<OAuthAttempt, String> {
        val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        val verifier = encoder.encode(secureRandomBytes(48))
        val state = encoder.encode(secureRandomBytes(16))
        val url = URLBuilder("$baseUrl/oauth/authorize").apply {
            parameters.append("response_type", "code")
            parameters.append("client_id", clientId)
            parameters.append("redirect_uri", OAUTH_REDIRECT)
            parameters.append("scope", "read write")
            parameters.append("state", state)
            parameters.append("code_challenge", encoder.encode(sha256(verifier.encodeToByteArray())))
            parameters.append("code_challenge_method", "S256")
        }.buildString()
        return OAuthAttempt(clientId, state, verifier) to url
    }

    /**
     * The code in the link the browser came back with, or null when the link does not
     * belong to [attempt] or the user refused.
     */
    fun codeFrom(redirect: String, attempt: OAuthAttempt): String? {
        if (!redirect.startsWith(OAUTH_REDIRECT)) return null
        val parameters = runCatching { Url(redirect).parameters }.getOrNull() ?: return null
        return parameters["code"].takeIf { parameters["state"] == attempt.state }
    }

    suspend fun exchange(attempt: OAuthAttempt, code: String): OAuthTokens = token(
        attempt.clientId,
        Parameters.build {
            append("grant_type", "authorization_code")
            append("code", code)
            append("redirect_uri", OAUTH_REDIRECT)
            append("client_id", attempt.clientId)
            append("code_verifier", attempt.verifier)
        },
    ) ?: throw ApiException(400, "oauth_failed", "", null)

    /** null when the server no longer accepts the refresh token. */
    suspend fun refresh(clientId: String, refreshToken: String): OAuthTokens? = token(
        clientId,
        Parameters.build {
            append("grant_type", "refresh_token")
            append("refresh_token", refreshToken)
            append("client_id", clientId)
        },
    )

    private suspend fun token(clientId: String, form: Parameters): OAuthTokens? = http { client ->
        val response = client.submitForm("$baseUrl/oauth/token", form) {
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
        }
        val text = response.bodyAsText()
        when {
            response.status.isSuccess() -> {
                val json = tebarJson.parseToJsonElement(text).jsonObject
                OAuthTokens(checkNotNull(json.str("access_token")), json.str("refresh_token"), clientId)
            }
            response.status.value in 400..401 -> null
            // A server problem is not a reason to sign the user out.
            else -> throw ApiException(response.status.value, "oauth_failed", "", null)
        }
    }
}
