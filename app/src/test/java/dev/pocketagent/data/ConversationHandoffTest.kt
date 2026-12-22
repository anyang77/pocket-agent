package dev.pocketagent.data

import dev.pocketagent.agent.AgentMessage
import dev.pocketagent.agent.ToolActivity
import dev.pocketagent.ui.NEW_CONVERSATION_GREETING
import dev.pocketagent.ui.parseConversationResumeCommand
import org.junit.Assert.*
import org.junit.Test
import java.io.StringReader
import java.io.StringWriter

class ConversationHandoffTest {
    @Test fun newSessionStartsWithOnlyALocalReference() {
        val source = StoredConversation(3, "修复任务", 10, 20,
            messages = listOf(StoredMessage(31, "USER", "修好构建并保留旧数据", 12)),
            agentMessages = listOf(AgentMessage("tool", "raw-tool-result")),
            modelSelection = ConversationModelSelection("provider", "model", "high"),
            workspacePath = "/source/project")
        val target = source.handoffAsNewConversation(9, 99, 100)
        assertNotEquals(source.deepId, target.deepId)
        assertEquals(source.deepId, target.inheritedFromDeepId)
        assertEquals(source.modelSelection, target.modelSelection)
        assertEquals(source.workspacePath, target.workspacePath)
        assertEquals(listOf(StoredMessage(100, "ASSISTANT", NEW_CONVERSATION_GREETING, 99)), target.messages)
        assertTrue(target.agentMessages.isEmpty())
        val message = conversationHandoffMessage(source.deepId)
        assertEquals("继承对话 ID：${source.deepId}", message)
        assertNull(parseConversationResumeCommand(message))
        val json = StringWriter()
        ConversationJson.write(json, listOf(source, target))
        assertEquals(listOf(target, source), ConversationJson.read(StringReader(json.toString())))
    }

    @Test fun onlyTheExplicitSourceCanBeLookedUp() {
        var lookedUp = false
        assertNull(readInheritedConversation("selected-id", "random-id", null) { lookedUp = true; null })
        assertFalse(lookedUp)
        assertNull(readInheritedConversation(null, "selected-id", null) { lookedUp = true; null })
        assertFalse(lookedUp)
        assertNull(readInheritedConversation("selected-id", "selected-id", null) { lookedUp = true; null })
        assertTrue(lookedUp)
    }

    @Test fun zeroCursorReadsLatestPageInsteadOfReturningFalseEmptyHistory() {
        val source = StoredConversation(3, "旧任务", 10, 20,
            messages = (1..6).map { i -> StoredMessage(i.toLong(), "USER", "task-$i", 12) })
        val latest = requireNotNull(readInheritedConversation(source.deepId, source.deepId, null) { source })
        val zero = requireNotNull(readInheritedConversation(source.deepId, source.deepId, 0) { source })
        assertEquals(latest.toString(), zero.toString())
        assertEquals("task-6", zero.getJSONArray("messages").getJSONObject(3).getString("text"))
        val older = requireNotNull(readInheritedConversation(source.deepId, source.deepId, zero.getInt("next_before")) { source })
        assertEquals(2, older.getJSONArray("messages").length())
        assertEquals("task-2", older.getJSONArray("messages").getJSONObject(1).getString("text"))
        assertTrue(older.isNull("next_before"))
    }

    @Test fun pagesContainOnlyBoundedVisibleTextAndNoRecursiveHandoff() {
        val source = StoredConversation(3, "修复任务", 10, 20, buildList {
            add(StoredMessage(1, "ASSISTANT", NEW_CONVERSATION_GREETING, 10))
            add(StoredMessage(2, "USER", conversationHandoffMessage("parent-id"), 11))
            repeat(300) { i -> add(StoredMessage(3L + i, "USER", "task-$i", 12)) }
            add(StoredMessage(400, "ASSISTANT", "开头" + "内容😃".repeat(10_000) + "回归通过\n⚙ raw-tool-trace",
                20, reasoning = "hidden-thought", activities = listOf(ToolActivity("run_command", "raw-command", true, "raw-output")),
                attachments = listOf(ChatAttachment("image", "截图", "/attachment-secret", "image"))))
        }, inheritedFromDeepId = "parent-id", agentMessages = listOf(AgentMessage("tool", "raw-model-tool")))
        val latest = requireNotNull(readInheritedConversation(source.deepId, source.deepId.uppercase(), null) { source })
        val messages = latest.getJSONArray("messages")
        assertEquals(HANDOFF_PAGE_SIZE, messages.length())
        assertEquals("task-297", messages.getJSONObject(0).getString("text"))
        val last = messages.getJSONObject(HANDOFF_PAGE_SIZE - 1)
        val excerpt = last.getString("text")
        assertTrue(last.getBoolean("truncated"))
        assertTrue(excerpt.length <= 480)
        assertTrue(excerpt.startsWith("开头") && excerpt.endsWith("回归通过"))
        assertEquals(excerpt, excerpt.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8))
        for (text in listOf("attachment-secret", "raw-command", "raw-output", "hidden-thought", "raw-tool-trace", "raw-model-tool", "parent-id")) {
            assertFalse(text, latest.toString().contains(text))
        }
        val previous = requireNotNull(readInheritedConversation(source.deepId, source.deepId, latest.getInt("next_before")) { source })
        assertEquals("task-296", previous.getJSONArray("messages").getJSONObject(3).getString("text"))
        val oldest = requireNotNull(readInheritedConversation(source.deepId, source.deepId, 3) { source })
        assertEquals(1, oldest.getJSONArray("messages").length())
        assertTrue(oldest.isNull("next_before"))
    }
}
