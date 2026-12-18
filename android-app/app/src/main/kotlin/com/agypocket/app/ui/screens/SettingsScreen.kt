package com.agypocket.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agypocket.app.BuildConfig
import com.agypocket.app.R
import com.agypocket.app.ui.AppUiState
import com.agypocket.app.ui.theme.AppIcons
import com.agypocket.app.ui.theme.BgLight
import com.agypocket.app.ui.theme.BorderHairline
import com.agypocket.app.ui.theme.FontManager
import com.agypocket.app.ui.theme.FontPickerDialog
import com.agypocket.app.ui.theme.LiquidGlassSurface
import com.agypocket.app.ui.theme.LiquidPresets
import com.agypocket.app.ui.theme.LiquidThemeConfig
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

@Composable
fun SettingsScreen(
    state: AppUiState,
    customFontsVersion: Int,
    onNavigateBack: () -> Unit,
    onRefreshAll: () -> Unit,
    onUpdateTheme: ((LiquidThemeConfig) -> LiquidThemeConfig) -> Unit,
    onImportCustomFont: () -> Unit,
    onDeleteCustomFont: (String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onStartAddAccount: () -> Unit,
    onStartReplaceAccount: () -> Unit,
    onSubmitLoginCode: (String) -> Unit,
    onDismissLoginChallenge: () -> Unit,
    onDeleteAccount: (String) -> Unit,
    onTriggerManualSync: () -> Unit,
    onToggleBlockGitPush: (Boolean) -> Unit,
    onModeChange: (String) -> Unit,
    onOpenServersPage: () -> Unit,
    onCopyToast: (String) -> Unit
) {
    val context = LocalContext.current
    val theme = state.themeConfig
    var showFontPicker by remember { mutableStateOf(false) }
    var themeExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Airy Frameless Top Bar (generous breathing room, zero cramped status/reset buttons at top edge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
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
            Text("设置", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        }

        if (state.isBusyAccountOp || state.isSyncingNow) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                color = PrimaryBlue
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ===== 1. Google Account & Connected Node (Most Important First) =====
            item {
                LiquidGlassSurface(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("账号与节点连接", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("切换当前节点的 Google 账号或登录备用号", fontSize = 11.5.sp, color = TextSecondary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val acc = state.accountsState
                                Surface(
                                    color = if (acc.loggedIn) SuccessGreenSoft else WarningAmberSoft,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = if (acc.loggedIn) "已登录" else "未登录",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (acc.loggedIn) SuccessGreen else WarningAmber,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                IconButton(onClick = onRefreshAll, modifier = Modifier.size(30.dp)) {
                                    Icon(AppIcons.Refresh, contentDescription = "刷新状态", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        // Compact Node Entry Strip inside Account card (tap to manage / add / remove nodes)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceMuted.copy(alpha = 0.55f))
                                .clickable { onOpenServersPage() }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(AppIcons.ServerNode, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = state.activeServer?.name ?: "尚未添加服务器节点",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text("管理节点 ›", fontSize = 11.5.sp, color = PrimaryBlue, fontWeight = FontWeight.Medium)
                        }

                        val accState = state.accountsState
                        if (state.activeServer == null) {
                            Text("添加并连接服务器节点后，即可在此管理 Google 账号。", fontSize = 12.sp, color = TextSecondary)
                        } else if (!accState.ok && !accState.error.isNullOrBlank()) {
                            Text(accState.error, fontSize = 12.sp, color = WarningAmber)
                        } else {
                            if (accState.profiles.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    accState.profiles.forEach { profile ->
                                        val isActive = profile.id == accState.activeId
                                        Surface(
                                            color = if (isActive) PrimaryBlueSoft.copy(alpha = 0.85f) else BgLight.copy(alpha = 0.7f),
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, if (isActive) PrimaryBlue else BorderHairline),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = !isActive && !state.isBusyAccountOp) {
                                                    onSwitchAccount(profile.id)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = profile.email.ifBlank { profile.label.ifBlank { "默认系统账号" } },
                                                        fontSize = 13.5.sp,
                                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isActive) PrimaryBlue else TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (isActive) "当前生效 · ${formatUsageShortSummary(state.usageInfo).ifBlank { "已激活" }}" else "点击秒切到此账号",
                                                        fontSize = 11.sp,
                                                        color = if (isActive) PrimaryBlue else TextSecondary
                                                    )
                                                }
                                                if (isActive) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                                } else if (!profile.isDefault) {
                                                    IconButton(onClick = { onDeleteAccount(profile.id) }, modifier = Modifier.size(28.dp)) {
                                                        Icon(Icons.Default.Delete, contentDescription = "移除", tint = TextTertiary, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (accState.multiProfileSupported) {
                                    Button(
                                        onClick = onStartAddAccount,
                                        enabled = !state.isBusyAccountOp,
                                        colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(vertical = 9.dp)
                                    ) {
                                        Icon(AppIcons.Plus, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("登录新账号", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = onStartReplaceAccount,
                                    enabled = !state.isBusyAccountOp,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, PrimaryBlueBorder),
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(vertical = 9.dp)
                                ) {
                                    Text("替换当前账号", fontSize = 12.sp, color = PrimaryBlue, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }

            // ===== 2. Appearance & Typography (1-Tap Font Row + Collapsible Liquid Glass Theme) =====
            item {
                val activePresetName = remember(theme.presetId) {
                    LiquidPresets.firstOrNull { it.id == theme.presetId }?.name ?: "晨雾冰蓝"
                }
                val darkLabel = when (theme.darkMode) {
                    "dark" -> "深色"
                    "light" -> "浅色"
                    else -> "跟随系统"
                }
                val fontShort = FontManager.displayNameForKey(theme.fontFamilyKey).substringBefore("（")

                LiquidGlassSurface(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Direct 1-tap Font & Size Entry (always visible without unfolding theme!)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showFontPicker = true }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("字体与字号", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("系统精选字体与导入 .ttf / .otf 本地字体", fontSize = 11.5.sp, color = TextSecondary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "$fontShort · ${(theme.fontScale * 100).toInt()}%",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("›", fontSize = 15.sp, color = TextSecondary)
                            }
                        }

                        HorizontalDivider(color = BorderHairline.copy(alpha = 0.55f))

                        // Collapsible Liquid Glass Theme Header (collapsed by default!)
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { themeExpanded = !themeExpanded }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("液体玻璃与主题外观", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text(
                                        text = "$darkLabel · $activePresetName · 不透明度 ${(theme.glassAlpha * 100).toInt()}%",
                                        fontSize = 11.5.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    color = SurfaceMuted.copy(alpha = 0.65f),
                                    shape = CircleShape,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (themeExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = if (themeExpanded) "收起" else "展开",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = themeExpanded,
                                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                                exit = shrinkVertically(tween(170)) + fadeOut(tween(130))
                            ) {
                                Column(
                                    modifier = Modifier.padding(top = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf("system" to "跟随系统", "light" to "浅色玻璃", "dark" to "深色暗夜").forEach { (key, label) ->
                                            val active = theme.darkMode == key
                                            Surface(
                                                color = if (active) PrimaryBlueSoft else SurfaceMuted.copy(alpha = 0.65f),
                                                shape = RoundedCornerShape(50),
                                                border = if (active) BorderStroke(1.dp, PrimaryBlueBorder) else null,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(50))
                                                    .clickable { onUpdateTheme { it.copy(darkMode = key) } }
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = label,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                                        color = if (active) PrimaryBlue else TextSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        LiquidPresets.forEach { preset ->
                                            val active = theme.presetId == preset.id
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier.clickable {
                                                    onUpdateTheme { it.copy(presetId = preset.id) }
                                                }
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(46.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            Brush.linearGradient(listOf(preset.orbA, preset.orbB, preset.baseEnd))
                                                        )
                                                        .border(
                                                            width = if (active) 2.5.dp else 1.dp,
                                                            color = if (active) PrimaryBlue else SurfaceWhite,
                                                            shape = CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (active) {
                                                        Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = preset.name,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (active) PrimaryBlue else TextSecondary
                                                )
                                            }
                                        }
                                    }

                                    ThemeSliderRow(
                                        title = "玻璃卡片不透明度",
                                        valueText = "${(theme.glassAlpha * 100).toInt()}%",
                                        value = theme.glassAlpha,
                                        valueRange = 0.45f..0.96f,
                                        onValueChange = { v -> onUpdateTheme { it.copy(glassAlpha = v) } }
                                    )
                                    ThemeSliderRow(
                                        title = "背景柔和亮度",
                                        valueText = "${(theme.bgTintAlpha * 100).toInt()}%",
                                        value = theme.bgTintAlpha,
                                        valueRange = 0f..0.55f,
                                        onValueChange = { v -> onUpdateTheme { it.copy(bgTintAlpha = v) } }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ===== 3. Execution Mode & Safety Guard =====
            item {
                LiquidGlassSurface(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("执行与安全偏好", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("默认执行模式", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("auto" to "Auto", "accept-edits" to "Edit", "plan" to "Plan").forEach { (key, label) ->
                                    val active = state.agentMode == key
                                    Surface(
                                        color = if (active) SolidBlueButton else BgLight.copy(alpha = 0.75f),
                                        shape = RoundedCornerShape(50),
                                        border = if (active) null else BorderStroke(1.dp, BorderHairline),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onModeChange(key) }
                                    ) {
                                        Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (active) Color.White else TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = BorderHairline.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Icon(AppIcons.ShieldLock, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("禁止手机端 Git Push", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                    Text("将 Git 推送操作保留给桌面电脑端，防误推仓库", fontSize = 11.sp, color = TextSecondary)
                                }
                            }
                            Switch(
                                checked = state.blockPhoneGitPush,
                                onCheckedChange = onToggleBlockGitPush,
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SolidBlueButton)
                            )
                        }
                    }
                }
            }

            // ===== 4. Syncthing & Cloud Markdown Handoff =====
            item {
                val sync = state.syncStatus
                LiquidGlassSurface(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("自动同步与云端交接笔记", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("交接文档独立存在 .agy-sync，不碰 Git 仓库", fontSize = 11.5.sp, color = TextSecondary)
                            }
                            Surface(
                                color = if (sync.syncthingActive) SuccessGreenSoft else SurfaceMuted,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = if (sync.syncthingActive) "Syncthing 运行中" else "待配置",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (sync.syncthingActive) SuccessGreen else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (sync.ok) {
                            Surface(color = BgLight.copy(alpha = 0.72f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("桌面端镜像对话：${sync.desktopMirrorConvs} 条", fontSize = 12.sp, color = TextPrimary)
                                    Text("云端交接 Markdown 笔记：${sync.cloudNotesCount} 份", fontSize = 12.sp, color = TextPrimary)
                                    Text(
                                        text = "路径：.agy-sync/cloud_notes/",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = TextTertiary
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onTriggerManualSync,
                            enabled = !state.isSyncingNow,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(AppIcons.Refresh, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("立即手动触发同步 / 导出交接笔记", fontSize = 12.5.sp, color = TextPrimary)
                        }
                    }
                }
            }

            // ===== 5. Open-Source About & GitHub Repository Card =====
            item {
                val repoUrl = "https://github.com/Quanlucky/AGYPocket"
                LiquidGlassSurface(
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl)))
                            }.onFailure {
                                onCopyToast("GitHub: $repoUrl")
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_antigravity_logo),
                                contentDescription = "Antigravity",
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (BuildConfig.EDITION_TAG.isNotBlank()) "AGY Pocket ${BuildConfig.EDITION_TAG}" else "AGY Pocket",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Surface(color = PrimaryBlueSoft, shape = RoundedCornerShape(50)) {
                                        Text(
                                            text = "v${BuildConfig.VERSION_NAME}",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PrimaryBlue,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text("开源移动网关 · github.com/Quanlucky/AGYPocket", fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Text("仓库 ›", fontSize = 12.sp, color = PrimaryBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // Interactive Phone-Browser Google OAuth Dialog
    val challenge = state.pendingLoginChallenge
    if (challenge != null) {
        var authCode by remember(challenge.sessionId) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismissLoginChallenge,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("在手机上登录 Google 账号", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "1. 点击下方按钮用浏览器打开 Google 授权页，选择要切换的账号并同意授权：",
                        fontSize = 12.5.sp,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(challenge.authUrl))
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    onCopyToast("无法直接拉起浏览器，请点右侧复制链接")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("打开浏览器登录", fontSize = 12.5.sp, color = Color.White)
                        }
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Google Login URL", challenge.authUrl))
                                onCopyToast("已复制登录链接")
                            },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("复制链接", fontSize = 12.sp)
                        }
                    }

                    Text("2. 授权完成后复制页面给你的授权码，粘贴到下面：", fontSize = 12.5.sp, color = TextSecondary)
                    OutlinedTextField(
                        value = authCode,
                        onValueChange = { authCode = it },
                        label = { Text("粘贴授权码") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = authCode.isNotBlank() && !state.isBusyAccountOp,
                    onClick = { onSubmitLoginCode(authCode) }
                ) { Text(if (state.isBusyAccountOp) "验证中..." else "确认登录") }
            },
            dismissButton = {
                TextButton(onClick = onDismissLoginChallenge) { Text("取消") }
            }
        )
    }

    if (showFontPicker) {
        FontPickerDialog(
            selectedFontKey = theme.fontFamilyKey,
            fontScale = theme.fontScale,
            customFontsVersion = customFontsVersion,
            onSelectFont = { key -> onUpdateTheme { it.copy(fontFamilyKey = key) } },
            onFontScaleChange = { scale -> onUpdateTheme { it.copy(fontScale = scale) } },
            onImportCustomFont = onImportCustomFont,
            onDeleteCustomFont = onDeleteCustomFont,
            onDismiss = { showFontPicker = false }
        )
    }
}

@Composable
private fun ThemeSliderRow(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 12.5.sp, color = TextPrimary)
            Text(valueText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryBlue)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = PrimaryBlue,
                activeTrackColor = PrimaryBlue,
                inactiveTrackColor = SurfaceMuted
            ),
            modifier = Modifier.height(32.dp)
        )
    }
}
