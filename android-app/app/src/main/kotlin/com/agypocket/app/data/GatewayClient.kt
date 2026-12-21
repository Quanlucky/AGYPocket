package com.agypocket.app.data

import com.agypocket.app.model.AccountProfile
import com.agypocket.app.model.AccountsState
import com.agypocket.app.model.ChatMessage
import com.agypocket.app.model.ConversationItem
import com.agypocket.app.model.ElicitationField
import com.agypocket.app.model.ElicitationOption
import com.agypocket.app.model.FileEntry
import com.agypocket.app.model.GitBranchesInfo
import com.agypocket.app.model.GitChangeFile
import com.agypocket.app.model.GitChangesPreview
import com.agypocket.app.model.GitCommitItem
import com.agypocket.app.model.GitStatusInfo
import com.agypocket.app.model.LoginChallenge
import com.agypocket.app.model.MessageAttachment
import com.agypocket.app.model.PendingElicitationRequest
import com.agypocket.app.model.PendingPermissionRequest
import com.agypocket.app.model.PermissionOptionItem
import com.agypocket.app.model.ProjectItem
import com.agypocket.app.model.QuotaBucket
import com.agypocket.app.model.QuotaGroup
import com.agypocket.app.model.SearchHit
import com.agypocket.app.model.ServerCacheBucket
import com.agypocket.app.model.ServerCacheCleanResult
import com.agypocket.app.model.ServerCacheStats
import com.agypocket.app.model.ServerInfo
import com.agypocket.app.model.ServerProfile
import com.agypocket.app.model.SyncStatusInfo
import com.agypocket.app.model.ToolTrace
import com.agypocket.app.model.UsageInfo
import com.agypocket.app.model.VcdChange
import com.agypocket.app.model.VcdSignal
import com.agypocket.app.model.VcdWaveformData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

sealed class StreamEvent {
    abstract val seq: Int

    data class RunStarted(
        val runId: String,
        val mode: String = "",
        val planSoftGuard: Boolean = false,
        val checkpointRef: String = "",
        val checkpointKind: String = "",
        val checkpointProject: String = "",
        override val seq: Int = 0
    ) : StreamEvent()
    data class AgyEvent(val json: JSONObject, override val seq: Int = 0) : StreamEvent()
    data class StderrLine(val text: String, override val seq: Int = 0) : StreamEvent()
    data class RawLine(val text: String, override val seq: Int = 0) : StreamEvent()
    data class Done(
        val exitCode: Int,
        val conversationId: String,
        val stderrSummary: String,
        val title: String = "",
        val checkpointRef: String = "",
        val checkpointKind: String = "",
        val checkpointProject: String = "",
        override val seq: Int = 0
    ) : StreamEvent()
    data class Error(val message: String, override val seq: Int = 0) : StreamEvent()
    data class Disconnected(val message: String, val canResume: Boolean = true, override val seq: Int = 0) : StreamEvent()
    data class PermissionRequest(val request: PendingPermissionRequest, override val seq: Int = 0) : StreamEvent()
    data class PermissionResolved(
        val requestId: String,
        val optionId: String = "",
        val cancelled: Boolean = false,
        override val seq: Int = 0
    ) : StreamEvent()
    data class ElicitationRequest(val request: PendingElicitationRequest, override val seq: Int = 0) : StreamEvent()
    data class ElicitationResolved(
        val requestId: String,
        val action: String = "",
        override val seq: Int = 0
    ) : StreamEvent()
}

data class ActiveRunSummary(
    val runId: String,
    val conversationId: String,
    val project: String,
    val done: Boolean
)

class GatewayClient {

    private val pinnedSocketFactoryCache = ConcurrentHashMap<String, SSLSocketFactory>()

    private fun normalizeFingerprint(fp: String): String =
        fp.replace(":", "").replace(" ", "").trim().uppercase()

