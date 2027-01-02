package dev.pocketagent.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.ui.unit.offset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.pocketagent.ui.theme.glassBackdrop
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.pocketagent.runtime.AgentForegroundService

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PocketAgentApp(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (!state.welcomeAccepted || state.welcomeVisible) {
        WelcomeScreen(onContinue = viewModel::acceptWelcome)
        return
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val storageActivityLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { viewModel.refreshSystemPermissions() }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.refreshSystemPermissions() }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { viewModel.refreshSystemPermissions() }

    val launchFirstAvailable: (List<Intent>) -> Boolean = { intents ->
        var opened = false
        if (
            lifecycleOwner.lifecycle.currentState.isAtLeast(
                Lifecycle.State.RESUMED,
            )
        ) {
            for (intent in intents) {
                if (runCatching { storageActivityLauncher.launch(intent) }.isSuccess) {
                    opened = true
                    break
                }
            }
        }
        opened
    }
    val openStorageSettings: () -> Boolean = {
        val packageUri = Uri.parse("package:${context.packageName}")
        val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            launchFirstAvailable(
                listOf(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        packageUri,
                    ),
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
                ),
            )
        } else {
            launchFirstAvailable(
                listOf(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
                ),
            )
        }
        if (!opened) {
            Toast.makeText(
                context,
                "无法打开系统权限页，请在“设置 > 应用 > CodeMate”中授权",
                Toast.LENGTH_LONG,
            ).show()
        }
        opened
    }
    val openNotificationSettings: () -> Unit = {
        val packageUri = Uri.parse("package:${context.packageName}")
        val opened = launchFirstAvailable(
            listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
            ),
        )
        if (!opened) {
            Toast.makeText(
                context,
                "无法打开通知设置，请手动进入系统“应用通知”页开启",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    val requestStorageAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            openStorageSettings()
        } else {
            val launched = runCatching {
                storagePermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ),
                )
            }.isSuccess
            if (!launched) openStorageSettings()
        }
        Unit
    }
    val requestNotificationAccess: () -> Unit = {
        AgentForegroundService.ensureNotificationChannel(context)
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            val launched = runCatching {
                notificationPermissionLauncher.launch(
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            }.isSuccess
            if (!launched) openNotificationSettings()
        } else {
            openNotificationSettings()
        }
        Unit
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemPermissions()
                viewModel.refreshRootAccess()
                if (viewModel.state.value.tab == AppTab.GIT) {
                    viewModel.refreshGit()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.notice) {
        state.notice?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.consumeNotice()
        }
    }



    if (!state.onboardingCompleted) {
        OnboardingScreen(
            state = state,
            onSaveSettings = viewModel::saveModelSettings,
            onFetchModels = viewModel::fetchProfileModels,
            onPermissionsChanged = viewModel::savePermissions,
            onInstallRuntime = viewModel::installInternalRuntime,
            onRequestStorageAccess = requestStorageAccess,
            onRequestNotificationAccess = requestNotificationAccess,
            onFinish = viewModel::completeOnboarding,
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    if (
        (!state.storageAccessGranted && !state.capabilities.rootGranted) ||
        !state.notificationPermissionGranted
    ) {
        FileAccessPermissionGate(
            fileAccessGranted = state.storageAccessGranted ||
                state.capabilities.rootGranted,
            notificationGranted = state.notificationPermissionGranted,
            onRequestAccess = requestStorageAccess,
            onOpenStorageSettings = { openStorageSettings() },
            onRequestNotifications = requestNotificationAccess,
            onRequestRootAccess = { viewModel.probeRoot() },
            rootProbing = state.rootProbing,
            onRefresh = viewModel::refreshSystemPermissions,
        )
        return
    }

    if (state.workspacePickerVisible) {
        WorkspaceDirectoryPicker(
            state = state,
            onBrowse = viewModel::browseWorkspaceDirectory,
            onChoose = viewModel::chooseWorkspaceDirectory,
            onClose = viewModel::closeWorkspacePicker,
        )
    }

    BackHandler(enabled = !state.imageStudioMode && state.tab != AppTab.AGENT) {
        viewModel.selectTab(AppTab.AGENT)
    }
    val dockOverlaysContent = !state.imageStudioMode && (state.tab == AppTab.SETTINGS || state.tab == AppTab.GIT ||
        (state.tab == AppTab.FILES && state.activeFile == null))
    val chat = !state.imageStudioMode && state.tab == AppTab.AGENT
    val dockBackdrop = rememberDockBackdrop(wallpaper = chat)
    val layoutDirection = LocalLayoutDirection.current
    // Chat, editor and terminal reserve the dock's space. Sample a separate background
    // sibling there, not the Scaffold (which would contain the dock itself).
    if (chat) {
        // Root-sized wallpaper stays fixed when the keyboard resizes the chat viewport.
        Box(Modifier.fillMaxSize().then(glassBackdrop(dockBackdrop)))
    } else if (!dockOverlaysContent && !state.imageStudioMode) {
        Box(Modifier.fillMaxSize().captureDockBackdrop(dockBackdrop).then(glassBackdrop()))
    }
    Scaffold(
        modifier = Modifier.fillMaxSize().then(if (dockOverlaysContent || state.imageStudioMode) glassBackdrop() else Modifier),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            // This slot always emits a layout, even when a page owns its toolbar.
            // Scaffold therefore uses its height instead of adding the top system inset.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    ),
            ) {
                state.historyStorageError?.let { message ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer) {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (!state.imageStudioMode) {
                ImeAwareWorkspaceDock(state.tab, dockBackdrop, viewModel::selectTab)
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        val dockClearance = if (dockOverlaysContent) innerPadding.calculateBottomPadding() else 0.dp
        val pagePadding = if (!dockOverlaysContent) innerPadding else PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection),
            top = innerPadding.calculateTopPadding(),
            end = innerPadding.calculateEndPadding(layoutDirection),
        )
        val listPageModifier = Modifier.fillMaxSize().padding(pagePadding)
            .consumeWindowInsets(innerPadding).workspaceKeyboard()
            .captureDockBackdrop(dockBackdrop.takeIf { dockOverlaysContent })
        if (state.imageStudioMode) {
            ImageStudioScreen(state, viewModel.imageStudio,
                Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
                onExit = { viewModel.setImageStudioMode(false) })
        } else when (state.tab) {
            AppTab.AGENT -> AgentScreen(
                state = state,
                wallpaper = dockBackdrop,
                onSend = viewModel::sendChat,
                onInputDraftChange = viewModel::updateAgentInputDraft,
                onStopAgent = viewModel::stopAgent,
                onStopSubagent = viewModel::stopSubagent,
                onImages = viewModel::addAgentImages,
                onMentionQuery = viewModel::searchMentionFiles,
                onFileAttachment = viewModel::addAgentFile,
                onRemoveAttachment = viewModel::removeAgentAttachment,
                onRemoveQueued = viewModel::removeQueuedPrompt,
                onEditQueued = viewModel::editQueuedPrompt,
                onSteerQueued = viewModel::steerQueuedPrompt,
                onResumeQueue = viewModel::resumePromptQueue,
                onPauseQueue = viewModel::pausePromptQueue,
                onNewConversation = viewModel::newConversation,
                onOpenImageStudio = { viewModel.setImageStudioMode(true) },
                onModelSelected = viewModel::selectModel,
                onProfileSelected = viewModel::selectModelProfile,
                onReasoningEffortSelected = viewModel::selectReasoningEffort,
                onRefreshModels = viewModel::refreshModels,
                promptActions = PromptPresetActions(
                    viewModel::savePromptPreset, viewModel::selectPromptPreset, viewModel::deletePromptPreset,
                ),
                onSelectConversation = viewModel::selectConversation,
                onInheritConversation = viewModel::handoffConversation,
                onOpenWorkspacePicker = viewModel::openWorkspacePicker,
                onDeleteConversation = viewModel::deleteConversation,
                onApprovePending = viewModel::approvePending,
                onDenyPending = viewModel::denyPending,
                onSelectChoice = viewModel::selectPendingChoice,
                onCustomChoice = viewModel::submitCustomChoice,
                onDismissChoice = viewModel::dismissPendingChoice,
                onPauseGoal = viewModel::pauseGoal,
                onResumeGoal = viewModel::resumeGoal,
                onClearGoal = viewModel::clearGoal,
                onCompactContext = viewModel::compactContext,
                onComposerCommand = viewModel::runComposerCommand,
                onPermissionsChanged = viewModel::savePermissions,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .workspaceKeyboard(),
            )
            AppTab.FILES -> {
                val editorState = state
                FilesScreen(
                    state = editorState,
                    onRefresh = viewModel::refreshFiles,
                    onOpenFile = viewModel::openFile,
                    onOpenDirectory = viewModel::openDirectory,
                    onGoParent = viewModel::goToParentDirectory,
                    onCloseFile = viewModel::closeFile,
                    onEditorChange = { text ->
                        viewModel.updateEditorForConversation(editorState.currentConversationId, editorState.workspacePath,
                            editorState.activeFile, editorState.editorRevision, text)
                    },
                    onSave = viewModel::saveEditor,
                    onReopenEncoding = viewModel::reopenEditor,
                    onSaveEncoding = viewModel::saveEditorAs,
                    onDismissEncodingError = viewModel::dismissEditorEncodingError,
                    onRunScript = viewModel::runEditorFile,
                    onCloseScriptOutput = viewModel::closeScriptOutput,
                    onCreateEntry = viewModel::createWorkspaceEntry,
                    onRenameEntry = viewModel::renameWorkspaceEntry,
                    onDeleteEntry = viewModel::deleteWorkspaceEntry,
                    onOpenWorkspacePicker = viewModel::openWorkspacePicker,
                    modifier = listPageModifier,
                    dockClearance = dockClearance,
                )
            }
            AppTab.GIT -> GitScreen(
                state = state,
                onRefresh = viewModel::refreshGit,
                onInit = viewModel::gitInit,
                onClone = viewModel::gitClone,
                onStage = viewModel::gitStage,
                onStageAll = viewModel::gitStageAll,
                onUnstage = viewModel::gitUnstage,
                onDiscard = viewModel::gitDiscard,
                onDiscardAll = viewModel::gitDiscardAll,
                onCommit = viewModel::gitCommit,
                onSwitchBranch = viewModel::gitSwitchBranch,
                onPull = viewModel::gitPull,
                onPush = viewModel::gitPush,
                onOpenDiff = viewModel::openGitDiff,
                onCloseDiff = viewModel::closeGitDiff,
                onOpenCommitDetail = viewModel::openGitCommitDetail,
                onCloseCommitDetail = viewModel::closeGitCommitDetail,
                onGitAccountRemoved = viewModel::removeGitAccount,
                onGitHubLogin = viewModel::startGitHubLogin,
                onCancelGitHubLogin = viewModel::cancelGitHubLogin,
                onSaveGitHubClientId = viewModel::saveGitHubOAuthClientId,
                onRefreshGitHubRepositories = viewModel::refreshGitHubRepositories,
                onLoadCloneBranches = viewModel::loadGitCloneBranches,
                onSwitchRepository = viewModel::switchManagedRepository,
                onRemoveRepository = viewModel::removeManagedRepository,
                modifier = listPageModifier,
                dockClearance = dockClearance,
            )
            AppTab.TERMINAL -> TerminalScreen(
                state = state,
                terminalManager = viewModel.terminalManager,
                onInstallRuntime = viewModel::installInternalRuntime,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .workspaceKeyboard(),
            )
            AppTab.SETTINGS -> SettingsScreen(
                state = state,
                onEditProfile = viewModel::editModelProfile,
                onFetchModels = viewModel::fetchProfileModels,
                onProfileSelected = viewModel::selectModelProfile,
                onCreateProfile = viewModel::createModelProfile,
                onDeleteProfile = viewModel::deleteModelProfile,
                onThemePreferenceChanged = viewModel::setThemePreference,
                promptActions = PromptPresetActions(
                    viewModel::savePromptPreset, viewModel::selectPromptPreset, viewModel::deletePromptPreset,
                ),
                extensionActions = ExtensionActions(
                    viewModel::refreshExtensions, viewModel::saveExtensionSettings, viewModel::setSkillEnabled,
                    viewModel::removeSkill, viewModel::importSkill, viewModel::importDshPlugin, viewModel::saveMcpServer,
                    viewModel::removeMcpServer, viewModel::importMcpConfig, viewModel::testMcpServer, viewModel::dshPreview,
                    { kind, source, query, more -> viewModel.browseCatalog(kind, source, query, more) }, viewModel::refreshCatalog, viewModel::inspectCatalogSkill, viewModel::installCatalogSkill, viewModel::inspectCatalogServer, viewModel::readCatalogDocument,
                ),
                modifier = listPageModifier,
                dockClearance = dockClearance,
            )
        }
    }
}

/** Offset only the part of the keyboard that replaces content rather than the fixed dock. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Modifier.workspaceKeyboard(): Modifier {
    val ime = WindowInsets.ime
    val navigation = WindowInsets.navigationBars
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    return layout { measurable, constraints ->
        val nav = navigation.getBottom(this)
        val height = nav + GlassDockChromeHeight.roundToPx()
        val bottom = ime.getBottom(this)
        val fraction = dockCoverage(bottom, nav, height, source.getBottom(this), target.getBottom(this))
        val lift = keyboardLift(bottom, nav, height, fraction).coerceAtMost(constraints.maxHeight)
        val page = measurable.measure(constraints.offset(vertical = -lift))
        layout(page.width, page.height + lift) { page.place(0, 0) }
    }
}

/** Keep Scaffold's measured slot fixed. Only placement reads the animated keyboard inset. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImeAwareWorkspaceDock(tab: AppTab, backdrop: DockBackdrop?, onSelect: (AppTab) -> Unit) {
    val ime = WindowInsets.ime
    val navigation = WindowInsets.navigationBars
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    Box(Modifier.fillMaxWidth().layout { measurable, constraints ->
        val dock = measurable.measure(constraints)
        val density = this
        layout(dock.width, dock.height) {
            val nav = navigation.getBottom(density)
            val bottom = ime.getBottom(density)
            val covered = dockCoverage(bottom, nav, dock.height, source.getBottom(density), target.getBottom(density))
            // Follow the shrinking gap between the page and the IME without moving the hit box
            // over the editor. Hide completely behind the keyboard at the end of its travel.
            if (covered < 1f) {
                val lift = keyboardLift(bottom, nav, dock.height, covered)
                dock.placeWithLayer(0, -lift) {
                    translationY = covered * size.height * .12f
                    scaleX = 1f - covered * .08f
                    scaleY = 1f - covered * .18f
                    alpha = 1f - covered * covered * (3f - 2f * covered)
                }
            }
        }
    }) {
        GlassNavigation(tab, backdrop, onSelect)
    }
}

@Composable
private fun FileAccessPermissionGate(
    fileAccessGranted: Boolean,
    notificationGranted: Boolean,
    onRequestAccess: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestRootAccess: () -> Unit,
    rootProbing: Boolean,
    onRefresh: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .then(glassBackdrop())
            .windowInsetsPadding(WindowInsets.safeDrawing),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start,
        ) {
            Text("首次运行需要系统权限", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.padding(top = 8.dp))
            Text(
                "点击“去授权”后申请相应权限，授权完成后返回应用即可继续。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "文件读写需要“所有文件访问”，也可前往 " +
                    "设置 > 应用 > CodeMate > 权限",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.padding(top = 18.dp))
            Text(
                "所有文件访问：${if (fileAccessGranted) "已完成" else "未完成"}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!fileAccessGranted) {
                Button(onClick = onRequestAccess) {
                    Text("文件读写：去授权")
                }
                OutlinedButton(onClick = onOpenStorageSettings) {
                    Text("打开应用设置")
                }
                OutlinedButton(onClick = onRequestRootAccess, enabled = !rootProbing) {
                    Text(if (rootProbing) "正在请求 Root…" else "使用 Root 授权")
                }
            }
            Text(
                "通知权限：${if (notificationGranted) "已完成" else "未完成"}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!notificationGranted) {
                Button(onClick = onRequestNotifications) {
                    Text("通知权限：去授权")
                }
            }
            OutlinedButton(onClick = onRefresh) {
                Text("重新检测权限")
            }
        }
    }
}
