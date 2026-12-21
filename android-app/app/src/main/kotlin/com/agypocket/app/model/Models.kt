package com.agypocket.app.model

import java.util.UUID

data class ServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val token: String,
    val note: String = "",
    val tlsFingerprint: String = "", // Optional SHA-256 certificate pin for self-signed HTTPS
    val isPinned: Boolean = false    // Pin favorite server to top of node list
)

data class ServerInfo(
    val online: Boolean = false,
    val version: String = "",
    val hostname: String = "",
    val os: String = "",
    val arch: String = "",
    val workspaceRoot: String = "",
    val agyInstalled: Boolean = false,
    val agyLoggedIn: Boolean = false,
    val gitInstalled: Boolean = false,
    val iverilogInstalled: Boolean = false,
    val verilatorInstalled: Boolean = false,
    val tlsEnabled: Boolean = false,
    val tlsFingerprint: String = "",
    val allowGitPush: Boolean = false,
    val ramUsedMb: Double? = null,
    val ramTotalMb: Double? = null,
    val swapUsedMb: Double? = null,
    val swapTotalMb: Double? = null,
    val diskFreeGb: Double? = null,
    val diskTotalGb: Double? = null,
    val error: String? = null
)

data class ProjectItem(
    val name: String,
    val path: String,
    val isGit: Boolean,
    val branch: String,
    val dirtyCount: Int,
    val hasProgressMd: Boolean,
    val hdlFileCount: Int,
    val updatedAt: Long
)

data class FileEntry(
    val name: String,
    val path: String,
    val isDir: Boolean = false,
    val size: Long = 0L,
    val itemCount: Int = 0
)

data class GitCommitItem(
    val hash: String,
    val message: String,
    val time: String
)

data class GitStatusInfo(
    val isGit: Boolean,
    val branch: String,
    val status: String,
    val commits: List<GitCommitItem>
)

data class GitBranchesInfo(
    val isGit: Boolean = false,
    val current: String = "",
    val local: List<String> = emptyList(),
    val remote: List<String> = emptyList()
)

data class GitChangeFile(
    val path: String,
    val status: String,
    val ignoredSyncFile: Boolean = false,
    val selectedDefault: Boolean = true
)

data class GitChangesPreview(
    val branch: String = "",
    val allowGitPush: Boolean = false,
    val files: List<GitChangeFile> = emptyList()
)

data class ContextMentionCandidate(
    val token: String,
    val label: String,
    val subtitle: String,
    val isSpecial: Boolean = false
)

data class ConversationItem(
    val conversationId: String,
    val parentConversationId: String = "",
    val project: String,
    val title: String,
    val lastPrompt: String,
    val lastResponse: String,
    val model: String,
    val status: String,
    val updatedAt: Long,
    val turns: Int,
    val source: String = "" // "desktop", "cli", "pocket", "branch"
)

data class ToolTrace(
    val stepIndex: Int,
    val toolName: String,
    val state: String,
    val summary: String,
    val output: String = "",
    val error: String = "",
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val diffPreview: String = "",
    val targetPath: String = "",
    val commandLine: String = "",
    val exitCode: Int? = null
)

data class MessageAttachment(
    val fileName: String,
    val remotePath: String = "",
    val localPath: String = ""
) {
    val isAudio: Boolean
        get() = com.agypocket.app.util.FileOpener.isAudio(fileName.ifBlank { remotePath })

    val isImage: Boolean
        get() = com.agypocket.app.util.FileOpener.isImage(fileName.ifBlank { remotePath })
}

sealed class MediaPreviewTarget {
    abstract val fileName: String
    abstract val localFilePath: String

    data class ImagePreview(
        override val fileName: String,
        override val localFilePath: String
    ) : MediaPreviewTarget()

    data class AudioPreview(
        override val fileName: String,
        override val localFilePath: String
    ) : MediaPreviewTarget()
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val attachments: List<MessageAttachment> = emptyList(),
    val tools: List<ToolTrace> = emptyList(),
    val isStreaming: Boolean = false,
    val meta: String = "",
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val mode: String = "",
    val planSoftGuard: Boolean = false,
    val checkpointRef: String = "",
    val checkpointKind: String = "",
    val checkpointProject: String = "",
    val tokenCount: Int = 0
)

data class QueuedPrompt(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val attachments: List<PendingAttachment> = emptyList(),
    val mode: String = ""
)

data class PermissionOptionItem(
    val optionId: String,
    val name: String,
    val kind: String = ""
)

data class PendingPermissionRequest(
    val runId: String,
    val requestId: String,
    val toolName: String,
    val kind: String = "",
    val title: String,
    val command: String = "",
    val targetPath: String = "",
    val detail: String = "",
    val options: List<PermissionOptionItem> = emptyList()
)

