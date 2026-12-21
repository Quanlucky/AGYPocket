package com.agypocket.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import com.agypocket.app.model.ConversationItem
import com.agypocket.app.ui.AppUiState
import com.agypocket.app.ui.AppViewModel
import com.agypocket.app.ui.components.GlobalMediaPreviewOverlays
import com.agypocket.app.ui.screens.ChatScreen
import com.agypocket.app.ui.screens.ProjectFileAndVcdOverlays
import com.agypocket.app.ui.screens.ProjectsScreen
import com.agypocket.app.ui.screens.ServersScreen
import com.agypocket.app.ui.screens.ServerResourceOverviewCard
import com.agypocket.app.ui.screens.SettingsScreen
import com.agypocket.app.ui.screens.UsageQuotaPanel
import com.agypocket.app.ui.screens.formatUsageShortSummary
import com.agypocket.app.ui.theme.AGYPocketTheme
import com.agypocket.app.ui.theme.AppIcons
import com.agypocket.app.ui.theme.BorderHairline
import com.agypocket.app.ui.theme.ErrorRed
import com.agypocket.app.ui.theme.LiquidBottomSheet
import com.agypocket.app.ui.theme.LiquidSheetPortalHost
import com.agypocket.app.ui.theme.LiquidSheetPortalState
import com.agypocket.app.ui.theme.LiquidWallpaperBackground
import com.agypocket.app.ui.theme.LocalAppPalette
import com.agypocket.app.ui.theme.LocalLiquidSheetPortal
import com.agypocket.app.ui.theme.LocalLiquidTheme
import com.agypocket.app.ui.theme.liquidBackdropBlur
import com.agypocket.app.ui.theme.liquidGlassScrimColor
import com.agypocket.app.ui.theme.liquidGlassSheetColor
import com.agypocket.app.ui.theme.PrimaryBlue
import com.agypocket.app.ui.theme.PrimaryBlueSoft
import com.agypocket.app.ui.theme.SolidBlueButton
import com.agypocket.app.ui.theme.SuccessGreen
import com.agypocket.app.ui.theme.SurfaceMuted
import com.agypocket.app.ui.theme.SurfaceWhite
import com.agypocket.app.ui.theme.TextPrimary
import com.agypocket.app.ui.theme.TextSecondary
import com.agypocket.app.ui.theme.TextTertiary
import com.agypocket.app.ui.theme.WarningAmber
import com.agypocket.app.ui.theme.resolveIsDarkTheme
import com.agypocket.app.util.AudioRecorderHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    /**
     * Permanently lock 120Hz display refresh rate at current physical resolution.
     */
    private fun lock120HzRefreshRate() {
        try {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val curMode = activeDisplay?.mode
            val modes = activeDisplay?.supportedModes
            val sameResModes = modes?.filter { m ->
                curMode == null || (m.physicalWidth == curMode.physicalWidth && m.physicalHeight == curMode.physicalHeight)
            }?.ifEmpty { modes.toList() }
            val mode120 = sameResModes?.minByOrNull { abs(it.refreshRate - 120f) }

            val attrs = window.attributes
            if (mode120 != null) {
                attrs.preferredDisplayModeId = mode120.modeId
            }
            attrs.preferredRefreshRate = 120f
            window.attributes = attrs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                window.frameRateBoostOnTouchEnabled = true
            }
        } catch (_: Exception) {
            // Best-effort 120Hz lock
        }
    }

    override fun onResume() {
        super.onResume()
        lock120HzRefreshRate()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        lock120HzRefreshRate()

        setContent {
            val vm: AppViewModel = viewModel()
            val state by vm.state.collectAsState()
            val isDark = resolveIsDarkTheme(state.themeConfig.darkMode)

            LaunchedEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            AGYPocketTheme(
                darkMode = state.themeConfig.darkMode,
                fontFamilyKey = state.themeConfig.fontFamilyKey,
                fontScale = state.themeConfig.fontScale
            ) {
                var currentPage by remember { mutableIntStateOf(0) } // 0=Chat, 1=Projects, 2=Servers, 3=Settings
                var showUsageSheet by remember { mutableStateOf(false) }
                var openTerminalOnProjects by remember { mutableStateOf(false) }
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()
                val snackbarHostState = remember { SnackbarHostState() }

                var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

                // Native AAC/M4A Voice Recorder state (direct audio to Gemini multimodal!)
                val audioRecorder = remember { AudioRecorderHelper(this@MainActivity) }
                var isRecordingVoice by remember { mutableStateOf(false) }
                var recordingSeconds by remember { mutableIntStateOf(0) }

                DisposableEffect(Unit) {
                    onDispose { audioRecorder.cancel() }
                }

                // Auto-save active voice recording if the user switches apps or locks screen mid-recording!
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP && isRecordingVoice) {
                            isRecordingVoice = false
                            val res = audioRecorder.stopAndGetFile()
                            if (res != null) {
                                vm.attachRecordedAudio(res.first, res.second)
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(isRecordingVoice) {
                    if (isRecordingVoice) {
                        recordingSeconds = 0
                        while (isRecordingVoice) {
                            delay(1000L)
                            recordingSeconds++
                            if (recordingSeconds >= 120) {
                                // Auto-cap at 2 minutes to keep upload crisp
                                isRecordingVoice = false
                                val res = audioRecorder.stopAndGetFile()
                                if (res != null) vm.attachRecordedAudio(res.first, res.second)
                            }
                        }
                    }
                }

                fun beginVoiceRecording() {
                    audioRecorder.start().onSuccess {
                        isRecordingVoice = true
                    }.onFailure { err ->
                        isRecordingVoice = false
                        vm.showToast("无法启动录音：${err.message}")
                    }
                }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        beginVoiceRecording()
                    } else {
                        vm.showToast("需要麦克风权限才能录制原声语音")
                    }
                }

                // Custom Local Font (.ttf / .otf) Importer
                val customFontPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri != null) {
                        vm.importCustomFontUri(uri)
                    }
                }

                // Android 13+ notification permission for background completion alerts
                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { /* granted or declined silently */ }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                // Multimodal Gallery Picker
                val galleryPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri != null) {
                        vm.attachImageUri(uri, "gallery_${System.currentTimeMillis() % 100000}.jpg")
                    }
                }

                // Multimodal Camera Capture via FileProvider
                val cameraLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.TakePicture()
                ) { success ->
                    val uri = pendingCameraUri
                    if (success && uri != null) {
                        vm.attachImageUri(uri, "camera_${System.currentTimeMillis() % 100000}.jpg")
                    }
                }

                // Universal Document / Code File Picker (unified + attachment sheet)
                val anyFilePickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri != null) {
                        vm.attachAnyFileUri(uri)
                    }
                }

                // Audio / Recording File Picker (unified + attachment sheet)
                val audioPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri != null) {
                        vm.attachAnyFileUri(uri)
                    }
                }

                LaunchedEffect(state.snackbarMessage) {
                    val msg = state.snackbarMessage
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        vm.clearSnackbar()
                    }
                }

                val sheetPortal = remember { LiquidSheetPortalState() }

                BackHandler(enabled = drawerState.isOpen || sheetPortal.isOpen || showUsageSheet || currentPage != 0) {
                    when {
                        sheetPortal.isOpen -> sheetPortal.dismissCurrent()
                        drawerState.isOpen -> scope.launch { drawerState.close() }
                        showUsageSheet -> showUsageSheet = false
                        currentPage != 0 -> currentPage = 0
                    }
                }

                CompositionLocalProvider(
                    LocalLiquidTheme provides state.themeConfig,
                    LocalLiquidSheetPortal provides sheetPortal
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Ultra-lightweight GPU-cached fluid gradient backdrop
                        LiquidWallpaperBackground(
                            config = state.themeConfig,
                            modifier = Modifier.fillMaxSize()
                        )

                        ModalNavigationDrawer(
                            drawerState = drawerState,
                            scrimColor = liquidGlassScrimColor(),
                            gesturesEnabled = (currentPage == 0 && !sheetPortal.isOpen) || drawerState.isOpen,
                            drawerContent = {
                                AntigravitySidebarDrawer(
                                    state = state,
                                    currentPage = currentPage,
                                    onNewChatInProject = { projectName ->
                                        vm.startNewConversationInProject(projectName)
                                        currentPage = 0
                                        scope.launch { drawerState.close() }
                                    },
                                    onSelectConversation = { conv ->
                                        vm.clearSearch()
                                        vm.resumeConversation(conv)
                                        currentPage = 0
                                        scope.launch { drawerState.close() }
                                    },
                                    onSearchQueryChange = { vm.updateSearchQuery(it) },
                                    onClearSearch = { vm.clearSearch() },
                                    onRefreshSidebar = {
                                        vm.refreshConversations()
                                        vm.refreshProjects()
                                        vm.refreshServerInfoNow()
                                        vm.showToast("已刷新对话列表")
                                    },
                                    onDeleteConversation = { convId ->
                                        vm.deleteConversation(convId)
                                    },
                                    onClearAllConversations = {
                                        vm.clearAllConversations()
                                    },
                                    onOpenProjectsPage = {
                                        currentPage = 1
                                        vm.refreshProjects()
                                        scope.launch { drawerState.close() }
                                    },
                                    onOpenServersPage = {
                                        currentPage = 2
                                        vm.refreshServerAndProjects(refreshQuota = false)
                                        scope.launch { drawerState.close() }
                                    },
                                    onOpenSettingsPage = {
                                        currentPage = 3
                                        vm.refreshAccounts()
                                        vm.refreshSyncStatus()
                                        vm.refreshServerCacheStats()
                                        vm.ensureUsageLoaded()
                                        scope.launch { drawerState.close() }
                                    },
                                    onQuickToggleServer = { nextId ->
                                        vm.selectServer(nextId)
                                    },
                                    onOpenUsageSheet = {
                                        scope.launch { drawerState.close() }
                                        showUsageSheet = true
                                        vm.ensureUsageLoaded()
                                        vm.refreshServerInfoNow()
                                    }
                                )
                            }
                        ) {
                            // ONE single Gaussian blur for the ENTIRE app: shared by Left Drawer, ALL Bottom Sheets, and Viewers!
                            val blurMainBackdrop = drawerState.targetValue == DrawerValue.Open ||
                                sheetPortal.isOpen ||
                                state.viewingFilePath != null ||
                                state.viewingVcd != null ||
                                state.mediaPreviewTarget != null
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .liquidBackdropBlur(active = blurMainBackdrop, radius = 14.dp)
                            ) {
                                AnimatedContent(
                                    targetState = currentPage,
                                    transitionSpec = {
                                        val enteringSubpage = targetState > initialState
                                        val dur = 220
                                        if (enteringSubpage) {
                                            (slideInHorizontally(tween(dur, easing = FastOutSlowInEasing)) { it / 4 } +
                                                fadeIn(tween(dur))) togetherWith
                                                (slideOutHorizontally(tween(dur, easing = FastOutSlowInEasing)) { -it / 6 } +
                                                    fadeOut(tween(150)))
                                        } else {
                                            (slideInHorizontally(tween(dur, easing = FastOutSlowInEasing)) { -it / 6 } +
                                                fadeIn(tween(dur))) togetherWith
                                                (slideOutHorizontally(tween(dur, easing = FastOutSlowInEasing)) { it / 4 } +
                                                    fadeOut(tween(150)))
                                        }
                                    },
                                    label = "page_transition"
                                ) { page ->
                                    when (page) {
                                        0 -> ChatScreen(
                                            state = state,
                                            onOpenDrawer = {
                                                scope.launch { drawerState.open() }
                                                vm.refreshConversationsIfStale()
                                                vm.refreshServerInfoIfStale(30_000L)
                                            },
                                            onSendPrompt = { vm.sendPrompt(it) },
                                            onEnqueuePrompt = { vm.enqueuePrompt(it) },
                                            onRemoveQueuedPrompt = { vm.removeQueuedPrompt(it) },
                                            onSendQueuedNow = { vm.sendQueuedNow(it) },
                                            onRunNextQueued = { vm.runNextQueuedPrompt() },
                                            onClearQueuedPrompts = { vm.clearQueuedPrompts() },
                                            onExecuteApprovedPlan = { vm.executeApprovedPlan() },
                                            onRequestPlanRevision = { vm.requestPlanRevision() },
                                            onSummarizeAndStartFresh = { vm.summarizeAndStartNewConversation() },
                                            onDismissCompactBanner = { vm.dismissCompactBanner() },
                                            onRestoreCheckpoint = { msg -> vm.restoreCheckpoint(msg) },
                                            onApprovePermissionOption = { optId -> vm.approvePermissionOption(optId) },
                                            onDenyPermission = { vm.dismissPendingPermission() },
                                            onSubmitElicitation = { answers -> vm.submitElicitation(answers) },
                                            onDismissElicitation = { decline -> vm.dismissElicitation(decline) },
                                            onSubmitLocalChoice = { reply, reqId -> vm.submitLocalChoicePrompt(reply, reqId) },
                                            onDismissLocalChoice = { reqId -> vm.dismissLocalChoicePrompt(reqId) },
                                            onRefreshModels = { vm.refreshModels() },
                                            onInputTextChange = { vm.updateComposerDraft(it) },
                                            onCancelRun = { vm.cancelActiveRun() },
                                            onNewConversation = { vm.startNewConversation() },
                                            onSelectConversation = { vm.resumeConversation(it) },
                                            onForkConversation = { title -> vm.forkCurrentConversation(title) },
                                            onForkStandaloneConversation = { upToId, title -> vm.forkAsStandaloneConversation(upToId, title) },
                                            onMergeBranchToParent = { vm.mergeCurrentBranchIntoParent() },
                                            onModeChange = { vm.setAgentMode(it) },
                                            onModelChange = { id, display -> vm.setSelectedModel(id, display) },
                                            onEnsureUsageLoaded = { vm.ensureUsageLoaded() },
                                            onForceRefreshUsage = { vm.refreshUsage(forceRefresh = true) },
                                            onPickGalleryImage = { galleryPickerLauncher.launch("image/*") },
                                            onTakeCameraPhoto = {
                                                runCatching {
                                                    val dir = File(cacheDir, "camera_temp").apply { mkdirs() }
                                                    val photoFile = File(dir, "cam_${System.currentTimeMillis()}.jpg")
                                                    val uri = FileProvider.getUriForFile(
                                                        this@MainActivity,
                                                        "$packageName.fileprovider",
                                                        photoFile
                                                    )
                                                    pendingCameraUri = uri
                                                    cameraLauncher.launch(uri)
                                                }.onFailure {
                                                    vm.showToast("无法打开相机：${it.message}")
                                                }
                                            },
                                            onPickAnyFile = { anyFilePickerLauncher.launch("*/*") },
                                            onPickAudioFile = { audioPickerLauncher.launch("audio/*") },
                                            isRecordingVoice = isRecordingVoice,
                                            recordingSeconds = recordingSeconds,
                                            onStartVoiceRecord = {
                                                if (isRecordingVoice) {
                                                    vm.showToast("正在录音中，请先点击「完成」保存当前语音")
                                                } else {
                                                    val granted = ContextCompat.checkSelfPermission(
                                                        this@MainActivity,
                                                        Manifest.permission.RECORD_AUDIO
                                                    ) == PackageManager.PERMISSION_GRANTED
                                                    if (granted) {
                                                        beginVoiceRecording()
                                                    } else {
                                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                    }
                                                }
                                            },
                                            onStopVoiceRecord = {
                                                isRecordingVoice = false
                                                val res = audioRecorder.stopAndGetFile()
                                                if (res != null) {
                                                    vm.attachRecordedAudio(res.first, res.second)
                                                } else {
                                                    vm.showToast("录音时间太短，已忽略")
                                                }
                                            },
                                            onCancelVoiceRecord = {
                                                isRecordingVoice = false
                                                audioRecorder.cancel()
                                                vm.showToast("已取消录音")
                                            },
                                            onRunShellCode = { cmd ->
                                                if (state.activeProject.isBlank() && state.projects.isNotEmpty()) {
                                                    vm.selectProject(state.projects.first().name)
                                                }
                                                if (state.activeProject.isNotBlank() || state.projects.isNotEmpty()) {
                                                    openTerminalOnProjects = true
                                                    currentPage = 1
                                                    vm.runStreamingTerminal(cmd)
                                                } else {
                                                    vm.showToast("请先在「文件与代码」里选择一个项目目录再运行命令")
                                                }
                                            },
                                            onOpenFilePath = { path -> vm.openFileFromChat(path) },
                                            onPreviewPendingAttachment = { att -> vm.previewPendingAttachment(att) },
                                            onOpenMessageAttachment = { att -> vm.openMessageAttachment(att) },
                                            onRegenerateMessage = { msg -> vm.regenerateAssistantMessage(msg) },
                                            onRemoveAttachment = { id -> vm.removePendingAttachment(id) },
                                            onClearAttachments = { vm.clearPendingAttachments() },
                                            onAddSlashPrompt = { cmd, lbl, body -> vm.addCustomSlashPrompt(cmd, lbl, body) },
                                            onDeleteSlashPrompt = { id -> vm.deleteCustomSlashPrompt(id) },
                                            onConsumePromptDraft = { vm.consumePendingPromptDraft() },
                                            onCopyToast = { vm.showToast(it) },
                                            onNavigateToServers = {
                                                currentPage = 2
                                                vm.refreshServerAndProjects(refreshQuota = false)
                                            }
                                        )
                                        1 -> ProjectsScreen(
                                            state = state,
                                            onNavigateBack = { currentPage = 0 },
                                            onRefresh = { vm.refreshProjects() },
                                            onSelectProject = { vm.selectProject(it) },
                                            onCreateProject = { name, initGit -> vm.createProject(name, initGit) },
                                            onCloneProject = { url, name -> vm.cloneProject(url, name) },
                                            onGitPull = { vm.gitPull() },
                                            onOpenPushDialog = { vm.openGitPushDialog() },
                                            onClosePushDialog = { vm.closeGitPushDialog() },
                                            onGitPush = { msg, files -> vm.gitPush(msg, selectedFiles = files) },
                                            onOpenDiff = { vm.openDiffViewer() },
                                            onCloseDiff = { vm.closeDiffViewer() },
                                            onLoadFiles = { dir -> vm.loadProjectFiles(dir) },
                                            onNavigateDirUp = { vm.navigateDirectoryUp() },
                                            onOpenFile = { path -> vm.openFile(path) },
                                            onSaveFile = { path, content -> vm.saveOpenFile(path, content) },
                                            onCloseFile = { vm.closeFileViewer() },
                                            onOpenVcd = { path -> vm.openVcdWaveform(path) },
                                            onCloseVcd = { vm.closeVcdWaveform() },
                                            onAskAiPrompt = { prompt ->
                                                vm.setPromptDraft(prompt)
                                                currentPage = 0
                                            },
                                            onRunShell = { cmd -> vm.runQuickShell(cmd) },
                                            onRunStreamingShell = { cmd -> vm.runStreamingTerminal(cmd) },
                                            onStopStreamingShell = { vm.stopStreamingTerminal() },
                                            onClearTerminal = { vm.clearTerminalLines() },
                                            onCloseExecOutput = { vm.closeExecOutput() },
                                            onLoadBranches = { vm.loadGitBranches() },
                                            onCreateBranch = { name -> vm.createGitBranch(name) },
                                            onCheckoutBranch = { name -> vm.checkoutGitBranch(name) },
                                            onDeleteBranch = { name -> vm.deleteGitBranch(name) },
                                            onBlockedPushNotice = {
                                                vm.showToast("已开启安全锁（仅 Windows 电脑可 Push），可在「设置」里开关")
                                            },
                                            onOpenChat = { currentPage = 0 },
                                            initialOpenTerminal = openTerminalOnProjects,
                                            onConsumeInitialTerminal = { openTerminalOnProjects = false }
                                        )
                                        2 -> ServersScreen(
                                            state = state,
                                            onNavigateBack = { currentPage = 0 },
                                            onRefresh = { vm.refreshServerAndProjects(refreshQuota = false) },
                                            onRefreshUsage = { vm.refreshUsage(forceRefresh = true) },
                                            onSelectServer = { vm.selectServer(it) },
                                            onSaveServer = { vm.saveServerProfile(it) },
                                            onTogglePinServer = { vm.togglePinServer(it) },
                                            onDeleteServer = { vm.deleteServerProfile(it) },
                                            onProbeLocalTermux = { vm.probeLocalTermux() },
                                            onCopyToast = { vm.showToast(it) },
                                            onProbeTlsFingerprint = { url, cb -> vm.probeTlsFingerprint(url, cb) }
                                        )
                                        3 -> SettingsScreen(
                                            state = state,
                                            customFontsVersion = state.customFontsVersion,
                                            onNavigateBack = { currentPage = 0 },
                                            onRefreshAll = {
                                                vm.refreshAccounts()
                                                vm.refreshSyncStatus()
                                                vm.refreshServerCacheStats()
                                                vm.refreshUsage(forceRefresh = true)
                                            },
                                            onUpdateTheme = { transform -> vm.updateThemeConfig(transform) },
                                            onImportCustomFont = { customFontPickerLauncher.launch("*/*") },
                                            onDeleteCustomFont = { key -> vm.deleteCustomFont(key) },
                                            onSwitchAccount = { id -> vm.switchAccount(id) },
                                            onStartAddAccount = { vm.startAccountLogin("new_profile") },
                                            onStartReplaceAccount = { vm.startAccountLogin("replace_current") },
                                            onSubmitLoginCode = { code -> vm.submitAccountLoginCode(code) },
                                            onDismissLoginChallenge = { vm.dismissLoginChallenge() },
                                            onDeleteAccount = { id -> vm.deleteAccount(id) },
                                            onTriggerManualSync = { vm.triggerManualSyncExport() },
                                            onRefreshServerCache = { vm.refreshServerCacheStats() },
                                            onCleanServerCache = { days -> vm.cleanServerCache(days) },
                                            onToggleBlockGitPush = { blocked -> vm.setBlockPhoneGitPush(blocked) },
                                            onModeChange = { mode -> vm.setAgentMode(mode) },
                                            onOpenServersPage = {
                                                currentPage = 2
                                                vm.refreshServerAndProjects(refreshQuota = false)
                                            },
                                            onCopyToast = { vm.showToast(it) }
                                        )
                                    }
                                }

                                SnackbarHost(
                                    hostState = snackbarHostState,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .statusBarsPadding()
                                        .padding(top = 56.dp, start = 16.dp, end = 16.dp)
                                )
                            }
                        }

                        LiquidBottomSheet(
                            visible = showUsageSheet,
                            onDismissRequest = { showUsageSheet = false }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 18.dp)
                                    .padding(bottom = 26.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                ServerResourceOverviewCard(
                                    serverName = state.activeServer?.name ?: "当前节点",
                                    info = state.serverInfo,
                                    isRefreshing = state.isRefreshingServerInfo || state.isCheckingServer,
                                    onRefresh = { vm.refreshServerInfoNow() }
                                )
                                UsageQuotaPanel(
                                    usage = state.usageInfo,
                                    isLoading = state.isLoadingUsage,
                                    onRefresh = {
                                        vm.refreshUsage(forceRefresh = true)
                                        vm.refreshServerInfoNow()
                                    }
                                )
                            }
                        }

                        // Single unified in-window host for ALL Liquid Glass bottom sheets (same Window as Drawer!)
                        LiquidSheetPortalHost(portal = sheetPortal)

                        // Global File Syntax Viewer / Inline Cloud Editor & 120Hz VCD Waveform Overlays
                        // Shared seamlessly across BOTH ChatScreen (clickable inline file paths!) and ProjectsScreen!
                        ProjectFileAndVcdOverlays(
                            state = state,
                            onSaveFile = { path, content -> vm.saveOpenFile(path, content) },
                            onCloseFile = { vm.closeFileViewer() },
                            onCloseVcd = { vm.closeVcdWaveform() },
                            onAskAiPrompt = { prompt ->
                                vm.setPromptDraft(prompt)
                                currentPage = 0
                            }
                        )

                        // Global Native Media Previewer (Zoomable Image Viewer + Audio Player + Remote Download Spinner)
                        GlobalMediaPreviewOverlays(
                            previewTarget = state.mediaPreviewTarget,
                            downloadingFileName = state.downloadingFileName,
                            onDismissPreview = { vm.closeMediaPreview() },
                            onOpenExternal = { file -> vm.openCachedFileExternal(file) },
                            onShareFile = { file -> vm.shareCachedFile(file) }
                        )
                    }
                }
            }
        }
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 180 -> "now"
        diffSec < 3600 -> "${diffSec / 60}m"
        diffSec < 86400 -> "${diffSec / 3600}h"
        diffSec < 86400L * 30L -> "${diffSec / 86400}d"
        else -> "${diffSec / (86400L * 30L)}mo"
    }
}

