package dev.pocketagent.ui

import dev.pocketagent.data.AiSettings
import dev.pocketagent.data.ConversationModelSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Coroutine-bound events belong to their session, not whichever conversation is on screen. */
internal class SessionStateRouter(initial: AppUiState) {
    private val contextId = ThreadLocal<Long?>()
    private val sessions = mutableMapOf<Long, AppUiState>()
    private val visible = MutableStateFlow(initial)

    @Synchronized
    fun snapshot(id: Long): AppUiState? = sessions[id]?.let { visible.value.withConversation(it) }

    val value: AppUiState
        @Synchronized get() {
            val id = contextId.get() ?: return visible.value
            return visible.value.withConversation(sessions[id]
                ?: throw CancellationException("Conversation $id was removed"))
        }

    @Synchronized
    fun update(transform: (AppUiState) -> AppUiState) {
        val id = contextId.get()
        // A delayed save may finish after its conversation was deleted. Never
        // apply that callback to whichever conversation happens to be visible.
        if (id != null && sessions[id] == null) return
        if (id == null) {
            val before = visible.value
            val next = transform(before).bindModelChange(before)
            val resolved = if (next.modelProfiles != before.modelProfiles) next.withConversation(next) else next
            visible.value = resolved
            resolved.currentConversationId?.let { sessions[it] = resolved }
        } else {
            val before = value
            val next = transform(before).bindModelChange(before)
            sessions[id] = next
            val global = visible.value
            val profilesChanged = next.modelProfiles != before.modelProfiles
            val shared = if (profilesChanged) global.copy(modelProfiles = next.modelProfiles) else global
            visible.value = when {
                global.currentConversationId == id -> shared.withConversation(next)
                profilesChanged -> shared.withConversation(global)
                else -> global
            }
        }
    }

    @Synchronized
    fun show(state: AppUiState, restoreSnapshot: Boolean = true) {
        val id = requireNotNull(state.currentConversationId)
        val global = visible.value
        // Start from current application state; restore only conversation-owned fields.
        // A session snapshot may predate onboarding, editor changes or extension settings.
        val next = global.withConversation(if (restoreSnapshot) sessions[id] ?: state else state)
        sessions[id] = next
        visible.value = next
    }

    @Synchronized
    fun remove(id: Long) { sessions.remove(id) }

    /** Global publications must remain visible even when a hidden session produced them. */
    @Synchronized
    fun publish(transform: (AppUiState) -> AppUiState) { visible.value = transform(visible.value) }

    fun asStateFlow(): StateFlow<AppUiState> = visible.asStateFlow()
    fun context(id: Long) = contextId.asContextElement(id)

    fun <T> forSession(id: Long, block: () -> T): T {
        val previous = contextId.get()
        contextId.set(id)
        return try { block() } finally { contextId.set(previous) }
    }
}

/** A persisted binding is authoritative; cached files and readiness belong to their original root. */
internal fun AppUiState.restoreWorkspaceBinding(boundPath: String, configuredPath: String?): AppUiState {
    if (boundPath == workspacePath) {
        if (!workspaceReady || configuredPath == boundPath || workspaceChanging) return this
        return copy(workspaceReady = false)
    }
    return copy(
        workspacePath = boundPath, workspaceReady = false, workspaceChanging = false, workspaceError = null,
        workspacePickerVisible = false, workspacePickerPath = "", workspacePickerEntries = emptyList(),
        workspacePickerLoading = false, workspacePickerError = null,
        currentDirectory = ".", files = emptyList(), mentionFiles = emptyList(), mentionFilesLoading = false,
        activeFile = null, editorContent = "", editorDirty = false, editorOpenErrorPath = null,
        editorDiagnostics = emptyList(),
        gitState = dev.pocketagent.data.GitState(), gitDiff = "", gitDiffTitle = null,
        gitCommitDetail = null, gitError = null,
        agentPlanToExecute = null, agentPlanWorkspacePath = null,
    )
}

