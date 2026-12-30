package us.qif.contentai.tebar.model

import kotlin.time.Instant

data class MediaItem(
    val id: String,
    val isVideo: Boolean,
    val mimeType: String,
    val name: String,
    val previewUrl: String?,
    val sizeBytes: Long,
    val ready: Boolean,
    val usedCount: Int,
    val deletesAt: Instant?,
)

data class MediaUsage(val usedBytes: Long, val limitBytes: Long, val count: Int)

data class Idea(
    val id: String,
    val columnId: String,
    val text: String,
    /** The board cuts long text; the whole idea is fetched before it is changed. */
    val truncated: Boolean,
    val media: List<PostMedia>,
    val usedInPosts: Int,
)

data class IdeaColumn(val id: String, val name: String, val ideas: List<Idea>)
