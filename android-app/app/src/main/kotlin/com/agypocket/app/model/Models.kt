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
    val error: String = ""
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val tools: List<ToolTrace> = emptyList(),
    val isStreaming: Boolean = false,
    val meta: String = "",
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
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
    val localUri: String,
    val fileName: String,
    val remotePath: String = "",
    val isUploading: Boolean = false
)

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

private val EffortOrder = mapOf(
    "Low" to 1,
    "Medium" to 2,
    "High" to 3,
    "XHigh" to 4,
    "Extra" to 4,
    "Max" to 5,
    "Neon" to 1,
    "Carbon" to 2
)

private val FamilyOrder = mapOf(
    "Gemini 4 Neon" to 1,
    "Gemini 4 Carbon" to 2,
    "Gemini 4 Hydrogen" to 3,
    "Orchestrator" to 4,
    "Claude Opus 5.5" to 5,
    "Claude Sonnet 5.5" to 6
)

private fun familyMeta(familyName: String): Pair<String, String> = when {
    familyName.contains("Neon", ignoreCase = true) -> "旗舰深度推理模型，复杂编码与设计首选" to "旗舰"
    familyName.contains("Carbon", ignoreCase = true) -> "前沿均衡主力模型，速度与质量兼顾" to "主力"
    familyName.contains("Hydrogen", ignoreCase = true) -> "轻量极速响应模型，日常问答与小改动快" to "极速"
    familyName.contains("Orchestrator", ignoreCase = true) -> "深度规划 + 极速执行双模型自动协同" to "协同"
    familyName.contains("Opus", ignoreCase = true) -> "Anthropic 旗舰复杂任务推理模型" to ""
    familyName.contains("Sonnet", ignoreCase = true) -> "Anthropic 均衡编程与对话模型" to ""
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
            compareBy<ModelVariant> { EffortOrder[it.variantLabel] ?: 99 }.thenBy { it.variantLabel }
        )
        ModelFamilyGroup(
            familyName = family,
            subtitle = subtitle,
            badge = badge,
            variants = sortedVars
        )
    }.sortedWith(
        compareBy<ModelFamilyGroup> { FamilyOrder[it.familyName] ?: 99 }.thenBy { it.familyName }
    )
}
