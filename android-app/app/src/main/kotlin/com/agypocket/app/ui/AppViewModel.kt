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
import com.agypocket.app.model.GitStatusInfo
import com.agypocket.app.model.LoginChallenge
import com.agypocket.app.model.ModelFamilyGroup
import com.agypocket.app.model.PendingAttachment
import com.agypocket.app.model.ProjectItem
import com.agypocket.app.model.SearchHit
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
    val currentBrowseDir: String = "",
    val projectFiles: List<FileEntry> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val viewingFilePath: String? = null,
    val viewingFileContent: String? = null,
    val isSavingFile: Boolean = false,
    val viewingVcd: VcdWaveformData? = null,
    val isLoadingVcd: Boolean = false,
    val viewingDiffText: String? = null,
    val execOutputText: String? = null,
    val isBusyProjectOp: Boolean = false,

    // Live Streaming Terminal state
    val terminalLines: List<String> = emptyList(),
    val terminalRunning: Boolean = false,
    val terminalRunId: String = "",
    val terminalCommand: String = "",

    // Global Search state
    val searchQuery: String = "",
    val searchResults: List<SearchHit> = emptyList(),
    val isSearching: Boolean = false,

    // Multimodal image attachment & Slash commands
    val pendingAttachment: PendingAttachment? = null,
    val slashPrompts: List<SlashPrompt> = emptyList(),
    val pendingPromptDraft: String? = null,

    val conversations: List<ConversationItem> = emptyList(),
    val activeConversationId: String = "",
    val activeParentConversationId: String = "",
    val activeConversationTitle: String = "",
    val activeConversationSource: String = "",
    val isLoadingMessages: Boolean = false,
    val agentMode: String = "auto",
    val selectedModel: String = "default",
    val modelFamilies: List<ModelFamilyGroup> = emptyList(),
    val usageInfo: UsageInfo = UsageInfo(),
    val isLoadingUsage: Boolean = false,
    val accountsState: AccountsState = AccountsState(),
    val isBusyAccountOp: Boolean = false,
    val pendingLoginChallenge: LoginChallenge? = null,
    val syncStatus: SyncStatusInfo = SyncStatusInfo(),
    val isSyncingNow: Boolean = false,
    val blockPhoneGitPush: Boolean = true,
    val themeConfig: LiquidThemeConfig = LiquidThemeConfig(),
    val customFontsVersion: Int = 0,

    val messages: List<ChatMessage> = emptyList(),
    val isStreaming: Boolean = false,
    val isReconnectingStream: Boolean = false,
    val activeRunId: String = "",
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

        _state.value = AppUiState(
            servers = servers,
            activeServerId = if (servers.any { it.id == activeId }) activeId else (servers.firstOrNull()?.id ?: ""),
            activeProject = activeProj,
            agentMode = mode,
            selectedModel = model,
            blockPhoneGitPush = blockPush,
            themeConfig = theme,
            slashPrompts = prompts
        )
        refreshServerAndProjects()
    }

    fun clearSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(snackbarMessage = msg) }
    }

    fun selectServer(serverId: String) {
        store.setActiveServerId(serverId)
        _state.update {
            it.copy(
                activeServerId = serverId,
                serverInfo = ServerInfo(),
                usageInfo = UsageInfo(),
                accountsState = AccountsState(),
                pendingLoginChallenge = null,
                projects = emptyList(),
                gitStatus = null,
                projectFiles = emptyList(),
                viewingVcd = null,
                searchQuery = "",
                searchResults = emptyList(),
                pendingAttachment = null,
                activeConversationId = "",
                activeParentConversationId = "",
                activeConversationTitle = "",
                activeConversationSource = "",
                messages = emptyList()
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
                gitStatus = null,
                projectFiles = emptyList(),
                activeConversationId = ""
            )
        }
        if (projectName.isNotBlank()) {
            refreshProjectDetails(projectName)
        }
        refreshConversations()
    }

    fun refreshServerAndProjects(refreshQuota: Boolean = true) {
        val server = _state.value.activeServer ?: return
        viewModelScope.launch {
            _state.update { it.copy(isCheckingServer = true) }
            val info = client.fetchServerInfo(server)
            _state.update { it.copy(serverInfo = info, isCheckingServer = false) }
            if (info.online) {
                refreshProjects()
                refreshConversations()
                refreshModels()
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
        viewModelScope.launch {
            client.fetchModels(server).onSuccess { (ids, raw) ->
                val groups = parseModelFamilies(ids, raw)
                _state.update { it.copy(modelFamilies = groups) }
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

    fun gitPush(message: String, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.gitPush(server, project, message)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { out ->
                showToast("Git Push 成功")
                _state.update { it.copy(execOutputText = "=== git commit & push ===\n$out") }
                refreshProjects()
            }.onFailure { err ->
                _state.update { it.copy(execOutputText = "=== Git Push 错误 ===\n${err.message}") }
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

    fun openFile(relPath: String, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        val targetProject = project.ifBlank { _state.value.projects.firstOrNull()?.name ?: "" }
        if (targetProject.isBlank()) {
            showToast("当前未选中项目，请先在侧边栏进入一个项目目录")
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusyProjectOp = true) }
            val res = client.fetchFileSmart(server, targetProject, relPath)
            _state.update { it.copy(isBusyProjectOp = false) }
            res.onSuccess { (resolvedPath, content) ->
                if (_state.value.activeProject.isBlank()) {
                    store.setActiveProject(targetProject)
                    _state.update { it.copy(activeProject = targetProject) }
                }
                _state.update { it.copy(viewingFilePath = resolvedPath, viewingFileContent = content) }
            }.onFailure { err ->
                showToast("打开文件失败：${err.message}")
            }
        }
    }

    fun openFileFromChat(rawPath: String) {
        val clean = rawPath.trim()
        if (clean.isBlank()) return
        if (clean.endsWith(".vcd", ignoreCase = true)) {
            openVcdWaveform(clean)
        } else {
            openFile(clean)
        }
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
        if (prompt.isBlank()) {
            showToast("未找到对应的提问内容")
            return
        }
        // Strip leading attachment label if any before re-sending
        val cleanPrompt = prompt.lines().dropWhile { it.startsWith("[已附带") }.joinToString("\n").trim().ifBlank { prompt }
        sendPrompt(cleanPrompt)
    }

    fun probeLocalTermux() {
        viewModelScope.launch {
            val online = client.probeLocalTermuxGateway()
            _state.update { it.copy(localTermuxOnline = online) }
        }
    }

    fun closeFileViewer() = _state.update { it.copy(viewingFilePath = null, viewingFileContent = null, isSavingFile = false) }

    fun saveOpenFile(relPath: String, newContent: String, project: String = _state.value.activeProject) {
        val server = _state.value.activeServer ?: return
        if (project.isBlank() || relPath.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isSavingFile = true) }
            val res = client.saveFileContent(server, project, relPath, newContent)
            _state.update { it.copy(isSavingFile = false) }
            res.onSuccess {
                _state.update { it.copy(viewingFileContent = newContent) }
                showToast("已保存 $relPath（云端生效，Syncthing 将自动同步）")
                refreshProjectDetails(project)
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
                        messages = emptyList()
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
        _state.update {
            it.copy(
                activeConversationId = "",
                activeParentConversationId = "",
                activeConversationTitle = "",
                activeConversationSource = "",
                messages = emptyList()
            )
        }
    }

    fun startNewConversationInProject(projectName: String) {
        store.setActiveProject(projectName)
        _state.update {
            it.copy(
                activeProject = projectName,
                activeConversationId = "",
                activeParentConversationId = "",
                activeConversationTitle = "",
                activeConversationSource = "",
                messages = emptyList()
            )
        }
        if (projectName.isNotBlank()) {
            refreshProjectDetails(projectName)
        }
    }

    fun resumeConversation(item: ConversationItem) {
        val server = _state.value.activeServer
        val targetProject = if (item.project == "(workspace)") "" else item.project
        if (targetProject != _state.value.activeProject) {
            store.setActiveProject(targetProject)
        }
        _state.update {
            it.copy(
                activeProject = targetProject,
                activeConversationId = item.conversationId,
                activeParentConversationId = item.parentConversationId,
                activeConversationTitle = item.title,
                activeConversationSource = item.source,
                messages = emptyList(),
                isLoadingMessages = true
            )
        }
        if (server == null) {
            _state.update { it.copy(isLoadingMessages = false) }
            return
        }
        viewModelScope.launch {
            val res = client.fetchConversationMessages(server, item.conversationId)
            res.onSuccess { (src, loaded) ->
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
                _state.update {
                    it.copy(
                        activeConversationSource = resolvedSource,
                        messages = finalMsgs,
                        isLoadingMessages = false
                    )
                }
            }.onFailure {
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

    fun forkCurrentConversation(branchTitle: String) {
        val server = _state.value.activeServer ?: return
        val curId = _state.value.activeConversationId
        if (curId.isBlank()) {
            showToast("请先发送至少一条消息再开启分支对话")
            return
        }
        // Always attach sibling branches to the root main conversation if already inside a branch (or support nested!)
        val parentId = _state.value.activeParentConversationId.ifBlank { curId }
        val proj = _state.value.activeProject.ifBlank { "(workspace)" }
        viewModelScope.launch {
            val res = client.forkConversation(server, parentId, proj, branchTitle.trim())
            res.onSuccess { (branchItem, msgs) ->
                _state.update { st ->
                    st.copy(
                        conversations = listOf(branchItem) + st.conversations.filterNot { it.conversationId == branchItem.conversationId },
                        activeConversationId = branchItem.conversationId,
                        activeParentConversationId = branchItem.parentConversationId,
                        activeConversationTitle = branchItem.title,
                        activeConversationSource = "branch",
                        messages = msgs
                    )
                }
                showToast("已创建分支：${branchItem.title}")
            }.onFailure { err ->
                showToast(err.message ?: "创建分支失败")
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
                    sendPrompt(mergePrompt)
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

    fun attachImageUri(uri: Uri, fileName: String = "photo.jpg") {
        val server = _state.value.activeServer
        if (server == null) {
            showToast("请先连接服务器再上传图片")
            return
        }
        _state.update {
            it.copy(
                pendingAttachment = PendingAttachment(
                    localUri = uri.toString(),
                    fileName = fileName,
                    isUploading = true
                )
            )
        }
        viewModelScope.launch {
            val encoded = withContext(Dispatchers.IO) {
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
                    Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                }.getOrNull()
            }
            if (encoded.isNullOrBlank()) {
                _state.update { it.copy(pendingAttachment = null) }
                showToast("读取图片失败")
                return@launch
            }
            val uploadRes = client.uploadImageBase64(server, fileName, encoded)
            uploadRes.onSuccess { remotePath ->
                _state.update {
                    it.copy(
                        pendingAttachment = PendingAttachment(
                            localUri = uri.toString(),
                            fileName = fileName,
                            remotePath = remotePath,
                            isUploading = false
                        )
                    )
                }
                showToast("图片已上传，发送消息即可让 AI 分析")
            }.onFailure { err ->
                _state.update { it.copy(pendingAttachment = null) }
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

        _state.update {
            it.copy(
                pendingAttachment = PendingAttachment(
                    localUri = uri.toString(),
                    fileName = resolvedName,
                    isUploading = true
                )
            )
        }
        viewModelScope.launch {
            val encoded = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    if (bytes.size > 10 * 1024 * 1024) return@runCatching "TOO_LARGE"
                    Base64.encodeToString(bytes, Base64.NO_WRAP)
                }.getOrNull()
            }
            if (encoded == "TOO_LARGE") {
                _state.update { it.copy(pendingAttachment = null) }
                showToast("单个附件不能超过 10MB")
                return@launch
            }
            if (encoded.isNullOrBlank()) {
                _state.update { it.copy(pendingAttachment = null) }
                showToast("读取文件失败")
                return@launch
            }
            val uploadRes = client.uploadImageBase64(server, resolvedName, encoded)
            uploadRes.onSuccess { remotePath ->
                _state.update {
                    it.copy(
                        pendingAttachment = PendingAttachment(
                            localUri = uri.toString(),
                            fileName = resolvedName,
                            remotePath = remotePath,
                            isUploading = false
                        )
                    )
                }
                showToast("文件已上传：$resolvedName")
            }.onFailure { err ->
                _state.update { it.copy(pendingAttachment = null) }
                showToast(err.message ?: "文件上传失败")
            }
        }
    }

    fun clearPendingAttachment() {
        _state.update { it.copy(pendingAttachment = null) }
    }

    fun attachRecordedAudio(file: File, durationSec: Int) {
        val server = _state.value.activeServer
        if (server == null) {
            runCatching { file.delete() }
            showToast("请先连接服务器再上传语音")
            return
        }
        val displayName = "语音_${durationSec}s.m4a"
        _state.update {
            it.copy(
                pendingAttachment = PendingAttachment(
                    localUri = file.absolutePath,
                    fileName = displayName,
                    isUploading = true
                )
            )
        }
        viewModelScope.launch {
            val encoded = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = file.readBytes()
                    runCatching { file.delete() }
                    Base64.encodeToString(bytes, Base64.NO_WRAP)
                }.getOrNull()
            }
            if (encoded.isNullOrBlank()) {
                _state.update { it.copy(pendingAttachment = null) }
                showToast("读取录音文件失败")
                return@launch
            }
            val uploadRes = client.uploadImageBase64(server, "voice_${System.currentTimeMillis() % 100000}.m4a", encoded)
            uploadRes.onSuccess { remotePath ->
                _state.update {
                    it.copy(
                        pendingAttachment = PendingAttachment(
                            localUri = file.absolutePath,
                            fileName = displayName,
                            remotePath = remotePath,
                            isUploading = false
                        )
                    )
                }
                showToast("原声语音（${durationSec}秒）已就绪，点发送即可直传 AI")
            }.onFailure { err ->
                _state.update { it.copy(pendingAttachment = null) }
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

    fun sendPrompt(promptText: String) {
        val trimmed = promptText.trim()
        val att = _state.value.pendingAttachment
        if ((trimmed.isEmpty() && (att == null || att.remotePath.isBlank())) || _state.value.isStreaming) return
        if (att != null && att.isUploading) {
            showToast("图片还在上传中，请稍候 1 秒")
            return
        }
        val server = _state.value.activeServer
        if (server == null || server.baseUrl.isBlank()) {
            showToast("请先到「服务器」页配置服务器地址与密钥")
            return
        }

        val effectiveDisplay = buildString {
            if (att != null && att.remotePath.isNotBlank()) {
                val lowerAtt = att.fileName.lowercase()
                val tag = when {
                    lowerAtt.endsWith(".m4a") || lowerAtt.endsWith(".mp3") || lowerAtt.endsWith(".wav") || lowerAtt.endsWith(".ogg") -> "语音附件"
                    lowerAtt.endsWith(".jpg") || lowerAtt.endsWith(".jpeg") || lowerAtt.endsWith(".png") || lowerAtt.endsWith(".webp") -> "图片"
                    else -> "文件"
                }
                append("[已附带$tag: ${att.fileName}]\n")
            }
            val fallbackQ = if (att != null && att.fileName.lowercase().endsWith(".m4a")) {
                "请直接听这段语音，并按我的要求处理。"
            } else {
                "请查看并分析这个附件的内容。"
            }
            append(trimmed.ifBlank { fallbackQ })
        }
        val attachmentPaths = if (att != null && att.remotePath.isNotBlank()) listOf(att.remotePath) else emptyList()
        val effectivePrompt = trimmed.ifBlank {
            if (att != null && att.fileName.lowercase().endsWith(".m4a")) {
                "请直接收听这段语音，并严格按我在语音里说的要求回答或执行。"
            } else {
                "请查看并分析这个附件的内容。"
            }
        }

        val userMsg = ChatMessage(isUser = true, text = effectiveDisplay)
        val assistantMsgId = java.util.UUID.randomUUID().toString()
        val placeholder = ChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            isStreaming = true
        )

        _state.update {
            it.copy(
                activeConversationTitle = it.activeConversationTitle.ifBlank { trimmed.ifBlank { att?.fileName ?: "新对话" }.take(28) },
                messages = it.messages + userMsg + placeholder,
                pendingAttachment = null,
                isStreaming = true,
                isReconnectingStream = false,
                activeRunId = ""
            )
        }

        val project = _state.value.activeProject
        val convId = _state.value.activeConversationId
        val convSource = _state.value.activeConversationSource
        val model = _state.value.selectedModel
        val mode = _state.value.agentMode

        // Start background Foreground Service so locking screen or switching apps won't drop SSE!
        val appCtx = getApplication<Application>()
        val notifTitle = "Antigravity · ${project.ifBlank { server.name }}"
        AgentRunService.start(appCtx, notifTitle, "正在思考并执行你的指令...")

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val stderrBuffer = StringBuilder()
            var finished = false
            var currentRunId = ""
            var lastSeq = 0
            var disconnectedReason = ""
            var canResume = false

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
                    }
                    is StreamEvent.AgyEvent -> {
                        handleAgyJsonEvent(assistantMsgId, event.json)
                    }
                    is StreamEvent.StderrLine -> {
                        if (stderrBuffer.length < 2000) {
                            stderrBuffer.append(event.text).append('\n')
                        }
                    }
                    is StreamEvent.RawLine -> {
                        updateAssistantMessage(assistantMsgId) { msg ->
                            msg.copy(text = msg.text + event.text + "\n")
                        }
                    }
                    is StreamEvent.Done -> {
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
                                isError = event.exitCode != 0
                            )
                        }
                        _state.update { it.copy(isStreaming = false, isReconnectingStream = false, activeRunId = "") }
                        AgentRunService.finish(
                            context = appCtx,
                            title = if (event.exitCode == 0) "Antigravity 已完成" else "Antigravity 执行异常",
                            detail = finalPreview,
                            isError = event.exitCode != 0
                        )
                        refreshConversations()
                        refreshProjects()
                    }
                    is StreamEvent.Error -> {
                        finished = true
                        updateAssistantMessage(assistantMsgId) { msg ->
                            val prefix = if (msg.text.isNotBlank()) "${msg.text}\n\n" else ""
                            msg.copy(
                                text = "${prefix}❌ 执行失败：${event.message}",
                                isStreaming = false,
                                isError = true
                            )
                        }
                        _state.update { it.copy(isStreaming = false, isReconnectingStream = false, activeRunId = "") }
                        AgentRunService.finish(
                            context = appCtx,
                            title = "Antigravity 执行失败",
                            detail = event.message,
                            isError = true
                        )
                    }
                    is StreamEvent.Disconnected -> {
                        disconnectedReason = event.message
                        canResume = event.canResume
                    }
                }
            }

            client.streamChat(
                server = server,
                project = project,
                prompt = effectivePrompt,
                conversationId = convId,
                conversationSource = convSource,
                model = model,
                mode = mode,
                attachments = attachmentPaths
            ) { event -> processEvent(event) }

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
                AgentRunService.finish(
                    context = appCtx,
                    title = "Antigravity 连接已中断",
                    detail = disconnectedReason.ifBlank { "网络断开，云端将继续完成" },
                    isError = true
                )
            }
        }
    }

    fun cancelActiveRun() {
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
                activeRunId = "",
                messages = st.messages.map { m ->
                    if (m.isStreaming) m.copy(isStreaming = false, meta = "已手动停止") else m
                }
            )
        }
        showToast("已中止当前任务")
    }

    private fun updateAssistantMessage(msgId: String, transform: (ChatMessage) -> ChatMessage) {
        _state.update { st ->
            st.copy(
                messages = st.messages.map { if (it.id == msgId) transform(it) else it }
            )
        }
    }

    private fun handleAgyJsonEvent(msgId: String, json: JSONObject) {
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
                        updateAssistantMessage(msgId) { msg ->
                            msg.copy(text = msg.text + delta)
                        }
                    }
                } else if (stepType == "tool") {
                    val toolName = su.optString("tool_name", "tool")
                    val toolInfo = su.optJSONObject("tool_info")
                    val summary = buildToolSummary(toolName, toolInfo)
                    val output = toolInfo?.optString("output", "")?.take(1200) ?: ""
                    val errObj = toolInfo?.optJSONObject("error")
                    val errText = errObj?.optString("message", "") ?: ""

                    val trace = ToolTrace(
                        stepIndex = stepIndex,
                        toolName = toolName,
                        state = stateStr,
                        summary = summary,
                        output = output,
                        error = errText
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
                        meta = metaText
                    )
                }
            }
        }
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
