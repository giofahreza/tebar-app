package us.qif.contentai.tebar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import us.qif.contentai.tebar.model.AutomationDraft
import us.qif.contentai.tebar.model.AutomationKind
import us.qif.contentai.tebar.model.actions

class AutomationTimingTest {
    private val reply = AutomationDraft(kind = AutomationKind.CommentReply, publicReplies = "a\nb\nc")

    private fun delayOf(draft: AutomationDraft, existing: String = "{}") =
        draft.actions(Json.parseToJsonElement(existing).jsonObject)["timing"]?.jsonObject?.get("delay_min_seconds").toString()

    @Test
    fun commentRepliesGetAPaceTebarAccepts() {
        assertEquals("30", delayOf(reply))
        assertEquals("30", delayOf(reply, """{"timing":{"delay_min_seconds":5}}"""))
    }

    @Test
    fun aSlowerPaceSetOnTheWebIsKept() {
        assertEquals("120", delayOf(reply, """{"timing":{"delay_min_seconds":120}}"""))
    }

    @Test
    fun otherKindsAreLeftToTebar() {
        assertNull(AutomationDraft(kind = AutomationKind.CommentToDm, message = "hi").actions()["timing"])
    }
}
