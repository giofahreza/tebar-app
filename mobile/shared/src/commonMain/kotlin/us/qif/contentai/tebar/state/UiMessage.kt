package us.qif.contentai.tebar.state

import us.qif.contentai.tebar.data.PhotoTooLargeException
import kotlinx.coroutines.CancellationException
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.ReplyFailedException
import us.qif.contentai.tebar.data.ReplyUnconfirmedException

enum class MessageKey {
    RequestFailed, Offline, KeyInvalid, PlanRequired, ReadOnlyKey, Suspended, RateLimited,
    CredentialsStoreFailed, PostSent, PostUpdated, PostCanceled, RetryStarted, CacheCleared,
    ReplySent, PlanFeature, Saved, Deleted, LinkCopied, AddedToPost, ReplyDelivered, ReplyNotDelivered, ReplyUnknown, PhotoTooLarge, ActionSaved, ReplyQueued, ReplyFailed, SignInFailed, FilesSkipped,
}

sealed interface UiMessage {
    data class Localized(val key: MessageKey, val arg: String = "") : UiMessage
    data class Remote(val text: String) : UiMessage
}

internal fun Throwable.toUiMessage(): UiMessage = when (this) {
    is CancellationException -> throw this
    is ApiException -> when {
        code == "oauth_failed" -> UiMessage.Localized(MessageKey.SignInFailed)
        status == 401 -> UiMessage.Localized(MessageKey.KeyInvalid)
        code == "plan_required" -> UiMessage.Localized(MessageKey.PlanRequired)
        code == "plan_feature_unavailable" -> UiMessage.Localized(MessageKey.PlanFeature)
        code == "insufficient_scope" -> UiMessage.Localized(MessageKey.ReadOnlyKey)
        code == "account_suspended" -> UiMessage.Localized(MessageKey.Suspended)
        status == 429 -> UiMessage.Localized(MessageKey.RateLimited, (retryAfterSeconds ?: 60).toString())
        serverMessage.isNotBlank() -> UiMessage.Remote(serverMessage)
        else -> UiMessage.Localized(MessageKey.RequestFailed)
    }
    is ReplyFailedException ->
        if (reason.isBlank()) UiMessage.Localized(MessageKey.ReplyFailed) else UiMessage.Remote(reason)
    is ReplyUnconfirmedException -> UiMessage.Localized(
        when (delivered) {
            true -> MessageKey.ReplyDelivered
            false -> MessageKey.ReplyNotDelivered
            null -> MessageKey.ReplyUnknown
        },
    )
    is PhotoTooLargeException -> UiMessage.Localized(MessageKey.PhotoTooLarge)
    else -> UiMessage.Localized(MessageKey.Offline)
}
