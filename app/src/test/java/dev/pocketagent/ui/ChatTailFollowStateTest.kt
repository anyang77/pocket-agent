package dev.pocketagent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTailFollowStateTest {
    @Test fun `a send with an assistant placeholder resumes following`() {
        val previous = ChatEntry(1, ChatRole.USER, "before")
        val state = ChatTailFollowState(previous.id)
        state.onDragTowardHistory()
        val sent = listOf(previous, ChatEntry(2, ChatRole.USER, "next"), ChatEntry(3, ChatRole.ASSISTANT, "", pending = true))

        state.onMessagesChanged(sent.latestUserEntryId())

        assertTrue(state.enabled)
        assertEquals(3, ChatTailLayout(true, false, state.enabled, 3).scrollTarget)
    }

    @Test fun `streaming the same reply does not interrupt reading history`() {
        val messages = listOf(ChatEntry(1, ChatRole.USER, "start"), ChatEntry(2, ChatRole.ASSISTANT, "", pending = true))
        val state = ChatTailFollowState(messages.latestUserEntryId())
        state.onDragTowardHistory()
        val streamed = messages.dropLast(1) + messages.last().copy(content = "new text")

        state.onMessagesChanged(streamed.latestUserEntryId())

        assertFalse(state.enabled)
        assertNull(ChatTailLayout(true, false, state.enabled, 2).scrollTarget)
    }

    @Test fun `jump to latest explicitly resumes following`() {
        val state = ChatTailFollowState(1)
        state.onDragTowardHistory()
        state.resume()

        assertTrue(state.enabled)
        assertEquals(2, ChatTailLayout(true, false, state.enabled, 2).scrollTarget)
    }

    @Test fun `remeasuring a growing reply can scroll with the same item count`() {
        assertNull(ChatTailLayout(true, true, true, 5).scrollTarget)
        assertEquals(5, ChatTailLayout(true, false, true, 5).scrollTarget)
    }

    @Test fun `no scroll while the list is busy or unloaded`() {
        assertNull(ChatTailLayout(false, false, true, 5).scrollTarget)
        assertNull(ChatTailLayout(false, false, true, -1).scrollTarget)
    }
}
