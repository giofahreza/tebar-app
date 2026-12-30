package us.qif.contentai.tebar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import us.qif.contentai.tebar.data.PostEdit
import us.qif.contentai.tebar.data.createBody
import us.qif.contentai.tebar.data.updateBody
import us.qif.contentai.tebar.model.ComposeDraft
import us.qif.contentai.tebar.model.DraftMedia
import us.qif.contentai.tebar.model.needsTiktokPrivacy
import us.qif.contentai.tebar.model.DraftProblem
import us.qif.contentai.tebar.model.Post
import us.qif.contentai.tebar.model.PostStatus
import us.qif.contentai.tebar.model.PostTarget
import us.qif.contentai.tebar.model.SendMode
import us.qif.contentai.tebar.model.TargetDraft
import us.qif.contentai.tebar.model.problems

private val NOW = Instant.parse("2026-12-30T00:00:00Z")

class RequestBodyTest {
    private fun target(id: String, status: String) = PostTarget(id, "x", id, status, null, null, null, null)

    private fun post(status: PostStatus, vararg targets: PostTarget) =
        Post("p", "Old", status, null, null, NOW, targets.toList(), emptyList())

    @Test
    fun publishingNowSendsNoScheduleTime() {
        val draft = ComposeDraft(
            content = "Hi",
            targets = listOf(TargetDraft("y", "youtube", youtubeTitle = " Title ", youtubeMadeForKids = false)),
            mode = SendMode.Now,
            scheduledAt = "2027-01-01T00:00:00Z",
        )

        assertEquals(
            """{"content":"Hi","targets":[{"account_id":"y","options":{"title":"Title","made_for_kids":false}}]}""",
            createBody(draft).toString(),
        )
        assertEquals(
            "\"2027-01-01T00:00:00Z\"",
            createBody(draft.copy(mode = SendMode.Schedule))["scheduled_at"].toString(),
        )
    }

    @Test
    fun aPartlyPublishedPostOnlyChangesFailedAccounts() {
        val post = post(PostStatus.Partial, target("ok", "published"), target("bad", "failed"))

        val body = updateBody(post, PostEdit("New", mapOf("bad" to "Again"), NOW))

        assertEquals("""{"targets":[{"account_id":"bad","content":"Again"}]}""", body.toString())
    }

    @Test
    fun removingAnAccountTextSendsAnExplicitNull() {
        val post = post(PostStatus.Scheduled, target("a", "pending"))

        val body = updateBody(post, PostEdit("New", mapOf("a" to null), null))

        assertEquals("""{"content":"New","targets":[{"account_id":"a","content":null}]}""", body.toString())
    }

    @Test
    fun aVideoPublicOnlyTiktokAccountStillNeedsPrivacyForPhotos() {
        val photo = ComposeDraft(media = listOf(DraftMedia("p", "p.jpg", "image/jpeg", 1)))
        val video = ComposeDraft(media = listOf(DraftMedia("v", "v.mp4", "video/mp4", 1)))

        assertEquals(true, photo.needsTiktokPrivacy(videoPublicOnly = true))
        assertEquals(false, video.needsTiktokPrivacy(videoPublicOnly = true))
        assertEquals(true, video.needsTiktokPrivacy(videoPublicOnly = false))
    }

    @Test
    fun missingPlatformFieldsAreReportedBeforeUploading() {
        val draft = ComposeDraft(
            targets = listOf(TargetDraft("y", "youtube"), TargetDraft("p", "pinterest")),
            mode = SendMode.Schedule,
            scheduledAt = "2026-01-01T00:00:00Z",
        )

        assertEquals(
            listOf(
                DraftProblem.Empty,
                DraftProblem.PastTime,
                DraftProblem.YoutubeTitle,
                DraftProblem.YoutubeKids,
                DraftProblem.PinterestBoard,
                DraftProblem.PinterestPhoto,
            ),
            draft.problems(NOW),
        )
    }
}
