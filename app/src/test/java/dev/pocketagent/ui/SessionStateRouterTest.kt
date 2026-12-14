package dev.pocketagent.ui

import dev.pocketagent.agent.AgentChoice
import dev.pocketagent.data.AiSettings
import dev.pocketagent.data.ConversationModelSelection
import dev.pocketagent.data.FileEntry
import dev.pocketagent.data.ModelProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class SessionStateRouterTest {
    private fun session(id: Long, text: String = "session-$id") = AppUiState(
        currentConversationId = id,
        chat = listOf(ChatEntry(id, ChatRole.ASSISTANT, text)),
    )

    @Test fun hiddenOutputDoesNotReplaceVisibleConversation() = runTest {
        val router = SessionStateRouter(AppUiState())
        router.show(session(1))
        router.show(session(2))
        withContext(router.context(1) + Dispatchers.Default) {
            router.update { it.copy(chat = it.chat.map { entry -> entry.copy(content = "background result") }, agentRunning = true) }
        }
        assertEquals(2L, router.asStateFlow().value.currentConversationId)
        assertEquals("session-2", router.value.chat.single().content)
        router.show(session(1, "stale persisted text"))
        assertEquals("background result", router.value.chat.single().content)
        assertTrue(router.value.agentRunning)
    }

    @Test fun queueDraftApprovalAndChoiceAreRestoredForEachSession() {
        val router = SessionStateRouter(AppUiState())
        val approval = PendingApproval(7, "edit", "a.kt", "write")
        val choice = PendingUserChoice("which?", listOf(AgentChoice("a", "A"), AgentChoice("b", "B")))
        router.show(session(1).copy(agentInputDraft = "draft A",
            queuedPrompts = listOf(QueuedPrompt(9, "next A")), pendingApproval = approval, pendingUserChoice = choice))
        router.show(session(2))
        assertNull(router.value.pendingApproval)
        assertNull(router.value.pendingUserChoice)
        assertTrue(router.value.queuedPrompts.isEmpty())
        router.show(session(1))
        assertEquals("draft A", router.value.agentInputDraft)
        assertEquals("next A", router.value.queuedPrompts.single().text)
        assertEquals(approval, router.value.pendingApproval)
        assertEquals(choice, router.value.pendingUserChoice)
    }

    @Test fun finishingOneSessionDoesNotStopAnother() = runTest {
        val router = SessionStateRouter(AppUiState())
        router.show(session(1).copy(agentRunning = true, agentStatus = "A running"))
        router.show(session(2).copy(agentRunning = true, agentStatus = "B running"))
        withContext(router.context(1)) { router.update { it.copy(agentRunning = false, agentStatus = null) } }
        assertTrue(router.value.agentRunning)
        assertEquals("B running", router.value.agentStatus)
        assertFalse(requireNotNull(router.snapshot(1)).agentRunning)
    }

    @Test fun switchingDoesNotRevertGlobalSettingsOrRunningMarkers() = runTest {
        val router = SessionStateRouter(AppUiState())
        router.show(session(1))
        router.show(session(2))
        router.publish { it.copy(settings = AiSettings(model = "new-model"), runningConversationIds = setOf(1, 2)) }
        withContext(router.context(1)) {
            assertEquals("new-model", router.value.settings.model)
            router.update { it.copy(agentStatus = "A") }
        }
        router.show(session(1))
        assertEquals("new-model", router.value.settings.model)
        assertEquals(setOf(1L, 2L), router.value.runningConversationIds)
    }

    @Test fun switchingPreservesAllGlobalStateIncludingCompletedOnboarding() = runTest {
        val router = SessionStateRouter(AppUiState())
        router.show(session(1))
        router.show(session(2))
        router.publish { it.copy(
            onboardingCompleted = true, welcomeAccepted = true,
            promptPresets = dev.pocketagent.data.PromptPresets().save("teacher", "导师", "你是一位 Kotlin 导师").select("teacher"),
            tab = AppTab.AGENT, availableModels = listOf("current-model"),
            activeFile = "unsaved.kt", editorContent = "unsaved changes", editorDirty = true,
            currentDirectory = "src", terminalOutput = "latest output",
        ) }
        val global = router.value
        // Includes both a stale existing snapshot and a newly created conversation.
        for (id in listOf(1L, 3L, 2L, 1L)) {
            router.show(session(id))
            assertTrue(router.value.onboardingCompleted)
            assertEquals(global.withConversation(router.value), router.value)
        }
        withContext(router.context(2)) {
            router.update { it.copy(agentStatus = "background progress") }
            assertTrue(router.value.onboardingCompleted)
        }
        router.show(session(2))
        assertTrue(router.value.onboardingCompleted)
        assertEquals(global.withConversation(router.value), router.value)
    }

    @Test fun historySaveErrorsAreGlobalAndClearOnlyGlobally() = runTest {
        val router = SessionStateRouter(AppUiState())
        router.show(session(1))
        router.show(session(2))
        withContext(router.context(1)) {
            router.publish { it.copy(historyStorageError = "not saved") }
        }
        assertEquals("not saved", router.value.historyStorageError)
        router.show(session(1))
        assertEquals("not saved", router.value.historyStorageError)
        router.publish { it.copy(historyStorageError = null) }
        router.show(session(2))
        router.show(session(1))
        assertNull(router.value.historyStorageError)
    }

    @Test fun twoConcurrentStreamsRetainAllTheirOwnDeltas() = runTest {
        val router = SessionStateRouter(AppUiState())
        router.show(session(1, ""))
        router.show(session(2, ""))
        val start = CompletableDeferred<Unit>()
        val jobs = (1L..2L).map { id ->
            launch(Dispatchers.Default + router.context(id)) {
                start.await()
                repeat(100) {
                    router.update { state -> state.copy(chat = state.chat.map { it.copy(content = it.content + id) }) }
                }
            }
        }
        start.complete(Unit)
        jobs.forEach { it.join() }
        assertEquals("1".repeat(100), router.snapshot(1)?.chat?.single()?.content)
        assertEquals("2".repeat(100), router.snapshot(2)?.chat?.single()?.content)
    }

    @Test fun switchingRestoresProviderModelEffortAndWorkspaceTogether() = runTest {
        val a = ModelProfile("a", "A", "https://a.example", "a-default", "key-a", 128_000, "auto")
        val b = ModelProfile("b", "B", "https://b.example", "b-default", "key-b", 128_000, "auto")
        val router = SessionStateRouter(AppUiState(modelProfiles = listOf(a, b)))
        router.show(session(1).copy(workspacePath = "/projects/a", workspaceReady = true,
            conversationModel = ConversationModelSelection("a", "a-picked", "high")))
        router.update { it.copy(activeFile = "main.kt", editorContent = "draft A", editorDirty = true,
            currentDirectory = "src", files = listOf(FileEntry("src/main.kt", false, 6))) }
        router.show(session(2).copy(workspacePath = "/projects/b", workspaceReady = true,
            conversationModel = ConversationModelSelection("b", "b-picked", "low")))
        assertEquals("b", router.value.activeProfileId)
        assertEquals(AiSettings("https://b.example", "b-picked", "key-b", workspacePath = "/projects/b",
            reasoningEffort = "low"), router.value.settings)
        assertNull(router.value.activeFile)
        assertTrue(router.value.files.isEmpty())
        assertEquals(".", router.value.currentDirectory)
        withContext(router.context(1) + Dispatchers.Default) {
            assertEquals("/projects/a", router.value.workspacePath)
            assertEquals("/projects/a", router.value.settings.workspacePath)
            assertEquals("a-picked", router.value.settings.model)
            router.update { it.copy(agentStatus = "continued in A") }
        }
        assertEquals("/projects/b", router.value.workspacePath)
        router.show(session(1))
        assertEquals("/projects/a", router.value.workspacePath)
        assertEquals("a", router.value.activeProfileId)
        assertEquals("a-picked", router.value.settings.model)
        assertEquals("high", router.value.settings.reasoningEffort)
        assertEquals("key-a", router.value.settings.apiKey)
        assertEquals("main.kt", router.value.activeFile)
        assertEquals("draft A", router.value.editorContent)
        assertTrue(router.value.editorDirty)
        assertEquals("continued in A", router.value.agentStatus)
    }

    @Test fun conversationWithoutBindingDoesNotBorrowTheOutgoingWorkspace() {
        val router = SessionStateRouter(AppUiState(defaultWorkspacePath = "/default"))
        router.show(session(1).copy(workspacePath = "/projects/a", workspaceReady = true))
        router.show(session(2))
        assertEquals("/default", router.value.workspacePath)
        assertEquals("/default", router.value.settings.workspacePath)
        assertFalse(router.value.workspaceReady)
        router.show(session(1))
        assertEquals("/projects/a", router.value.workspacePath)
    }

    @Test fun lateWorkspaceAndModelUpdatesStayWithTheirStartingConversation() = runTest {
        val profile = ModelProfile("a", "A", "https://a.example", "default", "key-a", 128_000, "auto")
        val router = SessionStateRouter(AppUiState(modelProfiles = listOf(profile)))
        router.show(session(1).copy(workspacePath = "/old", workspaceChanging = true,
            conversationModel = ConversationModelSelection("a", "first")))
        router.show(session(2).copy(workspacePath = "/other", workspaceReady = true,
            conversationModel = ConversationModelSelection("a", "second")))
        withContext(router.context(1) + Dispatchers.Default) {
            router.update { it.copy(workspacePath = "/new", workspaceReady = true, workspaceChanging = false,
                settings = it.settings.copy(workspacePath = "/new", model = "first-updated")) }
        }
        assertEquals("/other", router.value.workspacePath)
        assertEquals("second", router.value.settings.model)
        router.show(session(1))
        assertEquals("/new", router.value.workspacePath)
        assertEquals("/new", router.value.settings.workspacePath)
        assertEquals("first-updated", router.value.settings.model)
        assertTrue(router.value.workspaceReady)
        assertFalse(router.value.workspaceChanging)
        assertEquals("default", router.value.modelProfiles.single().model)
    }

    @Test fun deletedProviderDisablesOnlyItsBoundConversationsWithoutFallingBackToAnotherKey() = runTest {
        val a = ModelProfile("a", "A", "https://a.example", "a-model", "key-a", 128_000, "auto")
        val b = ModelProfile("b", "B", "https://b.example", "b-model", "key-b", 128_000, "auto")
        val router = SessionStateRouter(AppUiState(modelProfiles = listOf(a, b)))
        router.show(session(1).copy(conversationModel = ConversationModelSelection("a", "a-model")))
        router.show(session(2).copy(conversationModel = ConversationModelSelection("b", "b-model")))
        withContext(router.context(1)) { router.update { it.copy(modelProfiles = listOf(a)) } }
        assertEquals("b", router.value.activeProfileId)
        assertEquals("b-model", router.value.settings.model)
        assertTrue(router.value.settings.apiKey.isEmpty())
        assertTrue(router.value.settings.baseUrl.isEmpty())
        router.show(session(1))
        assertEquals("key-a", router.value.settings.apiKey)
    }

    @Test fun targetedStopClearsOnlyItsSessionAndRestoresCallerContext() = runTest {
        val router = SessionStateRouter(AppUiState())
        router.show(session(1).copy(agentRunning = true))
        router.show(session(2).copy(agentRunning = true))
        withContext(router.context(2)) {
            router.forSession(1) { router.update { it.copy(agentRunning = false, queuePaused = true) } }
            assertEquals(2L, router.value.currentConversationId)
            assertTrue(router.value.agentRunning)
        }
        assertFalse(requireNotNull(router.snapshot(1)).agentRunning)
        assertTrue(requireNotNull(router.snapshot(1)).queuePaused)
    }
    @Test fun aRestoredWorkspaceDoesNotReuseTheOldRuntimeOrFileList() {
        val router = SessionStateRouter(AppUiState())
        val old = session(1).copy(workspacePath = "/projects/old", workspaceReady = true,
            currentDirectory = "src", files = listOf(FileEntry("old.txt", false, 0)),
            activeFile = "old.txt", editorContent = "old contents")
        router.show(old)
        router.show(session(2).copy(workspacePath = "/projects/b", workspaceReady = true))
        val restored = requireNotNull(router.snapshot(1)).restoreWorkspaceBinding("/projects/a", "/projects/old")
        router.show(restored, restoreSnapshot = false)
        assertEquals("/projects/a", router.value.workspacePath)
        assertEquals("/projects/a", router.value.settings.workspacePath)
        assertFalse(router.value.workspaceReady)
        assertEquals(".", router.value.currentDirectory)
        assertTrue(router.value.files.isEmpty())
        assertNull(router.value.activeFile)
        assertEquals("/projects/b", router.snapshot(2)?.workspacePath)
        assertFalse(old.restoreWorkspaceBinding("/projects/old", "/projects/b").workspaceReady)
        assertTrue(old.restoreWorkspaceBinding("/projects/old", "/projects/old").workspaceReady)
    }

}
