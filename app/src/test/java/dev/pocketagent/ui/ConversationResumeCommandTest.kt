package dev.pocketagent.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversationResumeCommandTest {
    private val id = "7a48b402-0684-4c7e-848d-ff4a2bc21351"
    private val expected = ConversationResumeCommand.Resume(id)

    @Test fun bareAndPastedHistoryIdsAreRecognized() {
        listOf(id, "  ${id.uppercase()}\n", "深度 ID：$id", "历史对话ID: `$id`", "`$id`").forEach {
            assertEquals(it, expected, parseConversationResumeCommand(it))
        }
    }

    @Test fun explicitCommandAcceptsSpacesTabsAndNewlines() {
        listOf("/resume $id", "/RESUME\t$id", "/resume\n深度 ID：$id", "/resume\u3000$id").forEach {
            assertEquals(it, expected, parseConversationResumeCommand(it))
        }
    }

    @Test fun handoffAndLegacyForkBothCreateACleanContinuation() {
        listOf("/handoff $id", "/HANDOFF\u3000$id", "/fork $id", "/FORK\t深度 ID：${id.uppercase()}").forEach {
            assertEquals(it, ConversationResumeCommand.Handoff(id), parseConversationResumeCommand(it))
        }
        assertNull(parseConversationResumeCommand("/forked $id"))
        assertNull(parseConversationResumeCommand("/handoffed $id"))
    }

    @Test fun invalidExplicitCommandsAreNotModelPrompts() {
        listOf("/resume", "/resume 123", "/resume $id 请继续", "/fork", "/fork 123", "深度 ID：").forEach {
            assertEquals(it, ConversationResumeCommand.Invalid, parseConversationResumeCommand(it))
        }
    }

    @Test fun regularMessagesAndOtherCommandsAreNotResumeRequests() {
        listOf("请检查 $id", "深度 ID：$id 这是日志上的值", "/resume-confirm $id", "/resume-cancel", "/resumed $id").forEach {
            assertNull(it, parseConversationResumeCommand(it))
        }
    }
}
