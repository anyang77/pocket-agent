package dev.pocketagent.extensions

import dev.pocketagent.agent.AgentMessage
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DshTurnTest {
    private class Fake : McpTransport {
        val seen = mutableListOf<JSONObject>()
        var fail = false
        var prompt = "optional"
        var errors = 0
        override suspend fun send(message: JSONObject, expectReply: Boolean): JSONObject? {
            seen += message
            val result = when (message.getString("method")) {
                "initialize" -> JSONObject().put("protocolVersion", "2025-06-18")
                "tools/list" -> JSONObject().put("tools", JSONArray())
                "dsh/begin" -> if (fail) error("bad plugin") else JSONObject().put("context", prompt).put("promptErrors", errors)
                else -> JSONObject()
            }
            return JSONObject().put("id", message.opt("id")).put("result", result)
        }
        override fun close() {}
    }
    private val config = McpServerConfig("dsh-test", "fixture", "stdio", dshConversation = true)

    @Test fun explicitConsentAndLocalHostRequired() = runBlocking {
        for (cfg in listOf(config.copy(dshConversation = false), config.copy(enabled = false), config.copy(id = "ordinary"))) {
            val fake = Fake()
            val client = McpClient(cfg, fake)
            client.tools()
            assertTrue(runCatching { client.dsh("begin") }.isFailure)
            assertFalse(fake.seen.any { it.getString("method").startsWith("dsh/") })
        }
    }

    @Test fun eventsAreOrderedAndContextDoesNotMutateOrTransmitHistory() = runBlocking {
        val fake = Fake(); val client = McpClient(config, fake); client.tools()
        val dsh = DshTurn { _, _ -> fail("unexpected failure") }
        val history = listOf(AgentMessage("system", "internal"), AgentMessage("user", "hello"),
            AgentMessage("assistant", "previous", reasoningContent = "hidden"), AgentMessage("tool", "private result"))
        dsh.attach(mapOf(config.id to client)); dsh.begin("model", "hello", 1)
        val augmented = dsh.messages(history)
        assertEquals("hello", history[1].content)
        assertTrue(augmented[1].content!!.contains("optional"))
        assertSame(history[0], augmented[0]); assertSame(history[3], augmented[3])
        dsh.visible("one"); dsh.visible("two"); dsh.end("onetwo", true); dsh.tool("fixture",true); dsh.stop()
        assertSame(history, dsh.messages(history))
        assertEquals(listOf("begin","delta","delta","end","tool","stop"), fake.seen.drop(3).map { it.getString("method").substringAfter('/') })
        for (s in listOf("internal", "previous", "hidden", "private result")) assertFalse(fake.seen.toString().contains(s))
        val count = fake.seen.size
        dsh.begin("model", "new", 1); dsh.end("abc",false); dsh.stop()
        assertEquals(count, fake.seen.size)
    }

    @Test fun onlyAnActiveSuccessfulContributorCanPauseTheSavedPreset() = runBlocking {
        val fake = Fake().apply { prompt = "plugin style" }
        val selected = config.copy(dshPauseCustomPrompt = true)
        val extra = Fake().apply { prompt = "supplement" }
        val turn = DshTurn { _, _ -> }
        val history = listOf(AgentMessage("system", "base + saved + project"), AgentMessage("user", "hello"))
        turn.attach(mapOf("a" to McpClient(config, extra).also { it.tools() },
            "b" to McpClient(selected, fake).also { it.tools() }))
        suspend fun send(step: Int): List<AgentMessage> {
            turn.begin("demo", "hello", step)
            val request = turn.messages(history, "base + project")
            turn.end("ok", false)
            assertSame(history, turn.messages(history, "base + project"))
            return request
        }
        val first = send(1)
        assertEquals("base + project", first.first().content)
        assertTrue(first.last().content!!.contains("plugin style\nsupplement"))
        assertEquals("base + saved + project", history.first().content)
        assertFalse(fake.seen.toString().contains("saved"))
        fake.prompt = "  "
        assertSame(history.first(), send(2).first())
        fake.prompt = "broken"; fake.errors = 1
        val partial = send(3)
        assertSame(history.first(), partial.first())
        assertFalse(partial.last().content!!.contains("broken"))
        fake.errors = 0; fake.fail = true
        assertSame(history.first(), send(4).first())
        turn.stop()
    }

    @Test fun failureIsIsolatedAndDoesNotStopHealthyPlugins() = runBlocking {
        val bad = Fake().apply { fail = true }; val good = Fake()
        val failures = mutableListOf<String>()
        val dsh = DshTurn { id, _ -> failures.add(id) }
        dsh.attach(mapOf("bad" to McpClient(config,bad).also { it.tools() }, "good" to McpClient(config,good).also { it.tools() }))
        dsh.begin("model", "a".repeat(20000), 1); dsh.end("ok", false); dsh.stop()
        assertEquals(listOf("bad"), failures)
        assertEquals(16000, good.seen[3].getJSONObject("params").getString("input").length)
        assertEquals("dsh/stop", good.seen.last().getString("method"))
        assertEquals("dsh/begin", bad.seen.last().getString("method"))
    }
}
