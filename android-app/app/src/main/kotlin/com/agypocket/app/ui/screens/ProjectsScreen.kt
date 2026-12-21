package com.agypocket.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agypocket.app.model.ProjectItem
import com.agypocket.app.ui.AppUiState
import com.agypocket.app.ui.components.MarkdownContent
import com.agypocket.app.ui.components.SyntaxHighlightedCodeViewer
import com.agypocket.app.ui.components.VcdWaveformViewerDialog
import com.agypocket.app.ui.theme.AppHaptics
import com.agypocket.app.ui.theme.AppIcons
import com.agypocket.app.ui.theme.BgLight
import com.agypocket.app.ui.theme.BorderHairline
import com.agypocket.app.ui.theme.CodeBgLight
import com.agypocket.app.ui.theme.CodeTextLight
import com.agypocket.app.ui.theme.DiffAddBg
import com.agypocket.app.ui.theme.DiffAddText
import com.agypocket.app.ui.theme.DiffDelBg
import com.agypocket.app.ui.theme.DiffDelText
import com.agypocket.app.ui.theme.ErrorRed
import com.agypocket.app.ui.theme.ErrorRedSoft
import com.agypocket.app.ui.theme.LiquidGlassSurface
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

@Composable
fun ProjectsScreen(
    state: AppUiState,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectProject: (String) -> Unit,
    onCreateProject: (String, Boolean) -> Unit,
    onCloneProject: (String, String) -> Unit,
    onGitPull: () -> Unit,
    onOpenPushDialog: () -> Unit = {},
    onClosePushDialog: () -> Unit = {},
    onGitPush: (String, List<String>?) -> Unit,
    onOpenDiff: () -> Unit,
    onCloseDiff: () -> Unit,
    onLoadFiles: (String) -> Unit,
    onNavigateDirUp: () -> Unit,
    onOpenFile: (String) -> Unit,
    onSaveFile: (String, String) -> Unit = { _, _ -> },
    onCloseFile: () -> Unit,
    onOpenVcd: (String) -> Unit,
    onCloseVcd: () -> Unit,
    onAskAiPrompt: (String) -> Unit,
    onRunShell: (String) -> Unit,
    onRunStreamingShell: (String) -> Unit,
    onStopStreamingShell: () -> Unit,
    onClearTerminal: () -> Unit,
    onCloseExecOutput: () -> Unit,
    onLoadBranches: () -> Unit,
    onCreateBranch: (String) -> Unit,
    onCheckoutBranch: (String) -> Unit,
    onDeleteBranch: (String) -> Unit,
    onBlockedPushNotice: () -> Unit,
    onOpenChat: () -> Unit,
    initialOpenTerminal: Boolean = false,
    onConsumeInitialTerminal: () -> Unit = {}
) {
    val view = LocalView.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var showCloneDialog by remember { mutableStateOf(false) }
    var showFilesDialog by remember { mutableStateOf(false) }
    var showExecDialog by remember { mutableStateOf(false) }
    var showBranchesDialog by remember { mutableStateOf(false) }

    LaunchedEffect(initialOpenTerminal) {
        if (initialOpenTerminal) {
            showExecDialog = true
            onConsumeInitialTerminal()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Scrollable Airy Header (consistent with Settings & Servers screens, never blocks content)
        item(key = "projects_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = SurfaceWhite.copy(alpha = 0.85f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onNavigateBack() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回对话",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("项目与 Git", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text(
                        text = state.serverInfo.workspaceRoot.ifBlank { "当前服务器工作区" },
                        fontSize = 11.5.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = PrimaryBlueSoft,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, PrimaryBlueBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { showCloneDialog = true }
                    ) {
                        Text(
                            text = "克隆",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryBlue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        color = SurfaceWhite.copy(alpha = 0.85f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { showCreateDialog = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Plus, contentDescription = "新建项目", tint = PrimaryBlue, modifier = Modifier.size(17.dp))
                        }
                    }
                    Surface(
                        color = SurfaceWhite.copy(alpha = 0.85f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { onRefresh() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Refresh, contentDescription = "刷新", tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (state.isBusyProjectOp || state.isLoadingProjects) {
            item(key = "projects_loading") {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = PrimaryBlue
                )
            }
        }

        // Active Project Actions Card (Liquid Glass)
        if (state.activeProject.isNotBlank()) {
            item(key = "active_project_card") {
                LiquidGlassSurface(
                    shape = RoundedCornerShape(24.dp),
                    alphaMultiplier = 1.04f,
                    accentBorder = true,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    AppIcons.FolderOpen,
                                    contentDescription = null,
                                    tint = PrimaryBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = state.activeProject,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val branch = state.gitStatus?.branch?.takeIf { it.isNotBlank() } ?: "普通目录（未初始化 Git）"
                            Surface(
                                color = if (state.gitStatus?.isGit == true) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.8f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .clickable {
                                        onLoadBranches()
                                        showBranchesDialog = true
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (state.gitStatus?.isGit == true) {
                                        Icon(
                                            AppIcons.GitBranch,
                                            contentDescription = null,
                                            tint = PrimaryBlue,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                    }
                                    Text(
                                        text = if (state.gitStatus?.isGit == true) "$branch ▾" else branch,
                                        fontSize = 11.5.sp,
                                        color = if (state.gitStatus?.isGit == true) PrimaryBlue else TextSecondary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onOpenChat,
                            colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text("开始对话", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onGitPull,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BorderHairline),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) { Text("Pull", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium) }

                        val pushLocked = state.blockPhoneGitPush || (state.serverInfo.online && !state.serverInfo.allowGitPush)
                        Button(
                            onClick = {
                                if (state.blockPhoneGitPush) {
                                    onBlockedPushNotice()
                                } else {
                                    onOpenPushDialog()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (pushLocked) SurfaceMuted else SuccessGreen
                            ),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            if (pushLocked) {
                                Icon(
                                    AppIcons.ShieldLock,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = when {
                                    state.isLoadingPushChanges -> "读取中"
                                    state.serverInfo.online && !state.serverInfo.allowGitPush && !state.blockPhoneGitPush -> "Push(锁)"
                                    else -> "Push"
                                },
                                fontSize = 12.sp,
                                color = if (pushLocked) TextSecondary else SurfaceWhite,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenDiff,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BorderHairline),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) { Text("Diff", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium) }
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onLoadBranches()
                                showBranchesDialog = true
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, PrimaryBlueBorder),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(AppIcons.GitBranch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("分支", fontSize = 12.sp, color = PrimaryBlue, fontWeight = FontWeight.Medium)
                        }

                        OutlinedButton(
                            onClick = {
                                onLoadFiles("")
                                showFilesDialog = true
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BorderHairline),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(AppIcons.Folder, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("文件", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                        }

                        OutlinedButton(
                            onClick = { showExecDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BorderHairline),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Icon(AppIcons.Terminal, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("命令", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            }
        }

        if (!state.projectsError.isNullOrBlank()) {
            item(key = "projects_error") {
                Text(
                    text = state.projectsError,
                    color = ErrorRed,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }

        if (state.projects.isEmpty() && !state.isLoadingProjects) {
            item(key = "projects_empty") {
                LiquidGlassSurface(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(AppIcons.Folder, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("当前工作区还没有项目", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "可以点右上角「克隆」拉取 GitHub 项目，点「+」新建目录，或直接去「对话」页自由聊天。",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        } else {
            items(state.projects, key = { it.name }) { proj ->
                ProjectRowCard(
                    project = proj,
                    isSelected = proj.name == state.activeProject,
                    onClick = { onSelectProject(proj.name) }
                )
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("新建项目目录", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("文件夹名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("会自动初始化 Git 仓库和 PROGRESS.md 文档。", fontSize = 12.sp, color = TextSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onCreateProject(name, true)
                        showCreateDialog = false
                    }
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("取消") }
            }
        )
    }

    if (showCloneDialog) {
        var url by remember { mutableStateOf("") }
        var folder by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCloneDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("从 GitHub 克隆仓库", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Git 仓库地址") },
                        placeholder = { Text("https://github.com/user/repo.git") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        label = { Text("目录名（可选）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = url.isNotBlank(),
                    onClick = {
                        onCloneProject(url, folder)
                        showCloneDialog = false
                    }
                ) { Text("开始克隆") }
            },
            dismissButton = {
                TextButton(onClick = { showCloneDialog = false }) { Text("取消") }
            }
        )
    }

    val pushPreview = state.pendingPushChanges
    if (pushPreview != null) {
        var commitMsg by remember(pushPreview) { mutableStateOf("update via AGY Pocket") }
        var selectedPaths by remember(pushPreview) {
            mutableStateOf(
                pushPreview.files.filter { it.selectedDefault }.map { it.path }.toSet()
            )
        }
        val canConfirmPush = pushPreview.allowGitPush && (pushPreview.files.isEmpty() || selectedPaths.isNotEmpty())
        AlertDialog(
            onDismissRequest = onClosePushDialog,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = if (pushPreview.branch.isNotBlank()) "提交并推送 (${pushPreview.branch})" else "提交并推送到远端",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!pushPreview.allowGitPush) {
                        Surface(
                            color = ErrorRedSoft,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "服务端已开启 Git Push 安全锁。如需允许手机端推送，请在服务端 config.json 设置 \"allow_git_push\": true（或启动参数加 --allow-git-push）后重启网关。",
                                fontSize = 12.sp,
                                color = ErrorRed,
                                lineHeight = 17.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = commitMsg,
                        onValueChange = { commitMsg = it },
                        label = { Text("Commit 说明") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (pushPreview.files.isEmpty()) {
                        Text(
                            text = "工作区无新改动文件；确认后会尝试直接推送本地已提交的 Commit。",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "待提交文件 (${selectedPaths.size}/${pushPreview.files.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "默认勾选",
                                    fontSize = 11.5.sp,
                                    color = PrimaryBlue,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clickable {
                                        selectedPaths = pushPreview.files.filter { !it.ignoredSyncFile }.map { it.path }.toSet()
                                    }
                                )
                                Text(
                                    text = "全不选",
                                    fontSize = 11.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.clickable { selectedPaths = emptySet() }
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            pushPreview.files.forEach { file ->
                                val checked = file.path in selectedPaths
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            selectedPaths = if (checked) selectedPaths - file.path else selectedPaths + file.path
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isOn ->
                                            selectedPaths = if (isOn) selectedPaths + file.path else selectedPaths - file.path
                                        },
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Surface(
                                        color = if (file.ignoredSyncFile) ErrorRedSoft else PrimaryBlueSoft,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = file.status,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (file.ignoredSyncFile) ErrorRed else PrimaryBlue,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.path,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            color = if (file.ignoredSyncFile) TextTertiary else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (file.ignoredSyncFile) {
                                            Text(
                                                text = "同步/临时文件（默认排除）",
                                                fontSize = 10.sp,
                                                color = WarningAmber
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canConfirmPush,
                    onClick = {
                        val filesArg = if (pushPreview.files.isEmpty()) null else selectedPaths.toList()
                        onGitPush(commitMsg, filesArg)
                    }
                ) { Text(if (pushPreview.allowGitPush) "确认推送" else "已锁定") }
            },
            dismissButton = {
                TextButton(onClick = onClosePushDialog) { Text("取消") }
            }
        )
    }

    // Computer-like Hierarchical Folder Explorer Dialog
    if (showFilesDialog) {
        val currentDir = state.currentBrowseDir
        val segments = remember(currentDir) {
            if (currentDir.isBlank()) emptyList() else currentDir.split('/').filter { it.isNotBlank() }
        }
        AlertDialog(
            onDismissRequest = {
                if (currentDir.isNotBlank()) {
                    onNavigateDirUp()
                } else {
                    showFilesDialog = false
                }
            },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.FolderOpen, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = state.activeProject,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = TextPrimary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    // Clickable Breadcrumb Trail (根目录 › dir1 › dir2)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (currentDir.isBlank()) PrimaryBlueSoft else SurfaceMuted,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.clickable { onLoadFiles("") }
                        ) {
                            Text(
                                text = "根目录",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (currentDir.isBlank()) PrimaryBlue else TextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                        segments.forEachIndexed { idx, seg ->
                            Text(" › ", fontSize = 11.sp, color = TextTertiary)
                            val targetPath = segments.take(idx + 1).joinToString("/")
                            val isLast = idx == segments.lastIndex
                            Surface(
                                color = if (isLast) PrimaryBlueSoft else SurfaceMuted,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.clickable { onLoadFiles(targetPath) }
                            ) {
                                Text(
                                    text = seg,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isLast) PrimaryBlue else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            },
            text = {
                Column(modifier = Modifier.height(370.dp).fillMaxWidth()) {
                    if (currentDir.isNotBlank()) {
                        Surface(
                            color = BgLight,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clickable { onNavigateDirUp() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(AppIcons.ArrowUp, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("返回上一级目录", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = PrimaryBlue)
                            }
                        }
                    }

                    if (state.isLoadingFiles) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                                Spacer(Modifier.width(8.dp))
                                Text("正在打开目录...", fontSize = 13.sp, color = TextSecondary)
                            }
                        }
                    } else {
                        AnimatedContent(
                            targetState = currentDir to state.projectFiles,
                            transitionSpec = {
                                (slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(180))) togetherWith
                                    fadeOut(tween(120))
                            },
                            label = "folder_transition"
                        ) { (_, entries) ->
                            if (entries.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("该文件夹是空的", fontSize = 13.sp, color = TextTertiary)
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    items(entries, key = { "${it.isDir}:${it.path}" }) { entry ->
                                        val isVcdFile = !entry.isDir && entry.name.lowercase().endsWith(".vcd")
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    AppHaptics.tick(view)
                                                    when {
                                                        entry.isDir -> onLoadFiles(entry.path)
                                                        isVcdFile -> {
                                                            showFilesDialog = false
                                                            onOpenVcd(entry.path)
                                                        }
                                                        else -> onOpenFile(entry.path)
                                                    }
                                                }
                                                .padding(vertical = 9.dp, horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = if (entry.isDir) AppIcons.Folder else AppIcons.FileDoc,
                                                    contentDescription = null,
                                                    tint = when {
                                                        isVcdFile -> PrimaryBlue
                                                        entry.isDir -> TextPrimary
                                                        else -> TextSecondary
                                                    },
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(9.dp))
                                                Text(
                                                    text = entry.name,
                                                    fontFamily = if (entry.isDir) FontFamily.Default else FontFamily.Monospace,
                                                    fontWeight = if (entry.isDir || isVcdFile) FontWeight.SemiBold else FontWeight.Normal,
                                                    fontSize = 13.sp,
                                                    color = when {
                                                        isVcdFile -> PrimaryBlue
                                                        entry.isDir -> TextPrimary
                                                        else -> CodeTextLight
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            if (entry.isDir) {
                                                Text(
                                                    text = if (entry.itemCount > 0) "${entry.itemCount} 项  ›" else "›",
                                                    fontSize = 11.5.sp,
                                                    color = PrimaryBlue
                                                )
                                            } else if (isVcdFile) {
                                                Surface(color = PrimaryBlueSoft, shape = RoundedCornerShape(50)) {
                                                    Text(
                                                        "波形",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = PrimaryBlue,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            } else {
                                                val sz = when {
                                                    entry.size < 1024L -> "${entry.size}B"
                                                    entry.size < 1024L * 1024L -> "${entry.size / 1024L}KB"
                                                    else -> String.format(java.util.Locale.US, "%.1fMB", entry.size / (1024.0 * 1024.0))
                                                }
                                                Text(sz, fontSize = 11.sp, color = TextTertiary)
                                            }
                                        }
                                        HorizontalDivider(color = BorderHairline.copy(alpha = 0.6f))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFilesDialog = false }) { Text("关闭") }
            }
        )
    }

    // Live Interactive Streaming Terminal Dialog (SSE real-time stdout/stderr + Ctrl+C stop)
    if (showExecDialog) {
        var cmd by remember { mutableStateOf(state.terminalCommand.ifBlank { "git status" }) }
        val termListState = rememberLazyListState()
        LaunchedEffect(state.terminalLines.size) {
            if (state.terminalLines.isNotEmpty()) {
                termListState.scrollToItem(state.terminalLines.lastIndex)
            }
        }
        AlertDialog(
            onDismissRequest = { showExecDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.Terminal, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("实时终端 · ${state.activeProject}", fontWeight = FontWeight.Bold, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (state.terminalRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("git status", "make sim", "iverilog -V", "free -m", "ls -la").forEach { preset ->
                            Surface(
                                color = SurfaceMuted,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        AppHaptics.tick(view)
                                        cmd = preset
                                        if (!state.terminalRunning) onRunStreamingShell(preset)
                                    }
                            ) {
                                Text(
                                    preset,
                                    fontSize = 11.sp,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = cmd,
                            onValueChange = { cmd = it },
                            placeholder = { Text("输入命令实时运行", fontSize = 12.5.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        if (state.terminalRunning) {
                            Button(
                                onClick = {
                                    AppHaptics.reject(view)
                                    onStopStreamingShell()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                            ) { Text("Ctrl+C", fontSize = 11.5.sp, color = Color.White) }
                        } else {
                            Button(
                                enabled = cmd.isNotBlank(),
                                onClick = {
                                    AppHaptics.confirm(view)
                                    onRunStreamingShell(cmd)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                            ) { Text("运行", fontSize = 12.sp, color = Color.White) }
                        }
                    }

                    // Live Dark Monospace Console Stream
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(270.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0F172A))
                            .padding(10.dp)
                    ) {
                        if (state.terminalLines.isEmpty()) {
                            Text(
                                text = "点上方快捷命令或输入指令，实时查看编译/仿真日志...",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                color = Color(0xFF64748B)
                            )
                        } else {
                            SelectionContainer {
                                LazyColumn(
                                    state = termListState,
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    items(state.terminalLines.size) { idx ->
                                        val line = state.terminalLines[idx]
                                        val lineColor = when {
                                            line.startsWith("$ ") -> Color(0xFF38BDF8)
                                            line.contains("error", ignoreCase = true) || line.startsWith("[错误]") || line.startsWith("^C") -> Color(0xFFF87171)
                                            line.startsWith("— 退出码: 0") -> Color(0xFF34D399)
                                            else -> Color(0xFFE2E8F0)
                                        }
                                        Text(
                                            text = line.ifEmpty { " " },
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp,
                                            color = lineColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExecDialog = false }) { Text("收起") }
            },
            dismissButton = {
                if (state.terminalLines.isNotEmpty() && !state.terminalRunning) {
                    TextButton(onClick = onClearTerminal) { Text("清屏", color = TextSecondary) }
                }
            }
        )
    }

    // Branch Manager Dialog
    if (showBranchesDialog) {
        var newBranchName by remember { mutableStateOf("") }
        val bInfo = state.gitBranches
        AlertDialog(
            onDismissRequest = { showBranchesDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.GitBranch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Git 分支：${state.activeProject}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("在当前工作区开新分支", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newBranchName,
                            onValueChange = { newBranchName = it },
                            placeholder = { Text("例如 mobile-wip", fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = newBranchName.isNotBlank(),
                            onClick = {
                                val target = newBranchName.trim()
                                newBranchName = ""
                                onCreateBranch(target)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text("创建", fontSize = 12.sp, color = Color.White)
                        }
                    }

                    HorizontalDivider(color = BorderHairline)

                    if (bInfo == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                            Spacer(Modifier.width(8.dp))
                            Text("正在读取分支列表...", fontSize = 12.sp, color = TextSecondary)
                        }
                    } else if (!bInfo.isGit) {
                        Text("当前目录还不是 Git 仓库，请先初始化或克隆仓库。", fontSize = 12.sp, color = WarningAmber)
                    } else {
                        Text("本地分支（点击切换）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        if (bInfo.local.isEmpty()) {
                            Text("暂无本地提交分支（首次 commit 后会自动生成 main/master）。", fontSize = 12.sp, color = TextTertiary)
                        } else {
                            bInfo.local.forEach { branch ->
                                val isCur = branch == bInfo.current
                                Surface(
                                    color = if (isCur) PrimaryBlueSoft else BgLight,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, if (isCur) PrimaryBlue else BorderHairline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isCur) { onCheckoutBranch(branch) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(
                                                AppIcons.GitBranch,
                                                contentDescription = null,
                                                tint = if (isCur) PrimaryBlue else TextSecondary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(7.dp))
                                            Text(
                                                text = branch,
                                                fontSize = 13.sp,
                                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isCur) PrimaryBlue else TextPrimary
                                            )
                                            if (isCur) {
                                                Spacer(Modifier.width(6.dp))
                                                Surface(color = SuccessGreenSoft, shape = RoundedCornerShape(50)) {
                                                    Text(
                                                        "当前",
                                                        fontSize = 10.sp,
                                                        color = SuccessGreen,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (!isCur) {
                                            IconButton(
                                                onClick = { onDeleteBranch(branch) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "删除分支",
                                                    tint = TextTertiary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (bInfo.remote.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("远端分支（点击检出到本地）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                            bInfo.remote.forEach { rBranch ->
                                Surface(
                                    color = BgLight,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, BorderHairline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onCheckoutBranch(rBranch) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(AppIcons.GitBranch, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = rBranch,
                                            fontSize = 12.5.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBranchesDialog = false }) { Text("关闭") }
            }
        )
    }

    if (state.viewingDiffText != null) {
        AlertDialog(
            onDismissRequest = onCloseDiff,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Git 代码改动 (Diff)", fontWeight = FontWeight.Bold) },
            text = {
                Box(
                    modifier = Modifier
                        .height(380.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CodeBgLight)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp)
                ) {
                    SelectionContainer {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            state.viewingDiffText.lines().forEach { line ->
                                val isFileHeader = line.startsWith("diff --git") || line.startsWith("===")
                                val (bg, fg) = when {
                                    isFileHeader -> PrimaryBlueSoft to PrimaryBlue
                                    line.startsWith("+") && !line.startsWith("+++") -> DiffAddBg to DiffAddText
                                    line.startsWith("-") && !line.startsWith("---") -> DiffDelBg to DiffDelText
                                    line.startsWith("@@") -> SurfaceMuted to PrimaryBlue
                                    else -> CodeBgLight to CodeTextLight
                                }
                                Text(
                                    text = line.ifEmpty { " " },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = if (isFileHeader || line.startsWith("@@")) FontWeight.SemiBold else FontWeight.Normal,
                                    color = fg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(bg)
                                        .padding(horizontal = 6.dp, vertical = if (isFileHeader) 3.dp else 0.5.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseDiff) { Text("关闭") }
            }
        )
    }

    if (state.execOutputText != null) {
        AlertDialog(
            onDismissRequest = onCloseExecOutput,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("执行结果", fontWeight = FontWeight.Bold) },
            text = {
                Box(
                    modifier = Modifier
                        .height(320.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CodeBgLight)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = state.execOutputText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = CodeTextLight
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseExecOutput) { Text("知道了") }
            }
        )
    }
}

@Composable
fun ProjectFileAndVcdOverlays(
    state: AppUiState,
    onSaveFile: (String, String) -> Unit,
    onCloseFile: () -> Unit,
    onCloseVcd: () -> Unit,
    onAskAiPrompt: (String) -> Unit
) {
    val view = LocalView.current
    if (state.viewingFilePath != null && state.viewingFileContent != null) {
        val isMarkdownFile = remember(state.viewingFilePath) {
            val lower = state.viewingFilePath.lowercase()
            lower.endsWith(".md") || lower.endsWith(".markdown")
        }
        var renderMdPreview by remember(state.viewingFilePath) { mutableStateOf(isMarkdownFile) }
        var isEditingFile by remember(state.viewingFilePath, state.viewingFileEditable) { mutableStateOf(false) }
        var editDraft by remember(state.viewingFilePath, state.viewingFileContent) { mutableStateOf(state.viewingFileContent) }

        AlertDialog(
            onDismissRequest = onCloseFile,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.viewingFilePath,
                        fontSize = 13.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isMarkdownFile && !isEditingFile) {
                            Surface(
                                color = PrimaryBlueSoft,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { renderMdPreview = !renderMdPreview }
                            ) {
                                Text(
                                    text = if (renderMdPreview) "源码" else "渲染",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryBlue,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (state.viewingFileEditable) {
                            Surface(
                                color = if (isEditingFile) SuccessGreenSoft else SurfaceMuted,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        AppHaptics.tick(view)
                                        if (isEditingFile) {
                                            isEditingFile = false
                                            editDraft = state.viewingFileContent
                                        } else {
                                            editDraft = state.viewingFileContent
                                            isEditingFile = true
                                        }
                                    }
                            ) {
                                Text(
                                    text = if (isEditingFile) "只读" else "编辑",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isEditingFile) SuccessGreen else TextPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            Surface(
                                color = SurfaceMuted,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "只读预览",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextTertiary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            },
            text = {
                when {
                    isEditingFile && state.viewingFileEditable -> {
                        Box(
                            modifier = Modifier
                                .height(410.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CodeBgLight)
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp)
                        ) {
                            BasicTextField(
                                value = editDraft,
                                onValueChange = { editDraft = it },
                                textStyle = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = CodeTextLight
                                ),
                                cursorBrush = SolidColor(PrimaryBlue),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    renderMdPreview -> {
                        Box(
                            modifier = Modifier
                                .height(410.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(BgLight)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            SelectionContainer {
                                MarkdownContent(
                                    markdown = state.viewingFileContent,
                                    baseTextSizeSp = 13.5f
                                )
                            }
                        }
                    }
                    else -> {
                        SyntaxHighlightedCodeViewer(
                            filePath = state.viewingFilePath,
                            content = state.viewingFileContent,
                            modifier = Modifier
                                .height(410.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                }
            },
            confirmButton = {
                if (isEditingFile && state.viewingFileEditable) {
                    TextButton(
                        enabled = !state.isSavingFile,
                        onClick = {
                            AppHaptics.confirm(view)
                            onSaveFile(state.viewingFilePath, editDraft)
                            isEditingFile = false
                        }
                    ) { Text(if (state.isSavingFile) "保存中..." else "保存到云端", color = SuccessGreen, fontWeight = FontWeight.Bold) }
                } else {
                    TextButton(onClick = onCloseFile) { Text("关闭") }
                }
            },
            dismissButton = {
                if (isEditingFile && state.viewingFileEditable) {
                    TextButton(onClick = {
                        isEditingFile = false
                        editDraft = state.viewingFileContent
                    }) { Text("取消编辑", color = TextSecondary) }
                } else {
                    TextButton(
                        onClick = {
                            AppHaptics.confirm(view)
                            val fp = state.viewingFilePath
                            val targetProj = when {
                                state.viewingFileProject.isNotBlank() -> state.viewingFileProject
                                state.viewingFileEditable && state.activeProject.isNotBlank() -> state.activeProject
                                else -> ""
                            }
                            onCloseFile()
                            val askPrompt = if (targetProj.isNotBlank()) {
                                "请帮我分析项目 `$targetProj` 中的文件 `$fp`，梳理核心逻辑并检查潜在问题："
                            } else {
                                "请帮我分析文件 `$fp`，梳理核心逻辑并检查潜在问题："
                            }
                            onAskAiPrompt(askPrompt)
                        }
                    ) { Text("问 AI 此文件", color = PrimaryBlue, fontWeight = FontWeight.SemiBold) }
                }
            }
        )
    }

    if (state.isLoadingVcd) {
        AlertDialog(
            onDismissRequest = onCloseVcd,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(22.dp),
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = PrimaryBlue)
                    Spacer(Modifier.width(12.dp))
                    Text("正在服务器极速解析 VCD 波形...", fontSize = 13.5.sp, color = TextPrimary)
                }
            },
            confirmButton = {}
        )
    }

    val vcdData = state.viewingVcd
    if (vcdData != null && vcdData.ok) {
        VcdWaveformViewerDialog(
            data = vcdData,
            onDismiss = onCloseVcd,
            onAskAiWithSnapshot = { snapshotPrompt ->
                onCloseVcd()
                onAskAiPrompt(snapshotPrompt)
            }
        )
    }
}

@Composable
private fun ProjectRowCard(
    project: ProjectItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(20.dp),
        alphaMultiplier = if (isSelected) 1.06f else 0.94f,
        tintColor = if (isSelected) PrimaryBlueSoft else SurfaceWhite,
        accentBorder = isSelected,
        shadowElevation = if (isSelected) 2.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(15.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isSelected) AppIcons.FolderOpen else AppIcons.Folder,
                        contentDescription = null,
                        tint = if (isSelected) PrimaryBlue else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = project.name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (project.isGit) {
                    Surface(color = SurfaceMuted.copy(alpha = 0.8f), shape = RoundedCornerShape(50)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(AppIcons.GitBranch, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(11.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = project.branch.ifBlank { "git" },
                                fontSize = 11.sp,
                                color = PrimaryBlue,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (project.dirtyCount > 0) {
                    Text("● ${project.dirtyCount} 处改动", fontSize = 11.sp, color = WarningAmber, fontWeight = FontWeight.Medium)
                } else if (project.isGit) {
                    Text("✓ 已同步", fontSize = 11.sp, color = SuccessGreen)
                }
                if (project.hdlFileCount > 0) {
                    Text("HDL: ${project.hdlFileCount}", fontSize = 11.sp, color = TextSecondary)
                }
                if (project.hasProgressMd) {
                    Text("PROGRESS.md", fontSize = 11.sp, color = TextSecondary)
                }
            }
        }
    }
}