private data class ProjectTreeGroup(
    val name: String,
    val conversations: List<ConversationItem>
)

@Composable
private fun AntigravitySidebarDrawer(
    state: AppUiState,
    currentPage: Int,
    onNewChatInProject: (String) -> Unit,
    onSelectConversation: (ConversationItem) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onRefreshSidebar: () -> Unit = {},
    onDeleteConversation: (String) -> Unit,
    onClearAllConversations: () -> Unit,
    onOpenProjectsPage: () -> Unit,
    onOpenServersPage: () -> Unit,
    onOpenSettingsPage: () -> Unit,
    onQuickToggleServer: (String) -> Unit,
    onOpenUsageSheet: () -> Unit
) {
    var pendingDeleteConv by remember { mutableStateOf<ConversationItem?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var manageDeleteMode by remember { mutableStateOf(false) }

    val (projectGroups, standaloneConvs, branchesByParent) = remember(state.projects, state.conversations) {
        val allIds = state.conversations.map { it.conversationId }.toSet()
        val childrenMap = linkedMapOf<String, MutableList<ConversationItem>>()
        val topLevel = mutableListOf<ConversationItem>()

        state.conversations.forEach { conv ->
            val pid = conv.parentConversationId.trim()
            if (pid.isNotBlank() && pid in allIds) {
                childrenMap.getOrPut(pid) { mutableListOf() }.add(conv)
            } else {
                topLevel.add(conv)
            }
        }

        val byProject = linkedMapOf<String, MutableList<ConversationItem>>()
        val standalone = mutableListOf<ConversationItem>()

        topLevel.forEach { conv ->
            val p = conv.project.trim()
            if (p.isBlank() || p == "(workspace)") {
                standalone.add(conv)
            } else {
                byProject.getOrPut(p) { mutableListOf() }.add(conv)
            }
        }
        state.projects.forEach { proj ->
            byProject.putIfAbsent(proj.name, mutableListOf())
        }

        val groups = byProject.entries
            .map { (name, list) -> ProjectTreeGroup(name = name, conversations = list) }
            .sortedWith(
                compareByDescending<ProjectTreeGroup> { it.conversations.isNotEmpty() }
                    .thenByDescending { it.conversations.firstOrNull()?.updatedAt ?: 0L }
                    .thenBy { it.name.lowercase() }
            )
        Triple(groups, standalone, childrenMap)
    }

    val expandedProjects = remember(state.activeServerId) { mutableStateMapOf<String, Boolean>() }
    val expandedBranchParents = remember(state.activeServerId) { mutableStateMapOf<String, Boolean>() }
    val showAllInProject = remember(state.activeServerId) { mutableStateMapOf<String, Boolean>() }
    var showAllStandalone by remember(state.activeServerId) { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }

    LaunchedEffect(projectGroups, state.activeProject) {
        if (state.activeProject.isNotBlank() && !expandedProjects.containsKey(state.activeProject)) {
            expandedProjects[state.activeProject] = true
        } else if (expandedProjects.isEmpty()) {
            val firstWithConvs = projectGroups.firstOrNull { it.conversations.isNotEmpty() }
            if (firstWithConvs != null) {
                expandedProjects[firstWithConvs.name] = true
            }
        }
    }

    LaunchedEffect(
        state.activeProject,
        state.activeParentConversationId,
        state.activeConversationId,
        state.conversations
    ) {
        if (state.activeProject.isNotBlank()) {
            expandedProjects[state.activeProject] = true
        }
        val parentId = state.activeParentConversationId.trim()
        if (parentId.isNotBlank()) {
            expandedBranchParents[parentId] = true
            val parentProj = state.conversations
                .firstOrNull { it.conversationId == parentId }
                ?.project
                ?.trim()
                .orEmpty()
            if (parentProj.isNotBlank() && parentProj != "(workspace)") {
                expandedProjects[parentProj] = true
            }
        }
    }

    ModalDrawerSheet(
        modifier = Modifier
            .width(314.dp)
            .fillMaxHeight(),
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
        drawerContainerColor = liquidGlassSheetColor()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Gemini-Airy Top Header: Brand on Left, Clean Search Magnifier + Subtle Manage on Right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_antigravity_logo),
                        contentDescription = "Antigravity",
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Antigravity", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    if (BuildConfig.EDITION_TAG.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Surface(color = PrimaryBlueSoft, shape = RoundedCornerShape(50)) {
                            Text(
                                text = BuildConfig.EDITION_TAG,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryBlue,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = onRefreshSidebar,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = AppIcons.Refresh,
                            contentDescription = "刷新对话列表",
                            tint = TextPrimary.copy(alpha = 0.74f),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // Expandable Global Search Toggle (saves 54dp of permanent clutter!)
                    val searchActive = showSearchBar || state.searchQuery.isNotBlank()
                    IconButton(
                        onClick = {
                            if (searchActive) {
                                showSearchBar = false
                                onClearSearch()
                            } else {
                                showSearchBar = true
                            }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (searchActive) PrimaryBlueSoft else androidx.compose.ui.graphics.Color.Transparent)
                    ) {
                        Icon(
                            imageVector = if (searchActive) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = if (searchActive) "收起搜索" else "全局搜索",
                            tint = if (searchActive) PrimaryBlue else TextPrimary.copy(alpha = 0.78f),
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Keep 管理/完成 pinned in the exact rightmost spot (NEVER shift it or swap in 清空!)
                    if (state.conversations.isNotEmpty()) {
                        Surface(
                            color = if (manageDeleteMode) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { manageDeleteMode = !manageDeleteMode }
                        ) {
                            Text(
                                text = if (manageDeleteMode) "完成" else "管理",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (manageDeleteMode) PrimaryBlue else TextSecondary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Calm, physically separated Manage Mode bar (zero misclick risk when toggling 管理/完成!)
            AnimatedVisibility(
                visible = manageDeleteMode && state.conversations.isNotEmpty(),
                enter = expandVertically(tween(170)) + fadeIn(tween(140)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(110))
            ) {
                Surface(
                    color = ErrorRed.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "点右侧图标逐条删除对话",
                            fontSize = 11.5.sp,
                            color = TextSecondary
                        )
                        Text(
                            text = "清空全部",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ErrorRed,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { showClearAllConfirm = true }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Expandable Global Full-Text Search Bar (slides open cleanly on demand)
            AnimatedVisibility(
                visible = showSearchBar || state.searchQuery.isNotBlank(),
                enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
            ) {
                Surface(
                    color = SurfaceMuted.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(50),
                    border = if (state.searchQuery.isNotBlank()) BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.45f)) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "全局搜索",
                            tint = if (state.searchQuery.isNotBlank()) PrimaryBlue else TextTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.searchQuery.isEmpty()) {
                                Text(
                                    text = "搜索对话、分支或代码...",
                                    fontSize = 13.sp,
                                    color = TextTertiary
                                )
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 13.5.sp, color = TextPrimary),
                                cursorBrush = SolidColor(PrimaryBlue),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (state.isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp, color = PrimaryBlue)
                        } else if (state.searchQuery.isNotBlank()) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "清除搜索",
                                tint = TextTertiary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onClearSearch() }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Airy Borderless Utility Shortcuts (文件与代码 / 云端节点) — Settings lives cleanly in the bottom-left circle like Gemini
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SidebarLiquidPillButton(
                    label = "文件与代码",
                    icon = AppIcons.Folder,
                    selected = currentPage == 1,
                    onClick = onOpenProjectsPage,
                    modifier = Modifier.weight(1f)
                )
                SidebarLiquidPillButton(
                    label = "云端节点",
                    icon = AppIcons.ServerNode,
                    selected = currentPage == 2,
                    onClick = onOpenServersPage,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))

            if (state.searchQuery.isNotBlank()) {
                // Full-Text Search Results List
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item(key = "search_header") {
                        Text(
                            text = if (state.isSearching) "正在全库检索..." else "找到 ${state.searchResults.size} 条匹配对话",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    if (!state.isSearching && state.searchResults.isEmpty()) {
                        item(key = "search_empty") {
                            Text(
                                text = "未找到包含「${state.searchQuery}」的记录",
                                fontSize = 12.5.sp,
                                color = TextTertiary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp)
                            )
                        }
                    } else {
                        items(state.searchResults, key = { "hit_${it.conversation.conversationId}" }) { hit ->
                            Surface(
                                color = SurfaceWhite,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectConversation(hit.conversation) }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            if (hit.conversation.parentConversationId.isNotBlank()) {
                                                Icon(AppIcons.GitBranch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(12.dp))
                                                Spacer(Modifier.width(4.dp))
                                            }
                                            Text(
                                                text = hit.conversation.title,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (hit.conversation.project.isNotBlank() && hit.conversation.project != "(workspace)") {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = hit.conversation.project,
                                                fontSize = 10.sp,
                                                color = PrimaryBlue,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    if (hit.snippet.isNotBlank()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = hit.snippet,
                                            fontSize = 11.5.sp,
                                            color = TextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
            // Flattened True-Virtualized LazyColumn for locked 120fps scrolling even with 100+ items & 41 branches!
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // ===== Section 1: 项目管理 =====
                item(key = "header_projects") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "项目空间",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextTertiary
                        )
                        Text(
                            text = "${projectGroups.size}",
                            fontSize = 11.5.sp,
                            color = TextTertiary
                        )
                    }
                }

                if (projectGroups.isEmpty()) {
                    item(key = "empty_projects") {
                        Text(
                            text = "暂无项目目录",
                            fontSize = 12.sp,
                            color = TextTertiary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    projectGroups.forEach { group ->
                        val isExpanded = expandedProjects[group.name] == true
                        val showAll = showAllInProject[group.name] == true
                        val visibleLimit = if (showAll) group.conversations.size else 6
                        val visibleConvs = group.conversations.take(visibleLimit)
                        val hiddenCount = (group.conversations.size - visibleConvs.size).coerceAtLeast(0)

                        item(key = "proj_${group.name}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (state.activeProject == group.name && state.activeConversationId.isBlank())
                                            PrimaryBlueSoft.copy(alpha = 0.65f)
                                        else androidx.compose.ui.graphics.Color.Transparent
                                    )
                                    .clickable { expandedProjects[group.name] = !isExpanded }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) AppIcons.FolderOpen else AppIcons.Folder,
                                        contentDescription = null,
                                        tint = if (isExpanded) PrimaryBlue else TextSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(9.dp))
                                    Text(
                                        text = group.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (group.conversations.isNotEmpty() && !isExpanded) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${group.conversations.size}",
                                            fontSize = 11.sp,
                                            color = TextTertiary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onNewChatInProject(group.name) },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        AppIcons.Plus,
                                        contentDescription = "在 ${group.name} 新建对话",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }

                        if (isExpanded) {
                            if (group.conversations.isEmpty()) {
                                item(key = "proj_empty_${group.name}") {
                                    Text(
                                        text = "暂无对话，点右侧 + 开始",
                                        fontSize = 11.5.sp,
                                        color = TextTertiary,
                                        modifier = Modifier.padding(start = 28.dp, top = 4.dp, bottom = 4.dp)
                                    )
                                }
                            } else {
                                visibleConvs.forEach { conv ->
                                    val childBranches = branchesByParent[conv.conversationId].orEmpty()
                                    val branchesExpanded = expandedBranchParents[conv.conversationId] == true
                                    item(key = "pconv_${group.name}_${conv.conversationId}") {
                                        DesktopStyleConversationRow(
                                            conv = conv,
                                            isActive = conv.conversationId == state.activeConversationId && currentPage == 0,
                                            branchCount = childBranches.size,
                                            branchesExpanded = branchesExpanded,
                                            isBranch = false,
                                            showDeleteButton = manageDeleteMode,
                                            onClick = {
                                                if (childBranches.isNotEmpty()) {
                                                    expandedBranchParents[conv.conversationId] = true
                                                }
                                                onSelectConversation(conv)
                                            },
                                            onToggleBranches = if (childBranches.isNotEmpty()) {
                                                { expandedBranchParents[conv.conversationId] = !branchesExpanded }
                                            } else null,
                                            onRequestDelete = { pendingDeleteConv = conv },
                                            modifier = Modifier.padding(start = 18.dp)
                                        )
                                    }
                                    if (childBranches.isNotEmpty() && branchesExpanded) {
                                        items(childBranches, key = { "pbr_${conv.conversationId}_${it.conversationId}" }) { br ->
                                            DesktopStyleConversationRow(
                                                conv = br,
                                                isActive = br.conversationId == state.activeConversationId && currentPage == 0,
                                                branchCount = 0,
                                                isBranch = true,
                                                showDeleteButton = manageDeleteMode,
                                                onClick = { onSelectConversation(br) },
                                                onRequestDelete = { pendingDeleteConv = br },
                                                modifier = Modifier.padding(start = 34.dp)
                                            )
                                        }
                                    }
                                }
                                if (hiddenCount > 0) {
                                    item(key = "pmore_${group.name}") {
                                        Text(
                                            text = "显示其余 $hiddenCount 条",
                                            fontSize = 12.sp,
                                            color = TextTertiary,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .padding(start = 20.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { showAllInProject[group.name] = true }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        )
                                    }
                                } else if (showAll && group.conversations.size > 6) {
                                    item(key = "pless_${group.name}") {
                                        Text(
                                            text = "收起部分对话",
                                            fontSize = 11.5.sp,
                                            color = TextTertiary,
                                            modifier = Modifier
                                                .padding(start = 20.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { showAllInProject[group.name] = false }
                                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ===== Section 2: 对话管理 =====
                item(key = "header_standalone") {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "全部对话",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextTertiary
                        )
                        IconButton(
                            onClick = { onNewChatInProject("") },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                AppIcons.Plus,
                                contentDescription = "新建自由对话",
                                tint = TextTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (standaloneConvs.isEmpty()) {
                    item(key = "empty_standalone") {
                        Text(
                            text = "暂无自由对话，点右侧 + 开始",
                            fontSize = 12.sp,
                            color = TextTertiary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    val visibleStandalone = if (showAllStandalone) standaloneConvs else standaloneConvs.take(12)
                    visibleStandalone.forEach { conv ->
                        val childBranches = branchesByParent[conv.conversationId].orEmpty()
                        val branchesExpanded = expandedBranchParents[conv.conversationId] == true
                        item(key = "solo_${conv.conversationId}") {
                            DesktopStyleConversationRow(
                                conv = conv,
                                isActive = conv.conversationId == state.activeConversationId && currentPage == 0,
                                branchCount = childBranches.size,
                                branchesExpanded = branchesExpanded,
                                isBranch = false,
                                showDeleteButton = manageDeleteMode,
                                onClick = {
                                    if (childBranches.isNotEmpty()) {
                                        expandedBranchParents[conv.conversationId] = true
                                    }
                                    onSelectConversation(conv)
                                },
                                onToggleBranches = if (childBranches.isNotEmpty()) {
                                    { expandedBranchParents[conv.conversationId] = !branchesExpanded }
                                } else null,
                                onRequestDelete = { pendingDeleteConv = conv }
                            )
                        }
                        if (childBranches.isNotEmpty() && branchesExpanded) {
                            items(childBranches, key = { "sbr_${conv.conversationId}_${it.conversationId}" }) { br ->
                                DesktopStyleConversationRow(
                                    conv = br,
                                    isActive = br.conversationId == state.activeConversationId && currentPage == 0,
                                    branchCount = 0,
                                    isBranch = true,
                                    showDeleteButton = manageDeleteMode,
                                    onClick = { onSelectConversation(br) },
                                    onRequestDelete = { pendingDeleteConv = br },
                                    modifier = Modifier.padding(start = 18.dp)
                                )
                            }
                        }
                    }
                    val remainingSolo = standaloneConvs.size - visibleStandalone.size
                    if (remainingSolo > 0) {
                        item(key = "show_more_solo") {
                            Text(
                                text = "显示其余 $remainingSolo 条",
                                fontSize = 12.sp,
                                color = TextTertiary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showAllStandalone = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                item(key = "bottom_spacer") { Spacer(Modifier.height(10.dp)) }
            }
            }

            Spacer(Modifier.height(10.dp))

            // Sleek Gemini-Style Single-Row Bottom Footer: [⚙️ Settings] · [● Node & Quota] · [✎ 对话]
            val usageShort = formatUsageShortSummary(state.usageInfo)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Circular Settings Button (classic crisp monochrome Gear icon like Gemini App)
                Surface(
                    color = if (currentPage == 3) PrimaryBlueSoft else SurfaceWhite,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, if (currentPage == 3) PrimaryBlue.copy(alpha = 0.35f) else BorderHairline.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable { onOpenSettingsPage() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.SettingsGear,
                            contentDescription = "设置",
                            tint = if (currentPage == 3) PrimaryBlue else TextPrimary.copy(alpha = 0.80f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Compact Live Quota + Memory Usage % Pill (clean percentage bar instead of truncated host name!)
                val ramPct = remember(state.serverInfo.ramUsedMb, state.serverInfo.ramTotalMb) {
                    val used = state.serverInfo.ramUsedMb
                    val total = state.serverInfo.ramTotalMb
                    if (used != null && total != null && total > 0.0) {
                        ((used / total) * 100.0).toInt().coerceIn(0, 100)
                    } else null
                }
                val ramColor = when {
                    ramPct == null -> TextTertiary
                    ramPct >= 82 -> ErrorRed
                    ramPct >= 65 -> WarningAmber
                    else -> SuccessGreen
                }
                Surface(
                    color = SurfaceMuted.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            if (state.serverInfo.online) onOpenUsageSheet() else onOpenServersPage()
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                            Text(
                                text = when {
                                    usageShort.isNotBlank() -> usageShort
                                    state.isLoadingUsage -> "额度查询中..."
                                    state.serverInfo.online -> "云端已连接"
                                    state.servers.isEmpty() -> "添加节点"
                                    else -> "节点未连接"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (state.serverInfo.online || state.servers.isEmpty()) TextPrimary else ErrorRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ramPct != null) {
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "内存 $ramPct%",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = ramColor,
                                        maxLines = 1
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(BorderHairline.copy(alpha = 0.85f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth((ramPct / 100f).coerceIn(0.05f, 1f))
                                                .clip(RoundedCornerShape(50))
                                                .background(ramColor)
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = if (state.serverInfo.online) "内存监控中" else "点击检查节点",
                                    fontSize = 10.sp,
                                    color = TextTertiary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Signature Gemini Vivid Blue New-Chat Pill ("✎ 对话")
                Surface(
                    color = SolidBlueButton,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onNewChatInProject("") }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.ComposeNew,
                            contentDescription = "新建对话",
                            tint = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "对话",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }
            }
        }
    }

    val delTarget = pendingDeleteConv
    if (delTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteConv = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("删除历史对话", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (delTarget.source == "desktop")
                        "确定从手机列表隐藏「${delTarget.title}」吗？（不会影响电脑桌面端原记录）"
                    else
                        "确定要删除「${delTarget.title}」吗？会同时清理对应服务器上的会话缓存。",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteConversation(delTarget.conversationId)
                        pendingDeleteConv = null
                    }
                ) { Text("确定", color = ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteConv = null }) { Text("取消") }
            }
        )
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("清空对话列表", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "确定清空当前服务器（${state.activeServer?.name ?: ""}）在手机端显示的全部对话记录吗？",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAllConversations()
                        showClearAllConfirm = false
                        manageDeleteMode = false
                    }
                ) { Text("确认清空", color = ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SidebarLiquidPillButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.58f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) PrimaryBlue else TextPrimary.copy(alpha = 0.78f),
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) PrimaryBlue else TextPrimary.copy(alpha = 0.88f)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopStyleConversationRow(
    conv: ConversationItem,
    isActive: Boolean,
    branchCount: Int,
    branchesExpanded: Boolean = false,
    isBranch: Boolean,
    showDeleteButton: Boolean,
    onClick: () -> Unit,
    onToggleBranches: (() -> Unit)? = null,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = when {
            isActive -> PrimaryBlueSoft.copy(alpha = 0.75f)
            else -> androidx.compose.ui.graphics.Color.Transparent
        },
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onRequestDelete
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (isBranch) 7.5.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (isBranch) {
                    Icon(
                        imageVector = AppIcons.GitBranch,
                        contentDescription = "分支对话",
                        tint = if (isActive) PrimaryBlue else TextTertiary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = conv.title,
                    fontSize = if (isBranch) 12.5.sp else 13.5.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        isActive -> PrimaryBlue
                        isBranch -> TextSecondary
                        else -> TextPrimary.copy(alpha = 0.88f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.width(6.dp))
            if (branchCount > 0 && !showDeleteButton) {
                Surface(
                    color = if (branchesExpanded) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .padding(end = 5.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onToggleBranches?.invoke() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
                    ) {
                        Icon(
                            AppIcons.GitBranch,
                            contentDescription = if (branchesExpanded) "收起分支" else "展开分支",
                            tint = if (branchesExpanded) PrimaryBlue else TextSecondary,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(Modifier.width(2.5.dp))
                        Text(
                            text = if (branchesExpanded) "$branchCount ▾" else "$branchCount ▸",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (branchesExpanded) PrimaryBlue else TextSecondary
                        )
                    }
                }
            }
            if (showDeleteButton) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "删除",
                    tint = ErrorRed,
                    modifier = Modifier
                        .size(17.dp)
                        .clickable { onRequestDelete() }
                )
            } else {
                val isDesktopSource = conv.source.equals("desktop", ignoreCase = true)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isDesktopSource) AppIcons.Monitor else AppIcons.Smartphone,
                        contentDescription = if (isDesktopSource) "电脑端对话" else "手机端对话",
                        tint = if (isActive) PrimaryBlue.copy(alpha = 0.82f) else TextTertiary.copy(alpha = 0.72f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = formatRelativeTime(conv.updatedAt),
                        fontSize = 11.sp,
                        color = TextTertiary
                    )
                }
            }
        }
    }
}
