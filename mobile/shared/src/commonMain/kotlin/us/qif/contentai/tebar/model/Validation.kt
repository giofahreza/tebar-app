package us.qif.contentai.tebar.model

import kotlin.time.Instant

/** Checks the phone can make before uploading anything; the server still validates every target. */
fun ComposeDraft.problems(now: Instant): List<DraftProblem> = buildList {
    if (targets.isEmpty()) add(DraftProblem.NoAccount)
    if (media.isEmpty() && targets.any { (it.content ?: content).isBlank() }) add(DraftProblem.Empty)
    if (mode == SendMode.Schedule) {
        val at = scheduledAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
        if (at == null) add(DraftProblem.NoTime) else if (at <= now) add(DraftProblem.PastTime)
    }
    if (targets.any { it.hasInvalidOption() }) add(DraftProblem.InvalidOption)
    targets.forEach { target ->
        when (target.platform) {
            "youtube" -> {
                if (target.youtubeTitle.isBlank()) add(DraftProblem.YoutubeTitle)
                if (target.youtubeMadeForKids == null) add(DraftProblem.YoutubeKids)
            }
            "pinterest" -> {
                if (target.pinterestBoardId.isBlank()) add(DraftProblem.PinterestBoard)
                if (media.size != 1 || media.single().mimeType.startsWith("video/")) add(DraftProblem.PinterestPhoto)
            }
        }
    }
}.distinct()

/**
 * TikTok needs a privacy choice for a direct post. An account that is "video public only"
 * gets no choice for videos, but still needs one for photos.
 */
fun ComposeDraft.needsTiktokPrivacy(videoPublicOnly: Boolean): Boolean =
    !(videoPublicOnly && media.isNotEmpty() && media.all { it.mimeType.startsWith("video/") })
