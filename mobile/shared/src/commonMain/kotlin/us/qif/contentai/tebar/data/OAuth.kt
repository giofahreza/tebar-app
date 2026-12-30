package us.qif.contentai.tebar.data

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.parameters
import kotlin.io.encoding.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Where Tebar sends the browser back to. Android routes it to the app. */
const val OAUTH_REDIRECT = "us.qif.contentai.tebar://oauth"

private const val TOKENS_PREFIX = "oauth:"
private const val PENDING_PREFIX = "oauth-pending:"

/** What the credential store holds after signing in through the browser. */
@Serializable
internal data class OAuthTokens(val clientId: String, val access: String, val refresh: String? = null) {
    fun encode() = TOKENS_PREFIX + tebarJson.encodeToString(this)

    companion object {
        fun decode(stored: String?): OAuthTokens? = stored.decodeAfter(TOKENS_PREFIX)
    }
}

/** A sign-in waiting for the browser. Stored, so it survives the app being closed meanwhile. */
@Serializable
internal data class PendingSignIn(val clientId: String, val verifier: String, val state: String) {
    fun encode() = PENDING_PREFIX + tebarJson.encodeToString(this)

    companion object {
        fun decode(stored: String?): PendingSignIn? = stored.decodeAfter(PENDING_PREFIX)
    }
}

private inline fun <reified T> String?.decodeAfter(prefix: String): T? =
    this?.takeIf { it.startsWith(prefix) }?.let { runCatching { tebarJson.decodeFromString<T>(it.removePrefix(prefix)) }.getOrNull() }

/** True for an API key or OAuth tokens, false for nothing or an unfinished sign-in. */
fun isSignInCredential(stored: String?) = stored != null && !stored.startsWith(PENDING_PREFIX)

/** Whether two stored values are one sign-in, even if its tokens were refreshed in between. */
fun isSameSignIn(first: String, second: String?): Boolean {
    val tokens = OAuthTokens.decode(first) ?: return first == second
    return OAuthTokens.decode(second)?.clientId == tokens.clientId
}

/** The server refused a sign-in step. [description] is its own wording, for display only. */
class OAuthException(val status: Int, val description: String) : Exception("Tebar OAuth $status")

@Serializable
private data class ClientDto(@SerialName("client_id") val clientId: String)

@Serializable
private data class TokenDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
private data class OAuthErrorDto(@SerialName("error_description") val description: String = "")

private fun base64Url(bytes: ByteArray) = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)

/** Authorization code flow with PKCE for a public client, as Tebar's OAuth metadata describes it. */
internal class OAuthClient(private val client: HttpClient, private val baseUrl: String) {
    suspend fun register(): String {
        val body = buildJsonObject {
            put("client_name", "Content AI for Android")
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
        return response.read<ClientDto>().clientId
    }

    fun newSignIn(clientId: String) =
        PendingSignIn(clientId, verifier = base64Url(secureRandomBytes(32)), state = base64Url(secureRandomBytes(16)))

    fun authorizeUrl(pending: PendingSignIn, write: Boolean): String = URLBuilder("$baseUrl/oauth/authorize").apply {
        parameters.append("response_type", "code")
        parameters.append("client_id", pending.clientId)
        parameters.append("redirect_uri", OAUTH_REDIRECT)
        parameters.append("scope", if (write) "read write" else "read")
        parameters.append("state", pending.state)
        parameters.append("code_challenge", base64Url(sha256(pending.verifier.encodeToByteArray())))
        parameters.append("code_challenge_method", "S256")
    }.buildString()

    suspend fun exchange(pending: PendingSignIn, code: String): OAuthTokens {
        val token = token(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to OAUTH_REDIRECT,
            "client_id" to pending.clientId,
            "code_verifier" to pending.verifier,
        )
        return OAuthTokens(pending.clientId, token.accessToken, token.refreshToken)
    }

    /** Null when the sign-in can no longer be renewed. */
    suspend fun refresh(tokens: OAuthTokens): OAuthTokens? {
        val refresh = tokens.refresh ?: return null
        val token = try {
            token("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to tokens.clientId)
        } catch (error: OAuthException) {
            // A busy or broken server says nothing about the sign-in.
            if (error.status == 400 || error.status == 401) return null
            throw error
        }
        return tokens.copy(access = token.accessToken, refresh = token.refreshToken ?: refresh)
    }

    private suspend fun token(vararg fields: Pair<String, String>): TokenDto = client.post("$baseUrl/oauth/token") {
        setBody(FormDataContent(parameters { fields.forEach { (name, value) -> append(name, value) } }))
    }.read()

    private suspend inline fun <reified T> HttpResponse.read(): T {
        val text = bodyAsText()
        if (status.value !in 200..299) {
            val description = runCatching { tebarJson.decodeFromString<OAuthErrorDto>(text).description }.getOrNull()
            throw OAuthException(status.value, description.orEmpty())
        }
        return tebarJson.decodeFromString(text)
    }
}

/** The answer the browser brought back, or null when the link is not for [pending]. */
internal class Redirect(val code: String?) {
    companion object {
        fun parse(link: String, pending: PendingSignIn): Redirect? {
            if (!link.startsWith("$OAUTH_REDIRECT?")) return null
            val query = Url(link).parameters
            if (query["state"] != pending.state) return null
            return Redirect(query["code"])
        }
    }
}
