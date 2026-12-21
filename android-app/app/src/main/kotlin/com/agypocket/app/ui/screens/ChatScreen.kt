package com.agypocket.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import com.agypocket.app.model.ContextMentionCandidate
import com.agypocket.app.model.ConversationItem
import com.agypocket.app.model.ElicitationField
import com.agypocket.app.model.MessageAttachment
import com.agypocket.app.model.ModelFamilyGroup
import com.agypocket.app.model.PendingAttachment
import com.agypocket.app.model.PendingElicitationRequest
import com.agypocket.app.model.ToolTrace
import com.agypocket.app.model.extractInlineChoicePrompt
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
import com.agypocket.app.ui.theme.LiquidBottomSheet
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
import com.agypocket.app.ui.theme.liquidGlassTileColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: AppUiState,
    onOpenDrawer: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onEnqueuePrompt: (String) -> Unit = onSendPrompt,
    onRemoveQueuedPrompt: (String) -> Unit = {},
    onSendQueuedNow: (String) -> Unit = {},
    onRunNextQueued: () -> Unit = {},
    onClearQueuedPrompts: () -> Unit = {},
    onExecuteApprovedPlan: () -> Unit = {},
    onRequestPlanRevision: () -> Unit = {},
    onSummarizeAndStartFresh: () -> Unit = {},
    onDismissCompactBanner: () -> Unit = {},
    onRestoreCheckpoint: (ChatMessage) -> Unit = {},
    onApprovePermissionOption: (String) -> Unit = {},
    onDenyPermission: () -> Unit = {},
    onSubmitElicitation: (JSONObject) -> Unit = {},
    onDismissElicitation: (Boolean) -> Unit = {},
    onSubmitLocalChoice: (String, String) -> Unit = { _, _ -> },
    onDismissLocalChoice: (String) -> Unit = {},
    onRefreshModels: () -> Unit = {},
    onInputTextChange: (String) -> Unit = {},
    onCancelRun: () -> Unit,
    onNewConversation: () -> Unit,
    onSelectConversation: (ConversationItem) -> Unit,
    onForkConversation: (String) -> Unit,
    onForkStandaloneConversation: (String, String) -> Unit = { _, _ -> },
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
    onPreviewPendingAttachment: (PendingAttachment) -> Unit = {},
    onOpenMessageAttachment: (MessageAttachment) -> Unit = {},
    onRegenerateMessage: (ChatMessage) -> Unit = {},
    onRemoveAttachment: (String) -> Unit,
    onClearAttachments: () -> Unit = {},
    onAddSlashPrompt: (String, String, String) -> Unit,
    onDeleteSlashPrompt: (String) -> Unit,
    onConsumePromptDraft: () -> Unit,
    onCopyToast: (String) -> Unit,
    onNavigateToServers: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val inputText = state.composerDraft
    fun setInputText(v: String) = onInputTextChange(v)
    var showModelSheet by remember { mutableStateOf(false) }
    var modelSheetTab by remember { mutableIntStateOf(0) }
    var showModeSheet by remember { mutableStateOf(false) }
    var showBranchSheet by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showSlashMenu by remember { mutableStateOf(false) }
    var showMentionMenu by remember { mutableStateOf(false) }
    var showAddSlashDialog by remember { mutableStateOf(false) }
    var shareTargetText by remember { mutableStateOf<String?>(null) }
    var actionTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var rollbackTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    // Reset scroll position to the true bottom (index 0, offset 0 in reverseLayout) when switching conversations,
    // without resetting when a brand-new draft ("") receives its newly assigned server conversationId mid-stream.
    var scrollEpoch by remember { mutableIntStateOf(0) }
    var lastBoundConvId by remember { mutableStateOf(state.activeConversationId) }
    if (state.activeConversationId != lastBoundConvId) {
        val wasNewDraft = lastBoundConvId.isBlank() &&
            state.activeConversationId.isNotBlank() &&
            state.messages.isNotEmpty()
        lastBoundConvId = state.activeConversationId
        if (!wasNewDraft) {
            scrollEpoch++
        }
    }
    val listState = remember(scrollEpoch) {
        LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0)
    }

    // Receive prompt drafts pushed from File Viewer ("问 AI") or VCD Waveform Viewer!
    LaunchedEffect(state.pendingPromptDraft) {
        val draft = state.pendingPromptDraft
        if (!draft.isNullOrBlank()) {
            setInputText(draft)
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

    val activeMentionQuery = remember(inputText, showMentionMenu) {
        val match = Regex("""(?:^|\s)@([^\s@]*)$""").find(inputText)
        when {
            match != null -> match.groupValues[1]
            showMentionMenu -> ""
            else -> null
        }
    }

    val filteredMentions = remember(activeMentionQuery, state.projectFileIndex, state.activeProject) {
        if (activeMentionQuery == null) {
            emptyList()
        } else {
            val q = activeMentionQuery.trim().lowercase()
            val builtins = mutableListOf(
                ContextMentionCandidate("@git-diff", "@git-diff", "引用当前项目未提交的 Git Diff", isSpecial = true),
                ContextMentionCandidate("@git-status", "@git-status", "引用当前改动文件清单", isSpecial = true)
            )
            val hasVcd = state.projectFileIndex.any { it.endsWith(".vcd", ignoreCase = true) }
            if (hasVcd || state.activeProject.isNotBlank()) {
                builtins.add(
                    ContextMentionCandidate(
                        "@recent-vcd",
                        "@recent-vcd",
                        if (hasVcd) "引用项目内最新 .vcd 仿真波形" else "查找项目内的 .vcd 仿真波形",
                        isSpecial = true
                    )
                )
            }
            val fileCandidates = state.projectFileIndex.map { path ->
                ContextMentionCandidate(
                    token = "@$path",
                    label = path.substringAfterLast('/'),
                    subtitle = path,
                    isSpecial = false
                )
            }
            (builtins + fileCandidates).filter { cand ->
                q.isBlank() ||
                    cand.token.lowercase().contains(q) ||
                    cand.label.lowercase().contains(q) ||
                    cand.subtitle.lowercase().contains(q)
            }.take(8)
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
    val reversedMessages = remember(displayMessages) {
        displayMessages.asReversed()
    }

    val isNearBottom by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 120
        }
    }
    var userScrolledUpWhileStreaming by remember { mutableStateOf(false) }

    // Respect manual upward scrolling during streaming so the thumb is NEVER fought back to bottom!
    LaunchedEffect(listState.isScrollInProgress, isNearBottom, state.isStreaming) {
        if (state.isStreaming && listState.isScrollInProgress && !isNearBottom) {
            userScrolledUpWhileStreaming = true
        } else if (isNearBottom) {
            userScrolledUpWhileStreaming = false
        }
    }

    LaunchedEffect(state.isStreaming) {
        if (!state.isStreaming) {
            userScrolledUpWhileStreaming = false
        }
    }

    // With reverseLayout = true + fresh LazyListState(0, 0), opening a conversation ALREADY paints at the exact bottom
    // on Frame 0 (zero flash!). Only auto-scroll when a new message is appended while already viewing this chat.
    var prevDisplayCount by remember(scrollEpoch) { mutableIntStateOf(0) }
    LaunchedEffect(scrollEpoch, displayMessages.size) {
        val prev = prevDisplayCount
        prevDisplayCount = displayMessages.size
        if (prev > 0 && displayMessages.size > prev && !userScrolledUpWhileStreaming) {
            listState.animateScrollToItem(0, 0)
        }
    }

    // Transparent canvas over global LiquidWallpaperBackground (backdrop blur is unified at root MainActivity!)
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
                        if (state.conversationTotalTokens > 0) {
                            val tok = state.conversationTotalTokens
                            val tokLabel = if (tok >= 1000) "${tok / 1000}.${(tok % 1000) / 100}k tok" else "$tok tok"
                            append(" · ")
                            append(tokLabel)
                        }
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
                    branchParentTitle = if (isBranchActive) (parentConv?.title ?: "主对话") else "",
                    onTapUsage = {
                        modelSheetTab = 1
                        showModelSheet = true
                        onEnsureUsageLoaded() // Smart cache: NO duplicate refresh!
                    }
                )
            } else {
                val showScrollToBottom by remember(listState, displayMessages.size) {
                    derivedStateOf {
                        displayMessages.isNotEmpty() && !isNearBottom
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.Bottom)
                    ) {
                        val lastDisplayIdx = displayMessages.lastIndex
                        itemsIndexed(
                            reversedMessages,
                            key = { revIdx, msg -> "${msg.id}_${lastDisplayIdx - revIdx}" }
                        ) { revIdx, msg ->
                            val showPlanActions = revIdx == 0 &&
                                !state.isStreaming &&
                                !msg.isUser &&
                                !msg.isStreaming &&
                                !msg.isError &&
                                msg.text.isNotBlank() &&
                                msg.mode == "plan"
                            ChatBubble(
                                msg = msg,
                                activeModelName = state.selectedModelDisplayName,
                                showPlanActions = showPlanActions,
                                onExecutePlan = {
                                    AppHaptics.confirm(view)
                                    onExecuteApprovedPlan()
                                },
                                onRevisePlan = {
                                    AppHaptics.tick(view)
                                    onRequestPlanRevision()
                                },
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
                                onOpenAttachment = { att ->
                                    AppHaptics.tick(view)
                                    onOpenMessageAttachment(att)
                                },
                                onOpenActions = { target ->
                                    AppHaptics.tap(view)
                                    actionTargetMessage = target
                                },
                                onRetry = { target ->
                                    AppHaptics.confirm(view)
                                    onRegenerateMessage(target)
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
                                    userScrolledUpWhileStreaming = false
                                    scope.launch {
                                        if (displayMessages.isNotEmpty()) {
                                            listState.animateScrollToItem(0, 0)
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

        // Context Budget Warning Banner (only trigger on genuinely long sessions: >=400k real context or >=50 messages / 25 full rounds)
        val shouldSuggestCompact = !state.dismissedCompactBanner &&
            !state.isStreaming &&
            (state.conversationTotalTokens >= 400_000 || displayMessages.size >= 50)
        AnimatedVisibility(
            visible = shouldSuggestCompact,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(100))
        ) {
            val tokText = if (state.conversationTotalTokens >= 1000) {
                "${state.conversationTotalTokens / 1000}k tok"
            } else {
                "${displayMessages.size} 条消息"
            }
            LiquidGlassSurface(
                shape = RoundedCornerShape(18.dp),
                alphaMultiplier = 1.02f,
                tintColor = WarningAmberSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "对话偏长（$tokText），可总结开新对话省额度",
                        fontSize = 11.5.sp,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = SolidBlueButton,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                AppHaptics.confirm(view)
                                onSummarizeAndStartFresh()
                            }
                    ) {
                        Text(
                            text = "总结新开",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "忽略提示",
                        tint = TextSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable {
                                AppHaptics.tick(view)
                                onDismissCompactBanner()
                            }
                    )
                }
            }
        }

        // @ Context Mention Autocomplete Tray right above composer (only while typing @ inline; button tap opens LiquidModalBottomSheet)
        AnimatedVisibility(
            visible = filteredMentions.isNotEmpty() && !showMentionMenu,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(100))
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(20.dp),
                alphaMultiplier = 0.92f,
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
                        Text(
                            text = "@ 引用上下文（文件 / Git / 波形）",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "关闭引用菜单",
                            tint = TextTertiary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { showMentionMenu = false }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    filteredMentions.forEach { cand ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    AppHaptics.tick(view)
                                    val replaced = Regex("""(^|\s)@[^\s@]*$""").replace(inputText) { m ->
                                        "${m.groupValues[1]}${cand.token} "
                                    }
                                    setInputText(
                                        if (replaced != inputText) {
                                            replaced
                                        } else {
                                            val sep = if (inputText.isEmpty() || inputText.endsWith(" ")) "" else " "
                                            "$inputText$sep${cand.token} "
                                        }
                                    )
                                    showMentionMenu = false
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = if (cand.isSpecial) PrimaryBlueSoft else SurfaceMuted,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (cand.isSpecial) "快捷" else "文件",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cand.isSpecial) PrimaryBlue else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cand.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = cand.subtitle,
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Queued Prompts Tray right above composer (auto-sends after current run succeeds)
        AnimatedVisibility(
            visible = state.queuedPrompts.isNotEmpty(),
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
                        Text(
                            text = if (state.isStreaming) {
                                "待发队列 (${state.queuedPrompts.size}/5) · 完成后自动续发"
                            } else {
                                "待发队列 (${state.queuedPrompts.size}/5) · 已暂停"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.isStreaming) PrimaryBlue else WarningAmber
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!state.isStreaming) {
                                Text(
                                    text = "继续发送",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            AppHaptics.confirm(view)
                                            onRunNextQueued()
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "清空",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        AppHaptics.tick(view)
                                        onClearQueuedPrompts()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    state.queuedPrompts.forEachIndexed { qIdx, qItem ->
                        val preview = buildString {
                            if (qItem.attachments.isNotEmpty()) {
                                val attLabel = if (qItem.attachments.size == 1) {
                                    qItem.attachments.first().fileName
                                } else {
                                    "${qItem.attachments.size}个附件"
                                }
                                append("[附件:$attLabel] ")
                            }
                            append(qItem.text.ifBlank { "发送附件" })
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${qIdx + 1}.",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextTertiary
                            )
                            Text(
                                text = preview,
                                fontSize = 12.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (qItem.mode == "plan") {
                                Surface(
                                    color = PrimaryBlueSoft,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "Plan",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PrimaryBlue,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (state.isStreaming) "插队" else "发送",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        AppHaptics.confirm(view)
                                        onSendQueuedNow(qItem.id)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "移除排队消息",
                                tint = TextTertiary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        AppHaptics.tick(view)
                                        onRemoveQueuedPrompt(qItem.id)
                                    }
                            )
                        }
                    }
                }
            }
        }

        // Slash Command (/) Quick Prompt Tray right above composer (only while typing / inline; button tap opens LiquidModalBottomSheet)
        AnimatedVisibility(
            visible = filteredSlashPrompts.isNotEmpty() && !showSlashMenu,
            enter = expandVertically(tween(180)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(100))
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(20.dp),
                alphaMultiplier = 0.92f,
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
                                        if (inputText.trim() == "/") setInputText("")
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
                                        setInputText(sp.prompt)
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

        // Real-time ACP Interactive Permission Approval Card (non-blocking: scroll chat above before deciding!)
        val permReq = state.pendingPermission
        AnimatedVisibility(
            visible = permReq != null,
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
        ) {
            if (permReq != null) {
                Surface(
                    color = SurfaceWhite.copy(alpha = 0.98f),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.5.dp, WarningAmber.copy(alpha = 0.72f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Surface(
                                    color = WarningAmberSoft,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "需放行确认",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WarningAmber,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = permReq.title.ifBlank { permReq.toolName },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (state.isSubmittingPermission) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = PrimaryBlue
                                )
                            }
                        }

                        val previewBlock = buildString {
                            if (permReq.command.isNotBlank()) {
                                append("$ ")
                                append(permReq.command)
                            }
                            if (permReq.targetPath.isNotBlank()) {
                                if (isNotEmpty()) append("\n")
                                append("目标路径: ")
                                append(permReq.targetPath)
                            }
                            if (isEmpty() && permReq.detail.isNotBlank()) {
                                append(permReq.detail)
                            }
                        }
                        if (previewBlock.isNotBlank()) {
                            Surface(
                                color = CodeBgLight,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("AGY Command", previewBlock))
                                        onCopyToast("已复制待审批命令")
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (previewBlock.lines().size > 4) 110.dp else 56.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = previewBlock,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        color = CodeTextLight
                                    )
                                }
                            }
                        }

                        // Action buttons matching ACP permission options
                        val opts = permReq.options
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (opts.isNotEmpty()) {
                                opts.forEach { opt ->
                                    val isAllowOnce = opt.kind.equals("allow_once", ignoreCase = true)
                                    val isAllowAlways = opt.kind.equals("allow_always", ignoreCase = true)
                                    val isReject = opt.kind.contains("reject", ignoreCase = true)
                                    val bg = when {
                                        isAllowOnce -> SolidBlueButton
                                        isAllowAlways -> PrimaryBlueSoft
                                        isReject -> ErrorRedSoft
                                        else -> SurfaceMuted
                                    }
                                    val fg = when {
                                        isAllowOnce -> Color.White
                                        isAllowAlways -> PrimaryBlue
                                        isReject -> ErrorRed
                                        else -> TextPrimary
                                    }
                                    val bd = when {
                                        isAllowOnce -> BorderStroke(1.dp, SolidBlueButton)
                                        isAllowAlways -> BorderStroke(1.dp, PrimaryBlueBorder)
                                        isReject -> BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f))
                                        else -> BorderStroke(1.dp, BorderHairline)
                                    }
                                    Surface(
                                        color = bg,
                                        shape = RoundedCornerShape(50),
                                        border = bd,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable(enabled = !state.isSubmittingPermission) {
                                                AppHaptics.confirm(view)
                                                onApprovePermissionOption(opt.optionId)
                                            }
                                    ) {
                                        Text(
                                            text = opt.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = fg,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    color = ErrorRedSoft,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable(enabled = !state.isSubmittingPermission) {
                                            AppHaptics.tick(view)
                                            onDenyPermission()
                                        }
                                ) {
                                    Text(
                                        text = "拒绝 / 取消",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ErrorRed,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Real-time ACP Interactive Question Popup (native elicitation/create OR strict [1]/[2] fallback)
        val localChoiceFallback = remember(
            displayMessages,
            state.isStreaming,
            state.pendingPermission,
            state.pendingElicitation,
            state.dismissedLocalElicitationId
        ) {
            if (state.pendingElicitation != null || state.pendingPermission != null || state.isStreaming) {
                null
            } else {
                val lastMsg = displayMessages.lastOrNull()
                if (lastMsg != null && !lastMsg.isUser && !lastMsg.isStreaming && !lastMsg.isError) {
                    extractInlineChoicePrompt(lastMsg.id, lastMsg.text)
                        ?.takeIf { it.requestId != state.dismissedLocalElicitationId }
                } else {
                    null
                }
            }
        }
        val activeElicitation = if (state.pendingPermission == null) {
            state.pendingElicitation ?: localChoiceFallback
        } else {
            null
        }
        AnimatedVisibility(
            visible = activeElicitation != null,
            enter = expandVertically(tween(190)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
        ) {
            if (activeElicitation != null) {
                InteractiveQuestionPopupCard(
                    request = activeElicitation,
                    isSubmitting = state.isSubmittingElicitation,
                    onSubmitAcp = onSubmitElicitation,
                    onDismissAcp = { onDismissElicitation(true) },
                    onSubmitLocal = { replyText -> onSubmitLocalChoice(replyText, activeElicitation.requestId) },
                    onDismissLocal = { onDismissLocalChoice(activeElicitation.requestId) }
                )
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

                // Pending Multimodal Attachments Tray (supports up to 5 simultaneous: voice + images + files, tap to preview/play BEFORE sending!)
                if (state.pendingAttachments.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (state.pendingAttachments.size > 1) {
                                    "已附带 ${state.pendingAttachments.size}/5 个附件 · 点击可预览/试听"
                                } else {
                                    "点击下方附件条可发送前预览 / 试听"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = PrimaryBlue
                            )
                            if (state.pendingAttachments.size > 1) {
                                Text(
                                    text = "全部清空",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            AppHaptics.tick(view)
                                            onClearAttachments()
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        state.pendingAttachments.forEach { att ->
                            val attIcon = when {
                                att.isAudio -> AppIcons.Mic
                                att.isImage -> AppIcons.ImagePicker
                                else -> AppIcons.FileDoc
                            }
                            val canPreviewNow = att.localCachePath.isNotBlank() || att.remotePath.isNotBlank()
                            Surface(
                                color = PrimaryBlueSoft.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, PrimaryBlueBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        AppHaptics.tick(view)
                                        onPreviewPendingAttachment(att)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        if (att.isImage && att.localCachePath.isNotBlank()) {
                                            SmallLocalImageThumb(
                                                localPath = att.localCachePath,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(7.dp))
                                            )
                                        } else if (att.isUploading && !canPreviewNow) {
                                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                                        } else {
                                            Icon(attIcon, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = att.fileName,
                                                fontSize = 12.sp,
                                                color = PrimaryBlue,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = when {
                                                    att.isUploading && canPreviewNow -> if (att.isAudio) "上传中 · 点击即可先试听" else "上传中 · 点击即可先预览"
                                                    att.isUploading -> "正在准备并上传..."
                                                    att.isAudio -> "已就绪 · 点击试听语音"
                                                    att.isImage -> "已就绪 · 点击查看大图"
                                                    else -> "已就绪 · 点击预览文件"
                                                },
                                                fontSize = 10.5.sp,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    if (canPreviewNow) {
                                        Surface(
                                            color = SolidBlueButton.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (att.isAudio) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(13.dp))
                                                    Spacer(Modifier.width(2.dp))
                                                }
                                                Text(
                                                    text = if (att.isAudio) "试听" else "预览",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = PrimaryBlue
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "移除附件",
                                        tint = TextSecondary,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                AppHaptics.tick(view)
                                                onRemoveAttachment(att.id)
                                            }
                                            .padding(3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = if (state.isStreaming) "输入后续指令，加入待发队列..." else "问问 Antigravity...",
                            color = TextTertiary,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { setInputText(it) },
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
                                    if (state.modelFamilies.isEmpty() && !state.isLoadingModels) {
                                        onRefreshModels()
                                    }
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
                                    showMentionMenu = false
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

                        // 4th: @ Context Mention Trigger (Files / @git-diff / @git-status / @recent-vcd)
                        Surface(
                            color = if (showMentionMenu || activeMentionQuery != null) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.85f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(31.dp)
                                .clip(CircleShape)
                                .clickable {
                                    AppHaptics.tick(view)
                                    showSlashMenu = false
                                    showMentionMenu = !showMentionMenu
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "@",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (showMentionMenu || activeMentionQuery != null) PrimaryBlue else TextPrimary
                                )
                            }
                        }

                        // 5th: Unified "+" Multi-Attachment Button (Image / Camera / File / Audio; supports up to 5)
                        Surface(
                            color = if (state.pendingAttachments.isNotEmpty()) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.85f),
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
                                Icon(
                                    AppIcons.Plus,
                                    contentDescription = "添加图片、文件或音频",
                                    tint = if (state.pendingAttachments.isNotEmpty()) PrimaryBlue else TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    val isUploadingAnyAttachment = state.pendingAttachments.any { it.isUploading }
                    val hasReadyAttachment = state.pendingAttachments.any {
                        it.remotePath.isNotBlank() && !it.isUploading
                    }
                    val canSend = !isUploadingAnyAttachment && (inputText.isNotBlank() || hasReadyAttachment)

                    if (state.isStreaming) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (canSend) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = SolidBlueButton,
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            AppHaptics.confirm(view)
                                            val toQueue = inputText
                                            setInputText("")
                                            showSlashMenu = false
                                            onEnqueuePrompt(toQueue)
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Text(
                                            text = "排队",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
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
                        }
                    } else {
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
                                    setInputText("")
                                    showSlashMenu = false
                                    userScrolledUpWhileStreaming = false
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
    LiquidBottomSheet(
        visible = showAttachSheet,
        onDismissRequest = { showAttachSheet = false }
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("添加附件发给 Antigravity", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("支持语音、图片、拍照与代码/PDF 文档混合附加（单条最多 5 个，单文件上限 10MB）", fontSize = 12.sp, color = TextSecondary)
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

    // Message Action Bottom Sheet (Long-press user bubble OR tap "操作" on AI reply)
    val actMsg = actionTargetMessage
    LiquidBottomSheet(
        visible = actMsg != null,
        onDismissRequest = { actionTargetMessage = null }
    ) {
        if (actMsg != null) {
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
                            setInputText(cleanPrompt)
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
                            title = "从此处分叉为新对话",
                            subtitle = "复制截至此处的对话，在当前项目下创建独立主对话（不带子分支）",
                            onClick = {
                                AppHaptics.confirm(view)
                                actionTargetMessage = null
                                onForkStandaloneConversation(actMsg.id, "")
                            }
                        )
                    }
                    if (actMsg.checkpointRef.isNotBlank()) {
                        MessageActionRow(
                            title = "回滚代码到此步之前（${actMsg.checkpointRef.take(8)}）",
                            subtitle = "恢复 Git 跟踪文件到此轮改动前，自动先留安全备份",
                            onClick = {
                                AppHaptics.tap(view)
                                rollbackTargetMessage = actMsg
                                actionTargetMessage = null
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

    // Turn-level Git Checkpoint Rollback Confirmation Dialog
    val rbMsg = rollbackTargetMessage
    if (rbMsg != null) {
        val targetProject = rbMsg.checkpointProject.ifBlank { state.activeProject }
        AlertDialog(
            onDismissRequest = { rollbackTargetMessage = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("确认回滚代码快照？", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Text(
                    text = "将把项目「$targetProject」的 Git 跟踪文件恢复到本轮执行前的状态（快照 ${rbMsg.checkpointRef.take(8)}）。\n\n回滚前服务端会自动先留一份安全快照，且不会删除未跟踪的新建文件。",
                    fontSize = 13.5.sp,
                    color = TextSecondary,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AppHaptics.confirm(view)
                        val target = rbMsg
                        rollbackTargetMessage = null
                        onRestoreCheckpoint(target)
                    }
                ) {
                    Text("确认回滚", color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { rollbackTargetMessage = null }) { Text("取消") }
            }
        )
    }

    // Share / Export AI Reply Bottom Sheet (Liquid Card PNG or Markdown .md)
    val shareTxt = shareTargetText
    LiquidBottomSheet(
        visible = shareTxt != null,
        onDismissRequest = { shareTargetText = null }
    ) {
        if (shareTxt != null) {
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
    LiquidBottomSheet(
        visible = showModelSheet,
        onDismissRequest = { showModelSheet = false }
    ) {
        Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.56f)) {
            ModelAndQuotaSheetContent(
                selectedTab = modelSheetTab,
                onSelectTab = { tab ->
                    modelSheetTab = tab
                    if (tab == 1) onEnsureUsageLoaded() // Uses cached usage if already loaded!
                },
                selectedModelId = state.selectedModel,
                families = state.modelFamilies,
                isLoadingModels = state.isLoadingModels,
                onRefreshModels = onRefreshModels,
                usage = state.usageInfo,
                isLoadingUsage = state.isLoadingUsage,
                onRefreshUsage = onForceRefreshUsage,
                onSelectModel = { id, display -> onModelChange(id, display) }
            )
        }
    }

    // Conversation Branching / Forking & Merge Bottom Sheet
    var newBranchName by remember { mutableStateOf("") }
    LiquidBottomSheet(
        visible = showBranchSheet,
        onDismissRequest = { showBranchSheet = false }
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
                Text(
                    text = "开子分支：创建干净空白的旁支对话（不复制历史，发消息时自动参考主对话上下文）。",
                    fontSize = 11.5.sp,
                    color = TextSecondary
                )

                // Create New Branch inline
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newBranchName,
                        onValueChange = { newBranchName = it },
                        placeholder = { Text("输入子分支名（如：顺便问个问题）", fontSize = 13.sp) },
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
                        Text("开子分支", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Standalone Fork: clone current conversation into a sibling main conversation under the workspace
                if (state.activeConversationId.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val title = newBranchName.trim()
                            newBranchName = ""
                            showBranchSheet = false
                            onForkStandaloneConversation("", title)
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, PrimaryBlueBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "分叉为当前项目的独立新主对话（复制正文，不带子分支）",
                            fontSize = 12.sp,
                            color = PrimaryBlue,
                            fontWeight = FontWeight.Medium
                        )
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
                        color = liquidGlassTileColor(selected = isMainCur),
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
                            color = liquidGlassTileColor(selected = active),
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
                                    val isDesktopBranch = br.source.equals("desktop", ignoreCase = true)
                                    Icon(AppIcons.GitBranch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text(br.title, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        imageVector = if (isDesktopBranch) AppIcons.Monitor else AppIcons.Smartphone,
                                        contentDescription = if (isDesktopBranch) "电脑端分支" else "手机端分支",
                                        tint = if (active) PrimaryBlue.copy(alpha = 0.82f) else TextTertiary.copy(alpha = 0.75f),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                if (active) Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
    }

    // Execution Mode Bottom Sheet
    LiquidBottomSheet(
        visible = showModeSheet,
        onDismissRequest = { showModeSheet = false }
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
                        color = liquidGlassTileColor(selected = active),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, if (active) PrimaryBlue else BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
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

    // Unified Liquid Glass "/" Slash Command Bottom Sheet
    LiquidBottomSheet(
        visible = showSlashMenu,
        onDismissRequest = { showSlashMenu = false }
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("快捷指令库", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Surface(
                        color = PrimaryBlueSoft.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                showSlashMenu = false
                                showAddSlashDialog = true
                            }
                    ) {
                        Text(
                            text = "+ 自定义",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryBlue,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }
                }
                state.slashPrompts.forEach { sp ->
                    Surface(
                        color = liquidGlassTileColor(selected = false),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                AppHaptics.tick(view)
                                setInputText(sp.prompt)
                                showSlashMenu = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = sp.command,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryBlue
                                    )
                                    Text(
                                        text = sp.label,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (sp.prompt.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = sp.prompt,
                                        fontSize = 11.5.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!sp.isBuiltIn) {
                                IconButton(
                                    onClick = { onDeleteSlashPrompt(sp.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "删除指令", tint = TextTertiary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
    }

    // Unified Liquid Glass "@" Context Mention Bottom Sheet
    LiquidBottomSheet(
        visible = showMentionMenu,
        onDismissRequest = { showMentionMenu = false }
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("@ 引用上下文", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("选择项目文件、Git Diff 或仿真波形附加到提示词", fontSize = 12.sp, color = TextSecondary)
                filteredMentions.forEach { cand ->
                    Surface(
                        color = liquidGlassTileColor(selected = false),
                        shape = RoundedCornerShape(15.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(15.dp))
                            .clickable {
                                AppHaptics.tick(view)
                                val sep = if (inputText.isEmpty() || inputText.endsWith(" ")) "" else " "
                                setInputText("$inputText$sep${cand.token} ")
                                showMentionMenu = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = if (cand.isSpecial) PrimaryBlueSoft.copy(alpha = 0.85f) else SurfaceMuted.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (cand.isSpecial) "快捷" else "文件",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cand.isSpecial) PrimaryBlue else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cand.label,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = cand.subtitle,
                                    fontSize = 11.5.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
    }
}

@Composable
private fun InteractiveQuestionPopupCard(
    request: PendingElicitationRequest,
    isSubmitting: Boolean,
    onSubmitAcp: (JSONObject) -> Unit,
    onDismissAcp: () -> Unit,
    onSubmitLocal: (String) -> Unit,
    onDismissLocal: () -> Unit
) {
    val view = LocalView.current
    val fields = request.fields
    var currentIdx by remember(request.requestId) { mutableIntStateOf(0) }

    // Per-field answer states keyed by field.key
    val singleAnswers = remember(request.requestId) {
        mutableStateMapOf<String, String>().apply {
            fields.forEach { f ->
                if (f.defaultValue.isNotBlank() && f.kind in setOf("single_select", "text", "number", "integer")) {
                    put(f.key, f.defaultValue)
                }
            }
        }
    }
    val customModeKeys = remember(request.requestId) { mutableStateMapOf<String, Boolean>() }
    val customTexts = remember(request.requestId) { mutableStateMapOf<String, String>() }
    val multiAnswers = remember(request.requestId) {
        mutableStateMapOf<String, List<String>>().apply {
            fields.forEach { f ->
                if (f.kind == "multi_select" && f.defaultMulti.isNotEmpty()) {
                    put(f.key, f.defaultMulti)
                }
            }
        }
    }
    val boolAnswers = remember(request.requestId) {
        mutableStateMapOf<String, Boolean>().apply {
            fields.forEach { f ->
                if (f.kind == "boolean" && f.defaultBool != null) {
                    put(f.key, f.defaultBool)
                }
            }
        }
    }

    fun isFieldAnswered(f: ElicitationField): Boolean = when (f.kind) {
        "single_select" -> {
            if (customModeKeys[f.key] == true) !customTexts[f.key].isNullOrBlank()
            else !singleAnswers[f.key].isNullOrBlank()
        }
        "multi_select" -> {
            val base = !multiAnswers[f.key].isNullOrEmpty()
            val extra = customModeKeys[f.key] == true && !customTexts[f.key].isNullOrBlank()
            base || extra
        }
        "boolean" -> boolAnswers.containsKey(f.key)
        else -> !singleAnswers[f.key].isNullOrBlank()
    }

    val answeredCount = fields.count { isFieldAnswered(it) }
    val allRequiredAnswered = if (fields.isEmpty()) {
        true
    } else {
        fields.all { !it.required || isFieldAnswered(it) } && answeredCount > 0
    }
    val safeIdx = currentIdx.coerceIn(0, (fields.size - 1).coerceAtLeast(0))
    val activeField = fields.getOrNull(safeIdx)

    fun submitAll() {
        if (request.isLocalFallback) {
            val lines = fields.mapIndexedNotNull { idx, f ->
                val ans = when (f.kind) {
                    "single_select" -> {
                        if (customModeKeys[f.key] == true) {
                            customTexts[f.key]?.trim().orEmpty()
                        } else {
                            val chosenVal = singleAnswers[f.key].orEmpty()
                            val optIdx = f.options.indexOfFirst { it.value == chosenVal }
                            if (optIdx >= 0) "[${optIdx + 1}] ${f.options[optIdx].label}" else chosenVal
                        }
                    }
                    "multi_select" -> {
                        val list = multiAnswers[f.key].orEmpty().toMutableList()
                        if (customModeKeys[f.key] == true) {
                            customTexts[f.key]?.trim()?.takeIf { it.isNotBlank() }?.let { list.add(it) }
                        }
                        list.joinToString("；")
                    }
                    "boolean" -> if (boolAnswers[f.key] == true) "是" else "否"
                    else -> singleAnswers[f.key]?.trim().orEmpty()
                }
                if (ans.isBlank()) null
                else if (fields.size == 1) ans
                else "${idx + 1}. $ans"
            }
            val reply = if (lines.size == 1) "我选：${lines[0]}" else "我的选择如下：\n${lines.joinToString("\n")}"
            onSubmitLocal(reply)
            return
        }

        val content = JSONObject()
        fields.forEach { f ->
            when (f.kind) {
                "single_select" -> {
                    val v = if (customModeKeys[f.key] == true) customTexts[f.key]?.trim().orEmpty() else singleAnswers[f.key].orEmpty()
                    if (v.isNotBlank()) content.put(f.key, v)
                }
                "multi_select" -> {
                    val list = multiAnswers[f.key].orEmpty().toMutableList()
                    if (customModeKeys[f.key] == true) {
                        customTexts[f.key]?.trim()?.takeIf { it.isNotBlank() }?.let { list.add(it) }
                    }
                    if (list.isNotEmpty()) {
                        val arr = JSONArray()
                        list.forEach { arr.put(it) }
                        content.put(f.key, arr)
                    }
                }
                "boolean" -> {
                    boolAnswers[f.key]?.let { content.put(f.key, it) }
                }
                "integer" -> {
                    singleAnswers[f.key]?.trim()?.toLongOrNull()?.let { content.put(f.key, it) }
                }
                "number" -> {
                    singleAnswers[f.key]?.trim()?.toDoubleOrNull()?.let { content.put(f.key, it) }
                }
                else -> {
                    singleAnswers[f.key]?.trim()?.takeIf { it.isNotBlank() }?.let { content.put(f.key, it) }
                }
            }
        }
        onSubmitAcp(content)
    }

    Surface(
        color = SurfaceWhite.copy(alpha = 0.98f),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.4.dp, PrimaryBlue.copy(alpha = 0.45f)),
        shadowElevation = 7.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar: badge + title/message + close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = PrimaryBlueSoft,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (request.isLocalFallback) "快速点选" else "待你确认",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlue,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val headerText = request.message.takeIf {
                        it.isNotBlank() && it != activeField?.title
                    } ?: if (fields.size > 1) "请依次确认 ${fields.size} 个问题" else "请选择方案"
                    Text(
                        text = headerText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = PrimaryBlue
                    )
                } else {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "关闭",
                        tint = TextTertiary,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable {
                                AppHaptics.tick(view)
                                if (request.isLocalFallback) onDismissLocal() else onDismissAcp()
                            }
                    )
                }
            }

            // Multi-question step selector pills (e.g. 问题 1 ✓ | 问题 2)
            if (fields.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    fields.forEachIndexed { idx, f ->
                        val active = idx == safeIdx
                        val done = isFieldAnswered(f)
                        Surface(
                            color = when {
                                active -> PrimaryBlue
                                done -> SuccessGreenSoft
                                else -> SurfaceMuted
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    AppHaptics.tick(view)
                                    currentIdx = idx
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "问题 ${idx + 1}",
                                    fontSize = 11.5.sp,
                                    fontWeight = if (active || done) FontWeight.SemiBold else FontWeight.Medium,
                                    color = when {
                                        active -> Color.White
                                        done -> SuccessGreen
                                        else -> TextSecondary
                                    }
                                )
                                if (done) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = if (active) Color.White else SuccessGreen,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Active question body (scrollable so chat above always stays visible!)
            if (activeField != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = activeField.title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        lineHeight = 19.sp
                    )
                    if (activeField.description.isNotBlank() && activeField.description != activeField.title) {
                        Text(
                            text = activeField.description,
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            lineHeight = 16.sp
                        )
                    }

                    when (activeField.kind) {
                        "single_select" -> {
                            val isCustom = customModeKeys[activeField.key] == true
                            val selectedVal = singleAnswers[activeField.key]
                            activeField.options.forEachIndexed { optIdx, opt ->
                                val selected = !isCustom && selectedVal == opt.value
                                Surface(
                                    color = if (selected) PrimaryBlueSoft else BgLight.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        width = if (selected) 1.3.dp else 1.dp,
                                        color = if (selected) PrimaryBlue else BorderHairline
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            AppHaptics.tick(view)
                                            customModeKeys[activeField.key] = false
                                            singleAnswers[activeField.key] = opt.value
                                            // Auto-advance to next unanswered question in multi-question mode!
                                            if (fields.size > 1) {
                                                val nextUnanswered = fields.indices.firstOrNull { i ->
                                                    i > safeIdx && !isFieldAnswered(fields[i])
                                                }
                                                if (nextUnanswered != null) {
                                                    currentIdx = nextUnanswered
                                                }
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            color = if (selected) PrimaryBlue else SurfaceMuted,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .padding(top = 1.dp)
                                                .size(20.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (selected) {
                                                    Icon(
                                                        Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                } else {
                                                    Text(
                                                        text = "${optIdx + 1}",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = TextSecondary
                                                    )
                                                }
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = opt.label,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = TextPrimary,
                                                    lineHeight = 17.5.sp,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (opt.recommended) {
                                                    Surface(
                                                        color = SuccessGreenSoft,
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = "推荐",
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = SuccessGreen,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            if (opt.description.isNotBlank()) {
                                                Text(
                                                    text = opt.description,
                                                    fontSize = 11.sp,
                                                    color = TextSecondary,
                                                    lineHeight = 15.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (activeField.allowCustom) {
                                Surface(
                                    color = if (isCustom) PrimaryBlueSoft else BgLight.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        width = if (isCustom) 1.3.dp else 1.dp,
                                        color = if (isCustom) PrimaryBlue else BorderHairline
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            AppHaptics.tick(view)
                                            customModeKeys[activeField.key] = true
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
                                        Text(
                                            text = "其他 / 自定义回答",
                                            fontSize = 12.sp,
                                            fontWeight = if (isCustom) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isCustom) PrimaryBlue else TextSecondary
                                        )
                                        if (isCustom) {
                                            Spacer(Modifier.height(5.dp))
                                            BasicTextField(
                                                value = customTexts[activeField.key].orEmpty(),
                                                onValueChange = { customTexts[activeField.key] = it },
                                                textStyle = TextStyle(fontSize = 13.sp, color = TextPrimary),
                                                cursorBrush = SolidColor(PrimaryBlue),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(SurfaceWhite)
                                                    .border(1.dp, PrimaryBlueBorder, RoundedCornerShape(10.dp))
                                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                                decorationBox = { inner ->
                                                    if (customTexts[activeField.key].isNullOrEmpty()) {
                                                        Text("输入你的具体要求...", fontSize = 12.5.sp, color = TextTertiary)
                                                    }
                                                    inner()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        "multi_select" -> {
                            val chosen = multiAnswers[activeField.key].orEmpty()
                            Text("支持多选（已选 ${chosen.size} 项）", fontSize = 11.sp, color = PrimaryBlue)
                            activeField.options.forEach { opt ->
                                val checked = opt.value in chosen
                                Surface(
                                    color = if (checked) PrimaryBlueSoft else BgLight.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, if (checked) PrimaryBlue else BorderHairline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            AppHaptics.tick(view)
                                            multiAnswers[activeField.key] = if (checked) chosen - opt.value else chosen + opt.value
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            color = if (checked) PrimaryBlue else SurfaceWhite,
                                            shape = RoundedCornerShape(5.dp),
                                            border = BorderStroke(1.2.dp, if (checked) PrimaryBlue else TextTertiary),
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            if (checked) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                                }
                                            }
                                        }
                                        Text(
                                            text = opt.label,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        "boolean" -> {
                            val curBool = boolAnswers[activeField.key]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(true to "是", false to "否").forEach { (bVal, bLabel) ->
                                    val sel = curBool == bVal
                                    Surface(
                                        color = if (sel) PrimaryBlue else BgLight,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, if (sel) PrimaryBlue else BorderHairline),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable(enabled = !isSubmitting) {
                                                AppHaptics.tick(view)
                                                boolAnswers[activeField.key] = bVal
                                            }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = bLabel,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (sel) Color.White else TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            BasicTextField(
                                value = singleAnswers[activeField.key].orEmpty(),
                                onValueChange = { singleAnswers[activeField.key] = it },
                                textStyle = TextStyle(fontSize = 13.sp, color = TextPrimary),
                                cursorBrush = SolidColor(PrimaryBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(BgLight)
                                    .border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 11.dp, vertical = 10.dp),
                                decorationBox = { inner ->
                                    if (singleAnswers[activeField.key].isNullOrEmpty()) {
                                        Text("请输入内容...", fontSize = 12.5.sp, color = TextTertiary)
                                    }
                                    inner()
                                }
                            )
                        }
                    }
                }
            }

            // Bottom action bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = SurfaceMuted,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !isSubmitting) {
                            AppHaptics.tick(view)
                            if (request.isLocalFallback) onDismissLocal() else onDismissAcp()
                        }
                ) {
                    Text(
                        text = if (request.isLocalFallback) "忽略弹窗" else "跳过 / 取消",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                    )
                }

                val canSubmit = !isSubmitting && allRequiredAnswered
                val submitLabel = when {
                    isSubmitting -> "提交中..."
                    fields.size > 1 -> "确认提交 ($answeredCount/${fields.size})"
                    request.isLocalFallback -> "确认发送"
                    else -> "确认提交"
                }
                Surface(
                    color = if (canSubmit) SolidBlueButton else SurfaceMuted,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = canSubmit) {
                            AppHaptics.confirm(view)
                            submitAll()
                        }
                ) {
                    Text(
                        text = submitLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (canSubmit) Color.White else TextTertiary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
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
    branchParentTitle: String = "",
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
            text = if (branchParentTitle.isNotBlank()) "子分支对话已就绪" else "有什么可以帮你？",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        if (branchParentTitle.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "已关联主对话「$branchParentTitle」的上下文，直接提问即可",
                fontSize = 12.5.sp,
                color = TextSecondary
            )
        }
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
    isLoadingModels: Boolean = false,
    onRefreshModels: () -> Unit = {},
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
            color = SurfaceMuted.copy(alpha = 0.52f),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(3.dp)) {
                listOf("选择模型", "Plan 额度用量").forEachIndexed { idx, label ->
                    val active = selectedTab == idx
                    Surface(
                        color = if (active) SurfaceWhite.copy(alpha = 0.88f) else Color.Transparent,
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
                    color = liquidGlassTileColor(selected = isDefault),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, if (isDefault) PrimaryBlue else BorderHairline.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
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

                if (families.isEmpty()) {
                    Surface(
                        color = SurfaceWhite.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isLoadingModels) { onRefreshModels() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isLoadingModels) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                                Text("正在同步节点可用模型列表...", fontSize = 13.sp, color = TextSecondary)
                            } else {
                                Text("暂未获取到模型列表，点击立即重新同步", fontSize = 13.sp, color = PrimaryBlue, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                families.forEach { family ->
                    val activeVariant = family.variants.firstOrNull { it.id == selectedModelId }
                    val isFamilySelected = activeVariant != null

                    Surface(
                        color = liquidGlassTileColor(selected = isFamilySelected),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, if (isFamilySelected) PrimaryBlue else BorderHairline.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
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
        color = liquidGlassTileColor(selected = false),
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

private val LEGACY_ATTACH_LINE_REGEX = Regex("^\\[已附带(?:语音附件|图片|文件):\\s*([^\\]]+)\\]$")

private fun resolveUserMessageAttachmentsAndText(msg: ChatMessage): Pair<List<MessageAttachment>, String> {
    if (msg.attachments.isNotEmpty()) {
        val cleanText = msg.text.lines()
            .filterNot { LEGACY_ATTACH_LINE_REGEX.matches(it.trim()) }
            .joinToString("\n")
            .trim()
        return msg.attachments to cleanText
    }
    val lines = msg.text.lines()
    val parsed = mutableListOf<MessageAttachment>()
    val rest = mutableListOf<String>()
    for (line in lines) {
        val m = LEGACY_ATTACH_LINE_REGEX.matchEntire(line.trim())
        if (m != null) {
            val name = m.groupValues[1].trim()
            if (name.isNotBlank()) {
                parsed.add(MessageAttachment(fileName = name, remotePath = name))
            }
        } else {
            rest.add(line)
        }
    }
    return parsed to rest.joinToString("\n").trim()
}

@Composable
private fun SmallLocalImageThumb(
    localPath: String,
    modifier: Modifier = Modifier
) {
    var thumb by remember(localPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(localPath) {
        thumb = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(localPath)
                if (!f.isFile) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (bounds.outWidth / sample > 160 || bounds.outHeight / sample > 160) {
                    sample *= 2
                }
                BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
    val bmp = thumb
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(PrimaryBlueSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(AppIcons.ImagePicker, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(16.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubble(
    msg: ChatMessage,
    activeModelName: String,
    showPlanActions: Boolean = false,
    onExecutePlan: () -> Unit = {},
    onRevisePlan: () -> Unit = {},
    onCopy: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    onRunShellCode: (String) -> Unit,
    onOpenFilePath: (String) -> Unit,
    onOpenAttachment: (MessageAttachment) -> Unit = {},
    onOpenActions: (ChatMessage) -> Unit,
    onRetry: (ChatMessage) -> Unit = {},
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
            onOpenFilePath = onOpenFilePath,
            onRunShellCode = onRunShellCode,
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    if (msg.isUser) {
        // Gemini App Style: right-aligned soft airy frosted pill (Long-press for Edit/Resend/Copy; tap attachment chips to preview/play!)
        val (userAttachments, displayUserText) = remember(msg.id, msg.text, msg.attachments) {
            resolveUserMessageAttachmentsAndText(msg)
        }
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
                Column(
                    modifier = Modifier.padding(
                        horizontal = if (userAttachments.isNotEmpty()) 12.dp else 16.dp,
                        vertical = if (userAttachments.isNotEmpty()) 10.dp else 12.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (userAttachments.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            userAttachments.forEach { att ->
                                val isAudio = att.isAudio
                                val isImage = att.isImage
                                Surface(
                                    color = SurfaceWhite.copy(alpha = 0.82f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, PrimaryBlueBorder.copy(alpha = 0.75f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onOpenAttachment(att) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isImage && att.localPath.isNotBlank()) {
                                            SmallLocalImageThumb(
                                                localPath = att.localPath,
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        } else if (isAudio) {
                                            Surface(
                                                color = SolidBlueButton,
                                                shape = CircleShape,
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.PlayArrow,
                                                        contentDescription = "播放语音",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            Surface(
                                                color = PrimaryBlueSoft,
                                                shape = RoundedCornerShape(9.dp),
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        if (isImage) AppIcons.ImagePicker else AppIcons.FileDoc,
                                                        contentDescription = null,
                                                        tint = PrimaryBlue,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.width(9.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = att.fileName.ifBlank {
                                                    att.remotePath.replace('\\', '/').substringAfterLast('/')
                                                },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = when {
                                                    isAudio -> "语音附件 · 点击播放"
                                                    isImage -> "图片附件 · 点击查看大图"
                                                    else -> "文件附件 · 点击打开"
                                                },
                                                fontSize = 10.5.sp,
                                                color = PrimaryBlue
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (displayUserText.isNotBlank()) {
                        Text(
                            text = displayUserText,
                            fontSize = (15f * fontScale).sp,
                            lineHeight = (22f * fontScale).sp,
                            color = TextPrimary,
                            modifier = if (userAttachments.isNotEmpty()) {
                                Modifier.padding(horizontal = 4.dp)
                            } else {
                                Modifier
                            }
                        )
                    }
                }
            }
        }
    } else {
        // Gemini App Style: 100% FULL-WIDTH frameless editorial layout (zero narrow bubble box!)
        Column(modifier = Modifier.fillMaxWidth()) {
            if (visibleTools.isNotEmpty()) {
                ToolStepsAccordion(
                    tools = visibleTools,
                    isStreaming = msg.isStreaming && msg.text.isBlank(),
                    onOpenFilePath = onOpenFilePath,
                    onRunShellCode = onRunShellCode,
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
                        if (msg.isStreaming) {
                            MarkdownContent(
                                markdown = msg.text,
                                baseTextSizeSp = 15.0f,
                                onCopyCode = onCopyCode,
                                onRunShellCode = onRunShellCode,
                                onOpenFilePath = onOpenFilePath,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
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
                            text = when {
                                msg.meta.contains("续传") -> "● ${msg.meta}"
                                msg.planSoftGuard -> "● 规划模式（软约束）输出中..."
                                msg.mode == "plan" -> "● 规划模式输出中..."
                                else -> "● 输出中..."
                            },
                            color = PrimaryBlue,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    } else if (msg.text.isNotBlank()) {
                        if (showPlanActions) {
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                color = PrimaryBlueSoft.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, PrimaryBlueBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (msg.planSoftGuard) {
                                            "规划完成（当前节点为软约束规划模式）"
                                        } else {
                                            "规划完成，是否切换到 Auto 模式开始执行？"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextSecondary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            color = SolidBlueButton,
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable { onExecutePlan() }
                                        ) {
                                            Text(
                                                text = "按此方案执行",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                            )
                                        }
                                        Surface(
                                            color = SurfaceWhite.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(50),
                                            border = BorderStroke(1.dp, BorderHairline),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable { onRevisePlan() }
                                        ) {
                                            Text(
                                                text = "调整方案",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = TextPrimary,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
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
                                if (msg.isError) {
                                    Text(
                                        text = "重试",
                                        color = PrimaryBlue,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(PrimaryBlueSoft)
                                            .clickable { onRetry(msg) }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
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
    onOpenFilePath: (String) -> Unit = {},
    onRunShellCode: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val summaryText = remember(tools, isStreaming) { buildDesktopStepsSummary(tools, isStreaming) }
    val hasError = remember(tools) { tools.any { it.error.isNotBlank() } }
    val totalAdded = remember(tools) { tools.sumOf { it.addedLines } }
    val totalRemoved = remember(tools) { tools.sumOf { it.removedLines } }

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
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (totalAdded > 0 || totalRemoved > 0) {
                        Spacer(Modifier.width(6.dp))
                        if (totalAdded > 0) {
                            Text(
                                text = "+$totalAdded",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SuccessGreen,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (totalRemoved > 0) {
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "-$totalRemoved",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ErrorRed,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (expanded) "收起 ▴" else "展开 ›",
                    fontSize = 11.5.sp,
                    color = TextTertiary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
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
                        DesktopCompactToolRow(
                            trace = trace,
                            onOpenFilePath = onOpenFilePath,
                            onRunShellCode = onRunShellCode
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopCompactToolRow(
    trace: ToolTrace,
    onOpenFilePath: (String) -> Unit = {},
    onRunShellCode: (String) -> Unit = {}
) {
    var showDetail by remember { mutableStateOf(false) }
    val (verb, category) = remember(trace.toolName) { localizedToolAction(trace.toolName) }
    val target = remember(trace.summary) { cleanToolBasename(trace.summary) }
    val hasDiff = trace.diffPreview.isNotBlank()
    val hasDetail = hasDiff || trace.output.isNotBlank() || trace.error.isNotBlank() || trace.commandLine.isNotBlank()
    val hasErr = trace.error.isNotBlank() || (trace.exitCode != null && trace.exitCode != 0)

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
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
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
            if (trace.addedLines > 0 || trace.removedLines > 0) {
                Spacer(Modifier.width(6.dp))
                if (trace.addedLines > 0) {
                    Text(
                        text = "+${trace.addedLines}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SuccessGreen,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (trace.removedLines > 0) {
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "-${trace.removedLines}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ErrorRed,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (trace.exitCode != null && category == "cmd") {
                Spacer(Modifier.width(6.dp))
                Surface(
                    color = if (trace.exitCode == 0) SuccessGreenSoft else ErrorRedSoft,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "exit ${trace.exitCode}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (trace.exitCode == 0) SuccessGreen else ErrorRed,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CodeBgLight.copy(alpha = 0.90f))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Quick jump / re-run action row inside expanded tool detail
                val openTarget = trace.targetPath.ifBlank { if (category == "edit" || category == "read") target else "" }
                if (openTarget.isNotBlank() || trace.commandLine.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (openTarget.isNotBlank() && (category == "edit" || category == "read")) {
                            Text(
                                text = "打开文件 ↗",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onOpenFilePath(openTarget) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (trace.commandLine.isNotBlank() && category == "cmd") {
                            Text(
                                text = "▶ 终端复跑",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onRunShellCode(trace.commandLine) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (hasDiff) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        trace.diffPreview.lines().forEach { line ->
                            val (bg, fg) = when {
                                line.startsWith("+") && !line.startsWith("+++") ->
                                    SuccessGreenSoft.copy(alpha = 0.72f) to SuccessGreen
                                line.startsWith("-") && !line.startsWith("---") ->
                                    ErrorRedSoft.copy(alpha = 0.72f) to ErrorRed
                                line.startsWith("@@") ->
                                    PrimaryBlueSoft.copy(alpha = 0.6f) to PrimaryBlue
                                else -> Color.Transparent to TextSecondary
                            }
                            Text(
                                text = line,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 15.sp,
                                color = fg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bg)
                                    .padding(horizontal = 4.dp)
                            )
                        }
                    }
                }

                val bodyText = trace.error.ifBlank { trace.output }
                if (bodyText.isNotBlank() && (!hasDiff || trace.error.isNotBlank())) {
                    Text(
                        text = bodyText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        color = if (hasErr) ErrorRed else TextSecondary
                    )
                }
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
