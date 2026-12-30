package us.qif.contentai.tebar.state

import kotlinx.coroutines.CancellationException
import us.qif.contentai.tebar.data.ApiException
import us.qif.contentai.tebar.data.ReplyQueuedException
import us.qif.contentai.tebar.data.ReplyUnconfirmedException

enum class MessageKey {
    RequestFailed, Offline, KeyInvalid, PlanRequired, ReadOnlyKey, Suspended, RateLimited,
    CredentialsStoreFailed, PostSent, PostUpdated, PostCanceled, RetryStarted, CacheCleared,
    ReplySent, ReplyDelivered, ReplyNotDelivered, ReplyUnknown, PhotoTooLarge, ActionSaved,
    PlanFeature, ReplyQueued, Uploaded, Deleted, MessageSent, SignInFailed,
}

sealed interface UiMessage {
    data class Localized(val key: MessageKey, val arg: String = "") : UiMessage
    data class Remote(val text: String) : UiMessage
}

internal fun Throwable.toUiMessage(): UiMessage = when (this) {
    is CancellationException -> throw this
    is ApiException -> when {
        status == 401 -> UiMessage.Localized(MessageKey.KeyInvalid)
        code == "plan_required" -> UiMessage.Localized(MessageKey.PlanRequired)
        code == "insufficient_scope" -> UiMessage.Localized(MessageKey.ReadOnlyKey)
        code == "plan_feature_unavailable" -> UiMessage.Localized(MessageKey.PlanFeature)
        code == "account_suspended" -> UiMessage.Localized(MessageKey.Suspended)
        status == 429 -> UiMessage.Localized(MessageKey.RateLimited, (retryAfterSeconds ?: 60).toString())
        serverMessage.isNotBlank() -> UiMessage.Remote(serverMessage)
        else -> UiMessage.Localized(MessageKey.RequestFailed)
    }
    is ReplyUnconfirmedException -> UiMessage.Localized(
        when (delivered) {
            true -> MessageKey.ReplyDelivered
            false -> MessageKey.ReplyNotDelivered
            null -> MessageKey.ReplyUnknown
        },
    )
    is ReplyQueuedException -> UiMessage.Localized(MessageKey.ReplyQueued)
    else -> UiMessage.Localized(MessageKey.Offline)
}
