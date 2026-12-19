package com.agypocket.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agypocket.app.R
import com.agypocket.app.model.ChatMessage
import com.agypocket.app.model.ConversationItem
import com.agypocket.app.model.ModelFamilyGroup
import com.agypocket.app.model.ToolTrace
import com.agypocket.app.ui.AppUiState
import com.agypocket.app.ui.components.MarkdownContent
import com.agypocket.app.ui.components.ShareExporter
import com.agypocket.app.ui.theme.AppHaptics
import com.agypocket.app.ui.theme.AppIcons
import com.agypocket.app.ui.theme.BgLight
import com.agypocket.app.ui.theme.BorderHairline
import com.agypocket.app.ui.theme.CodeBgLight
import com.agypocket.app.ui.theme.CodeTextLight
import com.agypocket.app.ui.theme.ErrorRed
import com.agypocket.app.ui.theme.ErrorRedSoft
import com.agypocket.app.ui.theme.LiquidGlassSurface
import com.agypocket.app.ui.theme.LocalAppFontScale
import com.agypocket.app.ui.theme.LocalAppPalette
import com.agypocket.app.ui.theme.ModelBrandIcon
import com.agypocket.app.ui.theme.PrimaryBlue
import com.agypocket.app.ui.theme.PrimaryBlueBorder
import com.agypocket.app.ui.theme.PrimaryBlueSoft
import com.agypocket.app.ui.theme.SolidBlueButton
import com.agypocket.app.ui.theme.SuccessGreen
import com.agypocket.app.ui.theme.SuccessGreenSoft
import com.agypocket.app.ui.theme.SurfaceMuted
import com.agypocket.app.ui.theme.SurfaceWhite
import com.agypocket.app.ui.theme.TextPrimary
import com.agypocket.app.ui.theme.TextSecondary
import com.agypocket.app.ui.theme.TextTertiary
import com.agypocket.app.ui.theme.WarningAmber
import com.agypocket.app.ui.theme.WarningAmberSoft
import com.agypocket.app.ui.theme.liquidGlassCardColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: AppUiState,
    onOpenDrawer: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onCancelRun: () -> Unit,
    onNewConversation: () -> Unit,
    onSelectConversation: (ConversationItem) -> Unit,
    onForkConversation: (String) -> Unit,
    onMergeBranchToParent: () -> Unit,
    onModeChange: (String) -> Unit,
    onModelChange: (String, String) -> Unit,
    onEnsureUsageLoaded: () -> Unit,
    onForceRefreshUsage: () -> Unit,
    onPickGalleryImage: () -> Unit,
    onTakeCameraPhoto: () -> Unit,
    onPickAnyFile: () -> Unit,
    onPickAudioFile: () -> Unit,
    isRecordingVoice: Boolean = false,
    recordingSeconds: Int = 0,
    onStartVoiceRecord: () -> Unit = {},
    onStopVoiceRecord: () -> Unit = {},
    onCancelVoiceRecord: () -> Unit = {},
    onRunShellCode: (String) -> Unit = {},
    onOpenFilePath: (String) -> Unit = {},
    onRegenerateMessage: (ChatMessage) -> Unit = {},
    onClearAttachment: () -> Unit,
    onAddSlashPrompt: (String, String, String) -> Unit,
    onDeleteSlashPrompt: (String) -> Unit,
    onConsumePromptDraft: () -> Unit,
    onCopyToast: (String) -> Unit,
    onNavigateToServers: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    var showModelSheet by remember { mutableStateOf(false) }
    var modelSheetTab by remember { mutableIntStateOf(0) }
    var showModeSheet by remember { mutableStateOf(false) }
    var showBranchSheet by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showSlashMenu by remember { mutableStateOf(false) }
    var showAddSlashDialog by remember { mutableStateOf(false) }
    var shareTargetText by remember { mutableStateOf<String?>(null) }
    var actionTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    val listState = rememberLazyListState()

    // Receive prompt drafts pushed from File Viewer ("问 AI") or VCD Waveform Viewer!
    LaunchedEffect(state.pendingPromptDraft) {
        val draft = state.pendingPromptDraft
        if (!draft.isNullOrBlank()) {
            inputText = draft
            onConsumePromptDraft()
        }
    }

    val filteredSlashPrompts = remember(inputText, state.slashPrompts, showSlashMenu) {
        val q = inputText.trim()
        if (q.startsWith("/")) {
            state.slashPrompts.filter {
                it.command.contains(q, ignoreCase = true) || it.label.contains(q.removePrefix("/"), ignoreCase = true)
            }
        } else if (showSlashMenu) {
            state.slashPrompts
        } else {
            emptyList()
        }
    }

    val isBranchActive = state.activeParentConversationId.isNotBlank()
    val rootConvId = state.activeParentConversationId.ifBlank { state.activeConversationId }
    val relatedBranches = remember(state.conversations, rootConvId) {
        if (rootConvId.isBlank()) emptyList()
        else state.conversations.filter { it.parentConversationId == rootConvId }
    }
    val parentConv = remember(state.conversations, rootConvId) {
        if (rootConvId.isBlank()) null
        else state.conversations.firstOrNull { it.conversationId == rootConvId }
    }

    val displayMessages = remember(state.messages) {
        coalesceDisplayMessages(state.messages)
    }

    LaunchedEffect(displayMessages.size) {
        if (displayMessages.isNotEmpty()) {
            listState.animateScrollToItem(displayMessages.lastIndex)
        }
    }

    LaunchedEffect(displayMessages.lastOrNull()?.text?.length, displayMessages.lastOrNull()?.tools?.size) {
        if (state.isStreaming && displayMessages.isNotEmpty()) {
            listState.scrollToItem(displayMessages.lastIndex)
        }
    }

    // Transparent canvas over global LiquidWallpaperBackground!
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        // Clean Frameless Minimal Header: Left ☰ + Title/Name, Right subtle branch icon only when active (no + button, no bulky rectangular strip)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    AppIcons.Menu,
                    contentDescription = "打开侧边栏",
                    tint = TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenDrawer() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isBranchActive) {
                        Icon(
                            AppIcons.GitBranch,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = state.activeConversationTitle.ifBlank { "新对话" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .clip(CircleShape)
                            .background(if (state.serverInfo.online) SuccessGreen else ErrorRed)
                    )
                    Spacer(Modifier.width(5.dp))
                    val subtitle = buildString {
                        append(state.activeServer?.name ?: "未选择节点")
                        append(" · ")
                        append(state.activeProject.ifBlank { "自由对话" })
                        if (isBranchActive) append(" · 分支")
                    }
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Minimal Frameless Branch Icon Button (only shown inside an existing conversation)
            if (state.activeConversationId.isNotBlank()) {
                IconButton(
                    onClick = { showBranchSheet = true },
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            AppIcons.GitBranch,
                            contentDescription = "分支对话",
                            tint = if (isBranchActive || relatedBranches.isNotEmpty()) PrimaryBlue else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        if (isBranchActive || relatedBranches.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(PrimaryBlue)
                            )
                        }
                    }
                }
            }
        }

        // Offline / Auth Banner
        if (!state.serverInfo.online && !state.isCheckingServer) {
            Surface(
                color = ErrorRedSoft.copy(alpha = 0.92f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clickable { onNavigateToServers() }
            ) {
                Text(
                    text = "当前节点未连接，点击前往节点管理检查",
                    color = ErrorRed,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        } else if (state.serverInfo.online && !state.serverInfo.agyLoggedIn) {
            Surface(
                color = WarningAmberSoft.copy(alpha = 0.92f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "节点已连通，但尚未登录 Google 账号，请到「设置」登录",
                    color = WarningAmber,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Main Chat Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (state.isLoadingMessages) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LiquidGlassSurface(shape = RoundedCornerShape(18.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                            Spacer(Modifier.width(10.dp))
                            Text("正在加载对话记录...", fontSize = 13.5.sp, color = TextPrimary)
                        }
                    }
                }
            } else if (displayMessages.isEmpty()) {
                CleanEmptyCanvas(
                    serverName = state.activeServer?.name ?: "",
                    projectName = state.activeProject,
                    usageSummary = formatUsageShortSummary(state.usageInfo),
                    onTapUsage = {
                        modelSheetTab = 1
                        showModelSheet = true
                        onEnsureUsageLoaded() // Smart cache: NO duplicate refresh!
                    }
                )
            } else {
                val showScrollToBottom by remember(displayMessages.size) {
                    derivedStateOf {
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        displayMessages.size > 2 && lastVisible < displayMessages.lastIndex - 1
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        itemsIndexed(displayMessages, key = { idx, msg -> "${msg.id}_$idx" }) { _, msg ->
                            ChatBubble(
                                msg = msg,
                                activeModelName = state.selectedModelDisplayName,
                                onCopy = { textToCopy ->
                                    AppHaptics.confirm(view)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("AGY Pocket", textToCopy))
                                    onCopyToast("已复制到剪贴板")
                                },
                                onCopyCode = { codeText ->
                                    AppHaptics.confirm(view)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("AGY Pocket Code", codeText))
                                    onCopyToast("已复制代码块")
                                },
                                onRunShellCode = { cmd ->
                                    AppHaptics.confirm(view)
                                    onRunShellCode(cmd)
                                },
                                onOpenFilePath = { path ->
                                    AppHaptics.tick(view)
                                    onOpenFilePath(path)
                                },
                                onOpenActions = { target ->
                                    AppHaptics.tap(view)
                                    actionTargetMessage = target
                                },
                                onShare = { textToShare ->
                                    AppHaptics.tap(view)
                                    shareTargetText = textToShare
                                }
                            )
                        }
                    }

                    // Gemini-style floating jump-to-bottom button
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(120)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                    ) {
                        Surface(
                            color = SurfaceWhite.copy(alpha = 0.96f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable {
                                    AppHaptics.tick(view)
                                    scope.launch {
                                        if (displayMessages.isNotEmpty()) {
                                            listState.animateScrollToItem(displayMessages.lastIndex)
                                        }
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(AppIcons.ArrowDown, contentDescription = "回到底部", tint = TextPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Slash Command (/) Quick Prompt Tray right above composer
        AnimatedVisibility(
            visible = filteredSlashPrompts.isNotEmpty() || showSlashMenu,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(100))
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(20.dp),
                alphaMultiplier = 1.05f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("快捷指令库（点击填入）", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "+ 自定义",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showAddSlashDialog = true }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                            Text(
                                text = "收起",
                                fontSize = 11.sp,
                                color = TextTertiary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        showSlashMenu = false
                                        if (inputText.trim() == "/") inputText = ""
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        filteredSlashPrompts.take(6).forEach { sp ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceWhite.copy(alpha = 0.65f))
                                    .clickable {
                                        AppHaptics.tick(view)
                                        inputText = sp.prompt
                                        showSlashMenu = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sp.command,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryBlue
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = sp.label,
                                        fontSize = 12.5.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!sp.isBuiltIn) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "删除指令",
                                        tint = TextTertiary,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clickable { onDeleteSlashPrompt(sp.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Apple Liquid Glass Bottom Composer Card
        LiquidGlassSurface(
            shape = RoundedCornerShape(26.dp),
            alphaMultiplier = 1.08f,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)) {
                // Inline Live Voice Recording Bar (Native AAC/M4A directly to Gemini multimodal!)
                if (isRecordingVoice) {
                    Surface(
                        color = ErrorRedSoft.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(ErrorRed)
                                )
                                Spacer(Modifier.width(8.dp))
                                val mins = recordingSeconds / 60
                                val secs = recordingSeconds % 60
                                val timeStr = String.format("%02d:%02d", mins, secs)
                                Column {
                                    Text(
                                        text = "原声录制中 $timeStr",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ErrorRed
                                    )
                                    Text(
                                        text = "直接发原声给 Gemini 听懂（支持中英术语）",
                                        fontSize = 10.5.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = SurfaceWhite,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            AppHaptics.tick(view)
                                            onCancelVoiceRecord()
                                        }
                                ) {
                                    Text(
                                        "取消",
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                    )
                                }
                                Surface(
                                    color = SolidBlueButton,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            AppHaptics.confirm(view)
                                            onStopVoiceRecord()
                                        }
                                ) {
                                    Text(
                                        "完成",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Pending Multimodal Image/File/Audio Attachment Chip
                val att = state.pendingAttachment
                if (att != null) {
                    Surface(
                        color = PrimaryBlueSoft.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PrimaryBlueBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                if (att.isUploading) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                                } else {
                                    Icon(AppIcons.ImagePicker, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (att.isUploading) "正在上传附件 ${att.fileName}..." else "已附带：${att.fileName}",
                                    fontSize = 12.sp,
                                    color = PrimaryBlue,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "移除附件",
                                tint = TextSecondary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        AppHaptics.tick(view)
                                        onClearAttachment()
                                    }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = "问问 Antigravity...",
                            color = TextTertiary,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        textStyle = TextStyle(
                            color = TextPrimary,
                            fontSize = 15.sp,
                            lineHeight = 22.sp
                        ),
                        cursorBrush = SolidColor(PrimaryBlue),
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Exact user-specified order: [1. Model Icon+ShortLabel] -> [2. Mode] -> [3. /] -> [4. + Attach]
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        // 1st (Leftmost): Compact Model Pill with authentic Gemini / Claude brand icon!
                        val palette = LocalAppPalette.current
                        val isClaudeModel = state.selectedModelDisplayName.contains("claude", ignoreCase = true) ||
                            state.selectedModelDisplayName.contains("opus", ignoreCase = true) ||
                            state.selectedModelDisplayName.contains("sonnet", ignoreCase = true)
                        Surface(
                            color = if (isClaudeModel) palette.claudePillBg else PrimaryBlueSoft.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                1.dp,
                                if (isClaudeModel) Color(0xFFD97757).copy(alpha = 0.35f) else PrimaryBlueBorder
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    AppHaptics.tick(view)
                                    modelSheetTab = 0
                                    showModelSheet = true
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ModelBrandIcon(
                                    modelIdOrName = state.selectedModelDisplayName,
                                    size = 15.dp
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = state.selectedModelShortLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isClaudeModel) palette.claudePillText else PrimaryBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = if (isClaudeModel) Color(0xFFD97757) else PrimaryBlue,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        // 2nd: Execution Mode Selector Pill
                        Surface(
                            color = SurfaceMuted.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    AppHaptics.tick(view)
                                    showModeSheet = true
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when (state.agentMode) {
                                        "plan" -> "Plan"
                                        "accept-edits" -> "Edit"
                                        else -> "Auto"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                                Icon(
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        // 3rd: Slash Command (/) Quick Prompt Trigger
                        Surface(
                            color = if (showSlashMenu) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.85f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(31.dp)
                                .clip(CircleShape)
                                .clickable {
                                    AppHaptics.tick(view)
                                    showSlashMenu = !showSlashMenu
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "/",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (showSlashMenu) PrimaryBlue else TextPrimary
                                )
                            }
                        }

                        // 4th: Unified "+" Multi-Attachment Button (Image / Camera / File / Audio)
                        Surface(
                            color = SurfaceMuted.copy(alpha = 0.85f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(31.dp)
                                .clip(CircleShape)
                                .clickable {
                                    AppHaptics.tap(view)
                                    showAttachSheet = true
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(AppIcons.Plus, contentDescription = "添加图片、文件或音频", tint = TextPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    if (state.isStreaming) {
                        Surface(
                            shape = CircleShape,
                            color = ErrorRed,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable {
                                    AppHaptics.reject(view)
                                    onCancelRun()
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    AppIcons.StopSquare,
                                    contentDescription = "停止",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else {
                        val hasReadyAttachment = state.pendingAttachment != null && state.pendingAttachment.remotePath.isNotBlank() && !state.pendingAttachment.isUploading
                        val canSend = inputText.isNotBlank() || hasReadyAttachment
                        val sendBg by animateColorAsState(
                            targetValue = if (canSend) SolidBlueButton else SurfaceMuted,
                            animationSpec = tween(160),
                            label = "send_btn_bg"
                        )
                        Surface(
                            shape = CircleShape,
                            color = sendBg,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(enabled = canSend) {
                                    AppHaptics.confirm(view)
                                    val toSend = inputText
                                    inputText = ""
                                    showSlashMenu = false
                                    onSendPrompt(toSend)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    AppIcons.ArrowUp,
                                    contentDescription = "发送",
                                    tint = if (canSend) Color.White else TextTertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Unified "+" Multi-Attachment Bottom Sheet (Image / Camera / File / Audio)
    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("添加附件发给 Antigravity", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("支持图片、拍照、代码/PDF 文档与音频文件（上限 10MB）", fontSize = 12.sp, color = TextSecondary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AttachOptionTile(
                        icon = AppIcons.ImagePicker,
                        label = "相册图片",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            AppHaptics.tap(view)
                            showAttachSheet = false
                            onPickGalleryImage()
                        }
                    )
                    AttachOptionTile(
                        icon = AppIcons.Camera,
                        label = "直接拍照",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            AppHaptics.tap(view)
                            showAttachSheet = false
                            onTakeCameraPhoto()
                        }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AttachOptionTile(
                        icon = AppIcons.FileDoc,
                        label = "文档与代码",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            AppHaptics.tap(view)
                            showAttachSheet = false
                            onPickAnyFile()
                        }
                    )
                    AttachOptionTile(
                        icon = AppIcons.Mic,
                        label = "录制原声",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            AppHaptics.tap(view)
                            showAttachSheet = false
                            onStartVoiceRecord()
                        }
                    )
                }
                Surface(
                    color = SurfaceMuted.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            AppHaptics.tap(view)
                            showAttachSheet = false
                            onPickAudioFile()
                        }
                ) {
                    Text(
                        text = "或选择手机里已有的音频文件 (.m4a / .mp3 / .wav) ›",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }
        }
    }

    // Message Action Bottom Sheet (Long-press user bubble OR tap "操作" on AI reply)
    val actMsg = actionTargetMessage
    if (actMsg != null) {
        ModalBottomSheet(
            onDismissRequest = { actionTargetMessage = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (actMsg.isUser) "我的消息操作" else "AI 回复操作",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = actMsg.text.replace("\n", " ").take(64),
                    fontSize = 12.sp,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))

                if (actMsg.isUser) {
                    val cleanPrompt = actMsg.text.lines().dropWhile { it.startsWith("[已附带") }.joinToString("\n").trim().ifBlank { actMsg.text }
                    MessageActionRow(
                        title = "编辑并重发",
                        subtitle = "回填到输入框修改后再发送",
                        onClick = {
                            AppHaptics.tick(view)
                            inputText = cleanPrompt
                            actionTargetMessage = null
                        }
                    )
                    MessageActionRow(
                        title = "立即重新发送",
                        subtitle = "原样再执行一次该指令",
                        onClick = {
                            AppHaptics.confirm(view)
                            actionTargetMessage = null
                            onSendPrompt(cleanPrompt)
                        }
                    )
                } else {
                    MessageActionRow(
                        title = "重新生成本轮回复",
                        subtitle = "重新向模型发送对应的上一条提问",
                        onClick = {
                            AppHaptics.confirm(view)
                            actionTargetMessage = null
                            onRegenerateMessage(actMsg)
                        }
                    )
                    if (state.activeConversationId.isNotBlank()) {
                        MessageActionRow(
                            title = "从此处开分支继续",
                            subtitle = "保留当前上下文创建独立分支对话",
                            onClick = {
                                AppHaptics.confirm(view)
                                actionTargetMessage = null
                                onForkConversation("分支 · ${actMsg.text.replace("\n", " ").take(14)}")
                            }
                        )
                    }
                    MessageActionRow(
                        title = "分享 / 导出卡片与文档",
                        subtitle = "生成高清液体玻璃长图或 .md 文件",
                        onClick = {
                            AppHaptics.tap(view)
                            val txt = actMsg.text
                            actionTargetMessage = null
                            shareTargetText = txt
                        }
                    )
                }
                MessageActionRow(
                    title = "复制全文",
                    subtitle = "复制到系统剪贴板",
                    onClick = {
                        AppHaptics.confirm(view)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("AGY Pocket", actMsg.text))
                        onCopyToast("已复制到剪贴板")
                        actionTargetMessage = null
                    }
                )
            }
        }
    }

    // Share / Export AI Reply Bottom Sheet (Liquid Card PNG or Markdown .md)
    val shareTxt = shareTargetText
    if (shareTxt != null) {
        ModalBottomSheet(
            onDismissRequest = { shareTargetText = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("导出与分享这条回复", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("生成精美液体玻璃卡片长图，或直接导出 .md 文档", fontSize = 12.sp, color = TextSecondary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            AppHaptics.confirm(view)
                            val ok = ShareExporter.shareAsLiquidCardImage(
                                context = context,
                                title = state.activeConversationTitle.ifBlank { "Antigravity 技术总结" },
                                subtitle = "${state.activeServer?.name ?: ""} · ${state.activeProject.ifBlank { "自由对话" }}",
                                content = shareTxt
                            )
                            if (!ok) onCopyToast("生成卡片图失败")
                            shareTargetText = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text("高清卡片长图", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            AppHaptics.confirm(view)
                            val ok = ShareExporter.shareAsMarkdown(
                                context = context,
                                title = state.activeConversationTitle.ifBlank { "antigravity_note" },
                                content = shareTxt
                            )
                            if (!ok) onCopyToast("导出 Markdown 失败")
                            shareTargetText = null
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, PrimaryBlueBorder),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text("导出 .md 文档", fontSize = 13.sp, color = PrimaryBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // Add Custom Slash Command Dialog
    if (showAddSlashDialog) {
        var cmd by remember { mutableStateOf("/") }
        var lbl by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSlashDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("添加自定义快捷指令", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cmd,
                        onValueChange = { cmd = it },
                        label = { Text("指令名（如 /tb）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lbl,
                        onValueChange = { lbl = it },
                        label = { Text("简短说明") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("完整提示词内容") },
                        minLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = cmd.trim().length >= 2 && body.isNotBlank(),
                    onClick = {
                        onAddSlashPrompt(cmd, lbl, body)
                        showAddSlashDialog = false
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSlashDialog = false }) { Text("取消") }
            }
        )
    }

    // Half-Height Model & Plan Quota Bottom Sheet (NO duplicate refresh on tab switch!)
    if (showModelSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModelSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = liquidGlassCardColor(alphaMultiplier = 1.25f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.52f)) {
                ModelAndQuotaSheetContent(
                    selectedTab = modelSheetTab,
                    onSelectTab = { tab ->
                        modelSheetTab = tab
                        if (tab == 1) onEnsureUsageLoaded() // Uses cached usage if already loaded!
                    },
                    selectedModelId = state.selectedModel,
                    families = state.modelFamilies,
                    usage = state.usageInfo,
                    isLoadingUsage = state.isLoadingUsage,
                    onRefreshUsage = onForceRefreshUsage,
                    onSelectModel = { id, display -> onModelChange(id, display) }
                )
            }
        }
    }

    // Conversation Branching / Forking & Merge Bottom Sheet
    if (showBranchSheet) {
        var newBranchName by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showBranchSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = liquidGlassCardColor(alphaMultiplier = 1.25f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.GitBranch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("分支对话管理", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }

                // Create New Branch inline
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newBranchName,
                        onValueChange = { newBranchName = it },
                        placeholder = { Text("输入分支名（如：尝试方案B）", fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val title = newBranchName.trim()
                            newBranchName = ""
                            showBranchSheet = false
                            onForkConversation(title)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text("开分支", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Merge back to main action when inside a branch
                if (isBranchActive) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                showBranchSheet = false
                                onMergeBranchToParent()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(AppIcons.GitMerge, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("合并结论回主对话", fontSize = 12.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        if (parentConv != null) {
                            OutlinedButton(
                                onClick = {
                                    showBranchSheet = false
                                    onSelectConversation(parentConv)
                                },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("回主对话", fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                HorizontalDivider(color = BorderHairline)

                // Tree: Main Conversation + All Branches
                Text("主对话与分支列表", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                if (parentConv != null) {
                    val isMainCur = state.activeConversationId == parentConv.conversationId
                    Surface(
                        color = if (isMainCur) PrimaryBlueSoft else BgLight,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (isMainCur) PrimaryBlue else BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showBranchSheet = false
                                onSelectConversation(parentConv)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("主对话 · ${parentConv.title}", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("共 ${parentConv.turns} 轮", fontSize = 11.sp, color = TextSecondary)
                            }
                            if (isMainCur) Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (relatedBranches.isEmpty()) {
                    Text("当前主对话下还没有分支，输入名称点「开分支」即可并行探索！", fontSize = 12.sp, color = TextTertiary)
                } else {
                    relatedBranches.forEach { br ->
                        val active = br.conversationId == state.activeConversationId
                        Surface(
                            color = if (active) PrimaryBlueSoft else SurfaceWhite,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (active) PrimaryBlue else BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp)
                                .clickable {
                                    showBranchSheet = false
                                    onSelectConversation(br)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(AppIcons.GitBranch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(br.title, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (active) Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Execution Mode Bottom Sheet
    if (showModeSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModeSheet = false },
            containerColor = liquidGlassCardColor(alphaMultiplier = 1.25f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("执行模式", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                listOf(
                    Triple("auto", "Auto（推荐）", "自动编辑文件并在沙箱中执行安全命令"),
                    Triple("accept-edits", "Accept Edits", "自动接受代码与文件改动"),
                    Triple("plan", "Plan（规划模式）", "只做分析、讨论和方案设计，不直接改文件")
                ).forEach { (key, title, desc) ->
                    val active = state.agentMode == key
                    Surface(
                        color = if (active) PrimaryBlueSoft else BgLight,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, if (active) PrimaryBlue else BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onModeChange(key)
                                showModeSheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                                Text(desc, fontSize = 12.sp, color = TextSecondary)
                            }
                            if (active) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanEmptyCanvas(
    serverName: String,
    projectName: String,
    usageSummary: String,
    onTapUsage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 3.dp,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = R.drawable.ic_antigravity_logo),
                    contentDescription = "Antigravity",
                    modifier = Modifier.size(38.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "有什么可以帮你？",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = buildString {
                if (serverName.isNotBlank()) append(serverName)
                append(" · ")
                append(projectName.ifBlank { "自由对话" })
            },
            fontSize = 12.5.sp,
            color = TextSecondary
        )
        if (usageSummary.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            LiquidGlassSurface(
                shape = RoundedCornerShape(50),
                shadowElevation = 1.dp,
                modifier = Modifier.clickable { onTapUsage() }
            ) {
                Text(
                    text = "Plan 剩余额度：$usageSummary  ›",
                    fontSize = 11.5.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun ModelAndQuotaSheetContent(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    selectedModelId: String,
    families: List<ModelFamilyGroup>,
    usage: com.agypocket.app.model.UsageInfo,
    isLoadingUsage: Boolean,
    onRefreshUsage: () -> Unit,
    onSelectModel: (String, String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(bottom = 16.dp)
    ) {
        Surface(
            color = SurfaceMuted.copy(alpha = 0.85f),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(3.dp)) {
                listOf("选择模型", "Plan 额度用量").forEachIndexed { idx, label ->
                    val active = selectedTab == idx
                    Surface(
                        color = if (active) SurfaceWhite else Color.Transparent,
                        shadowElevation = if (active) 1.dp else 0.dp,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectTab(idx) }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) TextPrimary else TextSecondary
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (selectedTab == 1) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                UsageQuotaPanel(
                    usage = usage,
                    isLoading = isLoadingUsage,
                    onRefresh = onRefreshUsage
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isDefault = selectedModelId.isBlank() || selectedModelId == "default"
                Surface(
                    color = if (isDefault) PrimaryBlueSoft else BgLight.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, if (isDefault) PrimaryBlue else BorderHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectModel("default", "默认模型") }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("默认模型（跟随服务端设置）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Text("使用当前账号在 agy CLI 中的默认模型", fontSize = 11.5.sp, color = TextSecondary)
                        }
                        if (isDefault) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                families.forEach { family ->
                    val activeVariant = family.variants.firstOrNull { it.id == selectedModelId }
                    val isFamilySelected = activeVariant != null

                    Surface(
                        color = if (isFamilySelected) PrimaryBlueSoft.copy(alpha = 0.72f) else SurfaceWhite.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, if (isFamilySelected) PrimaryBlue else BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val preferred = family.variants.firstOrNull { it.variantLabel == "High" }
                                    ?: family.variants.firstOrNull { it.variantLabel == "Medium" }
                                    ?: family.variants.first()
                                onSelectModel(preferred.id, preferred.fullDisplayName)
                            }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    ModelBrandIcon(modelIdOrName = family.familyName, size = 18.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = family.familyName,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    if (family.badge.isNotBlank()) {
                                        Spacer(Modifier.width(7.dp))
                                        Surface(
                                            color = if (isFamilySelected) PrimaryBlue else SurfaceMuted,
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text(
                                                text = family.badge,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isFamilySelected) SurfaceWhite else TextSecondary,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (isFamilySelected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(family.subtitle, fontSize = 12.sp, color = TextSecondary)

                            if (family.variants.size > 1) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    family.variants.forEach { variant ->
                                        val selected = variant.id == selectedModelId
                                        Surface(
                                            color = if (selected) PrimaryBlue else BgLight,
                                            shape = RoundedCornerShape(50),
                                            border = if (selected) null else BorderStroke(1.dp, BorderHairline),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { onSelectModel(variant.id, variant.fullDisplayName) }
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(vertical = 7.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = variant.variantLabel.ifBlank { "标准" },
                                                    fontSize = 12.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) SurfaceWhite else TextPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val HIDDEN_NOISE_TOOLS = setOf("update_focus", "update_steps")

/**
 * Coalesce consecutive tool-only assistant messages into the following assistant reply
 * (or into ONE compact collapsible step group), matching Antigravity Desktop so 15 read/edit
 * steps never explode into 15 separate stacked chat bubbles.
 */
private fun coalesceDisplayMessages(raw: List<ChatMessage>): List<ChatMessage> {
    if (raw.isEmpty()) return emptyList()
    val result = mutableListOf<ChatMessage>()
    val bufferedTools = mutableListOf<ToolTrace>()
    var bufferedFirstId = ""
    var bufferedTs = 0L

    fun flushToolsOnly() {
        if (bufferedTools.isNotEmpty()) {
            result.add(
                ChatMessage(
                    id = "grp_$bufferedFirstId",
                    isUser = false,
                    text = "",
                    tools = bufferedTools.toList(),
                    timestamp = bufferedTs
                )
            )
            bufferedTools.clear()
            bufferedFirstId = ""
        }
    }

    for (msg in raw) {
        val visibleTools = msg.tools.filterNot { it.toolName in HIDDEN_NOISE_TOOLS }
        if (msg.isUser) {
            flushToolsOnly()
            result.add(msg)
        } else if (msg.text.isBlank() && !msg.isStreaming && !msg.isError) {
            // Pure intermediate tool-call turn -> buffer instead of emitting a standalone bubble
            if (visibleTools.isNotEmpty()) {
                if (bufferedFirstId.isBlank()) {
                    bufferedFirstId = msg.id
                    bufferedTs = msg.timestamp
                }
                bufferedTools.addAll(visibleTools)
            }
        } else {
            val merged = if (bufferedTools.isNotEmpty()) {
                val all = bufferedTools.toList() + visibleTools
                bufferedTools.clear()
                bufferedFirstId = ""
                msg.copy(tools = all)
            } else {
                msg.copy(tools = visibleTools)
            }
            result.add(merged)
        }
    }
    flushToolsOnly()
    return result
}

private fun cleanToolBasename(rawSummary: String): String {
    val trimmed = rawSummary.trim().trim('"')
    if (trimmed.isBlank()) return ""
    // Convert full Windows/Linux file paths into crisp basenames just like Desktop
    val looksLikePath = (trimmed.contains("\\") || trimmed.startsWith("/") || trimmed.matches(Regex("^[A-Za-z]:.*"))) &&
        !trimmed.contains(" ")
    return if (looksLikePath) {
        val norm = trimmed.replace("\\", "/").trimEnd('/')
        norm.substringAfterLast('/').ifBlank { norm }
    } else {
        trimmed.lines().firstOrNull()?.trim()?.take(64) ?: trimmed.take(64)
    }
}

private fun localizedToolAction(toolName: String): Pair<String, String> = when (toolName.lowercase()) {
    "read_file", "view_file", "view_file_outline", "view_code_item" -> "已读取" to "read"
    "edit_file", "replace_file_content", "multi_replace_file_content" -> "已编辑" to "edit"
    "write_file", "write_to_file" -> "已写入" to "edit"
    "run_command", "command_status" -> "已运行" to "cmd"
    "search_web", "grep_search", "find_by_name", "read_url_content" -> "已搜索" to "search"
    "list_dir" -> "已浏览" to "read"
    "manage_task" -> "任务管理" to "cmd"
    "invoke_subagent", "send_message" -> "子代理" to "other"
    else -> toolName to "other"
}

private fun buildDesktopStepsSummary(tools: List<ToolTrace>, isStreaming: Boolean): String {
    if (tools.isEmpty()) return ""
    if (tools.size == 1 && !isStreaming) {
        val (verb, _) = localizedToolAction(tools[0].toolName)
        val target = cleanToolBasename(tools[0].summary)
        return if (target.isNotBlank() && target != tools[0].toolName) "$verb $target" else verb
    }
    var reads = 0
    var edits = 0
    var cmds = 0
    var searches = 0
    tools.forEach { t ->
        when (localizedToolAction(t.toolName).second) {
            "read" -> reads++
            "edit" -> edits++
            "cmd" -> cmds++
            "search" -> searches++
        }
    }
    val parts = mutableListOf<String>()
    if (reads > 0) parts.add("读取 $reads")
    if (edits > 0) parts.add("编辑 $edits")
    if (cmds > 0) parts.add("运行 $cmds")
    if (searches > 0) parts.add("搜索 $searches")

    return if (isStreaming) {
        val last = tools.last()
        val (verb, _) = localizedToolAction(last.toolName)
        val target = cleanToolBasename(last.summary)
        "正在执行：$verb $target（共 ${tools.size} 步）"
    } else if (parts.isNotEmpty()) {
        "已执行 ${tools.size} 步 · ${parts.joinToString(" · ")}"
    } else {
        "已执行 ${tools.size} 个步骤"
    }
}

@Composable
private fun AttachOptionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = BgLight,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, BorderHairline),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, contentDescription = label, tint = PrimaryBlue, modifier = Modifier.size(22.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubble(
    msg: ChatMessage,
    activeModelName: String,
    onCopy: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    onRunShellCode: (String) -> Unit,
    onOpenFilePath: (String) -> Unit,
    onOpenActions: (ChatMessage) -> Unit,
    onShare: (String) -> Unit
) {
    val palette = LocalAppPalette.current
    val fontScale = LocalAppFontScale.current
    val visibleTools = remember(msg.tools) {
        msg.tools.filterNot { it.toolName in HIDDEN_NOISE_TOOLS }
    }

    // Standalone tool-only group (no text reply yet): render directly as a sleek Desktop-style collapsible strip!
    if (!msg.isUser && msg.text.isBlank() && !msg.isStreaming && !msg.isError && visibleTools.isNotEmpty()) {
        ToolStepsAccordion(
            tools = visibleTools,
            isStreaming = false,
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    if (msg.isUser) {
        // Gemini App Style: right-aligned soft airy frosted pill (Long-press for Edit/Resend/Copy!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            val userShape = RoundedCornerShape(
                topStart = 22.dp,
                topEnd = 22.dp,
                bottomStart = 22.dp,
                bottomEnd = 6.dp
            )
            Surface(
                color = palette.userBubbleBg.copy(alpha = 0.92f),
                shape = userShape,
                border = BorderStroke(1.dp, palette.userBubbleBorder.copy(alpha = 0.75f)),
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(userShape)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { onOpenActions(msg) }
                    )
            ) {
                Text(
                    text = msg.text,
                    fontSize = (15f * fontScale).sp,
                    lineHeight = (22f * fontScale).sp,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    } else {
        // Gemini App Style: 100% FULL-WIDTH frameless editorial layout (zero narrow bubble box!)
        Column(modifier = Modifier.fillMaxWidth()) {
            if (visibleTools.isNotEmpty()) {
                ToolStepsAccordion(
                    tools = visibleTools,
                    isStreaming = msg.isStreaming && msg.text.isBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (msg.text.isNotBlank() || msg.isStreaming) 10.dp else 0.dp)
                )
            }

            if (msg.isError) {
                Surface(
                    color = ErrorRedSoft.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Box(modifier = Modifier.padding(14.dp)) {
                            FormattedMessageText(msg.text)
                        }
                    }
                }
            } else if (msg.text.isNotBlank() || (msg.isStreaming && visibleTools.isEmpty())) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (msg.text.isNotBlank()) {
                        SelectionContainer {
                            MarkdownContent(
                                markdown = msg.text,
                                baseTextSizeSp = 15.0f,
                                onCopyCode = onCopyCode,
                                onRunShellCode = onRunShellCode,
                                onOpenFilePath = onOpenFilePath,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else if (msg.isStreaming) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = PrimaryBlue
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = msg.meta.ifBlank { "正在思考与执行..." },
                                color = TextSecondary,
                                fontSize = 13.5.sp
                            )
                        }
                    }

                    if (msg.isStreaming && msg.text.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (msg.meta.contains("续传")) "● ${msg.meta}" else "● 输出中...",
                            color = PrimaryBlue,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    } else if (msg.text.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { onOpenActions(msg) }
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ModelBrandIcon(
                                    modelIdOrName = msg.meta.ifBlank { activeModelName },
                                    size = 13.dp
                                )
                                if (msg.meta.isNotBlank()) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(msg.meta, color = TextTertiary, fontSize = 11.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "操作",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onOpenActions(msg) }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                                Text(
                                    text = "分享",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onShare(msg.text) }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                                Text(
                                    text = "复制",
                                    color = PrimaryBlue,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onCopy(msg.text) }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        color = SurfaceMuted.copy(alpha = 0.52f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(subtitle, fontSize = 11.5.sp, color = TextSecondary)
        }
    }
}

/**
 * Antigravity Desktop-style Collapsible Execution Steps Accordion:
 * - Collapsed by default into a single crisp summary row ("已执行 10 步 · 读取 4 · 编辑 3 · 运行 3  ›")
 * - Tap to smoothly expand into a clean, compact vertical list (已读取 MainActivity.kt, 已编辑 server.py...)
 * - Tap individual items with output/error to inspect console output
 */
@Composable
private fun ToolStepsAccordion(
    tools: List<ToolTrace>,
    isStreaming: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val summaryText = remember(tools, isStreaming) { buildDesktopStepsSummary(tools, isStreaming) }
    val hasError = remember(tools) { tools.any { it.error.isNotBlank() } }

    Column(modifier = modifier) {
        // Sleek single-line collapsible header pill
        LiquidGlassSurface(
            shape = RoundedCornerShape(16.dp),
            alphaMultiplier = 0.86f,
            tintColor = if (hasError) ErrorRedSoft else Color.Unspecified,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable { expanded = !expanded }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isStreaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.8.dp,
                            color = PrimaryBlue
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (hasError) ErrorRed else TextTertiary)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = summaryText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (hasError) ErrorRed else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (expanded) "收起 ▴" else "展开 ›",
                    fontSize = 11.5.sp,
                    color = TextTertiary,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Expanded compact Antigravity Desktop-style step log
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(200)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(120))
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(16.dp),
                alphaMultiplier = 0.90f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    tools.forEach { trace ->
                        DesktopCompactToolRow(trace)
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopCompactToolRow(trace: ToolTrace) {
    var showDetail by remember { mutableStateOf(false) }
    val (verb, category) = remember(trace.toolName) { localizedToolAction(trace.toolName) }
    val target = remember(trace.summary) { cleanToolBasename(trace.summary) }
    val hasDetail = trace.output.isNotBlank() || trace.error.isNotBlank()
    val hasErr = trace.error.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = hasDetail) { showDetail = !showDetail }
            .padding(vertical = 2.dp, horizontal = 2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (category) {
                    "cmd" -> AppIcons.Terminal
                    "edit", "read" -> AppIcons.FileDoc
                    else -> AppIcons.Sliders
                },
                contentDescription = null,
                tint = if (hasErr) ErrorRed else TextTertiary,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = verb,
                fontSize = 12.sp,
                color = if (hasErr) ErrorRed else TextSecondary,
                fontWeight = FontWeight.Medium
            )
            if (target.isNotBlank() && target != trace.toolName) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = target,
                    fontFamily = if (category == "read" || category == "edit") FontFamily.Monospace else FontFamily.Default,
                    fontSize = 12.sp,
                    color = if (hasErr) ErrorRed else TextPrimary,
                    maxLines = if (showDetail) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (hasDetail) {
                Text(
                    text = if (showDetail) "▴" else "›",
                    fontSize = 11.sp,
                    color = TextTertiary,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }

        AnimatedVisibility(visible = showDetail && hasDetail) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 20.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CodeBgLight.copy(alpha = 0.88f))
                    .padding(8.dp)
            ) {
                Text(
                    text = trace.error.ifBlank { trace.output },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = if (hasErr) ErrorRed else TextSecondary
                )
            }
        }
    }
}

@Composable
private fun FormattedMessageText(text: String) {
    MarkdownContent(
        markdown = text,
        baseTextSizeSp = 14.5f
    )
}
