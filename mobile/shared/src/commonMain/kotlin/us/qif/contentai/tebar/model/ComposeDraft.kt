package us.qif.contentai.tebar.model

import kotlinx.serialization.Serializable

@Serializable
data class TargetDraft(
    val accountId: String,
    val platform: String,
    /** null follows the shared text. */
    val content: String? = null,
    val youtubeTitle: String = "",
    val youtubeMadeForKids: Boolean? = null,
    val pinterestBoardId: String = "",
    val tiktokPrivacy: String = "",
    /** The other platform options, by API key. Blank or missing leaves the server's default. */
    val extra: Map<String, String> = emptyMap(),
)

@Serializable
data class DraftMedia(
    val path: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val mediaId: String? = null,
)

/** The create endpoint documents no way to save a server draft, so there is no draft mode. */
@Serializable
enum class SendMode { Now, Schedule }

/** Unsent post kept on the phone. One at a time. */
@Serializable
data class ComposeDraft(
    val content: String = "",
    val targets: List<TargetDraft> = emptyList(),
    val media: List<DraftMedia> = emptyList(),
    val mode: SendMode = SendMode.Schedule,
    val scheduledAt: String? = null,
    val idempotencyKey: String? = null,
    val idempotencyBody: String? = null,
    /** Set when the post was started from an idea. */
    val ideaId: String? = null,
) {
    val isBlank: Boolean get() = content.isBlank() && media.isEmpty() && targets.isEmpty()
}

enum class DraftProblem { NoAccount, Empty, NoTime, PastTime, YoutubeTitle, YoutubeKids, PinterestBoard, PinterestPhoto, TiktokPrivacy }
