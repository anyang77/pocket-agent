package dev.pocketagent.extensions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DshStatusTest {
    private val off = McpServerConfig("dsh-demo", "demo", "stdio", enabled = false)

    @Test fun singleSwitchGrantsAndRevokesTogether() {
        val on = off.withDshEnabled(true)
        assertTrue(on.dshActive)
        assertEquals(off, on.withDshEnabled(false))
        assertFalse(on.copy(dshConversation = false).dshActive)
        assertFalse(on.copy(dshPauseCustomPrompt = false).dshActive)
        assertTrue(runCatching { off.copy(id = "ordinary").withDshEnabled(true) }.isFailure)
    }

    @Test fun onlyUsablePluginSkillsReplaceLocalSkills() {
        val on = off.withDshEnabled(true)
        val ready = McpServerState(on.id, "已连接", tools = listOf("codemate_skill_list", "codemate_skill_read"), dshSkillCount = 1)
        assertTrue(ready.suppliesSkillsFor(on))
        assertFalse(ready.suppliesSkillsFor(off))
        assertFalse(ready.suppliesSkillsFor(on.copy(dshPauseCustomPrompt = false)))
        assertFalse(ready.suppliesSkillsFor(on.copy(id = "dsh-other")))
        assertFalse(ready.copy(dshSkillCount = 0).suppliesSkillsFor(on))
        assertFalse(ready.copy(tools = listOf("codemate_skill_list")).suppliesSkillsFor(on))
        assertFalse(ready.copy(error = "unavailable").suppliesSkillsFor(on))
        assertFalse(ready.copy(connecting = true).suppliesSkillsFor(on))
    }

    @Test fun toolCountIsIndependentOfMissingServices() {
        val details = dshConnectionDetails(JSONObject("""{"sections":3,"listeners":8,"unsupported":3,
            "missingServices":3,"missingServicesNames":["agentPresets","dshGo","webServer"]}"""))
        val state = McpServerState("dsh-test", "已连接", 7, dshDetails = details)
        assertEquals("已连接 · 已注册 7 个工具", state.connectionLabel)
        assertEquals("0 个技能 · 3 个提示段 · 8 个监听器\n未适配的宿主服务：3 项（agentPresets、dshGo、webServer）", details)
    }

    @Test fun localServicesReportLimitsAlongsideGenuinelyMissingServices() {
        val details = dshConnectionDetails(JSONObject("""{"presets":1,"panels":1,"routes":8,"missingServices":1,
            "missingServicesNames":["other"],"unsupported":1}"""))
        assertTrue(details.contains("预设：1 个（仅登记，不切换 Agent）"))
        assertTrue(details.contains("面板：1 个（只读预览）"))
        assertTrue(details.contains("Web 路由：8 条（仅进程内，未开放端口）"))
        assertTrue(details.endsWith("未适配的宿主服务：1 项（other）"))
    }

    @Test fun eventFailuresAndLegacyStatsAreNotToolFailures() {
        val details = dshConnectionDetails(JSONObject("""{"missingEvents":1,"unsupported":1,"errors":2}"""))
        assertTrue(details.endsWith("\n未适配的宿主事件：1 项\n回调异常：2 次"))
        assertTrue(dshConnectionDetails(JSONObject().put("unsupported", 3)).endsWith("其他未适配的宿主接口：3 项"))
        assertFalse(dshConnectionDetails(JSONObject()).contains("未适配"))
        assertEquals("已连接 · 已注册 0 个工具", McpServerState("dsh-test", "已连接", dshDetails = details).connectionLabel)
        assertEquals("已连接 · 2 个工具", McpServerState("mcp", "已连接", 2).connectionLabel)
        assertEquals("未连接", McpServerState("mcp").connectionLabel)
    }
}