    private fun sha256Hex(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    private fun getPinnedSslSocketFactory(rawFingerprint: String): SSLSocketFactory {
        val expected = normalizeFingerprint(rawFingerprint)
        return pinnedSocketFactoryCache.getOrPut(expected) {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    val leaf = chain?.firstOrNull() ?: throw CertificateException("服务器未提供 TLS 证书")
                    val actual = normalizeFingerprint(sha256Hex(leaf))
                    if (actual != expected) {
                        throw CertificateException("TLS 证书指纹不匹配！预期 ${expected.take(12)}...，实际 ${actual.take(12)}...")
                    }
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(tm), SecureRandom())
            }.socketFactory
        }
    }

    suspend fun probeTlsFingerprint(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = baseUrl.trim().trimEnd('/')
            if (!clean.startsWith("https://", ignoreCase = true)) {
                throw IllegalArgumentException("仅 https:// 地址支持提取 TLS 证书指纹")
            }
            var capturedFp = ""
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    val leaf = chain?.firstOrNull() ?: throw CertificateException("无证书")
                    capturedFp = sha256Hex(leaf)
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val ctx = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(tm), SecureRandom())
            }
            val conn = (URL("$clean/health").openConnection() as HttpsURLConnection).apply {
                sslSocketFactory = ctx.socketFactory
                hostnameVerifier = HostnameVerifier { _, _ -> true }
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
            }
            try {
                conn.connect()
                conn.responseCode
            } finally {
                conn.disconnect()
            }
            if (capturedFp.isBlank()) throw IllegalStateException("未能获取到服务器证书")
            capturedFp
        }
    }

    private fun cleanBase(server: ServerProfile): String =
        server.baseUrl.trim().trimEnd('/')

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun openConnection(
        server: ServerProfile,
        path: String,
        method: String = "GET",
        connectTimeoutMs: Int = 8000,
        readTimeoutMs: Int = 30000
    ): HttpURLConnection {
        val url = URL("${cleanBase(server)}$path")
        val conn = url.openConnection() as HttpURLConnection
        if (conn is HttpsURLConnection && server.tlsFingerprint.isNotBlank()) {
            conn.sslSocketFactory = getPinnedSslSocketFactory(server.tlsFingerprint)
            conn.hostnameVerifier = HostnameVerifier { _, _ -> true }
        }
        conn.requestMethod = method
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.setRequestProperty("Accept", "application/json")
        if (server.token.isNotBlank()) {
            conn.setRequestProperty("Authorization", "Bearer ${server.token.trim()}")
        }
        return conn
    }

    private fun requestJson(
        server: ServerProfile,
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        readTimeoutMs: Int = 30000
    ): Pair<Int, JSONObject> {
        val conn = openConnection(server, path, method, readTimeoutMs = readTimeoutMs)
        try {
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body.toString())
                    writer.flush()
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
            val json = try {
                JSONObject(text)
            } catch (_: Exception) {
                JSONObject().put("error", text.ifBlank { "HTTP $code" })
            }
            return code to json
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchServerInfo(server: ServerProfile): ServerInfo = withContext(Dispatchers.IO) {
        if (server.baseUrl.isBlank()) {
            return@withContext ServerInfo(online = false, error = "请先填写服务器地址")
        }
        try {
            val (code, json) = requestJson(server, "/api/info", readTimeoutMs = 12000)
            if (code !in 200..299) {
                return@withContext ServerInfo(
                    online = false,
                    error = json.optString("error", "连接失败 (HTTP $code)")
                )
            }
            ServerInfo(
                online = true,
                version = json.optString("version"),
                hostname = json.optString("hostname"),
                os = json.optString("os"),
                arch = json.optString("arch"),
                workspaceRoot = json.optString("workspace_root"),
                agyInstalled = json.optBoolean("agy_installed", false),
                agyLoggedIn = json.optBoolean("agy_logged_in", false),
                gitInstalled = json.optBoolean("git_installed", false),
                iverilogInstalled = json.optBoolean("iverilog_installed", false),
                verilatorInstalled = json.optBoolean("verilator_installed", false),
                tlsEnabled = json.optBoolean("tls_enabled", false),
                tlsFingerprint = json.optString("tls_fingerprint", ""),
                allowGitPush = json.optBoolean("allow_git_push", false),
                ramUsedMb = if (json.isNull("ram_used_mb")) null else json.optDouble("ram_used_mb"),
                ramTotalMb = if (json.isNull("ram_total_mb")) null else json.optDouble("ram_total_mb"),
                swapUsedMb = if (json.isNull("swap_used_mb")) null else json.optDouble("swap_used_mb"),
                swapTotalMb = if (json.isNull("swap_total_mb")) null else json.optDouble("swap_total_mb"),
                diskFreeGb = if (json.isNull("disk_free_gb")) null else json.optDouble("disk_free_gb"),
                diskTotalGb = if (json.isNull("disk_total_gb")) null else json.optDouble("disk_total_gb")
            )
        } catch (e: Exception) {
            ServerInfo(online = false, error = e.message ?: "无法连接到服务器")
        }
    }

    suspend fun fetchProjects(server: ServerProfile): Result<List<ProjectItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, json) = requestJson(server, "/api/projects")
            if (code !in 200..299) {
                throw IllegalStateException(json.optString("error", "获取项目列表失败 (HTTP $code)"))
            }
            val arr = json.optJSONArray("projects")
            if (arr == null) emptyList() else (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ProjectItem(
                    name = o.optString("name"),
                    path = o.optString("path"),
                    isGit = o.optBoolean("is_git", false),
                    branch = o.optString("branch"),
                    dirtyCount = o.optInt("dirty_count", 0),
                    hasProgressMd = o.optBoolean("has_progress_md", false),
                    hdlFileCount = o.optInt("hdl_file_count", 0),
                    updatedAt = o.optLong("updated_at", 0L)
                )
            }
        }
    }

    suspend fun createProject(server: ServerProfile, name: String, initGit: Boolean = true): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("name", name).put("init_git", initGit)
                val (code, json) = requestJson(server, "/api/projects/create", "POST", payload)
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "创建项目失败 (HTTP $code)"))
                }
                "已创建项目：$name"
            }
        }

    suspend fun cloneProject(server: ServerProfile, url: String, name: String = ""): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("url", url).put("name", name)
                val (code, json) = requestJson(server, "/api/projects/clone", "POST", payload, readTimeoutMs = 120000)
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "克隆仓库失败 (HTTP $code)"))
                }
                val projName = json.optJSONObject("project")?.optString("name") ?: name
                "克隆成功：$projName"
            }
        }

    suspend fun fetchFiles(server: ServerProfile, project: String, relDir: String = ""): Result<Pair<String, List<FileEntry>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encodedDir = URLEncoder.encode(relDir, "UTF-8")
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/files?dir=$encodedDir&tree=1")
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "获取目录内容失败"))
                }
                val entriesArr = json.optJSONArray("entries")
                if (entriesArr != null) {
                    val normDir = json.optString("dir", relDir)
                    val entries = (0 until entriesArr.length()).map { i ->
                        val o = entriesArr.getJSONObject(i)
                        FileEntry(
                            name = o.optString("name", o.optString("path").substringAfterLast('/')),
                            path = o.optString("path"),
                            isDir = o.optBoolean("is_dir", false),
                            size = o.optLong("size", 0L),
                            itemCount = o.optInt("item_count", 0)
                        )
                    }
                    normDir to entries
                } else {
                    // Backwards-compatible fallback for older server.py returning flat files list
                    val arr = json.optJSONArray("files")
                    val prefix = if (relDir.isBlank()) "" else "${relDir.trimEnd('/')}/"
                    val folders = linkedMapOf<String, Int>()
                    val directFiles = mutableListOf<FileEntry>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val fullPath = o.optString("path")
                            if (!fullPath.startsWith(prefix)) continue
                            val rest = fullPath.removePrefix(prefix)
                            if (rest.isBlank()) continue
                            val slashIdx = rest.indexOf('/')
                            if (slashIdx > 0) {
                                val folderName = rest.substring(0, slashIdx)
                                folders[folderName] = (folders[folderName] ?: 0) + 1
                            } else {
                                directFiles.add(
                                    FileEntry(
                                        name = rest,
                                        path = fullPath,
                                        isDir = false,
                                        size = o.optLong("size", 0L)
                                    )
                                )
                            }
                        }
                    }
                    val folderEntries = folders.entries
                        .sortedBy { it.key.lowercase() }
                        .map { (name, count) ->
                            FileEntry(name = name, path = "$prefix$name", isDir = true, itemCount = count)
                        }
                    val sortedFiles = directFiles.sortedBy { it.name.lowercase() }
                    relDir to (folderEntries + sortedFiles)
                }
            }
        }

    suspend fun fetchFileContent(server: ServerProfile, project: String, relPath: String): Result<String> =
        fetchFileSmart(server, project, relPath).map { it.second }

    suspend fun fetchFileSmart(server: ServerProfile, project: String, relPath: String): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encodedPath = URLEncoder.encode(relPath, "UTF-8")
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/file?path=$encodedPath")
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "读取文件失败"))
                }
                val resolved = json.optString("path", relPath).ifBlank { relPath }
                resolved to json.optString("content", "")
            }
        }

    suspend fun probeLocalTermuxGateway(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("http://127.0.0.1:8765/health").openConnection() as HttpURLConnection).apply {
                connectTimeout = 1200
                readTimeout = 1200
                requestMethod = "GET"
            }
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    suspend fun saveFileContent(server: ServerProfile, project: String, relPath: String, content: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("path", relPath)
                    .put("content", content)
                val (code, json) = requestJson(
                    server,
                    "/api/projects/${encodeSegment(project)}/file",
                    "POST",
                    payload,
                    readTimeoutMs = 20000
                )
                if (code == 404) throw IllegalStateException("服务器网关未升级到 v4.0，请先更新 server.py 再保存文件")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "保存文件失败 (HTTP $code)"))
                }
            }
        }

    suspend fun fetchGitStatus(server: ServerProfile, project: String): Result<GitStatusInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/git/status")
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "获取 Git 状态失败"))
                }
                val commitsArr = json.optJSONArray("commits")
                val commits = if (commitsArr == null) emptyList() else (0 until commitsArr.length()).map { i ->
                    val c = commitsArr.getJSONObject(i)
                    GitCommitItem(c.optString("hash"), c.optString("message"), c.optString("time"))
                }
                GitStatusInfo(
                    isGit = json.optBoolean("is_git", false),
                    branch = json.optString("branch"),
                    status = json.optString("status"),
                    commits = commits
                )
            }
        }

    suspend fun fetchGitDiff(server: ServerProfile, project: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/git/diff")
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "获取 Diff 失败"))
                }
                json.optString("diff", "工作区干净，没有改动。")
            }
        }

    suspend fun fetchGitBranches(server: ServerProfile, project: String): Result<GitBranchesInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/git/branches")
                if (code == 404) {
                    throw IllegalStateException("服务器网关版本较旧，请先更新 server.py 再管理分支")
                }
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "获取分支列表失败"))
                }
                val localArr = json.optJSONArray("local")
                val remoteArr = json.optJSONArray("remote")
                val locals = if (localArr == null) emptyList() else (0 until localArr.length()).map { localArr.getString(it) }
                val remotes = if (remoteArr == null) emptyList() else (0 until remoteArr.length()).map { remoteArr.getString(it) }
                GitBranchesInfo(
                    isGit = json.optBoolean("is_git", false),
                    current = json.optString("current"),
                    local = locals,
                    remote = remotes
                )
            }
        }

    suspend fun createGitBranch(server: ServerProfile, project: String, branchName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("name", branchName)
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/git/branch/create", "POST", payload)
                if (code == 404) throw IllegalStateException("服务器网关版本较旧，请先更新 server.py")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", json.optString("output", "创建分支失败")))
                }
                json.optString("output").ifBlank { "已创建并切换到新分支：$branchName" }
            }
        }

    suspend fun checkoutGitBranch(server: ServerProfile, project: String, branchName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("name", branchName)
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/git/branch/checkout", "POST", payload)
                if (code == 404) throw IllegalStateException("服务器网关版本较旧，请先更新 server.py")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", json.optString("output", "切换分支失败")))
                }
                json.optString("output").ifBlank { "已切换到分支：$branchName" }
            }
        }

    suspend fun deleteGitBranch(server: ServerProfile, project: String, branchName: String, force: Boolean = false): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("name", branchName).put("force", force)
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/git/branch/delete", "POST", payload)
                if (code == 404) throw IllegalStateException("服务器网关版本较旧，请先更新 server.py")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", json.optString("output", "删除分支失败")))
                }
                json.optString("output").ifBlank { "已删除分支：$branchName" }
            }
        }

    suspend fun forkConversation(
        server: ServerProfile,
        parentConversationId: String,
        project: String,
        title: String,
        mode: String = "branch",
        upToMessageId: String = ""
    ): Result<Pair<ConversationItem, List<ChatMessage>>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("parent_conversation_id", parentConversationId)
                .put("project", project)
                .put("title", title)
                .put("mode", mode)
                .put("up_to_message_id", upToMessageId)
            val (code, json) = requestJson(server, "/api/conversations/fork", "POST", payload, readTimeoutMs = 15000)
            if (code == 404) throw IllegalStateException("服务器网关未升级到 v2.1，请先更新 server.py")
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", "创建分支对话失败"))
            }
            val b = json.getJSONObject("branch")
            val item = ConversationItem(
                conversationId = b.optString("conversation_id"),
                parentConversationId = b.optString("parent_conversation_id"),
                project = b.optString("project"),
                title = b.optString("title"),
                lastPrompt = b.optString("last_prompt"),
                lastResponse = b.optString("last_response"),
                model = b.optString("model"),
                status = b.optString("status"),
                updatedAt = b.optLong("updated_at", System.currentTimeMillis()),
                turns = b.optInt("turns", 1),
                source = b.optString("source", "branch")
            )
            val arr = json.optJSONArray("messages")
            val msgs = if (arr == null) emptyList() else (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ChatMessage(
                    id = o.optString("id", java.util.UUID.randomUUID().toString()),
                    isUser = o.optBoolean("is_user", false),
                    text = o.optString("text", ""),
                    meta = o.optString("meta", ""),
                    timestamp = o.optLong("timestamp", System.currentTimeMillis())
                )
            }
            item to msgs
        }
    }

    suspend fun mergeBranchConversation(
        server: ServerProfile,
        branchId: String,
        targetId: String,
        branchTitle: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("branch_conversation_id", branchId)
                .put("target_conversation_id", targetId)
                .put("branch_title", branchTitle)
            val (code, json) = requestJson(server, "/api/conversations/merge", "POST", payload, readTimeoutMs = 15000)
            if (code == 404) throw IllegalStateException("服务器网关未升级到 v2.1，请先更新 server.py")
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", "合并分支失败"))
            }
            json.optString("merge_prompt", "")
        }
    }

    suspend fun deleteConversation(server: ServerProfile, conversationId: String = "", clearAll: Boolean = false): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("conversation_id", conversationId).put("all", clearAll)
                val (code, json) = requestJson(server, "/api/conversations/delete", "POST", payload)
                if (code == 404) throw IllegalStateException("服务器网关版本较旧，请先更新 server.py 再删除对话")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "删除对话失败"))
                }
                json.optInt("deleted_count", 1)
            }
        }

    suspend fun gitPull(server: ServerProfile, project: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(
                    server,
                    "/api/projects/${encodeSegment(project)}/git/pull",
                    "POST",
                    JSONObject(),
                    readTimeoutMs = 65000
                )
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "Git Pull 失败"))
                }
                val ok = json.optBoolean("ok", false)
                val out = json.optString("output", "")
                if (!ok) throw IllegalStateException(out.ifBlank { "Git Pull 失败" })
                out.ifBlank { "Already up to date." }
            }
        }

    suspend fun fetchProjectFileIndex(server: ServerProfile, project: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/files", readTimeoutMs = 10000)
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "获取项目文件索引失败"))
                }
                val arr = json.optJSONArray("files")
                if (arr != null) {
                    (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.optString("path")?.takeIf { it.isNotBlank() }
                    }
                } else {
                    val entries = json.optJSONArray("entries")
                    if (entries == null) emptyList() else (0 until entries.length()).mapNotNull { i ->
                        entries.optJSONObject(i)?.optString("path")?.takeIf { it.isNotBlank() }
                    }
                }
            }
        }

    suspend fun fetchGitChanges(server: ServerProfile, project: String): Result<GitChangesPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(server, "/api/projects/${encodeSegment(project)}/git/changes", readTimeoutMs = 12000)
                if (code == 404) {
                    throw IllegalStateException("服务器网关版本较旧，请先更新 server.py")
                }
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "获取待提交文件列表失败"))
                }
                val arr = json.optJSONArray("files")
                val files = if (arr == null) emptyList() else (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    GitChangeFile(
                        path = o.optString("path"),
                        status = o.optString("status", "M"),
                        ignoredSyncFile = o.optBoolean("ignored_sync_file", false),
                        selectedDefault = o.optBoolean("selected_default", true)
                    )
                }
                GitChangesPreview(
                    branch = json.optString("branch"),
                    allowGitPush = json.optBoolean("allow_git_push", false),
                    files = files
                )
            }
        }

    suspend fun restoreGitCheckpoint(
        server: ServerProfile,
        project: String,
        ref: String,
        kind: String = "stash"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("ref", ref)
                .put("kind", kind)
            val (code, json) = requestJson(
                server,
                "/api/projects/${encodeSegment(project)}/git/checkpoint/restore",
                "POST",
                payload,
                readTimeoutMs = 30000
            )
            if (code == 404) throw IllegalStateException("服务器网关版本较旧，请先更新 server.py 再回滚代码")
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", "回滚快照失败"))
            }
            json.optString("output").ifBlank { "已恢复到快照 ${ref.take(8)}" }
        }
    }

    suspend fun gitPush(
        server: ServerProfile,
        project: String,
        message: String,
        selectedFiles: List<String>? = null
    ): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("message", message)
                if (selectedFiles != null) {
                    val arr = JSONArray()
                    selectedFiles.forEach { arr.put(it) }
                    payload.put("files", arr)
                }
                val (code, json) = requestJson(
                    server,
                    "/api/projects/${encodeSegment(project)}/git/push",
                    "POST",
                    payload,
                    readTimeoutMs = 65000
                )
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "Git Push 失败"))
                }
                val ok = json.optBoolean("ok", false)
                val out = json.optString("output", "")
                if (!ok) throw IllegalStateException(out.ifBlank { "Git Push 失败" })
                out.ifBlank { "推送成功！" }
            }
        }

    suspend fun runExecCommand(server: ServerProfile, project: String, command: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("command", command).put("timeout", 90)
                val (code, json) = requestJson(
                    server,
                    "/api/projects/${encodeSegment(project)}/exec",
                    "POST",
                    payload,
                    readTimeoutMs = 95000
                )
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "执行命令失败"))
                }
                val exitCode = json.optInt("code", -1)
                val out = json.optString("output", "")
                "退出码: $exitCode\n\n${out.ifBlank { "(无输出)" }}"
            }
        }

    suspend fun fetchConversations(server: ServerProfile, project: String = ""): Result<List<ConversationItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val query = if (project.isNotBlank()) "?project=${URLEncoder.encode(project, "UTF-8")}" else ""
                val (code, json) = requestJson(server, "/api/conversations$query")
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "获取历史会话失败"))
                }
                val arr = json.optJSONArray("conversations")
                if (arr == null) emptyList() else (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    ConversationItem(
                        conversationId = o.optString("conversation_id"),
                        parentConversationId = o.optString("parent_conversation_id", ""),
                        project = o.optString("project"),
                        title = o.optString("title"),
                        lastPrompt = o.optString("last_prompt"),
                        lastResponse = o.optString("last_response"),
                        model = o.optString("model"),
                        status = o.optString("status"),
                        updatedAt = o.optLong("updated_at", 0L),
                        turns = o.optInt("turns", 1),
                        source = o.optString("source", "")
                    )
                }
            }
        }

    suspend fun fetchConversationMessages(server: ServerProfile, conversationId: String): Result<Pair<String, List<ChatMessage>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(server, "/api/conversations/${encodeSegment(conversationId)}/messages", readTimeoutMs = 15000)
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "读取历史消息失败"))
                }
                val src = json.optString("source", "")
                val arr = json.optJSONArray("messages")
                val list = if (arr == null) emptyList() else (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    val toolsArr = o.optJSONArray("tools")
                    val tools = if (toolsArr == null) emptyList() else (0 until toolsArr.length()).map { j ->
                        val t = toolsArr.getJSONObject(j)
                        ToolTrace(
                            stepIndex = t.optInt("step_index", j),
                            toolName = t.optString("tool_name", "tool"),
                            state = t.optString("state", "DONE"),
                            summary = t.optString("summary", ""),
                            output = t.optString("output", ""),
                            error = t.optString("error", ""),
                            addedLines = t.optInt("added_lines", 0),
                            removedLines = t.optInt("removed_lines", 0),
                            diffPreview = t.optString("diff_preview", "")
                        )
                    }
                    val attArr = o.optJSONArray("attachments")
                    val attachments = if (attArr == null) emptyList() else (0 until attArr.length()).mapNotNull { j ->
                        val a = attArr.optJSONObject(j) ?: return@mapNotNull null
                        val rPath = a.optString("path", "").trim()
                        val aName = a.optString("name", "").trim().ifBlank {
                            rPath.replace('\\', '/').substringAfterLast('/')
                        }
                        if (aName.isBlank() && rPath.isBlank()) null
                        else MessageAttachment(fileName = aName, remotePath = rPath)
                    }
                    ChatMessage(
                        id = o.optString("id", java.util.UUID.randomUUID().toString()),
                        isUser = o.optBoolean("is_user", false),
                        text = o.optString("text", ""),
                        attachments = attachments,
                        tools = tools,
                        isStreaming = false,
                        meta = o.optString("meta", ""),
                        timestamp = o.optLong("timestamp", System.currentTimeMillis()),
                        tokenCount = o.optInt("token_count", 0)
                    )
                }
                src to list
            }
        }

    suspend fun fetchModels(server: ServerProfile): Result<Pair<List<String>, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, json) = requestJson(server, "/api/models", readTimeoutMs = 12000)
                if (code !in 200..299) {
                    throw IllegalStateException(json.optString("error", "获取模型列表失败"))
                }
                val arr = json.optJSONArray("models")
                val raw = json.optString("raw", "")
                val list = mutableListOf<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val m = arr.optString(i).trim()
                        if (m.isNotBlank() && m != "default" && !list.contains(m)) {
                            list.add(m)
                        }
                    }
                }
                list to raw
            }
        }

    suspend fun fetchUsage(server: ServerProfile, forceRefresh: Boolean = false): UsageInfo =
        withContext(Dispatchers.IO) {
            try {
                val qs = if (forceRefresh) "?refresh=1" else ""
                val (code, json) = requestJson(server, "/api/usage$qs", readTimeoutMs = 28000)
                if (code == 404) {
                    return@withContext UsageInfo(
                        ok = false,
                        error = "当前服务器网关版本较旧，更新一下 server.py 即可查看额度"
                    )
                }
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    return@withContext UsageInfo(
                        ok = false,
                        account = json.optString("account"),
                        error = json.optString("error", "获取额度失败 (HTTP $code)")
                    )
                }
                val groupsArr = json.optJSONArray("groups")
                val groups = mutableListOf<QuotaGroup>()
                if (groupsArr != null) {
                    for (i in 0 until groupsArr.length()) {
                        val g = groupsArr.getJSONObject(i)
                        val bArr = g.optJSONArray("buckets")
                        val buckets = mutableListOf<QuotaBucket>()
                        if (bArr != null) {
                            for (j in 0 until bArr.length()) {
                                val b = bArr.getJSONObject(j)
                                buckets.add(
                                    QuotaBucket(
                                        id = b.optString("id"),
                                        name = b.optString("name"),
                                        window = b.optString("window"),
                                        remainingFraction = b.optDouble("remaining_fraction", 0.0),
                                        resetTime = b.optString("reset_time"),
                                        description = b.optString("description")
                                    )
                                )
                            }
                        }
                        groups.add(
                            QuotaGroup(
                                name = g.optString("name"),
                                description = g.optString("description"),
                                buckets = buckets
                            )
                        )
                    }
                }
                UsageInfo(
                    ok = true,
                    account = json.optString("account"),
                    description = json.optString("description"),
                    groups = groups
                )
            } catch (e: Exception) {
                UsageInfo(ok = false, error = e.message ?: "无法获取额度")
            }
        }

    suspend fun fetchAccounts(server: ServerProfile): AccountsState = withContext(Dispatchers.IO) {
        try {
            val (code, json) = requestJson(server, "/api/accounts", readTimeoutMs = 12000)
            if (code == 404) {
                return@withContext AccountsState(ok = false, error = "当前服务器网关尚未升级到 v2.0，更新 server.py 后支持多账号切换")
            }
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                return@withContext AccountsState(ok = false, error = json.optString("error", "读取账号列表失败"))
            }
            val arr = json.optJSONArray("profiles")
            val list = if (arr == null) emptyList() else (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AccountProfile(
                    id = o.optString("id"),
                    label = o.optString("label"),
                    email = o.optString("email"),
                    isDefault = o.optBoolean("is_default", false)
                )
            }
            AccountsState(
                ok = true,
                activeId = json.optString("active", "default"),
                currentEmail = json.optString("current_email"),
                loggedIn = json.optBoolean("logged_in", false),
                multiProfileSupported = json.optBoolean("multi_profile_supported", false),
                profiles = list
            )
        } catch (e: Exception) {
            AccountsState(ok = false, error = e.message ?: "无法读取账号")
        }
    }

    suspend fun switchAccount(server: ServerProfile, accountId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, json) = requestJson(server, "/api/accounts/switch", "POST", JSONObject().put("account_id", accountId))
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", "切换账号失败"))
            }
            json.optString("email").ifBlank { accountId }
        }
    }

    suspend fun startAccountLogin(server: ServerProfile, mode: String, label: String = ""): Result<LoginChallenge> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("mode", mode).put("label", label)
                val (code, json) = requestJson(server, "/api/accounts/login/start", "POST", payload, readTimeoutMs = 15000)
                if (code == 404) throw IllegalStateException("服务器网关未升级到 v2.0，请先更新 server.py")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "无法获取 Google 登录链接"))
                }
                LoginChallenge(
                    sessionId = json.optString("session_id"),
                    authUrl = json.optString("auth_url")
                )
            }
        }

    suspend fun submitAccountLoginCode(server: ServerProfile, sessionId: String, authCode: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("session_id", sessionId).put("code", authCode)
                val (code, json) = requestJson(server, "/api/accounts/login/submit", "POST", payload, readTimeoutMs = 28000)
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "提交授权码失败"))
                }
                json.optString("email").ifBlank { "登录成功" }
            }
        }

    suspend fun deleteAccount(server: ServerProfile, accountId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, json) = requestJson(server, "/api/accounts/delete", "POST", JSONObject().put("account_id", accountId))
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", "删除账号配置失败"))
            }
        }
    }

    suspend fun fetchSyncStatus(server: ServerProfile): SyncStatusInfo = withContext(Dispatchers.IO) {
        try {
            val (code, json) = requestJson(server, "/api/sync/status", readTimeoutMs = 10000)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                return@withContext SyncStatusInfo(ok = false, error = json.optString("error", "请先更新服务器 server.py"))
            }
            SyncStatusInfo(
                ok = true,
                syncDir = json.optString("sync_dir"),
                cloudNotesDir = json.optString("cloud_notes_dir"),
                cloudNotesCount = json.optInt("cloud_notes_count", 0),
                desktopMirrorConvs = json.optInt("desktop_mirror_convs", 0),
                desktopMirrorUpdatedAt = json.optLong("desktop_mirror_updated_at", 0L),
                syncthingActive = json.optBoolean("syncthing_active", false)
            )
        } catch (e: Exception) {
            SyncStatusInfo(ok = false, error = e.message)
        }
    }

    suspend fun triggerManualSyncExport(server: ServerProfile): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, json) = requestJson(server, "/api/sync/export", "POST", JSONObject(), readTimeoutMs = 30000)
            if (code == 404) throw IllegalStateException("服务器网关未升级到 v2.0，请先更新 server.py")
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", "同步导出失败"))
            }
            json.optString("message", "已触发同步导出")
        }
    }

    private fun parseServerCacheStats(json: JSONObject): ServerCacheStats {
        val bucketsObj = json.optJSONObject("buckets")
        val buckets = linkedMapOf<Int, ServerCacheBucket>()
        listOf(0, 7, 30, 90).forEach { d ->
            val b = bucketsObj?.optJSONObject(d.toString())
            if (b != null) {
                buckets[d] = ServerCacheBucket(
                    days = d,
                    count = b.optInt("count", 0),
                    bytes = b.optLong("bytes", 0L)
                )
            }
        }
        return ServerCacheStats(
            ok = true,
            uploadsCount = json.optInt("uploads_count", 0),
            uploadsBytes = json.optLong("uploads_bytes", 0L),
            runsCount = json.optInt("runs_count", 0),
            runsBytes = json.optLong("runs_bytes", 0L),
            totalCount = json.optInt("total_count", 0),
            totalBytes = json.optLong("total_bytes", 0L),
            buckets = buckets
        )
    }

    suspend fun fetchServerCacheStats(server: ServerProfile): ServerCacheStats = withContext(Dispatchers.IO) {
        try {
            val (code, json) = requestJson(server, "/api/cache/stats", readTimeoutMs = 10000)
            if (code == 404) {
                return@withContext ServerCacheStats(ok = false, error = "服务端网关尚未更新到 v5.2.3，请先运行 update-vps.sh")
            }
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                return@withContext ServerCacheStats(ok = false, error = json.optString("error", "读取服务器缓存信息失败"))
            }
            parseServerCacheStats(json)
        } catch (e: Exception) {
            ServerCacheStats(ok = false, error = e.message ?: "无法获取服务器缓存信息")
        }
    }

    suspend fun cleanServerCache(server: ServerProfile, olderThanDays: Int): Result<ServerCacheCleanResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("older_than_days", olderThanDays.coerceAtLeast(0))
                val (code, json) = requestJson(server, "/api/cache/clean", "POST", payload, readTimeoutMs = 30000)
                if (code == 404) {
                    throw IllegalStateException("服务端网关尚未更新到 v5.2.3，请先运行 update-vps.sh")
                }
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "清理服务器缓存失败"))
                }
                val statsJson = json.optJSONObject("stats")
                val updatedStats = if (statsJson != null) parseServerCacheStats(statsJson) else ServerCacheStats()
                ServerCacheCleanResult(
                    olderThanDays = json.optInt("older_than_days", olderThanDays),
                    deletedCount = json.optInt("deleted_count", 0),
                    freedBytes = json.optLong("freed_bytes", 0L),
                    stats = updatedStats
                )
            }
        }

    suspend fun fetchActiveRuns(server: ServerProfile): List<ActiveRunSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, json) = requestJson(server, "/api/runs", readTimeoutMs = 8000)
            if (code !in 200..299 || !json.optBoolean("ok", false)) return@runCatching emptyList()
            val arr = json.optJSONArray("runs") ?: return@runCatching emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val rid = o.optString("run_id").trim()
                if (rid.isBlank()) return@mapNotNull null
                ActiveRunSummary(
                    runId = rid,
                    conversationId = o.optString("conversation_id"),
                    project = o.optString("project"),
                    done = o.optBoolean("done", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun cancelRun(server: ServerProfile, runId: String) = withContext(Dispatchers.IO) {
        runCatching {
            requestJson(server, "/api/chat/cancel", "POST", JSONObject().put("run_id", runId), readTimeoutMs = 5000)
        }
    }

    suspend fun respondToPermission(
        server: ServerProfile,
        requestId: String,
        optionId: String = "",
        cancelled: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("request_id", requestId)
                .put("option_id", optionId)
                .put("cancelled", cancelled)
            val (code, json) = requestJson(server, "/api/chat/permission", "POST", payload, readTimeoutMs = 10000)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", json.optString("message", "提交审批失败")))
            }
        }
    }

    suspend fun respondToElicitation(
        server: ServerProfile,
        requestId: String,
        action: String = "accept",
        content: JSONObject? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("request_id", requestId)
                .put("action", action)
            if (content != null) {
                payload.put("content", content)
            }
            val (code, json) = requestJson(server, "/api/chat/elicitation", "POST", payload, readTimeoutMs = 10000)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error", json.optString("message", "提交选择失败")))
            }
        }
    }

    suspend fun searchConversations(server: ServerProfile, query: String): Result<List<SearchHit>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val (code, json) = requestJson(server, "/api/search?q=$encoded", readTimeoutMs = 12000)
                if (code == 404) throw IllegalStateException("服务器网关未升级到 v3.0，请先更新 server.py")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "搜索失败"))
                }
                val arr = json.optJSONArray("results") ?: return@runCatching emptyList()
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    SearchHit(
                        conversation = ConversationItem(
                            conversationId = o.optString("conversation_id"),
                            parentConversationId = o.optString("parent_conversation_id"),
                            project = o.optString("project"),
                            title = o.optString("title", "历史对话"),
                            lastPrompt = o.optString("last_prompt"),
                            lastResponse = o.optString("last_response"),
                            model = o.optString("model"),
                            status = o.optString("status"),
                            updatedAt = o.optLong("updated_at", 0L),
                            turns = o.optInt("turns", 1),
                            source = o.optString("source")
                        ),
                        snippet = o.optString("snippet")
                    )
                }
            }
        }

    suspend fun uploadImageBase64(server: ServerProfile, filename: String, base64Data: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("filename", filename)
                    .put("data_base64", base64Data)
                val (code, json) = requestJson(server, "/api/upload", "POST", payload, readTimeoutMs = 30000)
                if (code == 404) throw IllegalStateException("服务器网关未升级到 v3.0，请先更新 server.py")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "图片上传失败"))
                }
                json.optString("path")
            }
        }

    suspend fun downloadRawFile(
        server: ServerProfile,
        remotePath: String,
        project: String,
        cacheDir: File,
        forceRefresh: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRemote = remotePath.trim()
            if (cleanRemote.isBlank()) throw IllegalArgumentException("文件路径为空")
            cacheDir.mkdirs()

            val digest = MessageDigest.getInstance("SHA-256")
                .digest("${server.id}|$project|$cleanRemote".toByteArray(Charsets.UTF_8))
                .take(6)
                .joinToString("") { "%02x".format(it) }

            val rawGuessName = cleanRemote
                .substringBefore('#')
                .substringBefore('?')
                .replace('\\', '/')
                .substringAfterLast('/')
                .ifBlank { "file.bin" }
            val safeGuess = rawGuessName.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_").takeLast(64)
            val cachedMatch = cacheDir.listFiles()?.firstOrNull {
                it.isFile && it.length() > 0L && it.name.startsWith("${digest}_") && !it.name.endsWith(".etag") && !it.name.endsWith(".part")
            }
            val etagFile = File(cacheDir, "${digest}.etag")
            val isImmutableUpload = cleanRemote.replace('\\', '/').contains(".agy-sync/uploads/", ignoreCase = true)
            if (!forceRefresh && isImmutableUpload && cachedMatch != null) {
                return@runCatching cachedMatch
            }
            val savedEtag = if (!forceRefresh && cachedMatch != null && etagFile.isFile) {
                runCatching { etagFile.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
            } else ""

            val qPath = URLEncoder.encode(cleanRemote, "UTF-8")
            val qProj = URLEncoder.encode(project, "UTF-8")
            val endpoint = if (project.isNotBlank()) {
                "/api/file/raw?path=$qPath&project=$qProj"
            } else {
                "/api/file/raw?path=$qPath"
            }
            val conn = openConnection(server, endpoint, "GET", connectTimeoutMs = 10000, readTimeoutMs = 60000)
            conn.setRequestProperty("Accept", "*/*")
            if (savedEtag.isNotBlank()) {
                conn.setRequestProperty("If-None-Match", savedEtag)
            }
            try {
                val code = conn.responseCode
                if (code == 304 && cachedMatch != null && cachedMatch.isFile) {
                    return@runCatching cachedMatch
                }
                if (code !in 200..299) {
                    val errText = (conn.errorStream ?: conn.inputStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    val errMsg = try {
                        JSONObject(errText).optString("error").ifBlank { errText }
                    } catch (_: Exception) {
                        errText
                    }
                    if (code == 404 && errMsg.contains("未知路径")) {
                        throw IllegalStateException("服务端网关尚未更新重启，请先更新并重启 server.py")
                    }
                    throw IllegalStateException(errMsg.ifBlank { "拉取文件失败 (HTTP $code)" })
                }
                val headerName = conn.getHeaderField("X-File-Name")?.let {
                    runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull()
                }?.takeIf { it.isNotBlank() }
                val finalBase = (headerName ?: safeGuess)
                    .replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_")
                    .takeLast(64)
                    .ifBlank { "file.bin" }
                val targetFile = File(cacheDir, "${digest}_$finalBase")
                val tmpFile = File(cacheDir, "${digest}_$finalBase.part")
                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { out ->
                        input.copyTo(out, bufferSize = 32768)
                    }
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                val newEtag = conn.getHeaderField("ETag")?.trim().orEmpty()
                if (newEtag.isNotBlank()) {
                    runCatching { etagFile.writeText(newEtag, Charsets.UTF_8) }
                }
                targetFile
            } catch (e: Exception) {
                if (cachedMatch != null && cachedMatch.isFile && !forceRefresh) {
                    cachedMatch
                } else {
                    throw e
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun fetchVcdWaveform(server: ServerProfile, project: String, relPath: String): Result<VcdWaveformData> =
        withContext(Dispatchers.IO) {
            runCatching {
                val ep = URLEncoder.encode(project, "UTF-8")
                val er = URLEncoder.encode(relPath, "UTF-8")
                val (code, json) = requestJson(server, "/api/projects/$ep/vcd?path=$er", readTimeoutMs = 25000)
                if (code == 404) throw IllegalStateException("服务器网关未升级到 v3.0 或文件不存在")
                if (code !in 200..299 || !json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error", "解析 VCD 波形失败"))
                }
                val sArr = json.optJSONArray("signals")
                val signals = if (sArr == null) emptyList() else (0 until sArr.length()).map { i ->
                    val s = sArr.getJSONObject(i)
                    val cArr = s.optJSONArray("changes")
                    val changes = if (cArr == null) emptyList() else (0 until cArr.length()).map { j ->
                        val pair = cArr.getJSONArray(j)
                        VcdChange(time = pair.optLong(0, 0L), value = pair.optString(1, "0"))
                    }
                    VcdSignal(
                        id = s.optString("id"),
                        name = s.optString("name"),
                        scope = s.optString("scope"),
                        width = s.optInt("width", 1),
                        changes = changes
                    )
                }
                VcdWaveformData(
                    ok = true,
                    path = json.optString("path", relPath),
                    timescale = json.optString("timescale", "1ns"),
                    minTime = json.optLong("min_time", 0L),
                    maxTime = json.optLong("max_time", 100L),
                    truncated = json.optBoolean("truncated", false),
                    signals = signals
                )
            }
        }

    suspend fun streamShellExec(
        server: ServerProfile,
        project: String,
        command: String,
        onStarted: (String) -> Unit,
        onLogLine: (String) -> Unit,
        onDone: (Int) -> Unit,
        onError: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val ep = URLEncoder.encode(project, "UTF-8")
        val conn = openConnection(
            server = server,
            path = "/api/projects/$ep/exec/stream",
            method = "POST",
            connectTimeoutMs = 10000,
            readTimeoutMs = 0
        )
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion {
            runCatching { conn.disconnect() }
        }
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "text/event-stream")
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { w ->
                w.write(JSONObject().put("command", command).toString())
                w.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "HTTP $code"
                onError(if (code == 404) "服务器网关未升级到 v3.0，请先更新 server.py" else errText)
                return@withContext
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var ev = "message"
                val buf = StringBuilder()
                while (isActive) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> ev = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> {
                            if (buf.isNotEmpty()) buf.append('\n')
                            buf.append(line.removePrefix("data:").trimStart())
                        }
                        line.isEmpty() -> {
                            if (buf.isNotEmpty()) {
                                val raw = buf.toString()
                                buf.clear()
                                runCatching {
                                    val obj = JSONObject(raw)
                                    when (ev) {
                                        "run_started" -> onStarted(obj.optString("run_id"))
                                        "log" -> onLogLine(obj.optString("text"))
                                        "done" -> onDone(obj.optInt("exit_code", 0))
                                        "error" -> onError(obj.optString("message", raw))
                                    }
                                }
                                ev = "message"
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isActive) throw CancellationException("Terminal stream cancelled")
            onError(e.message ?: "终端流式连接中断")
        } finally {
            cancelHandle?.dispose()
            conn.disconnect()
        }
    }

    suspend fun streamChat(
        server: ServerProfile,
        project: String,
        prompt: String,
        conversationId: String,
        conversationSource: String,
        model: String,
        mode: String,
        attachments: List<String> = emptyList(),
        onEvent: (StreamEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val conn = openConnection(
            server = server,
            path = "/api/chat/stream",
            method = "POST",
            connectTimeoutMs = 10000,
            readTimeoutMs = 0 // infinite read timeout while streaming long agent turns
        )
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion {
            runCatching { conn.disconnect() }
        }
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "text/event-stream")

            val payload = JSONObject().apply {
                put("project", project)
                put("prompt", prompt)
                if (conversationId.isNotBlank()) put("conversation_id", conversationId)
                if (conversationSource.isNotBlank()) put("conversation_source", conversationSource)
                if (model.isNotBlank() && model != "default") put("model", model)
                if (mode.isNotBlank()) put("mode", mode)
                if (attachments.isNotEmpty()) {
                    val arr = JSONArray()
                    attachments.forEach { arr.put(it) }
                    put("attachments", arr)
                }
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "HTTP $code"
                val msg = try {
                    JSONObject(errText).optString("error", errText)
                } catch (_: Exception) {
                    errText
                }
                onEvent(StreamEvent.Error(msg))
                return@withContext
            }

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                readChatSseStream(reader, onEvent)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isActive) throw CancellationException("Chat stream cancelled")
            onEvent(StreamEvent.Disconnected(e.message ?: "流式连接中断", canResume = true))
        } finally {
            cancelHandle?.dispose()
            conn.disconnect()
        }
    }

    suspend fun resumeChatStream(
        server: ServerProfile,
        runId: String,
        afterSeq: Int,
        onEvent: (StreamEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val conn = openConnection(
            server = server,
            path = "/api/runs/${encodeSegment(runId)}/stream?after=$afterSeq",
            method = "GET",
            connectTimeoutMs = 10000,
            readTimeoutMs = 0
        )
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion {
            runCatching { conn.disconnect() }
        }
        try {
            conn.setRequestProperty("Accept", "text/event-stream")
            val code = conn.responseCode
            if (code == 404) {
                onEvent(StreamEvent.Disconnected("服务器无此任务续传缓存（需升级 server.py 到 v4.0）", canResume = false))
                return@withContext
            }
            if (code !in 200..299) {
                val errText = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "HTTP $code"
                onEvent(StreamEvent.Disconnected(errText, canResume = true))
                return@withContext
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                readChatSseStream(reader, onEvent)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isActive) throw CancellationException("Resume stream cancelled")
            onEvent(StreamEvent.Disconnected(e.message ?: "重连中断", canResume = true))
        } finally {
            cancelHandle?.dispose()
            conn.disconnect()
        }
    }

    private fun readChatSseStream(reader: BufferedReader, onEvent: (StreamEvent) -> Unit) {
        var currentEvent = "message"
        var currentId = 0
        val dataBuffer = StringBuilder()

        while (true) {
            val line = reader.readLine() ?: break
            when {
                line.startsWith(":") -> {
                    // SSE keepalive comment (: ping) — ignore cleanly
                }
                line.startsWith("id:") -> {
                    currentId = line.removePrefix("id:").trim().toIntOrNull() ?: 0
                }
                line.startsWith("event:") -> {
                    currentEvent = line.removePrefix("event:").trim()
                }
                line.startsWith("data:") -> {
                    if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                    dataBuffer.append(line.removePrefix("data:").trimStart())
                }
                line.isEmpty() -> {
                    if (dataBuffer.isNotEmpty()) {
                        dispatchSse(currentEvent, dataBuffer.toString(), currentId, onEvent)
                        dataBuffer.clear()
                        currentEvent = "message"
                        currentId = 0
                    }
                }
            }
        }
        if (dataBuffer.isNotEmpty()) {
            dispatchSse(currentEvent, dataBuffer.toString(), currentId, onEvent)
        }
    }

    private fun dispatchSse(event: String, data: String, sseId: Int, onEvent: (StreamEvent) -> Unit) {
        try {
            val json = JSONObject(data)
            val seq = if (sseId > 0) sseId else json.optInt("_seq", 0)
            when (event) {
                "run_started" -> onEvent(
                    StreamEvent.RunStarted(
                        runId = json.optString("run_id"),
                        mode = json.optString("mode"),
                        planSoftGuard = json.optBoolean("plan_soft_guard", false),
                        checkpointRef = json.optString("checkpoint_ref"),
                        checkpointKind = json.optString("checkpoint_kind"),
                        checkpointProject = json.optString("checkpoint_project"),
                        seq = seq
                    )
                )
                "agy" -> onEvent(StreamEvent.AgyEvent(json, seq))
                "stderr" -> onEvent(StreamEvent.StderrLine(json.optString("text"), seq))
                "raw" -> onEvent(StreamEvent.RawLine(json.optString("text"), seq))
                "done" -> onEvent(
                    StreamEvent.Done(
                        exitCode = json.optInt("exit_code", 0),
                        conversationId = json.optString("conversation_id"),
                        stderrSummary = json.optString("stderr_summary"),
                        title = json.optString("title"),
                        checkpointRef = json.optString("checkpoint_ref"),
                        checkpointKind = json.optString("checkpoint_kind"),
                        checkpointProject = json.optString("checkpoint_project"),
                        seq = seq
                    )
                )
                "permission_request" -> {
                    val optsArr = json.optJSONArray("options")
                    val opts = if (optsArr == null) emptyList() else (0 until optsArr.length()).mapNotNull { i ->
                        val o = optsArr.optJSONObject(i) ?: return@mapNotNull null
                        val oid = o.optString("option_id").trim()
                        if (oid.isBlank()) null else PermissionOptionItem(
                            optionId = oid,
                            name = o.optString("name").ifBlank { oid },
                            kind = o.optString("kind")
                        )
                    }
                    onEvent(
                        StreamEvent.PermissionRequest(
                            request = PendingPermissionRequest(
                                runId = json.optString("run_id"),
                                requestId = json.optString("request_id"),
                                toolName = json.optString("tool_name", "command"),
                                kind = json.optString("kind"),
                                title = json.optString("title", "请求执行操作"),
                                command = json.optString("command"),
                                targetPath = json.optString("target_path"),
                                detail = json.optString("detail"),
                                options = opts
                            ),
                            seq = seq
                        )
                    )
                }
                "permission_resolved" -> onEvent(
                    StreamEvent.PermissionResolved(
                        requestId = json.optString("request_id"),
                        optionId = json.optString("option_id"),
                        cancelled = json.optBoolean("cancelled", false),
                        seq = seq
                    )
                )
                "elicitation_request" -> {
                    val fieldsArr = json.optJSONArray("fields")
                    val fields = if (fieldsArr == null) emptyList() else (0 until fieldsArr.length()).mapNotNull { i ->
                        val f = fieldsArr.optJSONObject(i) ?: return@mapNotNull null
                        val key = f.optString("key").trim()
                        if (key.isBlank()) return@mapNotNull null
                        val optsArr = f.optJSONArray("options")
                        val opts = if (optsArr == null) emptyList() else (0 until optsArr.length()).mapNotNull { j ->
                            val o = optsArr.optJSONObject(j) ?: return@mapNotNull null
                            val v = o.optString("value")
                            if (v.isBlank()) null else ElicitationOption(
                                value = v,
                                label = o.optString("label").ifBlank { v },
                                description = o.optString("description"),
                                recommended = o.optBoolean("recommended", false)
                            )
                        }
                        val kind = f.optString("kind", "single_select")
                        val defRaw = f.opt("default")
                        val defStr = when (defRaw) {
                            is String -> defRaw
                            is Number -> defRaw.toString()
                            else -> ""
                        }
                        val defBool = defRaw as? Boolean
                        val defMulti = if (defRaw is JSONArray) {
                            (0 until defRaw.length()).mapNotNull { k -> defRaw.optString(k).takeIf { it.isNotBlank() } }
                        } else emptyList()
                        ElicitationField(
                            key = key,
                            title = f.optString("title").ifBlank { key },
                            description = f.optString("description"),
                            kind = kind,
                            required = f.optBoolean("required", false),
                            allowCustom = f.optBoolean("allow_custom", false),
                            defaultValue = defStr,
                            defaultBool = defBool,
                            defaultMulti = defMulti,
                            options = opts
                        )
                    }
                    onEvent(
                        StreamEvent.ElicitationRequest(
                            request = PendingElicitationRequest(
                                runId = json.optString("run_id"),
                                requestId = json.optString("request_id"),
                                message = json.optString("message"),
                                fields = fields,
                                isLocalFallback = false
                            ),
                            seq = seq
                        )
                    )
                }
                "elicitation_resolved" -> onEvent(
                    StreamEvent.ElicitationResolved(
                        requestId = json.optString("request_id"),
                        action = json.optString("action"),
                        seq = seq
                    )
                )
                "error" -> onEvent(StreamEvent.Error(json.optString("message", data), seq))
            }
        } catch (_: Exception) {
            onEvent(StreamEvent.RawLine(data, sseId))
        }
    }
}
