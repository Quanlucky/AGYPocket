package com.agypocket.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agypocket.app.data.GatewayClient
import com.agypocket.app.data.SettingsStore
import com.agypocket.app.data.StreamEvent
import com.agypocket.app.model.AccountsState
import com.agypocket.app.model.ChatMessage
import com.agypocket.app.model.ConversationItem
import com.agypocket.app.model.FileEntry
import com.agypocket.app.model.GitBranchesInfo
import com.agypocket.app.model.GitChangesPreview
import com.agypocket.app.model.GitStatusInfo
import com.agypocket.app.model.LoginChallenge
import com.agypocket.app.model.MediaPreviewTarget
import com.agypocket.app.model.MessageAttachment
import com.agypocket.app.model.ModelFamilyGroup
import com.agypocket.app.model.PendingAttachment
import com.agypocket.app.model.PendingElicitationRequest
import com.agypocket.app.model.PendingPermissionRequest
import com.agypocket.app.model.ProjectItem
import com.agypocket.app.model.QueuedPrompt
import com.agypocket.app.model.SearchHit
import com.agypocket.app.model.ServerCacheStats
import com.agypocket.app.model.ServerInfo
import com.agypocket.app.model.ServerProfile
import com.agypocket.app.model.SlashPrompt
import com.agypocket.app.model.SyncStatusInfo
import com.agypocket.app.model.ToolTrace
import com.agypocket.app.model.UsageInfo
import com.agypocket.app.model.VcdWaveformData
import com.agypocket.app.model.parseModelFamilies
import com.agypocket.app.service.AgentRunService
import com.agypocket.app.ui.theme.FontManager
import com.agypocket.app.ui.theme.LiquidThemeConfig
import com.agypocket.app.util.FileOpener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

