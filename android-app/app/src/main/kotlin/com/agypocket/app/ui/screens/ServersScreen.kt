package com.agypocket.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.agypocket.app.BuildConfig
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agypocket.app.model.ServerInfo
import com.agypocket.app.model.ServerProfile
import com.agypocket.app.ui.AppUiState
import com.agypocket.app.ui.theme.AppIcons
import com.agypocket.app.ui.theme.BorderHairline
import com.agypocket.app.ui.theme.ErrorRed
import com.agypocket.app.ui.theme.LiquidGlassSurface
import com.agypocket.app.ui.theme.PrimaryBlue
import com.agypocket.app.ui.theme.PrimaryBlueSoft
import com.agypocket.app.ui.theme.SolidBlueButton
import com.agypocket.app.ui.theme.SuccessGreen
import com.agypocket.app.ui.theme.SuccessGreenSoft
import com.agypocket.app.ui.theme.SurfaceMuted
import com.agypocket.app.ui.theme.SurfaceWhite
import com.agypocket.app.ui.theme.TextPrimary
import com.agypocket.app.ui.theme.TextSecondary
import com.agypocket.app.ui.theme.WarningAmber
import com.agypocket.app.ui.theme.WarningAmberSoft

@Composable
fun ServersScreen(
    state: AppUiState,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onRefreshUsage: () -> Unit,
    onSelectServer: (String) -> Unit,
    onSaveServer: (ServerProfile) -> Unit,
    onTogglePinServer: (String) -> Unit = {},
    onDeleteServer: (String) -> Unit,
    onProbeLocalTermux: () -> Unit = {},
    onCopyToast: (String) -> Unit = {},
    onProbeTlsFingerprint: (String, (Result<String>) -> Unit) -> Unit = { _, cb -> cb(Result.failure(Exception("未配置"))) }
) {
    val context = LocalContext.current
    var editingProfile by remember { mutableStateOf<ServerProfile?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var pendingDeleteServer by remember { mutableStateOf<ServerProfile?>(null) }
    var termuxPanelExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (BuildConfig.ENABLE_LOCAL_TERMUX) {
            onProbeLocalTermux()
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
        // Scrollable Airy Header (moves smoothly with list instead of staying pinned and blocking content)
        item(key = "servers_header") {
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
                    Text("节点与服务器", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("自由添加、固定置顶与管理你的 Antigravity 网关节点", fontSize = 11.5.sp, color = TextSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = SurfaceWhite.copy(alpha = 0.85f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable {
                                isCreatingNew = true
                                editingProfile = ServerProfile(name = "", baseUrl = "https://", token = "")
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Plus, contentDescription = "添加服务器", tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                        }
                    }
                    Surface(
                        color = SurfaceWhite.copy(alpha = 0.85f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { onRefresh() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Refresh, contentDescription = "刷新", tint = TextSecondary, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }

        if (state.isCheckingServer) {
            item(key = "servers_loading") {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = PrimaryBlue
                )
            }
        }

        // ===== 1. Server Nodes List First (Immediate switching & management without scrolling past banners) =====
        item(key = "servers_list_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "服务器节点（${state.servers.size}）",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    )
                    Surface(
                        color = PrimaryBlueSoft,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                isCreatingNew = true
                                editingProfile = ServerProfile(name = "", baseUrl = "https://", token = "")
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(AppIcons.Plus, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(13.dp))
                            Text("添加节点", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryBlue)
                        }
                    }
                }
            }

            if (state.servers.isEmpty()) {
                item {
                    LiquidGlassSurface(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(AppIcons.ServerNode, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(34.dp))
                            Text("还没有添加任何节点", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(
                                text = "在你的 Linux 云主机、NAS 或本机运行 server.py 后，点击下方按钮添加地址与 Token 即可连接。",
                                fontSize = 12.5.sp,
                                color = TextSecondary
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    isCreatingNew = true
                                    editingProfile = ServerProfile(name = "", baseUrl = "https://", token = "")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                                shape = RoundedCornerShape(50)
                            ) {
                                Icon(AppIcons.Plus, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("添加第一个服务器节点", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            items(state.servers, key = { it.id }) { profile ->
                val selected = profile.id == state.activeServerId
                LiquidGlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    alphaMultiplier = if (selected) 1.06f else 0.94f,
                    tintColor = if (selected) PrimaryBlueSoft else Color.Unspecified,
                    accentBorder = selected,
                    shadowElevation = if (selected) 3.dp else 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectServer(profile.id) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (selected) PrimaryBlue.copy(alpha = 0.14f) else SurfaceMuted.copy(alpha = 0.75f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        AppIcons.ServerNode,
                                        contentDescription = null,
                                        tint = if (selected) PrimaryBlue else TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(profile.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                    if (profile.isPinned) {
                                        Surface(color = PrimaryBlueSoft, shape = RoundedCornerShape(50)) {
                                            Text(
                                                "固定",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PrimaryBlue,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (selected) {
                                        Surface(color = SuccessGreenSoft, shape = RoundedCornerShape(50)) {
                                            Text(
                                                "使用中",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = SuccessGreen,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val isHttps = profile.baseUrl.startsWith("https://", ignoreCase = true)
                                    Surface(
                                        color = if (isHttps) SuccessGreenSoft else WarningAmberSoft,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(
                                            text = if (isHttps) {
                                                if (profile.tlsFingerprint.isNotBlank()) "TLS 锁定" else "HTTPS"
                                            } else {
                                                "HTTP"
                                            },
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isHttps) SuccessGreen else WarningAmber,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = profile.baseUrl,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = PrimaryBlue
                                    )
                                }
                                if (profile.note.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(profile.note, fontSize = 11.sp, color = TextSecondary)
                                }
                            }
                        }

                        // Explicit Per-Node Action Row: 固定置顶 / 编辑 / 删除 (supports deleting ANY node!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (profile.isPinned) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onTogglePinServer(profile.id) }
                            ) {
                                Text(
                                    text = if (profile.isPinned) "取消固定" else "固定节点",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (profile.isPinned) PrimaryBlue else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                )
                            }
                            Surface(
                                color = SurfaceMuted.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        isCreatingNew = false
                                        editingProfile = profile
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(12.dp))
                                    Text("编辑", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(
                                color = ErrorRed.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { pendingDeleteServer = profile }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(12.dp))
                                    Text("删除", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = ErrorRed)
                                }
                            }
                        }
                    }
                }
            }

            // ===== 2. Active Node Health & Plan Quota =====
            val activeSrv = state.activeServer
            if (activeSrv != null) {
                item(key = "active_server_health") {
                    ServerHealthDashboard(info = state.serverInfo, serverName = activeSrv.name)
                }

                item(key = "active_server_quota") {
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(24.dp),
                        alphaMultiplier = 0.94f,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        UsageQuotaPanel(
                            usage = state.usageInfo,
                            isLoading = state.isLoadingUsage,
                            onRefresh = onRefreshUsage,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // ===== 3. Collapsible On-Device Termux Toolkit (tucked cleanly at bottom, collapsed by default) =====
            if (BuildConfig.ENABLE_LOCAL_TERMUX) {
                item(key = "termux_toolkit_card") {
                    val remoteServerBase = state.servers
                        .firstOrNull { !it.baseUrl.contains("127.0.0.1") && !it.baseUrl.contains("localhost") }
                        ?.baseUrl
                        ?.trimEnd('/')
                    val termuxCmd = if (!remoteServerBase.isNullOrBlank()) {
                        "curl -fsSLk $remoteServerBase/deploy/termux.sh -o deploy-termux.sh && bash deploy-termux.sh"
                    } else {
                        "curl -fsSL https://raw.githubusercontent.com/Quanlucky/AGYPocket/main/server/deploy-termux.sh -o deploy-termux.sh && bash deploy-termux.sh"
                    }
                    val hasLocalNode = state.servers.any { it.baseUrl.contains("127.0.0.1") || it.baseUrl.contains("localhost") }
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(24.dp),
                        alphaMultiplier = 0.96f,
                        accentBorder = termuxPanelExpanded && state.localTermuxOnline,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { termuxPanelExpanded = !termuxPanelExpanded }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("本机 Termux 算力节点工具", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text(
                                        if (hasLocalNode) "本机 127.0.0.1:8765 状态检测、启动与部署脚本" else "在手机本地跑 Linux 与大内存编译，点此展开配置",
                                        fontSize = 11.5.sp,
                                        color = TextSecondary
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        color = if (state.localTermuxOnline) SuccessGreenSoft else SurfaceMuted,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onProbeLocalTermux() }
                                    ) {
                                        Text(
                                            text = if (state.localTermuxOnline) "运行中" else "检测",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (state.localTermuxOnline) SuccessGreen else TextSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp)
                                        )
                                    }
                                    Text(
                                        text = if (termuxPanelExpanded) "收起 ▴" else "展开 ▾",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PrimaryBlue
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = termuxPanelExpanded,
                                enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                                exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
                            ) {
                                Column(
                                    modifier = Modifier.padding(top = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            color = PrimaryBlueSoft,
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(50))
                                                .clickable {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(ClipData.newPlainText("Termux Deploy", termuxCmd))
                                                    onCopyToast("已复制一键部署/更新命令，去 Termux 粘贴回车即可自动更新并重启")
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                                Text("复制部署/更新命令", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryBlue)
                                            }
                                        }
                                        Surface(
                                            color = SurfaceMuted.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(50))
                                                .clickable {
                                                    val launch = context.packageManager.getLaunchIntentForPackage("com.termux")
                                                    if (launch != null) {
                                                        context.startActivity(launch)
                                                    } else {
                                                        onCopyToast("未检测到 Termux，建议从 F-Droid 或 GitHub 安装最新版 Termux")
                                                    }
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                                Text("打开 Termux", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                            }
                                        }
                                    }

                                    if (!hasLocalNode) {
                                        Button(
                                            onClick = {
                                                isCreatingNew = true
                                                editingProfile = ServerProfile(
                                                    name = "本机 Termux 算力节点",
                                                    baseUrl = "http://127.0.0.1:8765",
                                                    token = "",
                                                    note = "本机 0 延迟大内存 Linux 节点 (agy-pocket-start)",
                                                    isPinned = true
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(AppIcons.Plus, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("一键填入本机 127.0.0.1:8765 节点", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    val delSrv = pendingDeleteServer
    if (delSrv != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteServer = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("删除服务器节点", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "确定要移除节点「${delSrv.name}」吗？（不会影响远程服务器本身的数据，随时可以重新添加）",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteServer(delSrv.id)
                        pendingDeleteServer = null
                    }
                ) { Text("确认删除", color = ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteServer = null }) { Text("取消") }
            }
        )
    }

    val currentEdit = editingProfile
    if (currentEdit != null) {
        var name by remember(currentEdit.id) { mutableStateOf(currentEdit.name) }
        var url by remember(currentEdit.id) { mutableStateOf(currentEdit.baseUrl) }
        var token by remember(currentEdit.id) { mutableStateOf(currentEdit.token) }
        var note by remember(currentEdit.id) { mutableStateOf(currentEdit.note) }
        var tlsFp by remember(currentEdit.id) { mutableStateOf(currentEdit.tlsFingerprint) }
        var probingTls by remember(currentEdit.id) { mutableStateOf(false) }
        var tlsProbeMsg by remember(currentEdit.id) { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { editingProfile = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text(if (isCreatingNew) "添加服务器节点" else "编辑服务器配置", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("节点名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("网关地址 (支持 https://)") },
                        placeholder = { Text("https://your-server-ip:8765") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("访问密钥 (Token)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tlsFp,
                        onValueChange = { tlsFp = it },
                        label = { Text("TLS 证书指纹 SHA-256（自签 HTTPS 必填）") },
                        placeholder = { Text("留空则使用系统信任的 CA 证书") },
                        singleLine = false,
                        maxLines = 2,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (url.trim().startsWith("https://", ignoreCase = true)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                color = PrimaryBlueSoft,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, PrimaryBlue.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = !probingTls) {
                                        probingTls = true
                                        tlsProbeMsg = "正在握手提取服务器证书指纹..."
                                        onProbeTlsFingerprint(url.trim()) { res ->
                                            probingTls = false
                                            res.onSuccess { fp ->
                                                tlsFp = fp
                                                tlsProbeMsg = "已锁定指纹：${fp.take(20)}..."
                                            }.onFailure { err ->
                                                tlsProbeMsg = "提取失败：${err.message}"
                                            }
                                        }
                                    }
                            ) {
                                Text(
                                    text = if (probingTls) "提取中..." else "一键提取并锁定证书指纹",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryBlue,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            if (tlsFp.isNotBlank()) {
                                Text(
                                    text = "清除",
                                    fontSize = 11.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier
                                        .clickable { tlsFp = ""; tlsProbeMsg = null }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    tlsProbeMsg?.takeIf { it.isNotBlank() }?.let { probeText ->
                        Text(
                            text = probeText,
                            fontSize = 11.sp,
                            color = if (probeText.startsWith("提取失败")) ErrorRed else SuccessGreen
                        )
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && url.isNotBlank(),
                    onClick = {
                        onSaveServer(
                            currentEdit.copy(
                                name = name.trim(),
                                baseUrl = url.trim().trimEnd('/'),
                                token = token.trim(),
                                note = note.trim(),
                                tlsFingerprint = tlsFp.trim()
                            )
                        )
                        editingProfile = null
                    }
                ) { Text("保存并测试") }
            },
            dismissButton = {
                TextButton(onClick = { editingProfile = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ServerHealthDashboard(info: ServerInfo, serverName: String) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(24.dp),
        alphaMultiplier = 1.02f,
        accentBorder = info.online,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (info.online) SuccessGreen else ErrorRed)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (info.online) "$serverName · 运行中" else "$serverName · 未连接",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextPrimary
                )
            }

            if (!info.online) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = info.error ?: "请确认网关已启动、端口已放行，并已填入正确密钥。",
                    fontSize = 12.sp,
                    color = ErrorRed
                )
            } else {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${info.hostname} · ${info.os} (${info.arch})",
                    fontSize = 12.sp,
                    color = TextSecondary
                )

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge("agy CLI", info.agyInstalled)
                    StatusBadge("已登录", info.agyLoggedIn)
                    StatusBadge("Git", info.gitInstalled)
                    StatusBadge("iverilog", info.iverilogInstalled)
                }

                if (info.ramUsedMb != null && info.ramTotalMb != null && info.ramTotalMb > 0) {
                    Spacer(Modifier.height(14.dp))
                    ResourceBar("物理内存 (RAM)", info.ramUsedMb, info.ramTotalMb, "MB")
                }
                if (info.swapUsedMb != null && info.swapTotalMb != null && info.swapTotalMb > 0) {
                    Spacer(Modifier.height(10.dp))
                    ResourceBar("虚拟内存 (Swap)", info.swapUsedMb, info.swapTotalMb, "MB")
                }
                if (info.diskFreeGb != null && info.diskTotalGb != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "硬盘可用：${info.diskFreeGb} GB / ${info.diskTotalGb} GB",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(label: String, ok: Boolean) {
    Surface(
        color = if (ok) SuccessGreenSoft else WarningAmberSoft,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = "${if (ok) "✓" else "!"} $label",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (ok) SuccessGreen else WarningAmber,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ResourceBar(title: String, used: Double, total: Double, unit: String) {
    val ratio = (used / total).toFloat().coerceIn(0f, 1f)
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 12.sp, color = TextSecondary)
            Text("${used.toInt()} / ${total.toInt()} $unit (${(ratio * 100).toInt()}%)", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(5.dp))
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(50)),
            color = when {
                ratio > 0.85f -> ErrorRed
                ratio > 0.65f -> WarningAmber
                else -> PrimaryBlue
            },
            trackColor = SurfaceMuted.copy(alpha = 0.8f)
        )
    }
}