data class ElicitationOption(
    val value: String,
    val label: String,
    val description: String = "",
    val recommended: Boolean = false
)

data class ElicitationField(
    val key: String,
    val title: String,
    val description: String = "",
    val kind: String = "single_select", // "single_select" | "multi_select" | "boolean" | "text" | "number" | "integer"
    val required: Boolean = false,
    val allowCustom: Boolean = false,
    val defaultValue: String = "",
    val defaultBool: Boolean? = null,
    val defaultMulti: List<String> = emptyList(),
    val options: List<ElicitationOption> = emptyList()
)

data class PendingElicitationRequest(
    val runId: String = "",
    val requestId: String,
    val message: String = "",
    val fields: List<ElicitationField> = emptyList(),
    val isLocalFallback: Boolean = false
)

data class QuotaBucket(
    val id: String,
    val name: String,
    val window: String, // "5h", "weekly", etc.
    val remainingFraction: Double, // 0.0..1.0
    val resetTime: String = "",
    val description: String = ""
)

data class QuotaGroup(
    val name: String,
    val description: String,
    val buckets: List<QuotaBucket>
)

data class UsageInfo(
    val ok: Boolean = false,
    val account: String = "",
    val description: String = "",
    val groups: List<QuotaGroup> = emptyList(),
    val error: String? = null
)

data class AccountProfile(
    val id: String,
    val label: String,
    val email: String,
    val isDefault: Boolean = false
)

data class AccountsState(
    val ok: Boolean = false,
    val activeId: String = "default",
    val currentEmail: String = "",
    val loggedIn: Boolean = false,
    val multiProfileSupported: Boolean = false,
    val profiles: List<AccountProfile> = emptyList(),
    val error: String? = null
)

data class LoginChallenge(
    val sessionId: String,
    val authUrl: String
)

data class SyncStatusInfo(
    val ok: Boolean = false,
    val syncDir: String = "",
    val cloudNotesDir: String = "",
    val cloudNotesCount: Int = 0,
    val desktopMirrorConvs: Int = 0,
    val desktopMirrorUpdatedAt: Long = 0L,
    val syncthingActive: Boolean = false,
    val error: String? = null
)

data class ServerCacheBucket(
    val days: Int, // 0 = all, 7 / 30 / 90 = older than N days
    val count: Int = 0,
    val bytes: Long = 0L
)

data class ServerCacheStats(
    val ok: Boolean = false,
    val uploadsCount: Int = 0,
    val uploadsBytes: Long = 0L,
    val runsCount: Int = 0,
    val runsBytes: Long = 0L,
    val totalCount: Int = 0,
    val totalBytes: Long = 0L,
    val buckets: Map<Int, ServerCacheBucket> = emptyMap(),
    val error: String? = null
)

data class ServerCacheCleanResult(
    val olderThanDays: Int,
    val deletedCount: Int,
    val freedBytes: Long,
    val stats: ServerCacheStats
)

data class ModelVariant(
    val id: String,
    val variantLabel: String, // e.g., "Low", "Medium", "High", "XHigh", "Neon", "Carbon", ""
    val fullDisplayName: String // e.g., "Gemini 4 Neon (High)"
)

data class ModelFamilyGroup(
    val familyName: String,
    val subtitle: String,
    val badge: String = "",
    val variants: List<ModelVariant>
)

data class SearchHit(
    val conversation: ConversationItem,
    val snippet: String
)

data class PendingAttachment(
    val id: String = UUID.randomUUID().toString(),
    val localUri: String,
    val fileName: String,
    val remotePath: String = "",
    val localCachePath: String = "",
    val durationSec: Int = 0,
    val isUploading: Boolean = false
) {
    val isAudio: Boolean
        get() = com.agypocket.app.util.FileOpener.isAudio(fileName)

    val isImage: Boolean
        get() = com.agypocket.app.util.FileOpener.isImage(fileName)
}

data class SlashPrompt(
    val id: String = UUID.randomUUID().toString(),
    val command: String,
    val label: String,
    val prompt: String,
    val isBuiltIn: Boolean = false
)

data class VcdChange(
    val time: Long,
    val value: String
)

data class VcdSignal(
    val id: String,
    val name: String,
    val scope: String,
    val width: Int,
    val changes: List<VcdChange>
)

data class VcdWaveformData(
    val ok: Boolean = false,
    val path: String = "",
    val timescale: String = "1ns",
    val minTime: Long = 0L,
    val maxTime: Long = 100L,
    val truncated: Boolean = false,
    val signals: List<VcdSignal> = emptyList(),
    val error: String? = null
)