internal fun AppUiState.withConversation(session: AppUiState): AppUiState {
    // A missing binding must never inherit the conversation we just left.
    val restoredWorkspace = session.workspacePath.ifBlank { defaultWorkspacePath }
    return copy(
        currentConversationId = session.currentConversationId, chat = session.chat,
        conversationModel = session.conversationModel, pendingResumeDeepId = session.pendingResumeDeepId,
        workspacePath = restoredWorkspace, workspaceReady = session.workspaceReady,
        workspaceChanging = session.workspaceChanging, workspaceError = session.workspaceError,
        settings = session.conversationModel?.let { selection ->
            selection.resolve(modelProfiles, restoredWorkspace) ?: AiSettings(model = selection.model,
                workspacePath = restoredWorkspace, reasoningEffort = selection.reasoningEffort)
        } ?: settings.copy(workspacePath = restoredWorkspace),
        activeProfileId = session.conversationModel?.profileId ?: activeProfileId,
        availableModels = session.availableModels, modelReasoningEfforts = session.modelReasoningEfforts,
        modelsLoading = session.modelsLoading, modelsError = session.modelsError,
        modelSettingsSaving = session.modelSettingsSaving, modelSettingsError = session.modelSettingsError,
        agentInputDraft = session.agentInputDraft, agentAttachments = session.agentAttachments,
        agentPlanMode = session.agentPlanMode, agentActiveTaskMode = session.agentActiveTaskMode,
        agentPlanToExecute = session.agentPlanToExecute, agentPlanWorkspacePath = session.agentPlanWorkspacePath,
        queuedPrompts = session.queuedPrompts, queuePaused = session.queuePaused,
        agentRunning = session.agentRunning, agentStatus = session.agentStatus,
        agentCompactStatus = session.agentCompactStatus, agentContextTokens = session.agentContextTokens,
        agentTokensPerSecond = session.agentTokensPerSecond, agentRequestStartedAt = session.agentRequestStartedAt,
        agentRetry = session.agentRetry, pendingApproval = session.pendingApproval,
        pendingUserChoice = session.pendingUserChoice, subagentTasks = session.subagentTasks, mcpStates = session.mcpStates,
        agentAttachmentsLoading = session.agentAttachmentsLoading,
        mentionFiles = session.mentionFiles, mentionFilesLoading = session.mentionFilesLoading,
        files = session.files, currentDirectory = session.currentDirectory,
        workspacePickerVisible = session.workspacePickerVisible, workspacePickerPath = session.workspacePickerPath,
        workspacePickerEntries = session.workspacePickerEntries, workspacePickerLoading = session.workspacePickerLoading,
        workspacePickerError = session.workspacePickerError,
        activeFile = session.activeFile, editorContent = session.editorContent, editorDirty = session.editorDirty,
        editorEncoding = session.editorEncoding, editorEncodingInferred = session.editorEncodingInferred,
        editorOpenErrorPath = session.editorOpenErrorPath, editorBusy = session.editorBusy,
        editorRevision = session.editorRevision, editorDiagnostics = session.editorDiagnostics,
        scriptRunning = session.scriptRunning, scriptOutput = session.scriptOutput, scriptTitle = session.scriptTitle,
        terminalRunning = session.terminalRunning,
        gitState = session.gitState, gitDiff = session.gitDiff, gitDiffTitle = session.gitDiffTitle,
        gitLoading = session.gitLoading, gitDiffLoading = session.gitDiffLoading, gitError = session.gitError,
        gitCommitDetail = session.gitCommitDetail, gitCommitDetailLoading = session.gitCommitDetailLoading,
        notice = session.notice ?: notice,
    )
}

/** Capture explicit picker edits atomically with settings, before a session can be switched. */
private fun AppUiState.bindModelChange(previous: AppUiState): AppUiState =
    if (currentConversationId != null && (settings.model != previous.settings.model ||
            settings.reasoningEffort != previous.settings.reasoningEffort || activeProfileId != previous.activeProfileId)) {
        copy(conversationModel = ConversationModelSelection(activeProfileId, settings.model, settings.reasoningEffort))
    } else this
