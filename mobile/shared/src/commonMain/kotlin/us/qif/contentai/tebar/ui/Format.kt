package us.qif.contentai.tebar.ui

import androidx.compose.runtime.Composable
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.MessageKey
import us.qif.contentai.tebar.state.UiMessage

internal val deviceTimeZone: TimeZone get() = TimeZone.currentSystemDefault()

@Composable
internal fun monthLabel(month: Int): String = stringResource(
    when (month) {
        1 -> Res.string.month_january
        2 -> Res.string.month_february
        3 -> Res.string.month_march
        4 -> Res.string.month_april
        5 -> Res.string.month_may
        6 -> Res.string.month_june
        7 -> Res.string.month_july
        8 -> Res.string.month_august
        9 -> Res.string.month_september
        10 -> Res.string.month_october
        11 -> Res.string.month_november
        else -> Res.string.month_december
    },
)

internal fun timeText(hour: Int, minute: Int): String =
    "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

@Composable
internal fun displayTime(instant: Instant): String {
    val local = instant.toLocalDateTime(deviceTimeZone)
    return stringResource(
        Res.string.date_time_display,
        monthLabel(local.month.number),
        local.day,
        local.year,
        timeText(local.hour, local.minute),
    )
}

@Composable
internal fun lastUpdatedText(instant: Instant?): String =
    if (instant == null) stringResource(Res.string.never_updated)
    else stringResource(Res.string.last_updated, displayTime(instant))

@Composable
internal fun PostStatus.label(): String = stringResource(
    when (this) {
        PostStatus.Draft -> Res.string.status_draft
        PostStatus.Scheduled -> Res.string.status_scheduled
        PostStatus.Publishing -> Res.string.status_publishing
        PostStatus.Published -> Res.string.status_published
        PostStatus.Partial -> Res.string.status_partial
        PostStatus.Failed -> Res.string.status_failed
        PostStatus.Canceled -> Res.string.status_canceled
        PostStatus.Unknown -> Res.string.status_unknown
    },
)

@Composable
internal fun UiMessage.asText(): String = when (this) {
    is UiMessage.Remote -> text
    is UiMessage.Localized -> {
        val resource = when (key) {
            MessageKey.RequestFailed -> Res.string.msg_request_failed
            MessageKey.Offline -> Res.string.msg_offline
            MessageKey.KeyInvalid -> Res.string.msg_key_invalid
            MessageKey.PlanRequired -> Res.string.msg_plan_required
            MessageKey.ReadOnlyKey -> Res.string.msg_read_only
            MessageKey.Suspended -> Res.string.msg_suspended
            MessageKey.RateLimited -> Res.string.msg_rate_limited
            MessageKey.CredentialsStoreFailed -> Res.string.msg_credentials_store
            MessageKey.PostSent -> Res.string.msg_post_sent
            MessageKey.PostUpdated -> Res.string.msg_post_updated
            MessageKey.PostCanceled -> Res.string.msg_post_canceled
            MessageKey.RetryStarted -> Res.string.msg_retry_started
            MessageKey.CacheCleared -> Res.string.msg_cache_cleared
            MessageKey.ReplySent -> Res.string.msg_reply_sent
            MessageKey.PlanFeature -> Res.string.msg_plan_feature
            MessageKey.Saved -> Res.string.msg_saved
            MessageKey.Deleted -> Res.string.msg_deleted
            MessageKey.LinkCopied -> Res.string.msg_link_copied
            MessageKey.AddedToPost -> Res.string.msg_added_to_post
            MessageKey.ReplyDelivered -> Res.string.msg_reply_delivered
            MessageKey.ReplyNotDelivered -> Res.string.msg_reply_not_delivered
            MessageKey.ReplyUnknown -> Res.string.msg_reply_unknown
            MessageKey.PhotoTooLarge -> Res.string.msg_photo_too_large
            MessageKey.FilesSkipped -> Res.string.msg_files_skipped
            MessageKey.ReplyQueued -> Res.string.msg_reply_queued
        MessageKey.ReplyFailed -> Res.string.msg_reply_failed
        MessageKey.SignInFailed -> Res.string.msg_sign_in_failed
        MessageKey.ActionSaved -> Res.string.msg_saved
        }
        stringResource(resource, arg)
    }
}