private fun effortRank(variantLabel: String): Int = when (variantLabel.trim().lowercase()) {
    "max" -> 1
    "xhigh", "extra", "extra high", "extra-high" -> 2
    "high" -> 3
    "medium", "med" -> 4
    "low" -> 5
    "minimal", "min", "none", "off" -> 6
    "neon" -> 1
    "carbon" -> 2
    "helium" -> 3
    "hydrogen" -> 4
    else -> 50
}

private fun familyRank(familyName: String): Int {
    val low = familyName.trim().lowercase()
    return when {
        low.contains("orchestrator") -> 50
        low.contains("gemini") && low.contains("neon") -> 10
        low.contains("neon") -> 11
        low.contains("gemini") && low.contains("carbon") -> 20
        low.contains("carbon") -> 21
        low.contains("gemini") && low.contains("helium") -> 25
        low.contains("helium") -> 26
        low.contains("gemini") && low.contains("hydrogen") -> 30
        low.contains("hydrogen") -> 31
        low.contains("gemini") && low.contains("ultra") -> 33
        low.contains("gemini") && low.contains("pro") -> 36
        low.contains("gemini") && low.contains("flash") -> 40
        low.contains("gemini") -> 45
        low.contains("claude") && low.contains("opus") -> 60
        low.contains("opus") -> 61
        low.contains("claude") && low.contains("sonnet") -> 70
        low.contains("sonnet") -> 71
        low.contains("claude") && low.contains("haiku") -> 80
        low.contains("claude") -> 85
        low.contains("gpt") || low.contains("openai") || low.contains("codex") -> 90
        else -> 100
    }
}

private val VersionNumRegex = Regex("""(\d+(?:\.\d+)?)""")

private fun extractVersionScore(familyName: String): Double {
    return VersionNumRegex.find(familyName)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
}

private fun familyMeta(familyName: String): Pair<String, String> = when {
    familyName.contains("Orchestrator", ignoreCase = true) -> "深度规划 + 极速执行双模型自动协同" to "协同"
    familyName.contains("Neon", ignoreCase = true) -> "旗舰深度推理模型，复杂编码与设计首选" to "旗舰"
    familyName.contains("Carbon", ignoreCase = true) -> "前沿均衡主力模型，速度与质量兼顾" to "主力"
    familyName.contains("Helium", ignoreCase = true) -> "高效轻量推理模型，日常开发流畅省额" to "轻量"
    familyName.contains("Hydrogen", ignoreCase = true) -> "轻量极速响应模型，日常问答与小改动快" to "极速"
    familyName.contains("Opus", ignoreCase = true) -> "Anthropic 旗舰复杂任务推理模型" to ""
    familyName.contains("Sonnet", ignoreCase = true) -> "Anthropic 均衡编程与对话模型" to ""
    familyName.contains("Haiku", ignoreCase = true) -> "Anthropic 轻量快速模型" to ""
    else -> "可用模型" to ""
}

private fun prettyFromRawId(id: String): String {
    if (id == "gemini-pro-orchestrator-neon") return "Orchestrator (Neon)"
    if (id == "gemini-pro-orchestrator") return "Orchestrator (Carbon)"
    val tokens = id.split("-")
    val efforts = setOf("low", "medium", "high", "xhigh", "max")
    val last = tokens.lastOrNull()?.lowercase() ?: ""
    val (baseTokens, effort) = if (last in efforts && tokens.size >= 2) {
        tokens.dropLast(1) to when (last) {
            "xhigh" -> "XHigh"
            else -> last.replaceFirstChar { it.uppercase() }
        }
    } else {
        tokens to ""
    }
    val base = baseTokens.joinToString(" ") { t ->
        if (t.all { it.isDigit() }) t else t.replaceFirstChar { it.uppercase() }
    }.replace(Regex("(\\d+) (\\d+)"), "$1.$2")
    return if (effort.isNotBlank()) "$base ($effort)" else base
}

