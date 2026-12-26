package dev.pocketagent.extensions

import dev.pocketagent.data.AiSettings
import dev.pocketagent.data.ModelProfile
import dev.pocketagent.agent.AgentEvent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SubagentModelSelectionTest {
    private val parent = AiSettings(baseUrl = "https://parent.example", model = "parent", apiKey = "parent-test",
        contextWindow = 128_000, workspacePath = "/work/parent", reasoningEffort = "low")
    private val profile = ModelProfile("child", "Child", "https://child.example", "child-default", "child-test",
        256_000, "medium", enabledModels = listOf("child-default", "child-alternate"))

    @Test fun defaultFollowsParentAndReasoningCanBeOverriddenIndependently() {
        assertSame(parent, resolveSubagentSettings(parent, ExtensionSettings(), emptyList()))
        assertEquals(parent.copy(reasoningEffort = "auto"), resolveSubagentSettings(parent,
            ExtensionSettings(subagentReasoningEffort = "auto"), emptyList()))
    }

    @Test fun managerPassesSeparateModelCredentialsAndEffortWithoutChangingParentWorkspace() = runBlocking {
        val selection = ExtensionSettings(subagentProfileId = "child", subagentModel = "child-alternate", subagentReasoningEffort = "high")
        var sent: AiSettings? = null
        val manager = SubagentManager(this, { selection }, { model, config -> resolveSubagentSettings(model, config, listOf(profile)) }) { _, _, settings, emit ->
            sent = settings
            emit(AgentEvent.AssistantText("done"))
        }
        val id = manager.start("Review", "Read the workspace", parent, "")
        assertTrue(manager.waitFor(listOf(id), 2).contains("done"))
        val settings = checkNotNull(sent)
        assertEquals("child-alternate", settings.model)
        assertEquals("high", settings.reasoningEffort)
        assertEquals(profile.apiKey, settings.apiKey)
        assertEquals(profile.baseUrl, settings.baseUrl)
        assertEquals(profile.contextWindow, settings.contextWindow)
        assertEquals(parent.workspacePath, settings.workspacePath)
    }

    @Test fun deletedProfileOrDisabledModelDoesNotSilentlySwitchProviders() {
        val selection = ExtensionSettings(subagentProfileId = "child", subagentModel = "child-alternate")
        assertThrows(IllegalStateException::class.java) { resolveSubagentSettings(parent, selection, emptyList()) }
        assertThrows(IllegalArgumentException::class.java) {
            resolveSubagentSettings(parent, selection, listOf(profile.copy(enabledModels = listOf("child-default"))))
        }
    }
}