data class AppUiState(
    val servers: List<ServerProfile> = emptyList(),
    val activeServerId: String = "",
    val serverInfo: ServerInfo = ServerInfo(),
    val isCheckingServer: Boolean = false,

    val projects: List<ProjectItem> = emptyList(),
    val activeProject: String = "",
    val isLoadingProjects: Boolean = false,
    val projectsError: String? = null,

    val gitStatus: GitStatusInfo? = null,
    val gitBranches: GitBranchesInfo? = null,
    val pendingPushChanges: GitChangesPreview? = null,
    val isLoadingPushChanges: Boolean = false,
    val currentBrowseDir: String = "",
    val projectFiles: List<FileEntry> = emptyList(),
    val projectFileIndex: List<String> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val viewingFilePath: String? = null,
    val viewingFileContent: String? = null,
    val viewingFileEditable: Boolean = false,
    val viewingFileProject: String = "",
    val isSavingFile: Boolean = false,
    val viewingVcd: VcdWaveformData? = null,
    val isLoadingVcd: Boolean = false,
    val mediaPreviewTarget: MediaPreviewTarget? = null,
    val downloadingFileName: String? = null,
    val viewingDiffText: String? = null,
    val execOutputText: String? = null,
    val isBusyProjectOp: Boolean = false,
    val isRefreshingServerInfo: Boolean = false,

    // Live Streaming Terminal state
    val terminalLines: List<String> = emptyList(),
    val terminalRunning: Boolean = false,
    val terminalRunId: String = "",
    val terminalCommand: String = "",

    // Global Search state
    val searchQuery: String = "",
    val searchResults: List<SearchHit> = emptyList(),
    val isSearching: Boolean = false,

    // Multimodal attachments (up to 5 simultaneous: voice + images + files) & Slash commands
    val pendingAttachments: List<PendingAttachment> = emptyList(),
    val slashPrompts: List<SlashPrompt> = emptyList(),
    val pendingPromptDraft: String? = null,
    val composerDraft: String = "",

    val conversations: List<ConversationItem> = emptyList(),
    val activeConversationId: String = "",
    val activeParentConversationId: String = "",
    val activeConversationTitle: String = "",
    val activeConversationSource: String = "",
    val isLoadingMessages: Boolean = false,
    val agentMode: String = "auto",
    val selectedModel: String = "default",
    val modelFamilies: List<ModelFamilyGroup> = emptyList(),
    val isLoadingModels: Boolean = false,
    val usageInfo: UsageInfo = UsageInfo(),
    val isLoadingUsage: Boolean = false,
    val accountsState: AccountsState = AccountsState(),
    val isBusyAccountOp: Boolean = false,
    val pendingLoginChallenge: LoginChallenge? = null,
    val syncStatus: SyncStatusInfo = SyncStatusInfo(),
    val isSyncingNow: Boolean = false,
    val serverCacheStats: ServerCacheStats = ServerCacheStats(),
    val isLoadingServerCache: Boolean = false,
    val isCleaningServerCache: Boolean = false,
    val blockPhoneGitPush: Boolean = true,
    val themeConfig: LiquidThemeConfig = LiquidThemeConfig(),
    val customFontsVersion: Int = 0,

    val messages: List<ChatMessage> = emptyList(),
    val queuedPrompts: List<QueuedPrompt> = emptyList(),
    val conversationTotalTokens: Int = 0,
    val dismissedCompactBanner: Boolean = false,
    val isStreaming: Boolean = false,
    val isReconnectingStream: Boolean = false,
    val activeRunId: String = "",
    val pendingPermission: PendingPermissionRequest? = null,
    val isSubmittingPermission: Boolean = false,
    val pendingElicitation: PendingElicitationRequest? = null,
    val isSubmittingElicitation: Boolean = false,
    val dismissedLocalElicitationId: String = "",
    val localTermuxOnline: Boolean = false,
    val snackbarMessage: String? = null
) {
    val activeServer: ServerProfile?
        get() = servers.firstOrNull { it.id == activeServerId } ?: servers.firstOrNull()

    val selectedModelDisplayName: String
        get() {
            if (selectedModel.isBlank() || selectedModel == "default") return "默认模型"
            modelFamilies.forEach { fam ->
                fam.variants.firstOrNull { it.id == selectedModel }?.let { return it.fullDisplayName }
            }
            return selectedModel
        }

    /** Ultra-compact label paired with Gemini/Claude brand icon to save bottom toolbar width */
    val selectedModelShortLabel: String
        get() {
            if (selectedModel.isBlank() || selectedModel == "default") return "默认"
            val full = selectedModelDisplayName
            return full
                .replace("Gemini 4 ", "", ignoreCase = true)
                .replace("Gemini ", "", ignoreCase = true)
                .replace("Claude ", "", ignoreCase = true)
                .replace("Orchestrator", "Orch", ignoreCase = true)
                .replace("Hydrogen", "Hydr", ignoreCase = true)
                .replace("(Medium)", "Med", ignoreCase = true)
                .replace("(", "")
                .replace(")", "")
                .trim()
                .ifBlank { selectedModel.take(12) }
        }
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SettingsStore(application)
    private val client = GatewayClient()

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private var streamJob: Job? = null
    private var terminalJob: Job? = null
    private var searchJob: Job? = null
    private var lastConversationsRefreshMs: Long = 0L
    private var lastServerInfoRefreshMs: Long = 0L
    private val draftsByConversation = mutableMapOf<String, String>()

    fun updateComposerDraft(text: String) {
        val key = _state.value.activeConversationId.ifBlank { "__new__" }
        if (text.isEmpty()) draftsByConversation.remove(key) else draftsByConversation[key] = text
        _state.update { it.copy(composerDraft = text) }
    }

    private fun saveCurrentDraftAndLoad(targetConversationId: String): String {
        val curKey = _state.value.activeConversationId.ifBlank { "__new__" }
        val curText = _state.value.composerDraft
        if (curText.isEmpty()) draftsByConversation.remove(curKey) else draftsByConversation[curKey] = curText
        val targetKey = targetConversationId.ifBlank { "__new__" }
        return draftsByConversation[targetKey].orEmpty()
    }

    init {
        // Clean up any leftover heavy custom wallpaper cache files from older versions
        runCatching {
            application.filesDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("custom_wallpaper_")) f.delete()
            }
        }
        val servers = store.loadServers()
        val activeId = store.getActiveServerId()
        val activeProj = store.getActiveProject()
        val mode = store.getAgentMode()
        val model = store.getSelectedModel()
        val blockPush = store.getBlockPhoneGitPush()
        val theme = store.loadThemeConfig()
        val prompts = store.loadSlashPrompts()

        val resolvedActiveId = if (servers.any { it.id == activeId }) activeId else (servers.firstOrNull()?.id ?: "")
        val cachedModels = store.getCachedModels(resolvedActiveId)?.let { (ids, raw) ->
            parseModelFamilies(ids, raw)
        } ?: emptyList()

        _state.value = AppUiState(
            servers = servers,
            activeServerId = resolvedActiveId,
            activeProject = activeProj,
            agentMode = mode,
            selectedModel = model,
            modelFamilies = cachedModels,
            blockPhoneGitPush = blockPush,
            themeConfig = theme,
            slashPrompts = prompts
        )
        refreshServerAndProjects()
        viewModelScope.launch(Dispatchers.IO) {
            cleanupStaleTempCaches(application)
        }
    }

    private fun cleanupStaleTempCaches(app: Application) {
        // Keep local temp files (share cards / camera shots / raw voice notes) for 30 days
        val cutoffMs = System.currentTimeMillis() - 30L * 24L * 3600L * 1000L
        val protectedPaths = _state.value.pendingAttachments
            .flatMap { listOf(it.localCachePath, it.localUri) }
            .filter { it.isNotBlank() }
            .toSet()
        listOf("share_exports", "camera_temp", "voice_notes").forEach { dirName ->
            runCatching {
                val dir = File(app.cacheDir, dirName)
                if (!dir.isDirectory) return@forEach
                dir.listFiles()?.forEach { file ->
                    if (
                        file.isFile &&
                        file.lastModified() < cutoffMs &&
                        file.absolutePath !in protectedPaths
                    ) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
    }

    fun clearSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(snackbarMessage = msg) }
    }

    fun selectServer(serverId: String) {
        store.setActiveServerId(serverId)
        val cachedModels = store.getCachedModels(serverId)?.let { (ids, raw) ->
            parseModelFamilies(ids, raw)
        } ?: emptyList()
        _state.update {
            it.copy(
                activeServerId = serverId,
                serverInfo = ServerInfo(),
                modelFamilies = cachedModels,
                usageInfo = UsageInfo(),
                accountsState = AccountsState(),
                serverCacheStats = ServerCacheStats(),
                pendingLoginChallenge = null,
                pendingPermission = null,
                isSubmittingPermission = false,
                pendingElicitation = null,
                isSubmittingElicitation = false,
                dismissedLocalElicitationId = "",
                projects = emptyList(),
                gitStatus = null,
                pendingPushChanges = null,
                projectFiles = emptyList(),
                projectFileIndex = emptyList(),
                viewingVcd = null,
                searchQuery = "",
                searchResults = emptyList(),
                pendingAttachments = emptyList(),
                activeConversationId = "",
                activeParentConversationId = "",
                activeConversationTitle = "",
                activeConversationSource = "",
                messages = emptyList(),
                queuedPrompts = emptyList(),
                conversationTotalTokens = 0,
                dismissedCompactBanner = false
            )
        }
        refreshServerAndProjects(refreshQuota = true)
    }

    fun saveServerProfile(profile: ServerProfile) {
        val current = _state.value.servers.toMutableList()
        val idx = current.indexOfFirst { it.id == profile.id }
        if (idx >= 0) current[idx] = profile else current.add(profile)
        val ordered = current.sortedByDescending { it.isPinned }
        store.saveServers(ordered)
        _state.update { it.copy(servers = ordered) }
        if (_state.value.activeServerId == profile.id || ordered.size == 1 || _state.value.activeServerId.isBlank()) {
            selectServer(profile.id)
        }
        showToast("已保存节点：${profile.name}")
    }

    fun togglePinServer(id: String) {
        val updated = _state.value.servers.map { s ->
            if (s.id == id) s.copy(isPinned = !s.isPinned) else s
        }.sortedByDescending { it.isPinned }
        store.saveServers(updated)
        _state.update { it.copy(servers = updated) }
        val target = updated.firstOrNull { it.id == id }
        if (target != null) {
            showToast(if (target.isPinned) "已固定置顶：${target.name}" else "已取消固定：${target.name}")
        }
    }

    fun deleteServerProfile(id: String) {
        val remaining = _state.value.servers.filterNot { it.id == id }
        store.saveServers(remaining)
        val newActive = if (_state.value.activeServerId == id) (remaining.firstOrNull()?.id ?: "") else _state.value.activeServerId
        store.setActiveServerId(newActive)
        if (newActive.isBlank()) {
            _state.update {
                it.copy(
                    servers = remaining,
                    activeServerId = "",
                    serverInfo = ServerInfo(),
                    usageInfo = UsageInfo(),
                    accountsState = AccountsState(),
                    projects = emptyList(),
                    conversations = emptyList(),
                    messages = emptyList()
                )
            }
            showToast("已移除节点")
        } else {
            _state.update { it.copy(servers = remaining, activeServerId = newActive) }
            refreshServerAndProjects()
            showToast("已移除节点")
        }
    }

    fun setAgentMode(mode: String) {
        store.setAgentMode(mode)
        _state.update { it.copy(agentMode = mode) }
    }

    fun setBlockPhoneGitPush(blocked: Boolean) {
        store.setBlockPhoneGitPush(blocked)
        _state.update { it.copy(blockPhoneGitPush = blocked) }
        showToast(if (blocked) "已开启 GitHub 安全锁：禁止手机端 Push" else "已解除安全锁：允许手机端 Git Push")
    }

    fun updateThemeConfig(transform: (LiquidThemeConfig) -> LiquidThemeConfig) {
        val next = transform(_state.value.themeConfig)
        store.saveThemeConfig(next)
        _state.update { it.copy(themeConfig = next) }
    }

    fun setSelectedModel(modelId: String, displayName: String = "") {
        store.setSelectedModel(modelId)
        _state.update { it.copy(selectedModel = modelId) }
        val shown = displayName.ifBlank { if (modelId == "default") "默认模型" else modelId }
        showToast("已切换模型：$shown")
    }

    fun selectProject(projectName: String) {
        store.setActiveProject(projectName)
        _state.update {
            it.copy(
                activeProject = projectName,
                currentBrowseDir = "",
                gitStatus = null,
                pendingPushChanges = null,
                projectFiles = emptyList(),
                projectFileIndex = emptyList(),
                activeConversationId = ""
            )
        }
        if (projectName.isNotBlank()) {
            refreshProjectDetails(projectName)
        }
        refreshConversations()
    }

    fun refreshServerInfoIfStale(minIntervalMs: Long = 30_000L) {
        val cur = _state.value
        if (cur.isCheckingServer || cur.isRefreshingServerInfo) return
        if (System.currentTimeMillis() - lastServerInfoRefreshMs < minIntervalMs) return
        refreshServerInfoNow()
    }

    fun refreshServerInfoNow() {
        val server = _state.value.activeServer ?: return
        if (_state.value.isRefreshingServerInfo) return
        val targetServerId = server.id
        viewModelScope.launch {
            _state.update { it.copy(isRefreshingServerInfo = true) }
            val info = client.fetchServerInfo(server)
            lastServerInfoRefreshMs = System.currentTimeMillis()
            if (_state.value.activeServerId == targetServerId) {
                _state.update { it.copy(serverInfo = info, isRefreshingServerInfo = false) }
            } else {
                _state.update { it.copy(isRefreshingServerInfo = false) }
            }
        }
    }

    fun refreshServerAndProjects(refreshQuota: Boolean = true) {
        val server = _state.value.activeServer ?: return
        // Fetch models immediately in parallel (don't wait for /api/info login check!)
        refreshModels()
        viewModelScope.launch {
            _state.update { it.copy(isCheckingServer = true) }
            val info = client.fetchServerInfo(server)
            lastServerInfoRefreshMs = System.currentTimeMillis()
            _state.update { it.copy(serverInfo = info, isCheckingServer = false) }
            if (info.online) {
                refreshProjects()
                refreshConversations()
                if (_state.value.modelFamilies.isEmpty()) {
                    refreshModels()
                }
                if (refreshQuota) {
                    refreshUsage(forceRefresh = false)
                } else {
                    ensureUsageLoaded()
                }
                refreshAccounts()
                refreshSyncStatus()
            }
        }
    }

    fun refreshAccounts() {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            val acc = client.fetchAccounts(server)
            _state.update { it.copy(accountsState = acc) }
        }
    }

    fun switchAccount(accountId: String) {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusyAccountOp = true) }
            val res = client.switchAccount(server, accountId)
            _state.update { it.copy(isBusyAccountOp = false) }
            res.onSuccess { email ->
                showToast("已切换账号：$email")
                refreshAccounts()
                refreshUsage(forceRefresh = true)
                refreshModels()
            }.onFailure { err ->
                showToast("切换失败：${err.message}")
            }
        }
    }

    fun startAccountLogin(mode: String, label: String = "") {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusyAccountOp = true) }
            val res = client.startAccountLogin(server, mode, label)
            _state.update { it.copy(isBusyAccountOp = false) }
            res.onSuccess { challenge ->
                _state.update { it.copy(pendingLoginChallenge = challenge) }
            }.onFailure { err ->
                showToast("启动登录失败：${err.message}")
            }
        }
    }

    fun submitAccountLoginCode(code: String) {
        val server = _state.value.activeServer ?: return
        val challenge = _state.value.pendingLoginChallenge ?: return
        if (code.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyAccountOp = true) }
            val res = client.submitAccountLoginCode(server, challenge.sessionId, code.trim())
            _state.update { it.copy(isBusyAccountOp = false) }
            res.onSuccess { email ->
                _state.update { it.copy(pendingLoginChallenge = null) }
                showToast("账号登录成功：$email")
                refreshServerAndProjects()
            }.onFailure { err ->
                showToast("登录失败：${err.message}")
            }
        }
    }

    fun dismissLoginChallenge() {
        _state.update { it.copy(pendingLoginChallenge = null) }
    }

    fun deleteAccount(accountId: String) {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusyAccountOp = true) }
            val res = client.deleteAccount(server, accountId)
            _state.update { it.copy(isBusyAccountOp = false) }
            res.onSuccess {
                showToast("已移除该账号配置")
                refreshAccounts()
                refreshUsage(forceRefresh = true)
            }.onFailure { err ->
                showToast(err.message ?: "删除失败")
            }
        }
    }

    fun refreshSyncStatus() {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            val st = client.fetchSyncStatus(server)
            _state.update { it.copy(syncStatus = st) }
        }
    }

    fun triggerManualSyncExport() {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSyncingNow = true) }
            val res = client.triggerManualSyncExport(server)
            _state.update { it.copy(isSyncingNow = false) }
            res.onSuccess { msg ->
                showToast(msg)
                refreshSyncStatus()
                refreshConversations()
            }.onFailure { err ->
                showToast("同步失败：${err.message}")
            }
        }
    }

    fun refreshServerCacheStats() {
        val server = _state.value.activeServer ?: return
        val targetServerId = server.id
        viewModelScope.launch {
            _state.update { it.copy(isLoadingServerCache = true) }
            val stats = client.fetchServerCacheStats(server)
            if (_state.value.activeServerId == targetServerId) {
                _state.update { it.copy(serverCacheStats = stats, isLoadingServerCache = false) }
            } else {
                _state.update { it.copy(isLoadingServerCache = false) }
            }
        }
    }

    fun cleanServerCache(olderThanDays: Int) {
        val server = _state.value.activeServer ?: return
        val targetServerId = server.id
        viewModelScope.launch {
            _state.update { it.copy(isCleaningServerCache = true) }
            val res = client.cleanServerCache(server, olderThanDays)
            _state.update { it.copy(isCleaningServerCache = false) }
            res.onSuccess { cleanRes ->
                if (_state.value.activeServerId == targetServerId && cleanRes.stats.ok) {
                    _state.update { it.copy(serverCacheStats = cleanRes.stats) }
                }
                val freedLabel = when {
                    cleanRes.freedBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", cleanRes.freedBytes / (1024.0 * 1024.0))
                    cleanRes.freedBytes >= 1024L -> "${cleanRes.freedBytes / 1024L} KB"
                    else -> "${cleanRes.freedBytes} B"
                }
                if (cleanRes.deletedCount == 0) {
                    showToast("该时间范围内没有需要清理的服务器缓存")
                } else {
                    showToast("已清理 ${cleanRes.deletedCount} 个服务器缓存文件，释放 $freedLabel")
                }
                refreshServerInfoNow()
            }.onFailure { err ->
                showToast("清理失败：${err.message}")
            }
        }
    }

    fun refreshUsage(forceRefresh: Boolean = true) {
        val server = _state.value.activeServer ?: return
        if (_state.value.isLoadingUsage) return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingUsage = true) }
            val info = client.fetchUsage(server, forceRefresh = forceRefresh)
            _state.update { it.copy(usageInfo = info, isLoadingUsage = false) }
        }
    }

    fun ensureUsageLoaded() {
        // Avoid redundant refresh when quota is already loaded cleanly!
        if (_state.value.usageInfo.ok || _state.value.isLoadingUsage) return
        refreshUsage(forceRefresh = false)
    }

    fun refreshModels() {
        val server = _state.value.activeServer ?: return
        val targetServerId = server.id
        viewModelScope.launch {
            _state.update { it.copy(isLoadingModels = true) }
            client.fetchModels(server).onSuccess { (ids, raw) ->
                val groups = parseModelFamilies(ids, raw)
                if (groups.isNotEmpty()) {
                    store.saveCachedModels(targetServerId, ids, raw)
                }
                if (_state.value.activeServerId == targetServerId) {
                    _state.update { st ->
                        st.copy(
                            modelFamilies = if (groups.isNotEmpty()) groups else st.modelFamilies,
                            isLoadingModels = false
                        )
                    }
                } else {
                    _state.update { it.copy(isLoadingModels = false) }
                }
            }.onFailure {
                _state.update { it.copy(isLoadingModels = false) }
            }
        }
    }

    fun refreshProjects() {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingProjects = true, projectsError = null) }
            val res = client.fetchProjects(server)
            res.onSuccess { list ->
                val chosen = when {
                    list.any { it.name == _state.value.activeProject } -> _state.value.activeProject
                    list.isNotEmpty() -> list.first().name
                    else -> ""
                }
                if (chosen != _state.value.activeProject) {
                    store.setActiveProject(chosen)
                }
                _state.update {
                    it.copy(
                        projects = list,
                        activeProject = chosen,
                        isLoadingProjects = false
                    )
                }
                if (chosen.isNotBlank()) {
                    refreshProjectDetails(chosen)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isLoadingProjects = false,
                        projectsError = err.message ?: "无法加载项目列表"
                    )
                }
            }
        }
    }

    fun refreshProjectDetails(projectName: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (projectName.isBlank()) return
        viewModelScope.launch {
            val statusRes = client.fetchGitStatus(server, projectName)
            statusRes.onSuccess { st ->
                _state.update { it.copy(gitStatus = st) }
            }
        }
        refreshProjectFileIndex(projectName)
    }

    fun refreshProjectFileIndex(projectName: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (projectName.isBlank()) {
            _state.update { it.copy(projectFileIndex = emptyList()) }
            return
        }
        viewModelScope.launch {
            client.fetchProjectFileIndex(server, projectName).onSuccess { list ->
                if (_state.value.activeProject == projectName) {
                    _state.update { it.copy(projectFileIndex = list) }
                }
            }
        }
    }

    fun createProject(name: String, initGit: Boolean) {
        val server = _state.value.activeServer ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.createProject(server, name.trim(), initGit)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { msg ->
                showToast(msg)
                store.setActiveProject(name.trim())
                _state.update { it.copy(activeProject = name.trim()) }
                refreshProjects()
            }.onFailure { err ->
                showToast("失败：${err.message}")
            }
        }
    }

    fun cloneProject(url: String, folderName: String) {
        val server = _state.value.activeServer ?: return
        if (url.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.cloneProject(server, url.trim(), folderName.trim())
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { msg ->
                showToast(msg)
                refreshProjects()
            }.onFailure { err ->
                showToast("克隆失败：${err.message}")
            }
        }
    }

    fun gitPull(project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.gitPull(server, project)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { out ->
                showToast("Git Pull 完成")
                _state.update { it.copy(execOutputText = "=== git pull --rebase ===\n$out") }
                refreshProjects()
            }.onFailure { err ->
                _state.update { it.copy(execOutputText = "=== Git Pull 错误 ===\n${err.message}") }
            }
        }
    }

    fun openGitPushDialog(project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingPushChanges = true) }
            val res = client.fetchGitChanges(server, project)
            _state.update { it.copy(isLoadingPushChanges = false) }
            res.onSuccess { preview ->
                _state.update { it.copy(pendingPushChanges = preview) }
            }.onFailure { err ->
                // Graceful fallback for older gateway without /git/changes
                if (err.message?.contains("较旧") == true) {
                    _state.update {
                        it.copy(
                            pendingPushChanges = GitChangesPreview(
                                branch = it.gitStatus?.branch.orEmpty(),
                                allowGitPush = true,
                                files = emptyList()
                            )
                        )
                    }
                } else {
                    showToast("获取待提交列表失败：${err.message}")
                }
            }
        }
    }

    fun closeGitPushDialog() {
        _state.update { it.copy(pendingPushChanges = null) }
    }

    fun gitPush(
        message: String,
        project: String = _state.value.activeProject,
        selectedFiles: List<String>? = null
    ) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.gitPush(server, project, message, selectedFiles)
            _state.update { it.copy(isBusyProjectOp = false, pendingPushChanges = null) }
            res.onSuccess { out ->
                showToast("Git Push 成功")
                _state.update { it.copy(execOutputText = "=== git commit & push ===\n$out") }
                refreshProjects()
            }.onFailure { err ->
                _state.update { it.copy(execOutputText = "=== Git Push 错误 ===\n${err.message}") }
            }
        }
    }

    fun restoreCheckpoint(msg: ChatMessage) {
        val server = _state.value.activeServer ?: return
        val ref = msg.checkpointRef
        val project = msg.checkpointProject.ifBlank { _state.value.activeProject }
        if (ref.isBlank() || project.isBlank()) {
            showToast("该条消息未绑定可回滚的 Git 快照")
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.restoreGitCheckpoint(
                server = server,
                project = project,
                ref = ref,
                kind = msg.checkpointKind.ifBlank { "stash" }
            )
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { out ->
                showToast(out)
                refreshProjects()
                refreshProjectDetails(project)
            }.onFailure { err ->
                showToast("回滚失败：${err.message}")
            }
        }
    }

    fun openDiffViewer(project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.fetchGitDiff(server, project)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { diff ->
                _state.update { it.copy(viewingDiffText = diff) }
            }.onFailure { err ->
                showToast("获取 Diff 失败：${err.message}")
            }
        }
    }

    fun closeDiffViewer() = _state.update { it.copy(viewingDiffText = null) }

    fun loadProjectFiles(relDir: String = "", project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingFiles = true, currentBrowseDir = relDir) }
            val res = client.fetchFiles(server, project, relDir)
            _state.update { it.copy(isLoadingFiles = false) }
            res.onSuccess { (normDir, entries) ->
                _state.update { it.copy(currentBrowseDir = normDir, projectFiles = entries) }
            }.onFailure { err ->
                showToast("加载目录失败：${err.message}")
            }
        }
    }

    fun navigateDirectoryUp() {
        val cur = _state.value.currentBrowseDir
        if (cur.isBlank()) return
        val parent = if (cur.contains('/')) cur.substringBeforeLast('/') else ""
        loadProjectFiles(parent)
    }

    private fun attachmentCacheDir(): File =
        File(getApplication<Application>().cacheDir, "attachment_cache").apply { mkdirs() }

    private fun trimAttachmentCache() {
        val dir = attachmentCacheDir()
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        val total = files.sumOf { it.length() }
        val maxBytes = 48L * 1024L * 1024L
        if (total <= maxBytes) return
        val keep = _state.value.pendingAttachments.map { it.localCachePath }.toSet() +
            listOfNotNull(_state.value.mediaPreviewTarget?.localFilePath)
        var current = total
        for (f in files.sortedBy { it.lastModified() }) {
            if (current <= maxBytes * 3 / 4) break
            if (f.absolutePath in keep) continue
            val len = f.length()
            if (runCatching { f.delete() }.getOrDefault(false)) {
                current -= len
            }
        }
    }

    fun closeMediaPreview() {
        _state.update { it.copy(mediaPreviewTarget = null) }
    }

    fun openCachedFileExternal(file: File) {
        val app = getApplication<Application>()
        FileOpener.openWithExternalApp(app, file).onFailure { err ->
            showToast("无法调用外部应用打开：${err.message}")
        }
    }

    fun shareCachedFile(file: File) {
        val app = getApplication<Application>()
        FileOpener.shareFile(app, file).onFailure { err ->
            showToast("分享文件失败：${err.message}")
        }
    }

    private fun openLocalCachedFile(file: File, displayName: String) {
        if (!file.isFile || file.length() <= 0L) {
            showToast("本地缓存文件已失效，请重试")
            return
        }
        val name = displayName.ifBlank { file.name }
        when {
            FileOpener.isImage(name) || FileOpener.isImage(file.name) -> {
                _state.update {
                    it.copy(mediaPreviewTarget = MediaPreviewTarget.ImagePreview(fileName = name, localFilePath = file.absolutePath))
                }
            }
            FileOpener.isAudio(name) || FileOpener.isAudio(file.name) -> {
                _state.update {
                    it.copy(mediaPreviewTarget = MediaPreviewTarget.AudioPreview(fileName = name, localFilePath = file.absolutePath))
                }
            }
            FileOpener.isTextCode(name) && file.length() <= 512 * 1024L -> {
                viewModelScope.launch {
                    val text = withContext(Dispatchers.IO) {
                        runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                    }
                    if (text != null) {
                        _state.update {
                            it.copy(
                                viewingFilePath = name,
                                viewingFileContent = text,
                                viewingFileEditable = false,
                                viewingFileProject = ""
                            )
                        }
                    } else {
                        openCachedFileExternal(file)
                    }
                }
            }
            else -> {
                openCachedFileExternal(file)
            }
        }
    }

    fun previewPendingAttachment(att: PendingAttachment) {
        val cached = att.localCachePath.takeIf { it.isNotBlank() }?.let { File(it) }
        if (cached != null && cached.isFile && cached.length() > 0L) {
            openLocalCachedFile(cached, att.fileName)
            return
        }
        if (att.remotePath.isNotBlank()) {
            openRemoteFileForPreview(att.remotePath, att.fileName)
            return
        }
        if (att.isUploading) {
            showToast("附件正在准备中，请稍候 1 秒再点击预览")
        } else {
            showToast("暂时无法预览该附件")
        }
    }

    fun openMessageAttachment(att: MessageAttachment) {
        val cached = att.localPath.takeIf { it.isNotBlank() }?.let { File(it) }
        if (cached != null && cached.isFile && cached.length() > 0L) {
            openLocalCachedFile(cached, att.fileName)
            return
        }
        val target = att.remotePath.ifBlank { att.fileName }
        if (target.isBlank()) {
            showToast("该附件缺少可打开的路径")
            return
        }
        openRemoteFileForPreview(target, att.fileName)
    }

    private fun openRemoteFileForPreview(remotePath: String, displayNameHint: String = "") {
        val server = _state.value.activeServer
        if (server == null) {
            showToast("请先连接服务器再打开该文件")
            return
        }
        val label = displayNameHint.ifBlank {
            val rawBase = remotePath.substringBefore('#').substringBefore('?').replace('\\', '/').substringAfterLast('/')
            runCatching { java.net.URLDecoder.decode(rawBase, "UTF-8") }.getOrDefault(rawBase).ifBlank { remotePath }
        }
        val project = _state.value.activeProject
        viewModelScope.launch {
            _state.update { it.copy(downloadingFileName = label) }
            val res = client.downloadRawFile(server, remotePath, project, attachmentCacheDir())
            _state.update { it.copy(downloadingFileName = null) }
            res.onSuccess { localFile ->
                trimAttachmentCache()
                openLocalCachedFile(localFile, label)
            }.onFailure { err ->
                showToast("打开文件失败：${err.message}")
            }
        }
    }

    fun openFile(relPath: String, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        val clean = relPath.trim()
        if (clean.isBlank()) return
        if (FileOpener.isVcd(clean)) {
            openVcdWaveform(clean)
            return
        }
        if (FileOpener.isImage(clean) || FileOpener.isAudio(clean) || !FileOpener.isTextCode(clean)) {
            openRemoteFileForPreview(clean)
            return
        }
        val targetProject = project.ifBlank { _state.value.projects.firstOrNull()?.name ?: "" }
        if (targetProject.isBlank()) {
            openRemoteFileForPreview(clean)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.fetchFileSmart(server, targetProject, clean)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { (resolvedPath, content) ->
                if (_state.value.activeProject.isBlank()) {
                    store.setActiveProject(targetProject)
                    _state.update { it.copy(activeProject = targetProject) }
                }
                _state.update {
                    it.copy(
                        viewingFilePath = resolvedPath,
                        viewingFileContent = content,
                        viewingFileEditable = true,
                        viewingFileProject = targetProject
                    )
                }
            }.onFailure {
                // Fallback to /api/file/raw for cross-project / Windows / absolute / .agy-sync / large text files
                openRemoteFileForPreview(clean)
            }
        }
    }

    fun openFileFromChat(rawPath: String) {
        val clean = rawPath.trim()
        if (clean.isBlank()) return
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            FileOpener.openWebUrl(getApplication(), clean).onFailure { err ->
                showToast("无法打开网页链接：${err.message}")
            }
            return
        }
        if (FileOpener.isVcd(clean)) {
            openVcdWaveform(clean)
            return
        }
        if (FileOpener.isImage(clean) || FileOpener.isAudio(clean) || !FileOpener.isTextCode(clean)) {
            openRemoteFileForPreview(clean)
            return
        }
        openFile(clean)
    }

    fun regenerateAssistantMessage(aiMessage: ChatMessage) {
        if (_state.value.isStreaming) {
            showToast("当前有任务正在输出，请先停止再重新生成")
            return
        }
        val msgs = _state.value.messages
        val idx = msgs.indexOfFirst { it.id == aiMessage.id }
        val prevUser = if (idx > 0) {
            msgs.subList(0, idx).lastOrNull { it.isUser }
        } else {
            msgs.lastOrNull { it.isUser }
        }
        val prompt = prevUser?.text?.trim().orEmpty()
        val prevAtts = prevUser?.attachments.orEmpty()
            .filter { it.remotePath.isNotBlank() }
            .map {
                PendingAttachment(
                    localUri = it.localPath,
                    fileName = it.fileName,
                    remotePath = it.remotePath,
                    localCachePath = it.localPath,
                    isUploading = false
                )
            }
        if (prompt.isBlank() && prevAtts.isEmpty()) {
            showToast("未找到对应的提问内容")
            return
        }
        // Strip leading attachment label if any before re-sending
        val cleanPrompt = prompt.lines().dropWhile { it.startsWith("[已附带") }.joinToString("\n").trim().ifBlank { prompt }
        sendPrompt(cleanPrompt, preResolvedAttachments = prevAtts)
    }

    fun probeLocalTermux() {
        viewModelScope.launch {
            val online = client.probeLocalTermuxGateway()
            _state.update { it.copy(localTermuxOnline = online) }
        }
    }

    fun closeFileViewer() = _state.update {
        it.copy(
            viewingFilePath = null,
            viewingFileContent = null,
            viewingFileEditable = false,
            viewingFileProject = "",
            isSavingFile = false
        )
    }

    fun saveOpenFile(
        relPath: String,
        newContent: String,
        project: String = _state.value.viewingFileProject.ifBlank { _state.value.activeProject }
    ) {
        val server = _state.value.activeServer ?: return
        if (!_state.value.viewingFileEditable) {
            showToast("该文件为只读预览，不支持保存到云端")
            return
        }
        val targetProject = project.ifBlank { _state.value.viewingFileProject }.ifBlank { _state.value.activeProject }
        if (targetProject.isBlank() || relPath.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isSavingFile = true) }
            val res = client.saveFileContent(server, targetProject, relPath, newContent)
            _state.update { it.copy(isSavingFile = false) }
            res.onSuccess {
                _state.update { it.copy(viewingFileContent = newContent) }
                showToast("已保存 $relPath（云端生效，Syncthing 将自动同步）")
                refreshProjectDetails(targetProject)
            }.onFailure { err ->
                showToast("保存失败：${err.message}")
            }
        }
    }

    fun probeTlsFingerprint(url: String, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val res = client.probeTlsFingerprint(url)
            onResult(res)
        }
    }

    fun importCustomFontUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                FontManager.importFontUri(getApplication(), uri)
            }
            res.onSuccess { opt ->
                _state.update { st ->
                    val nextCfg = st.themeConfig.copy(fontFamilyKey = opt.key)
                    store.saveThemeConfig(nextCfg)
                    st.copy(themeConfig = nextCfg, customFontsVersion = st.customFontsVersion + 1)
                }
                showToast("已导入并应用字体：${opt.displayName}")
            }.onFailure { err ->
                showToast(err.message ?: "导入字体失败")
            }
        }
    }

    fun deleteCustomFont(key: String) {
        FontManager.deleteCustomFont(key)
        _state.update { st ->
            val nextCfg = if (st.themeConfig.fontFamilyKey == key) {
                st.themeConfig.copy(fontFamilyKey = "default").also { store.saveThemeConfig(it) }
            } else {
                st.themeConfig
            }
            st.copy(themeConfig = nextCfg, customFontsVersion = st.customFontsVersion + 1)
        }
        showToast("已移除自定义字体")
    }

    fun runQuickShell(command: String, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank() || command.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.runExecCommand(server, project, command)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { out ->
                _state.update { it.copy(execOutputText = "$ $command\n\n$out") }
            }.onFailure { err ->
                _state.update { it.copy(execOutputText = "$ $command\n\n执行失败: ${err.message}") }
            }
        }
    }

    fun closeExecOutput() = _state.update { it.copy(execOutputText = null) }

    fun loadGitBranches(project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.fetchGitBranches(server, project)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { info ->
                _state.update { it.copy(gitBranches = info) }
            }.onFailure { err ->
                showToast(err.message ?: "获取分支失败")
            }
        }
    }

    fun createGitBranch(branchName: String, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        val clean = branchName.trim()
        if (project.isBlank() || clean.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.createGitBranch(server, project, clean)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { msg ->
                showToast("已开新分支并切换：$clean")
                refreshProjects()
                loadGitBranches(project)
                if (msg.isNotBlank() && msg.contains("error", ignoreCase = true)) {
                    _state.update { it.copy(execOutputText = msg) }
                }
            }.onFailure { err ->
                showToast("开分支失败：${err.message}")
            }
        }
    }

    fun checkoutGitBranch(branchName: String, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank() || branchName.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.checkoutGitBranch(server, project, branchName)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess {
                showToast("已切换到分支：$branchName")
                refreshProjects()
                loadGitBranches(project)
            }.onFailure { err ->
                showToast("切换失败：${err.message}")
            }
        }
    }

    fun deleteGitBranch(branchName: String, force: Boolean = false, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank() || branchName.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.deleteGitBranch(server, project, branchName, force)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess {
                showToast("已删除分支：$branchName")
                refreshProjects()
                loadGitBranches(project)
            }.onFailure { err ->
                showToast("删除分支失败：${err.message}")
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            val res = client.deleteConversation(server, conversationId = conversationId)
            res.onSuccess {
                _state.update { st ->
                    val clearedActive = st.activeConversationId == conversationId
                    st.copy(
                        conversations = st.conversations.filterNot { it.conversationId == conversationId },
                        activeConversationId = if (clearedActive) "" else st.activeConversationId,
                        activeConversationTitle = if (clearedActive) "" else st.activeConversationTitle,
                        messages = if (clearedActive) emptyList() else st.messages
                    )
                }
                showToast("已删除该对话")
            }.onFailure { err ->
                showToast(err.message ?: "删除失败")
            }
        }
    }

    fun clearAllConversations() {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            val res = client.deleteConversation(server, clearAll = true)
            res.onSuccess {
                _state.update {
                    it.copy(
                        conversations = emptyList(),
                        activeConversationId = "",
                        activeConversationTitle = "",
                        messages = emptyList(),
                        queuedPrompts = emptyList(),
                        conversationTotalTokens = 0,
                        dismissedCompactBanner = false
                    )
                }
                showToast("已清空当前服务器的所有历史对话")
            }.onFailure { err ->
                showToast(err.message ?: "清空失败")
            }
        }
    }

    fun refreshConversations() {
        val server = _state.value.activeServer ?: return
        lastConversationsRefreshMs = System.currentTimeMillis()
        viewModelScope.launch {
            val res = client.fetchConversations(server, "")
            res.onSuccess { list ->
                _state.update { st ->
                    val activeId = st.activeConversationId
                    val matchedTitle = if (activeId.isNotBlank()) {
                        list.firstOrNull { it.conversationId == activeId }?.title?.trim().orEmpty()
                    } else ""
                    st.copy(
                        conversations = list,
                        activeConversationTitle = if (matchedTitle.isNotBlank()) matchedTitle else st.activeConversationTitle
                    )
                }
            }
        }
    }

    fun refreshConversationsIfStale() {
        val now = System.currentTimeMillis()
        if (_state.value.conversations.isEmpty() || now - lastConversationsRefreshMs > 18_000L) {
            refreshConversations()
        }
    }

    fun startNewConversation() {
        val hadQueue = _state.value.queuedPrompts.isNotEmpty()
        streamJob?.cancel()
        val nextDraft = saveCurrentDraftAndLoad("")
        _state.update {
            it.copy(
                activeConversationId = "",
                activeParentConversationId = "",
                activeConversationTitle = "",
                activeConversationSource = "",
                messages = emptyList(),
                queuedPrompts = emptyList(),
                conversationTotalTokens = 0,
                dismissedCompactBanner = false,
                isStreaming = false,
                isReconnectingStream = false,
                activeRunId = "",
                pendingPermission = null,
                pendingElicitation = null,
                dismissedLocalElicitationId = "",
                composerDraft = nextDraft
            )
        }
        if (hadQueue) showToast("已清空上一对话的待发队列")
    }

    fun startNewConversationInProject(projectName: String) {
        val hadQueue = _state.value.queuedPrompts.isNotEmpty()
        streamJob?.cancel()
        store.setActiveProject(projectName)
        val nextDraft = saveCurrentDraftAndLoad("")
        _state.update {
            it.copy(
                activeProject = projectName,
                activeConversationId = "",
                activeParentConversationId = "",
                activeConversationTitle = "",
                activeConversationSource = "",
                messages = emptyList(),
                queuedPrompts = emptyList(),
                conversationTotalTokens = 0,
                dismissedCompactBanner = false,
                isStreaming = false,
                isReconnectingStream = false,
                activeRunId = "",
                pendingPermission = null,
                pendingElicitation = null,
                dismissedLocalElicitationId = "",
                composerDraft = nextDraft
            )
        }
        if (hadQueue) showToast("已清空上一对话的待发队列")
        if (projectName.isNotBlank()) {
            refreshProjectDetails(projectName)
        }
    }

    fun resumeConversation(item: ConversationItem) {
        val cur = _state.value
        if (
            item.conversationId.isNotBlank() &&
            item.conversationId == cur.activeConversationId &&
            (cur.messages.isNotEmpty() || cur.isStreaming || cur.isLoadingMessages)
        ) {
            return
        }
        val hadQueue = _state.value.queuedPrompts.isNotEmpty()
        val server = _state.value.activeServer
        val targetProject = if (item.project == "(workspace)") "" else item.project
        if (targetProject != _state.value.activeProject) {
            store.setActiveProject(targetProject)
        }
        streamJob?.cancel()
        val nextDraft = saveCurrentDraftAndLoad(item.conversationId)
        _state.update {
            it.copy(
                activeProject = targetProject,
                activeConversationId = item.conversationId,
                activeParentConversationId = item.parentConversationId,
                activeConversationTitle = item.title,
                activeConversationSource = item.source,
                messages = emptyList(),
                queuedPrompts = emptyList(),
                conversationTotalTokens = 0,
                dismissedCompactBanner = false,
                isStreaming = false,
                isReconnectingStream = false,
                activeRunId = "",
                pendingPermission = null,
                pendingElicitation = null,
                dismissedLocalElicitationId = "",
                composerDraft = nextDraft,
                isLoadingMessages = true
            )
        }
        if (targetProject.isNotBlank()) {
            refreshProjectFileIndex(targetProject)
        }
        if (hadQueue) showToast("切换对话，已清空待发队列")
        if (server == null) {
            _state.update { it.copy(isLoadingMessages = false) }
            return
        }
        viewModelScope.launch {
            val res = client.fetchConversationMessages(server, item.conversationId)
            res.onSuccess { (src, loaded) ->
                if (_state.value.activeConversationId != item.conversationId) return@onSuccess
                val resolvedSource = src.ifBlank { item.source }
                val finalMsgs = if (loaded.isNotEmpty()) {
                    loaded
                } else {
                    listOf(
                        ChatMessage(
                            isUser = false,
                            text = "已定位到历史对话：**${item.title}**\n\n${item.lastResponse.ifBlank { item.lastPrompt }}",
                            meta = "发送新消息即可继续对话"
                        )
                    )
                }
                val loadedTokens = finalMsgs.maxOfOrNull { it.tokenCount } ?: 0
                _state.update {
                    it.copy(
                        activeConversationSource = resolvedSource,
                        messages = finalMsgs,
                        conversationTotalTokens = loadedTokens,
                        isLoadingMessages = false
                    )
                }
                // Check if this conversation currently has a live running task on the server -> auto-reattach stream & popups!
                val activeRun = client.fetchActiveRuns(server).firstOrNull {
                    !it.done && it.conversationId == item.conversationId
                }
                if (activeRun != null && _state.value.activeConversationId == item.conversationId && !_state.value.isStreaming) {
                    reattachActiveRun(server, activeRun.runId, targetProject)
                }
            }.onFailure {
                if (_state.value.activeConversationId != item.conversationId) return@onFailure
                _state.update {
                    it.copy(
                        messages = listOf(
                            ChatMessage(
                                isUser = false,
                                text = "已恢复历史对话：**${item.title}**\n\n上轮内容：${item.lastResponse.ifBlank { item.lastPrompt }}",
                                meta = "共 ${item.turns} 轮 · 发送新消息即可继续"
                            )
                        ),
                        isLoadingMessages = false
                    )
                }
            }
        }
    }

    /**
     * Create a clean Desktop-style child sub-branch under the root main conversation:
     * ZERO duplicated history bubbles stored on disk; parent context is bridged silently on turn 1.
     */
    fun forkCurrentConversation(branchTitle: String) {
        val server = _state.value.activeServer ?: return
        val curId = _state.value.activeConversationId
        if (curId.isBlank()) {
            showToast("请先发送至少一条消息再开启子分支对话")
            return
        }
        val parentId = _state.value.activeParentConversationId.ifBlank { curId }
        val proj = _state.value.activeProject.ifBlank { "(workspace)" }
        viewModelScope.launch {
            val res = client.forkConversation(server, parentId, proj, branchTitle.trim(), mode = "branch")
            res.onSuccess { (branchItem, msgs) ->
                val nextDraft = saveCurrentDraftAndLoad(branchItem.conversationId)
                _state.update { st ->
                    st.copy(
                        conversations = listOf(branchItem) + st.conversations.filterNot { it.conversationId == branchItem.conversationId },
                        activeConversationId = branchItem.conversationId,
                        activeParentConversationId = branchItem.parentConversationId,
                        activeConversationTitle = branchItem.title,
                        activeConversationSource = "branch",
                        messages = msgs,
                        composerDraft = nextDraft
                    )
                }
                showToast("已创建子分支：${branchItem.title}")
            }.onFailure { err ->
                showToast(err.message ?: "创建分支失败")
            }
        }
    }

    /**
     * Fork the current conversation (up to an optional message ID) into a standalone top-level main
     * conversation in the current workspace/project — NEVER nested under the original and NEVER copying
     * child branches, matching Antigravity Desktop's Fork Conversation behavior.
     */
    fun forkAsStandaloneConversation(upToMessageId: String = "", customTitle: String = "") {
        val server = _state.value.activeServer ?: return
        val curId = _state.value.activeConversationId
        if (curId.isBlank()) {
            showToast("请先发送至少一条消息再分叉对话")
            return
        }
        val proj = _state.value.activeProject.ifBlank { "(workspace)" }
        val baseTitle = _state.value.activeConversationTitle.trim()
        val finalTitle = customTitle.trim().ifBlank {
            if (baseTitle.isNotBlank()) "分叉 · ${baseTitle.take(18)}" else ""
        }
        viewModelScope.launch {
            val res = client.forkConversation(
                server = server,
                parentConversationId = curId,
                project = proj,
                title = finalTitle,
                mode = "standalone",
                upToMessageId = upToMessageId
            )
            res.onSuccess { (forkItem, msgs) ->
                val nextDraft = saveCurrentDraftAndLoad(forkItem.conversationId)
                _state.update { st ->
                    st.copy(
                        conversations = listOf(forkItem) + st.conversations.filterNot { it.conversationId == forkItem.conversationId },
                        activeConversationId = forkItem.conversationId,
                        activeParentConversationId = "",
                        activeConversationTitle = forkItem.title,
                        activeConversationSource = forkItem.source.ifBlank { "pocket" },
                        messages = msgs,
                        composerDraft = nextDraft
                    )
                }
                showToast("已分叉为新主对话：${forkItem.title}")
            }.onFailure { err ->
                showToast(err.message ?: "分叉对话失败")
            }
        }
    }

    fun mergeCurrentBranchIntoParent() {
        val server = _state.value.activeServer ?: return
        val branchId = _state.value.activeConversationId
        val parentId = _state.value.activeParentConversationId
        if (branchId.isBlank() || parentId.isBlank()) {
            showToast("当前不在分支对话中")
            return
        }
        val branchTitle = _state.value.activeConversationTitle.ifBlank { "分支" }
        val parentItem = _state.value.conversations.firstOrNull { it.conversationId == parentId }
        viewModelScope.launch {
            val res = client.mergeBranchConversation(server, branchId, parentId, branchTitle)
            res.onSuccess { mergePrompt ->
                if (parentItem != null) {
                    resumeConversation(parentItem)
                } else {
                    _state.update {
                        it.copy(
                            activeConversationId = parentId,
                            activeParentConversationId = "",
                            activeConversationTitle = "主对话"
                        )
                    }
                }
                // Wait briefly for parent messages then send merge summary directly into main conversation
                kotlinx.coroutines.delay(450)
                if (mergePrompt.isNotBlank()) {
                    sendPrompt(mergePrompt, preResolvedAttachments = emptyList())
                }
                showToast("已将分支「$branchTitle」结论合并回主对话")
            }.onFailure { err ->
                showToast(err.message ?: "合并分支失败")
            }
        }
    }

    fun consumePendingPromptDraft() {
        _state.update { it.copy(pendingPromptDraft = null) }
    }

    fun setPromptDraft(text: String) {
        _state.update { it.copy(pendingPromptDraft = text) }
    }

    fun addCustomSlashPrompt(command: String, label: String, prompt: String) {
        val cleanCmd = if (command.trim().startsWith("/")) command.trim() else "/${command.trim()}"
        val item = SlashPrompt(command = cleanCmd, label = label.trim().ifBlank { cleanCmd }, prompt = prompt.trim(), isBuiltIn = false)
        val updated = listOf(item) + _state.value.slashPrompts
        store.saveCustomSlashPrompts(updated)
        _state.update { it.copy(slashPrompts = updated) }
        showToast("已添加快捷指令 $cleanCmd")
    }

    fun deleteCustomSlashPrompt(id: String) {
        val updated = _state.value.slashPrompts.filterNot { it.id == id && !it.isBuiltIn }
        store.saveCustomSlashPrompts(updated)
        _state.update { it.copy(slashPrompts = updated) }
        showToast("已删除自定义指令")
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        val server = _state.value.activeServer ?: return
        searchJob = viewModelScope.launch {
            delay(240)
            _state.update { it.copy(isSearching = true) }
            val res = client.searchConversations(server, trimmed)
            res.onSuccess { hits ->
                _state.update { it.copy(searchResults = hits, isSearching = false) }
            }.onFailure {
                // Fallback local title search if remote server hasn't upgraded yet
                val local = _state.value.conversations
                    .filter { it.title.contains(trimmed, ignoreCase = true) || it.project.contains(trimmed, ignoreCase = true) }
                    .take(20)
                    .map { SearchHit(it, it.lastPrompt.ifBlank { it.title }) }
                _state.update { it.copy(searchResults = local, isSearching = false) }
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _state.update { it.copy(searchQuery = "", searchResults = emptyList(), isSearching = false) }
    }

    private val maxPendingAttachments = 5

    fun attachImageUri(uri: Uri, fileName: String = "photo.jpg") {
        val server = _state.value.activeServer
        if (server == null) {
            showToast("请先连接服务器再上传图片")
            return
        }
        if (_state.value.pendingAttachments.size >= maxPendingAttachments) {
            showToast("单条消息最多附带 $maxPendingAttachments 个附件，请先发送或移除部分附件")
            return
        }
        val targetServerId = server.id
        val pending = PendingAttachment(
            localUri = uri.toString(),
            fileName = fileName,
            isUploading = true
        )
        val attId = pending.id
        _state.update {
            it.copy(pendingAttachments = it.pendingAttachments + pending)
        }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching {
                    val cr = getApplication<Application>().contentResolver
                    val orig = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
                    val maxEdge = 1600
                    val scaled = if (orig.width > maxEdge || orig.height > maxEdge) {
                        val ratio = maxEdge.toFloat() / maxOf(orig.width, orig.height).toFloat()
                        Bitmap.createScaledBitmap(orig, (orig.width * ratio).toInt().coerceAtLeast(1), (orig.height * ratio).toInt().coerceAtLeast(1), true)
                    } else {
                        orig
                    }
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 86, baos)
                    if (scaled !== orig) scaled.recycle()
                    orig.recycle()
                    val jpegBytes = baos.toByteArray()
                    val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_").let {
                        if (it.contains('.')) it else "$it.jpg"
                    }
                    val cacheFile = File(attachmentCacheDir(), "pre_${System.currentTimeMillis()}_$safeName")
                    cacheFile.writeBytes(jpegBytes)
                    trimAttachmentCache()
                    Base64.encodeToString(jpegBytes, Base64.NO_WRAP) to cacheFile.absolutePath
                }.getOrNull()
            }
            if (prepared == null) {
                _state.update { st -> st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == attId }) }
                showToast("读取图片失败")
                return@launch
            }
            val (encoded, cachedPath) = prepared
            // Make local preview available immediately even while upload is still in flight!
            _state.update { st ->
                st.copy(
                    pendingAttachments = st.pendingAttachments.map { att ->
                        if (att.id == attId) att.copy(localCachePath = cachedPath) else att
                    }
                )
            }
            val uploadRes = client.uploadImageBase64(server, fileName, encoded)
            uploadRes.onSuccess { remotePath ->
                if (_state.value.activeServerId != targetServerId) return@onSuccess
                _state.update { st ->
                    st.copy(
                        pendingAttachments = st.pendingAttachments.map { att ->
                            if (att.id == attId) att.copy(remotePath = remotePath, localCachePath = cachedPath, isUploading = false) else att
                        }
                    )
                }
                val count = _state.value.pendingAttachments.size
                if (count > 1) {
                    showToast("图片已添加（当前共 $count 个附件），点附件条可预览")
                } else {
                    showToast("图片已就绪，点击附件条可预览，或直接发送")
                }
            }.onFailure { err ->
                _state.update { st -> st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == attId }) }
                showToast(err.message ?: "图片上传失败")
            }
        }
    }

    fun attachAnyFileUri(uri: Uri) {
        val server = _state.value.activeServer
        if (server == null) {
            showToast("请先连接服务器再上传文件")
            return
        }
        val app = getApplication<Application>()
        val resolvedName = runCatching {
            app.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "file_${System.currentTimeMillis() % 10000}.bin"

        val lower = resolvedName.lowercase()
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")) {
            attachImageUri(uri, resolvedName)
            return
        }

        if (_state.value.pendingAttachments.size >= maxPendingAttachments) {
            showToast("单条消息最多附带 $maxPendingAttachments 个附件，请先发送或移除部分附件")
            return
        }
        val targetServerId = server.id
        val pending = PendingAttachment(
            localUri = uri.toString(),
            fileName = resolvedName,
            isUploading = true
        )
        val attId = pending.id
        _state.update {
            it.copy(pendingAttachments = it.pendingAttachments + pending)
        }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    if (bytes.size > 10 * 1024 * 1024) return@runCatching ("TOO_LARGE" to "")
                    val safeName = resolvedName.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_")
                    val cacheFile = File(attachmentCacheDir(), "pre_${System.currentTimeMillis()}_$safeName")
                    cacheFile.writeBytes(bytes)
                    trimAttachmentCache()
                    Base64.encodeToString(bytes, Base64.NO_WRAP) to cacheFile.absolutePath
                }.getOrNull()
            }
            if (prepared?.first == "TOO_LARGE") {
                _state.update { st -> st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == attId }) }
                showToast("单个附件不能超过 10MB")
                return@launch
            }
            if (prepared == null || prepared.first.isBlank()) {
                _state.update { st -> st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == attId }) }
                showToast("读取文件失败")
                return@launch
            }
            val (encoded, cachedPath) = prepared
            _state.update { st ->
                st.copy(
                    pendingAttachments = st.pendingAttachments.map { att ->
                        if (att.id == attId) att.copy(localCachePath = cachedPath) else att
                    }
                )
            }
            val uploadRes = client.uploadImageBase64(server, resolvedName, encoded)
            uploadRes.onSuccess { remotePath ->
                if (_state.value.activeServerId != targetServerId) return@onSuccess
                _state.update { st ->
                    st.copy(
                        pendingAttachments = st.pendingAttachments.map { att ->
                            if (att.id == attId) att.copy(remotePath = remotePath, localCachePath = cachedPath, isUploading = false) else att
                        }
                    )
                }
                val count = _state.value.pendingAttachments.size
                if (count > 1) {
                    showToast("文件已添加：$resolvedName（当前共 $count 个附件）")
                } else {
                    showToast("文件已就绪：$resolvedName，点附件条可预览")
                }
            }.onFailure { err ->
                _state.update { st -> st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == attId }) }
                showToast(err.message ?: "文件上传失败")
            }
        }
    }

    fun removePendingAttachment(id: String) {
        _state.update { st ->
            st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == id })
        }
    }

    fun clearPendingAttachments() {
        _state.update { it.copy(pendingAttachments = emptyList()) }
    }

    fun attachRecordedAudio(file: File, durationSec: Int) {
        val server = _state.value.activeServer
        if (server == null) {
            runCatching { file.delete() }
            showToast("请先连接服务器再上传语音")
            return
        }
        if (_state.value.pendingAttachments.size >= maxPendingAttachments) {
            runCatching { file.delete() }
            showToast("单条消息最多附带 $maxPendingAttachments 个附件，请先发送或移除部分附件")
            return
        }
        val targetServerId = server.id
        val displayName = "语音_${durationSec}s.m4a"
        // Keep recorded audio locally in attachment_cache immediately so user can tap & replay BEFORE sending!
        val cachedVoiceFile = runCatching {
            val dst = File(attachmentCacheDir(), "pre_${System.currentTimeMillis()}_voice_${durationSec}s.m4a")
            if (!file.renameTo(dst)) {
                file.copyTo(dst, overwrite = true)
                runCatching { file.delete() }
            }
            dst
        }.getOrElse { file }

        val pending = PendingAttachment(
            localUri = cachedVoiceFile.absolutePath,
            fileName = displayName,
            localCachePath = cachedVoiceFile.absolutePath,
            durationSec = durationSec,
            isUploading = true
        )
        val attId = pending.id
        _state.update {
            it.copy(pendingAttachments = it.pendingAttachments + pending)
        }
        viewModelScope.launch {
            val encoded = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = cachedVoiceFile.readBytes()
                    trimAttachmentCache()
                    Base64.encodeToString(bytes, Base64.NO_WRAP)
                }.getOrNull()
            }
            if (encoded.isNullOrBlank()) {
                _state.update { st -> st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == attId }) }
                showToast("读取录音文件失败")
                return@launch
            }
            val uploadRes = client.uploadImageBase64(server, "voice_${System.currentTimeMillis() % 100000}.m4a", encoded)
            uploadRes.onSuccess { remotePath ->
                if (_state.value.activeServerId != targetServerId) return@onSuccess
                _state.update { st ->
                    st.copy(
                        pendingAttachments = st.pendingAttachments.map { att ->
                            if (att.id == attId) att.copy(remotePath = remotePath, isUploading = false) else att
                        }
                    )
                }
                val count = _state.value.pendingAttachments.size
                if (count > 1) {
                    showToast("语音（${durationSec}s）已添加（共 $count 个附件），点语音条可试听")
                } else {
                    showToast("语音（${durationSec}s）已就绪，点语音条可先试听，满意再发")
                }
            }.onFailure { err ->
                _state.update { st -> st.copy(pendingAttachments = st.pendingAttachments.filterNot { it.id == attId }) }
                showToast(err.message ?: "语音上传失败")
            }
        }
    }

    fun openVcdWaveform(relPath: String) {
        val server = _state.value.activeServer ?: return
        val project = _state.value.activeProject
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingVcd = true, viewingVcd = null) }
            val res = client.fetchVcdWaveform(server, project, relPath)
            res.onSuccess { data ->
                _state.update { it.copy(isLoadingVcd = false, viewingVcd = data) }
            }.onFailure { err ->
                _state.update { it.copy(isLoadingVcd = false) }
                showToast(err.message ?: "读取 VCD 波形失败")
            }
        }
    }

    fun closeVcdWaveform() {
        _state.update { it.copy(viewingVcd = null, isLoadingVcd = false) }
    }

    fun runStreamingTerminal(command: String) {
        val server = _state.value.activeServer ?: return
        val project = _state.value.activeProject
        val cmd = command.trim()
        if (project.isBlank() || cmd.isBlank()) return
        terminalJob?.cancel()
        _state.update {
            it.copy(
                terminalRunning = true,
                terminalRunId = "",
                terminalCommand = cmd,
                terminalLines = listOf("$ $cmd")
            )
        }
        terminalJob = viewModelScope.launch {
            client.streamShellExec(
                server = server,
                project = project,
                command = cmd,
                onStarted = { runId ->
                    _state.update { it.copy(terminalRunId = runId) }
                },
                onLogLine = { line ->
                    _state.update { st ->
                        val next = (st.terminalLines + line).takeLast(500)
                        st.copy(terminalLines = next)
                    }
                },
                onDone = { rc ->
                    _state.update { st ->
                        st.copy(
                            terminalRunning = false,
                            terminalRunId = "",
                            terminalLines = (st.terminalLines + "— 退出码: $rc —").takeLast(500)
                        )
                    }
                    refreshProjects()
                },
                onError = { err ->
                    _state.update { st ->
                        st.copy(
                            terminalRunning = false,
                            terminalRunId = "",
                            terminalLines = (st.terminalLines + "[错误] $err").takeLast(500)
                        )
                    }
                }
            )
            if (_state.value.terminalRunning) {
                _state.update { it.copy(terminalRunning = false, terminalRunId = "") }
            }
        }
    }

    fun stopStreamingTerminal() {
        val server = _state.value.activeServer
        val runId = _state.value.terminalRunId
        if (server != null && runId.isNotBlank()) {
            viewModelScope.launch { client.cancelRun(server, runId) }
        }
        terminalJob?.cancel()
        _state.update { st ->
            st.copy(
                terminalRunning = false,
                terminalRunId = "",
                terminalLines = st.terminalLines + "^C 已中止命令"
            )
        }
    }

    fun clearTerminalLines() {
        _state.update { it.copy(terminalLines = emptyList(), terminalCommand = "") }
    }

    fun enqueuePrompt(promptText: String) {
        val trimmed = promptText.trim()
        val pending = _state.value.pendingAttachments
        if (pending.any { it.isUploading }) {
            showToast("还有附件正在上传中，请稍候 1 秒")
            return
        }
        val readyAtts = pending.filter { it.remotePath.isNotBlank() }
        if (trimmed.isEmpty() && readyAtts.isEmpty()) return

        if (!_state.value.isStreaming) {
            sendPrompt(promptText)
            return
        }
        if (_state.value.queuedPrompts.size >= 5) {
            showToast("待发队列最多 5 条，请先等前序任务完成或清理队列")
            return
        }

        val item = QueuedPrompt(
            text = trimmed,
            attachments = readyAtts,
            mode = _state.value.agentMode
        )
        _state.update {
            it.copy(
                queuedPrompts = it.queuedPrompts + item,
                pendingAttachments = emptyList()
            )
        }
        showToast("已加入待发队列（第 ${_state.value.queuedPrompts.size} 条）")
    }

    fun removeQueuedPrompt(id: String) {
        _state.update { st ->
            st.copy(queuedPrompts = st.queuedPrompts.filterNot { it.id == id })
        }
    }

    fun clearQueuedPrompts() {
        if (_state.value.queuedPrompts.isEmpty()) return
        _state.update { it.copy(queuedPrompts = emptyList()) }
        showToast("已清空待发队列")
    }

    fun runNextQueuedPrompt() {
        if (_state.value.isStreaming) return
        val next = _state.value.queuedPrompts.firstOrNull() ?: return
        _state.update { it.copy(queuedPrompts = it.queuedPrompts.drop(1)) }
        sendPrompt(
            promptText = next.text,
            preResolvedAttachments = next.attachments,
            modeOverride = next.mode.ifBlank { null }
        )
    }

    fun sendQueuedNow(id: String) {
        val target = _state.value.queuedPrompts.firstOrNull { it.id == id } ?: return
        _state.update { st ->
            st.copy(queuedPrompts = st.queuedPrompts.filterNot { it.id == id })
        }
        if (_state.value.isStreaming) {
            cancelActiveRun(silent = true)
        }
        sendPrompt(
            promptText = target.text,
            preResolvedAttachments = target.attachments,
            modeOverride = target.mode.ifBlank { null }
        )
    }

    fun executeApprovedPlan() {
        setAgentMode("auto")
        val execPrompt = "请按上面刚确认的方案开始实施改动；完成后简明总结改动文件与验证结果。"
        if (_state.value.isStreaming) {
            enqueuePrompt(execPrompt)
        } else {
            sendPrompt(execPrompt, preResolvedAttachments = emptyList(), modeOverride = "auto")
        }
    }

    fun requestPlanRevision() {
        setPromptDraft("基于上面的方案，我想调整：")
    }

    fun dismissCompactBanner() {
        _state.update { it.copy(dismissedCompactBanner = true) }
    }

    fun summarizeAndStartNewConversation() {
        if (_state.value.isStreaming) {
            showToast("当前任务执行中，请完成后再压缩开启新对话")
            return
        }
        val history = _state.value.messages.filter { it.text.isNotBlank() }
        if (history.isEmpty()) {
            showToast("当前对话暂无可总结内容")
            return
        }
        val titleHint = _state.value.activeConversationTitle.ifBlank { "上一对话" }
        val excerpt = buildString {
            history.takeLast(8).forEach { m ->
                val role = if (m.isUser) "用户" else "助手"
                val snippet = m.text.replace(Regex("\\s+"), " ").take(420)
                append("[$role]: $snippet\n")
            }
        }.trim()
        startNewConversation()
        val handoffPrompt = buildString {
            append("【跨对话精炼交接】我从较长的旧对话「$titleHint」切到新对话以节省上下文额度。以下是最近几轮的核心上下文：\n\n")
            append(excerpt)
            append("\n\n请先用 3-5 条要点简要复述当前已完成项与待办，然后等待我发下一步指令（本轮暂不改文件）。")
        }
        sendPrompt(handoffPrompt, preResolvedAttachments = emptyList(), modeOverride = "plan")
    }

    private fun expandContextMentions(rawPrompt: String): String {
        if (!rawPrompt.contains("@")) return rawPrompt
        val notes = mutableListOf<String>()
        if (rawPrompt.contains("@git-diff")) {
            notes.add("- 用户引用了 @git-diff：请先执行只读命令 `git diff` 查看当前未提交改动后再回答。")
        }
        if (rawPrompt.contains("@git-status")) {
            notes.add("- 用户引用了 @git-status：请先执行只读命令 `git status --short` 查看改动文件清单。")
        }
        if (rawPrompt.contains("@recent-vcd")) {
            val vcd = _state.value.projectFileIndex.firstOrNull { it.endsWith(".vcd", ignoreCase = true) }
            if (vcd != null) {
                notes.add("- 用户引用了 @recent-vcd：对应最新仿真波形文件路径为 `$vcd`。")
            } else {
                notes.add("- 用户引用了 @recent-vcd：请先在项目目录查找最新的 `.vcd` 仿真波形文件。")
            }
        }
        return if (notes.isEmpty()) rawPrompt else "${rawPrompt}\n\n[上下文引用补充]\n${notes.joinToString("\n")}"
    }

    fun sendPrompt(
        promptText: String,
        preResolvedAttachments: List<PendingAttachment>? = null,
        modeOverride: String? = null
    ) {
        val trimmed = promptText.trim()
        val atts = preResolvedAttachments ?: _state.value.pendingAttachments
        if (atts.any { it.isUploading }) {
            showToast("还有附件正在上传中，请稍候 1 秒")
            return
        }
        val readyAtts = atts.filter { it.remotePath.isNotBlank() }
        if ((trimmed.isEmpty() && readyAtts.isEmpty()) || _state.value.isStreaming) return
        val server = _state.value.activeServer
        if (server == null || server.baseUrl.isBlank()) {
            showToast("请先到「服务器」页配置服务器地址与密钥")
            return
        }

        val msgAttachments = readyAtts.map { att ->
            MessageAttachment(
                fileName = att.fileName,
                remotePath = att.remotePath,
                localPath = att.localCachePath
            )
        }
        val effectiveDisplay = if (msgAttachments.isNotEmpty()) {
            trimmed
        } else {
            trimmed
        }
        val attachmentPaths = readyAtts.map { it.remotePath }
        // Keep prompt empty when only voice/attachments are sent so the server builds the AI instruction
        // internally without polluting conversation titles or previews with boilerplate text!
        val effectivePrompt = if (trimmed.isNotBlank()) expandContextMentions(trimmed) else ""

        val project = _state.value.activeProject
        val convId = _state.value.activeConversationId
        val convSource = _state.value.activeConversationSource
        val model = _state.value.selectedModel
        val mode = modeOverride?.takeIf { it.isNotBlank() } ?: _state.value.agentMode

        val userMsg = ChatMessage(isUser = true, text = effectiveDisplay, attachments = msgAttachments)
        val assistantMsgId = java.util.UUID.randomUUID().toString()
        val placeholder = ChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            isStreaming = true,
            mode = mode
        )

        _state.update {
            it.copy(
                activeConversationTitle = it.activeConversationTitle.ifBlank {
                    trimmed.ifBlank { readyAtts.firstOrNull()?.fileName ?: "新对话" }.take(28)
                },
                messages = it.messages + userMsg + placeholder,
                pendingAttachments = if (preResolvedAttachments == null) emptyList() else it.pendingAttachments,
                isStreaming = true,
                isReconnectingStream = false,
                activeRunId = "",
                pendingPermission = null,
                isSubmittingPermission = false,
                pendingElicitation = null,
                isSubmittingElicitation = false
            )
        }

        // Start background Foreground Service so locking screen or switching apps won't drop SSE!
        launchStreamCollector(
            server = server,
            project = project,
            assistantMsgId = assistantMsgId,
            initialRunId = ""
        ) { onEvent ->
            client.streamChat(
                server = server,
                project = project,
                prompt = effectivePrompt,
                conversationId = convId,
                conversationSource = convSource,
                model = model,
                mode = mode,
                attachments = attachmentPaths,
                onEvent = onEvent
            )
        }
    }

    private fun reattachActiveRun(server: ServerProfile, runId: String, project: String) {
        val assistantMsgId = java.util.UUID.randomUUID().toString()
        val placeholder = ChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            isStreaming = true,
            meta = "已自动重连后台任务...",
            mode = _state.value.agentMode
        )
        _state.update {
            it.copy(
                messages = it.messages + placeholder,
                isStreaming = true,
                isReconnectingStream = true,
                activeRunId = runId,
                pendingPermission = null,
                isSubmittingPermission = false,
                pendingElicitation = null,
                isSubmittingElicitation = false
            )
        }
        launchStreamCollector(
            server = server,
            project = project,
            assistantMsgId = assistantMsgId,
            initialRunId = runId
        ) { onEvent ->
            client.resumeChatStream(
                server = server,
                runId = runId,
                afterSeq = 0,
                onEvent = onEvent
            )
        }
    }

    private fun launchStreamCollector(
        server: ServerProfile,
        project: String,
        assistantMsgId: String,
        initialRunId: String,
        initialStreamCall: suspend ((StreamEvent) -> Unit) -> Unit
    ) {
        val appCtx = getApplication<Application>()
        val notifTitle = "Antigravity · ${project.ifBlank { server.name }}"
        AgentRunService.start(appCtx, notifTitle, "正在思考并执行你的指令...")

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val stderrBuffer = StringBuilder()
            var finished = false
            var currentRunId = initialRunId
            var lastSeq = 0
            var disconnectedReason = ""
            var canResume = false
            val deltaLock = Any()
            val pendingDelta = StringBuilder()
            var flushScheduled = false

            fun flushPendingDelta() {
                synchronized(deltaLock) {
                    flushScheduled = false
                    if (pendingDelta.isNotEmpty()) {
                        val chunk = pendingDelta.toString()
                        pendingDelta.setLength(0)
                        updateAssistantMessage(assistantMsgId) { msg ->
                            msg.copy(text = msg.text + chunk)
                        }
                    }
                }
            }

            fun enqueueTextDelta(delta: String) {
                if (delta.isEmpty()) return
                val shouldLaunch = synchronized(deltaLock) {
                    pendingDelta.append(delta)
                    if (!flushScheduled) {
                        flushScheduled = true
                        true
                    } else false
                }
                if (shouldLaunch) {
                    launch {
                        delay(48L)
                        flushPendingDelta()
                    }
                }
            }

            fun processEvent(event: StreamEvent) {
                if (event.seq > 0) {
                    if (event.seq <= lastSeq && event !is StreamEvent.Done) return // de-duplicate replayed seqs
                    lastSeq = event.seq
                }
                if (_state.value.isReconnectingStream) {
                    _state.update { it.copy(isReconnectingStream = false) }
                }
                when (event) {
                    is StreamEvent.RunStarted -> {
                        currentRunId = event.runId
                        _state.update { it.copy(activeRunId = event.runId) }
                        if (event.planSoftGuard || event.checkpointRef.isNotBlank()) {
                            updateAssistantMessage(assistantMsgId) { msg ->
                                msg.copy(
                                    planSoftGuard = msg.planSoftGuard || event.planSoftGuard,
                                    checkpointRef = event.checkpointRef.ifBlank { msg.checkpointRef },
                                    checkpointKind = event.checkpointKind.ifBlank { msg.checkpointKind },
                                    checkpointProject = event.checkpointProject.ifBlank { msg.checkpointProject }
                                )
                            }
                        }
                    }
                    is StreamEvent.AgyEvent -> {
                        handleAgyJsonEvent(
                            msgId = assistantMsgId,
                            json = event.json,
                            onTextDelta = ::enqueueTextDelta,
                            onFlushText = ::flushPendingDelta
                        )
                    }
                    is StreamEvent.StderrLine -> {
                        if (stderrBuffer.length < 2000) {
                            stderrBuffer.append(event.text).append('\n')
                        }
                        if (event.text.startsWith("[模型切换提示]")) {
                            showToast(event.text.removePrefix("[模型切换提示]").trim())
                        }
                    }
                    is StreamEvent.RawLine -> {
                        enqueueTextDelta(event.text + "\n")
                    }
                    is StreamEvent.PermissionRequest -> {
                        flushPendingDelta()
                        _state.update {
                            it.copy(
                                pendingPermission = event.request,
                                isSubmittingPermission = false
                            )
                        }
                        val preview = event.request.command.ifBlank {
                            event.request.targetPath.ifBlank { event.request.title }
                        }.take(70)
                        AgentRunService.update(appCtx, "⚠️ 需要你的审批放行", preview)
                        AgentRunService.alertActionNeeded(appCtx, "⚠️ Antigravity 需要你放行确认", preview)
                    }
                    is StreamEvent.PermissionResolved -> {
                        _state.update { st ->
                            if (st.pendingPermission?.requestId == event.requestId) {
                                st.copy(pendingPermission = null, isSubmittingPermission = false)
                            } else st
                        }
                        AgentRunService.clearActionAlert(appCtx)
                        AgentRunService.update(appCtx, notifTitle, "已审批，继续执行中...")
                    }
                    is StreamEvent.ElicitationRequest -> {
                        flushPendingDelta()
                        _state.update {
                            it.copy(
                                pendingElicitation = event.request,
                                isSubmittingElicitation = false
                            )
                        }
                        val preview = event.request.message.ifBlank {
                            event.request.fields.firstOrNull()?.title ?: "点击选择方案继续执行"
                        }.take(70)
                        AgentRunService.update(appCtx, "❓ AI 需要你做选择", preview)
                        AgentRunService.alertActionNeeded(appCtx, "❓ Antigravity 等你做选择", preview)
                    }
                    is StreamEvent.ElicitationResolved -> {
                        _state.update { st ->
                            if (st.pendingElicitation?.requestId == event.requestId) {
                                st.copy(pendingElicitation = null, isSubmittingElicitation = false)
                            } else st
                        }
                        AgentRunService.clearActionAlert(appCtx)
                        AgentRunService.update(appCtx, notifTitle, "已收到选择，继续执行中...")
                    }
                    is StreamEvent.Done -> {
                        flushPendingDelta()
                        finished = true
                        if (event.conversationId.isNotBlank() || event.title.isNotBlank()) {
                            _state.update { st ->
                                val resolvedId = event.conversationId.ifBlank { st.activeConversationId }
                                val isBranch = st.activeConversationSource == "branch" || resolvedId.startsWith("branch_") || resolvedId.startsWith("branch-")
                                val updatedTitle = event.title.trim().ifBlank { st.activeConversationTitle }
                                val updatedConvs = if (event.title.isNotBlank() && resolvedId.isNotBlank()) {
                                    st.conversations.map { item ->
                                        if (item.conversationId == resolvedId) item.copy(title = updatedTitle) else item
                                    }
                                } else st.conversations
                                st.copy(
                                    conversations = updatedConvs,
                                    activeConversationId = resolvedId,
                                    activeConversationTitle = updatedTitle,
                                    activeConversationSource = if (isBranch) "branch" else "cli"
                                )
                            }
                        }
                        var finalPreview = "点击查看回复结果"
                        updateAssistantMessage(assistantMsgId) { msg ->
                            val fallbackText = when {
                                msg.text.isNotBlank() -> msg.text
                                event.stderrSummary.isNotBlank() -> "⚠️ agy 返回异常（退出码 ${event.exitCode}）：\n${event.stderrSummary}"
                                stderrBuffer.isNotBlank() -> "⚠️ agy 返回异常（退出码 ${event.exitCode}）：\n$stderrBuffer"
                                else -> if (event.exitCode == 0) "(已完成，无文本输出)" else "任务异常结束（退出码 ${event.exitCode}）"
                            }
                            finalPreview = fallbackText.replace("\n", " ").take(90)
                            msg.copy(
                                text = fallbackText,
                                isStreaming = false,
                                isError = event.exitCode != 0,
                                checkpointRef = event.checkpointRef.ifBlank { msg.checkpointRef },
                                checkpointKind = event.checkpointKind.ifBlank { msg.checkpointKind },
                                checkpointProject = event.checkpointProject.ifBlank { msg.checkpointProject }
                            )
                        }
                        _state.update {
                            it.copy(
                                isStreaming = false,
                                isReconnectingStream = false,
                                activeRunId = "",
                                pendingPermission = null,
                                isSubmittingPermission = false,
                                pendingElicitation = null,
                                isSubmittingElicitation = false
                            )
                        }
                        val pendingQueueSize = _state.value.queuedPrompts.size
                        val willAutoContinue = event.exitCode == 0 && pendingQueueSize > 0
                        if (!willAutoContinue) {
                            AgentRunService.finish(
                                context = appCtx,
                                title = if (event.exitCode == 0) "Antigravity 已完成" else "Antigravity 执行异常",
                                detail = finalPreview,
                                isError = event.exitCode != 0
                            )
                        }
                        refreshConversations()
                        refreshProjects()
                        if (willAutoContinue) {
                            viewModelScope.launch {
                                delay(120L)
                                runNextQueuedPrompt()
                            }
                        } else if (event.exitCode != 0 && pendingQueueSize > 0) {
                            showToast("上一轮执行异常，待发队列已暂停（$pendingQueueSize 条）")
                        }
                    }
                    is StreamEvent.Error -> {
                        flushPendingDelta()
                        finished = true
                        updateAssistantMessage(assistantMsgId) { msg ->
                            val prefix = if (msg.text.isNotBlank()) "${msg.text}\n\n" else ""
                            msg.copy(
                                text = "${prefix}❌ 执行失败：${event.message}",
                                isStreaming = false,
                                isError = true
                            )
                        }
                        _state.update {
                            it.copy(
                                isStreaming = false,
                                isReconnectingStream = false,
                                activeRunId = "",
                                pendingPermission = null,
                                isSubmittingPermission = false,
                                pendingElicitation = null,
                                isSubmittingElicitation = false
                            )
                        }
                        if (_state.value.queuedPrompts.isNotEmpty()) {
                            showToast("执行出错，待发队列已暂停，可手动点击继续")
                        }
                        AgentRunService.finish(
                            context = appCtx,
                            title = "Antigravity 执行失败",
                            detail = event.message,
                            isError = true
                        )
                    }
                    is StreamEvent.Disconnected -> {
                        flushPendingDelta()
                        disconnectedReason = event.message
                        canResume = event.canResume
                    }
                }
            }

            initialStreamCall { event -> processEvent(event) }
            flushPendingDelta()

            // Automatic lossless SSE reconnect if network blinked (5G/Wi-Fi switch, elevator, screen lock)
            val backoffs = listOf(1200L, 2200L, 3500L, 5000L, 7000L, 10000L)
            var attempt = 0
            while (!finished && canResume && currentRunId.isNotBlank() && attempt < backoffs.size) {
                _state.update { it.copy(isReconnectingStream = true) }
                updateAssistantMessage(assistantMsgId) { msg ->
                    msg.copy(meta = "网络波动，自动续传中 (${attempt + 1}/${backoffs.size})...")
                }
                AgentRunService.update(appCtx, notifTitle, "网络波动，正在自动重连续传进度...")
                delay(backoffs[attempt])
                attempt++
                canResume = false
                client.resumeChatStream(
                    server = server,
                    runId = currentRunId,
                    afterSeq = lastSeq
                ) { event -> processEvent(event) }
            }

            if (!finished && _state.value.isStreaming) {
                flushPendingDelta()
                updateAssistantMessage(assistantMsgId) { msg ->
                    val prefix = if (msg.text.isNotBlank()) "${msg.text}\n\n" else ""
                    val tip = if (currentRunId.isNotBlank()) {
                        "连接暂时中断（${disconnectedReason.ifBlank { "网络断开" }}）。云端任务仍会自动完成，恢复网络后重新打开本对话即可看到完整结果。"
                    } else {
                        "连接失败：${disconnectedReason.ifBlank { "无法连接服务器" }}"
                    }
                    msg.copy(
                        text = "${prefix}⚠️ $tip",
                        isStreaming = false,
                        isError = currentRunId.isBlank()
                    )
                }
                _state.update { it.copy(isStreaming = false, isReconnectingStream = false, activeRunId = "") }
                if (_state.value.queuedPrompts.isNotEmpty()) {
                    showToast("连接中断，待发队列已暂停，可稍后手动发送")
                }
                AgentRunService.finish(
                    context = appCtx,
                    title = "Antigravity 连接已中断",
                    detail = disconnectedReason.ifBlank { "网络断开，云端将继续完成" },
                    isError = true
                )
            }
        }
    }

    fun approvePermissionOption(optionId: String) {
        val req = _state.value.pendingPermission ?: return
        val server = _state.value.activeServer ?: return
        if (_state.value.isSubmittingPermission) return
        viewModelScope.launch {
            _state.update { it.copy(isSubmittingPermission = true) }
            val res = client.respondToPermission(server, req.requestId, optionId = optionId, cancelled = false)
            res.onSuccess {
                _state.update { st ->
                    if (st.pendingPermission?.requestId == req.requestId) {
                        st.copy(pendingPermission = null, isSubmittingPermission = false)
                    } else st.copy(isSubmittingPermission = false)
                }
            }.onFailure { err ->
                _state.update { it.copy(isSubmittingPermission = false) }
                showToast("提交审批失败：${err.message}")
            }
        }
    }

    fun dismissPendingPermission() {
        val req = _state.value.pendingPermission ?: return
        val server = _state.value.activeServer ?: return
        if (_state.value.isSubmittingPermission) return
        val rejectOpt = req.options.firstOrNull { it.kind.equals("reject_once", ignoreCase = true) }
            ?: req.options.firstOrNull { it.kind.contains("reject", ignoreCase = true) }
        viewModelScope.launch {
            _state.update { it.copy(isSubmittingPermission = true) }
            val res = if (rejectOpt != null) {
                client.respondToPermission(server, req.requestId, optionId = rejectOpt.optionId, cancelled = false)
            } else {
                client.respondToPermission(server, req.requestId, optionId = "", cancelled = true)
            }
            res.onSuccess {
                _state.update { st ->
                    if (st.pendingPermission?.requestId == req.requestId) {
                        st.copy(pendingPermission = null, isSubmittingPermission = false)
                    } else st.copy(isSubmittingPermission = false)
                }
            }.onFailure { err ->
                _state.update { it.copy(isSubmittingPermission = false) }
                showToast("拒绝操作失败：${err.message}")
            }
        }
    }

    fun submitElicitation(answers: JSONObject) {
        val req = _state.value.pendingElicitation ?: return
        val server = _state.value.activeServer ?: return
        if (_state.value.isSubmittingElicitation) return
        viewModelScope.launch {
            _state.update { it.copy(isSubmittingElicitation = true) }
            val res = client.respondToElicitation(server, req.requestId, action = "accept", content = answers)
            res.onSuccess {
                _state.update { st ->
                    if (st.pendingElicitation?.requestId == req.requestId) {
                        st.copy(pendingElicitation = null, isSubmittingElicitation = false)
                    } else st.copy(isSubmittingElicitation = false)
                }
            }.onFailure { err ->
                _state.update { it.copy(isSubmittingElicitation = false) }
                showToast("提交选择失败：${err.message}")
            }
        }
    }

    fun dismissElicitation(decline: Boolean = false) {
        val req = _state.value.pendingElicitation ?: return
        val server = _state.value.activeServer ?: return
        if (_state.value.isSubmittingElicitation) return
        viewModelScope.launch {
            _state.update { it.copy(isSubmittingElicitation = true) }
            val res = client.respondToElicitation(
                server = server,
                requestId = req.requestId,
                action = if (decline) "decline" else "cancel",
                content = null
            )
            res.onSuccess {
                _state.update { st ->
                    if (st.pendingElicitation?.requestId == req.requestId) {
                        st.copy(pendingElicitation = null, isSubmittingElicitation = false)
                    } else st.copy(isSubmittingElicitation = false)
                }
            }.onFailure { err ->
                _state.update { it.copy(isSubmittingElicitation = false) }
                showToast("跳过选择失败：${err.message}")
            }
        }
    }

    fun submitLocalChoicePrompt(formattedReply: String, fallbackReqId: String) {
        _state.update { it.copy(dismissedLocalElicitationId = fallbackReqId) }
        if (formattedReply.isNotBlank()) {
            sendPrompt(formattedReply)
        }
    }

    fun dismissLocalChoicePrompt(fallbackReqId: String) {
        _state.update { it.copy(dismissedLocalElicitationId = fallbackReqId) }
    }

    fun cancelActiveRun(silent: Boolean = false) {
        val runId = _state.value.activeRunId
        val server = _state.value.activeServer
        if (runId.isNotBlank() && server != null) {
            viewModelScope.launch {
                client.cancelRun(server, runId)
            }
        }
        streamJob?.cancel()
        AgentRunService.stop(getApplication())
        _state.update { st ->
            st.copy(
                isStreaming = false,
                isReconnectingStream = false,
                activeRunId = "",
                pendingPermission = null,
                isSubmittingPermission = false,
                pendingElicitation = null,
                isSubmittingElicitation = false,
                messages = st.messages.map { m ->
                    if (m.isStreaming) m.copy(isStreaming = false, meta = "已手动停止") else m
                }
            )
        }
        if (!silent) {
            val qSize = _state.value.queuedPrompts.size
            showToast(if (qSize > 0) "已中止当前任务（待发队列 $qSize 条已暂停）" else "已中止当前任务")
        }
    }

    private fun updateAssistantMessage(msgId: String, transform: (ChatMessage) -> ChatMessage) {
        _state.update { st ->
            st.copy(
                messages = st.messages.map { if (it.id == msgId) transform(it) else it }
            )
        }
    }

    private fun handleAgyJsonEvent(
        msgId: String,
        json: JSONObject,
        onTextDelta: ((String) -> Unit)? = null,
        onFlushText: (() -> Unit)? = null
    ) {
        when (json.optString("event")) {
            "init" -> {
                val cid = json.optString("conversation_id")
                val isBranch = _state.value.activeConversationSource == "branch" || _state.value.activeConversationId.startsWith("branch_")
                if (cid.isNotBlank() && !isBranch) {
                    _state.update { it.copy(activeConversationId = cid) }
                }
            }
            "step_update" -> {
                val su = json.optJSONObject("step_update") ?: return
                val cid = su.optString("conversation_id")
                val isBranch = _state.value.activeConversationSource == "branch" || _state.value.activeConversationId.startsWith("branch_")
                if (cid.isNotBlank() && !isBranch) {
                    _state.update { it.copy(activeConversationId = cid) }
                }
                val stepType = su.optString("step_type")
                val stateStr = su.optString("state")
                val stepIndex = su.optInt("step_index", 0)

                if (stepType == "agent_response") {
                    val delta = su.optString("text_delta", "")
                    if (delta.isNotEmpty()) {
                        if (onTextDelta != null) {
                            onTextDelta(delta)
                        } else {
                            updateAssistantMessage(msgId) { msg ->
                                msg.copy(text = msg.text + delta)
                            }
                        }
                    }
                } else if (stepType == "tool") {
                    onFlushText?.invoke()
                    val toolName = su.optString("tool_name", "tool")
                    val toolInfo = su.optJSONObject("tool_info")
                    val params = toolInfo?.optJSONObject("parameters")
                    val summary = buildToolSummary(toolName, toolInfo)
                    val output = toolInfo?.optString("output", "")?.take(1600) ?: ""
                    val errObj = toolInfo?.optJSONObject("error")
                    val errText = errObj?.optString("message", "") ?: ""
                    val (addedL, removedL, diffPreview) = extractToolDiffMeta(toolName, params)
                    val targetPath = params?.optString("Path")?.ifBlank {
                        params.optString("TargetFile").ifBlank { params.optString("AbsolutePath") }
                    } ?: ""
                    val commandLine = if (toolName.equals("run_command", ignoreCase = true)) {
                        params?.optString("CommandLine") ?: ""
                    } else ""
                    val parsedExitCode = if (toolInfo != null && toolInfo.has("exit_code") && !toolInfo.isNull("exit_code")) {
                        toolInfo.optInt("exit_code")
                    } else {
                        Regex("""Command exited with code (-?\d+)""").find(output)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    }

                    val trace = ToolTrace(
                        stepIndex = stepIndex,
                        toolName = toolName,
                        state = stateStr,
                        summary = summary,
                        output = output,
                        error = errText,
                        addedLines = addedL,
                        removedLines = removedL,
                        diffPreview = diffPreview,
                        targetPath = targetPath,
                        commandLine = commandLine,
                        exitCode = parsedExitCode
                    )
                    updateAssistantMessage(msgId) { msg ->
                        val updated = msg.tools.toMutableList()
                        val idx = updated.indexOfFirst { it.stepIndex == stepIndex }
                        if (idx >= 0) updated[idx] = trace else updated.add(trace)
                        msg.copy(tools = updated)
                    }
                    // Live progress update in Android status bar notification!
                    if (toolName != "update_focus" && toolName != "update_steps") {
                        AgentRunService.update(
                            getApplication(),
                            "Antigravity · ${_state.value.activeProject.ifBlank { "执行中" }}",
                            "步骤 ${stepIndex + 1}：$toolName · ${summary.take(40)}"
                        )
                    }
                }
            }
            "result" -> {
                onFlushText?.invoke()
                val res = json.optJSONObject("result") ?: return
                val cid = res.optString("conversation_id")
                val isBranch = _state.value.activeConversationSource == "branch" || _state.value.activeConversationId.startsWith("branch_")
                if (cid.isNotBlank() && !isBranch) {
                    _state.update { it.copy(activeConversationId = cid) }
                }
                val finalResponse = res.optString("response", "")
                val errorMsg = res.optString("error", "")
                val status = res.optString("status", "SUCCESS")
                val duration = res.optDouble("duration_seconds", 0.0)
                val usage = res.optJSONObject("usage")
                val totalTokens = usage?.optInt("total_tokens", 0) ?: 0
                val metaText = buildString {
                    if (duration > 0) append(String.format(Locale.US, "%.1fs", duration))
                    if (totalTokens > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${totalTokens} tok")
                    }
                    if (status != "SUCCESS" && status.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(status)
                    }
                }

                if (totalTokens > 0) {
                    _state.update { st ->
                        // totalTokens reflects current context window size for this turn (not incremental delta)
                        st.copy(conversationTotalTokens = maxOf(st.conversationTotalTokens, totalTokens))
                    }
                }

                updateAssistantMessage(msgId) { msg ->
                    val resolvedText = when {
                        errorMsg.isNotBlank() -> "${msg.text}\n\n❌ $errorMsg".trim()
                        msg.text.isBlank() && finalResponse.isNotBlank() -> finalResponse.trimEnd()
                        else -> msg.text.trimEnd()
                    }
                    msg.copy(
                        text = resolvedText,
                        isStreaming = false,
                        isError = errorMsg.isNotBlank() || (status != "SUCCESS" && status.isNotBlank()),
                        meta = metaText,
                        tokenCount = if (totalTokens > 0) totalTokens else msg.tokenCount
                    )
                }
            }
        }
    }

    private fun extractToolDiffMeta(toolName: String, params: JSONObject?): Triple<Int, Int, String> {
        if (params == null) return Triple(0, 0, "")
        val low = toolName.lowercase()
        if (low !in setOf("edit_file", "write_file", "replace_file_content", "multi_replace_file_content", "write_to_file")) {
            return Triple(0, 0, "")
        }

        if (low == "write_file" || low == "write_to_file") {
            val content = params.optString("Content").ifBlank { params.optString("CodeContent") }
            if (content.isBlank()) return Triple(0, 0, "")
            val lines = content.lines()
            val preview = buildString {
                lines.take(36).forEach { append("+").append(it).append('\n') }
                if (lines.size > 36) append("... (+${lines.size - 36} 行)")
            }.trimEnd().take(2400)
            return Triple(lines.size, 0, preview)
        }

        val pairs = mutableListOf<Pair<String, String>>()
        when (low) {
            "edit_file" -> {
                val edits = params.optJSONArray("Edits")
                if (edits != null && edits.length() > 0) {
                    for (i in 0 until minOf(edits.length(), 6)) {
                        val ed = edits.optJSONObject(i) ?: continue
                        pairs.add(ed.optString("Target") to ed.optString("Replacement"))
                    }
                } else if (params.has("Target") || params.has("Replacement")) {
                    pairs.add(params.optString("Target") to params.optString("Replacement"))
                }
            }
            "replace_file_content" -> {
                pairs.add(params.optString("TargetContent") to params.optString("ReplacementContent"))
            }
            "multi_replace_file_content" -> {
                val chunks = params.optJSONArray("ReplacementChunks")
                if (chunks != null) {
                    for (i in 0 until minOf(chunks.length(), 6)) {
                        val ch = chunks.optJSONObject(i) ?: continue
                        pairs.add(ch.optString("TargetContent") to ch.optString("ReplacementContent"))
                    }
                }
            }
        }
        if (pairs.isEmpty()) return Triple(0, 0, "")

        var added = 0
        var removed = 0
        val outLines = mutableListOf<String>()
        for ((oldText, newText) in pairs) {
            val oldLines = if (oldText.isEmpty()) emptyList() else oldText.lines()
            val newLines = if (newText.isEmpty()) emptyList() else newText.lines()
            // Trim common prefix & suffix lines to keep mobile inline diff super crisp
            var prefix = 0
            while (prefix < oldLines.size && prefix < newLines.size && oldLines[prefix] == newLines[prefix]) {
                prefix++
            }
            var suffix = 0
            while (
                suffix < (oldLines.size - prefix) &&
                suffix < (newLines.size - prefix) &&
                oldLines[oldLines.size - 1 - suffix] == newLines[newLines.size - 1 - suffix]
            ) {
                suffix++
            }
            val delSlice = oldLines.subList(prefix, oldLines.size - suffix)
            val addSlice = newLines.subList(prefix, newLines.size - suffix)
            if (prefix > 0) outLines.add(" ${oldLines[prefix - 1]}")
            delSlice.forEach {
                removed++
                outLines.add("-$it")
            }
            addSlice.forEach {
                added++
                outLines.add("+$it")
            }
            if (suffix > 0) outLines.add(" ${oldLines[oldLines.size - suffix]}")
        }
        val preview = buildString {
            outLines.take(64).forEach { append(it).append('\n') }
            if (outLines.size > 64) append("... (其余 ${outLines.size - 64} 行已折叠)")
        }.trimEnd().take(2400)
        return Triple(added, removed, preview)
    }

    private fun buildToolSummary(toolName: String, toolInfo: JSONObject?): String {
        val params = toolInfo?.optJSONObject("parameters") ?: return toolName
        return when (toolName) {
            "run_command" -> params.optString("CommandLine").take(90).ifBlank { toolName }
            "read_file", "view_file", "write_file", "edit_file", "write_to_file" -> {
                val path = params.optString("Path").ifBlank { params.optString("TargetFile") }
                path.substringAfterLast('/').substringAfterLast('\\').ifBlank { toolName }
            }
            else -> {
                val firstKey = params.keys().asSequence().firstOrNull()
                if (firstKey != null) "$firstKey=${params.optString(firstKey).take(60)}" else toolName
            }
        }
    }
}