fun parseModelFamilies(modelIds: List<String>, rawOutput: String): List<ModelFamilyGroup> {
    val entries = linkedMapOf<String, String>() // id -> displayName

    // Prefer parsing tab-separated "id\tDisplay Name" from raw `agy models` output
    rawOutput.lines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isBlank() || trimmed.startsWith("Fetching", ignoreCase = true)) return@forEach
        val parts = trimmed.split('\t')
        if (parts.size >= 2) {
            val id = parts[0].trim()
            val label = parts[1].trim()
            if (id.isNotBlank() && id != "default") {
                entries[id] = label
            }
        }
    }

    // Fallback to modelIds list if raw wasn't tab-separated
    if (entries.isEmpty()) {
        modelIds.forEach { id ->
            val clean = id.trim()
            if (clean.isNotBlank() && clean != "default" && !clean.equals("Fetching", ignoreCase = true)) {
                entries[clean] = prettyFromRawId(clean)
            }
        }
    }

    val grouped = linkedMapOf<String, MutableList<ModelVariant>>()
    val parenRegex = Regex("""^(.+?)\s*\(([^)]+)\)\s*$""")

    entries.forEach { (id, fullLabel) ->
        val match = parenRegex.matchEntire(fullLabel)
        val family = match?.groupValues?.get(1)?.trim() ?: fullLabel
        val variant = match?.groupValues?.get(2)?.trim() ?: ""
        grouped.getOrPut(family) { mutableListOf() }
            .add(ModelVariant(id = id, variantLabel = variant, fullDisplayName = fullLabel))
    }

    return grouped.entries.map { (family, vars) ->
        val (subtitle, badge) = familyMeta(family)
        val sortedVars = vars.sortedWith(
            compareBy<ModelVariant> { effortRank(it.variantLabel) }.thenBy { it.variantLabel }
        )
        ModelFamilyGroup(
            familyName = family,
            subtitle = subtitle,
            badge = badge,
            variants = sortedVars
        )
    }.sortedWith(
        compareBy<ModelFamilyGroup> { familyRank(it.familyName) }
            .thenByDescending { extractVersionScore(it.familyName) }
            .thenBy { it.familyName }
    )
}

private val BracketChoiceLineRegex = Regex("""^\s*(?:[-*•]\s*)?\[(\d+)]\s+(.+)$""")
private val RecommendedPrefixRegex = Regex("""^\s*(?:\(Recommended\)|\[Recommended]|（推荐）|\(推荐\))\s*""", RegexOption.IGNORE_CASE)

/**
 * Strictly extracts explicit `[1] ... [2] ...` interactive choice blocks emitted when
 * a CLI version falls back to plain-text options instead of native ACP `elicitation/create`.
 * Never triggers on regular numbered lists (`1. ... 2. ...`).
 */
fun extractInlineChoicePrompt(messageId: String, text: String): PendingElicitationRequest? {
    if (text.isBlank() || !text.contains("[1]") || !text.contains("[2]")) return null
    val lines = text.lines()
    val fields = mutableListOf<ElicitationField>()
    val pendingHeaders = mutableListOf<String>()
    var inCodeFence = false

    var curTitle = ""
    val curOptions = mutableListOf<ElicitationOption>()
    var expectedIdx = 1

    fun flushGroup() {
        if (curOptions.size >= 2) {
            val idx = fields.size + 1
            fields.add(
                ElicitationField(
                    key = "q_$idx",
                    title = curTitle.ifBlank { "请选择方案 $idx" },
                    kind = "single_select",
                    required = true,
                    allowCustom = true,
                    options = curOptions.toList()
                )
            )
        }
        curTitle = ""
        curOptions.clear()
        expectedIdx = 1
    }

    for (rawLine in lines) {
        val trimmed = rawLine.trim()
        if (trimmed.startsWith("```")) {
            inCodeFence = !inCodeFence
            continue
        }
        if (inCodeFence) continue

        val m = BracketChoiceLineRegex.matchEntire(trimmed)
        if (m != null) {
            val num = m.groupValues[1].toIntOrNull() ?: -1
            val rawOptText = m.groupValues[2].trim()
            if (num == 1) {
                if (curOptions.isNotEmpty()) flushGroup()
                val headerClean = pendingHeaders
                    .takeLast(2)
                    .joinToString(" ")
                    .replace(Regex("""^[#>*\-\s]+"""), "")
                    .replace("**", "")
                    .trim()
                curTitle = headerClean
                pendingHeaders.clear()
                expectedIdx = 1
            }
            if (num == expectedIdx && rawOptText.isNotBlank()) {
                val isRec = RecommendedPrefixRegex.containsMatchIn(rawOptText) || rawOptText.contains("推荐")
                val cleanLabel = rawOptText.replace(RecommendedPrefixRegex, "").trim().ifBlank { rawOptText }
                curOptions.add(
                    ElicitationOption(
                        value = cleanLabel,
                        label = cleanLabel,
                        recommended = isRec
                    )
                )
                expectedIdx++
            }
        } else if (trimmed.isBlank()) {
            if (curOptions.isNotEmpty()) {
                // Keep group open across single blank lines only if next option continues
            } else {
                // Keep recent question header right above options
            }
        } else {
            if (curOptions.isNotEmpty()) {
                flushGroup()
            }
            pendingHeaders.add(trimmed)
            if (pendingHeaders.size > 4) pendingHeaders.removeAt(0)
        }
    }
    flushGroup()

    if (fields.isEmpty()) return null
    return PendingElicitationRequest(
        requestId = "local_$messageId",
        message = if (fields.size > 1) "AI 有 ${fields.size} 个问题需要你确认" else "",
        fields = fields,
        isLocalFallback = true
    )
}
