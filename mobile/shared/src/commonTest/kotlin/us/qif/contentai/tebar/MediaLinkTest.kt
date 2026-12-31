package us.qif.contentai.tebar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import us.qif.contentai.tebar.model.mediaDownloadUrl

class MediaLinkTest {
    private val direct = "https://drive.usercontent.google.com/download?id=a1_B-2&export=download&confirm=t"

    @Test
    fun driveShareLinksBecomeFileDownloads() {
        listOf(
            "https://drive.google.com/file/d/a1_B-2/view?usp=sharing",
            " https://drive.google.com/file/u/1/d/a1_B-2/view ",
            "https://drive.google.com/open?id=a1_B-2",
            "https://drive.google.com/uc?export=download&id=a1_B-2",
        ).forEach { assertEquals(direct, mediaDownloadUrl(it), it) }
    }

    @Test
    fun otherSecureLinksAreLeftAlone() {
        val link = "https://example.com/video.mp4?x=1"
        assertEquals(link, mediaDownloadUrl(link))
    }

    @Test
    fun anythingElseIsRefused() {
        listOf("", "video.mp4", "http://example.com/a.jpg", "https://example.com/a b.jpg")
            .forEach { assertNull(mediaDownloadUrl(it), it) }
    }
}
