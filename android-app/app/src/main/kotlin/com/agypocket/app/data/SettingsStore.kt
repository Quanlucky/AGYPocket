package com.agypocket.app.data

import android.content.Context
import com.agypocket.app.model.ServerProfile
import com.agypocket.app.model.SlashPrompt
import com.agypocket.app.ui.theme.LiquidThemeConfig
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("agy_pocket_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SERVERS = "servers_json"
        private const val KEY_ACTIVE_SERVER = "active_server_id"
        private const val KEY_ACTIVE_PROJECT = "active_project"
        private const val KEY_AGENT_MODE = "agent_mode"
        private const val KEY_SELECTED_MODEL = "selected_model"
        private const val KEY_BLOCK_PHONE_GIT_PUSH = "block_phone_git_push"
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_WALLPAPER_PATH = "theme_wallpaper_path"
        private const val KEY_GLASS_ALPHA = "theme_glass_alpha"
        private const val KEY_BG_BLUR = "theme_bg_blur"
        private const val KEY_BG_TINT = "theme_bg_tint"
        private const val KEY_HIGH_REFRESH = "theme_high_refresh"
        private const val KEY_DARK_MODE = "theme_dark_mode"
        private const val KEY_FONT_FAMILY = "theme_font_family"
        private const val KEY_FONT_SCALE = "theme_font_scale"
        private const val KEY_CUSTOM_PROMPTS = "custom_slash_prompts_json"
        private const val KEY_CLEANED_WIN_NODE = "migrated_remove_home_win_v31"
        private const val KEY_CACHED_MODELS_PREFIX = "cached_models_v1_"
    }

    fun defaultBuiltInSlashPrompts(): List<SlashPrompt> = listOf(
        SlashPrompt(
            id = "bi_rtl",
            command = "/rtl",
            label = "检查 RTL 隐患",
            prompt = "请全面检查当前项目中的 Verilog/SystemVerilog 代码：重点排查隐式 Latch、组合环、阻塞/非阻塞赋值混用、位宽截断以及跨时钟域/复位问题，并给出具体修复建议。",
            isBuiltIn = true
        ),
        SlashPrompt(
            id = "bi_sim",
            command = "/sim",
            label = "跑仿真并总结",
            prompt = "请帮我运行当前项目的仿真/编译测试，如果报错或测试失败，直接定位根因并给出修复方案；最后简洁总结通过率与关键波形信号。",
            isBuiltIn = true
        ),
        SlashPrompt(
            id = "bi_progress",
            command = "/progress",
            label = "写交接 PROGRESS",
            prompt = "请汇总本轮最新修改的文件、验证结果和待办事项，简洁更新到项目的 PROGRESS.md 中，方便我回电脑无缝衔接。",
            isBuiltIn = true
        ),
        SlashPrompt(
            id = "bi_review",
            command = "/review",
            label = "代码审查",
            prompt = "请审查当前工作区最近的代码改动（先看 git diff / status），指出潜在 Bug、边界条件和可优化点。",
            isBuiltIn = true
        ),
        SlashPrompt(
            id = "bi_arch",
            command = "/arch",
            label = "解释项目架构",
            prompt = "请用清晰的结构化 Markdown 和模块关系说明，帮我梳理当前项目的整体目录结构、核心数据通路与接口协议。",
            isBuiltIn = true
        )
    )

    fun loadSlashPrompts(): List<SlashPrompt> {
        val raw = prefs.getString(KEY_CUSTOM_PROMPTS, null)
        val custom = mutableListOf<SlashPrompt>()
        if (!raw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    custom.add(
                        SlashPrompt(
                            id = o.optString("id"),
                            command = o.optString("command"),
                            label = o.optString("label"),
                            prompt = o.optString("prompt"),
                            isBuiltIn = false
                        )
                    )
                }
            }
        }
        return custom + defaultBuiltInSlashPrompts()
    }

    fun saveCustomSlashPrompts(all: List<SlashPrompt>) {
        val arr = JSONArray()
        all.filterNot { it.isBuiltIn }.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("command", p.command)
                    .put("label", p.label)
                    .put("prompt", p.prompt)
            )
        }
        prefs.edit().putString(KEY_CUSTOM_PROMPTS, arr.toString()).apply()
    }

    fun loadServers(): List<ServerProfile> {
        val raw = prefs.getString(KEY_SERVERS, null)
        if (raw.isNullOrBlank()) {
            // Open-source clean start: zero hardcoded private IPs or servers!
            prefs.edit().putBoolean(KEY_CLEANED_WIN_NODE, true).apply()
            return emptyList()
        }
        val parsed = try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                ServerProfile(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    baseUrl = obj.optString("baseUrl"),
                    token = obj.optString("token"),
                    note = obj.optString("note"),
                    tlsFingerprint = obj.optString("tlsFingerprint", ""),
                    isPinned = obj.optBoolean("isPinned", false)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }

        // Preserve existing users' saved servers while removing any legacy local-windows preset
        if (!prefs.getBoolean(KEY_CLEANED_WIN_NODE, false)) {
            val cleaned = parsed.filterNot { it.id == "home-windows-default" }
            saveServers(cleaned)
            if (getActiveServerId() == "home-windows-default" || cleaned.none { it.id == getActiveServerId() }) {
                setActiveServerId(cleaned.firstOrNull()?.id ?: "")
            }
            prefs.edit().putBoolean(KEY_CLEANED_WIN_NODE, true).apply()
            return cleaned.sortedByDescending { it.isPinned }
        }
        return parsed.sortedByDescending { it.isPinned }
    }

    fun saveServers(servers: List<ServerProfile>) {
        val arr = JSONArray()
        servers.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("baseUrl", s.baseUrl)
                    put("token", s.token)
                    put("note", s.note)
                    put("tlsFingerprint", s.tlsFingerprint)
                    put("isPinned", s.isPinned)
                }
            )
        }
        prefs.edit().putString(KEY_SERVERS, arr.toString()).apply()
    }

    fun getActiveServerId(): String = prefs.getString(KEY_ACTIVE_SERVER, "") ?: ""
    fun setActiveServerId(id: String) = prefs.edit().putString(KEY_ACTIVE_SERVER, id).apply()

    fun getActiveProject(): String = prefs.getString(KEY_ACTIVE_PROJECT, "") ?: ""
    fun setActiveProject(name: String) = prefs.edit().putString(KEY_ACTIVE_PROJECT, name).apply()

    fun getAgentMode(): String = prefs.getString(KEY_AGENT_MODE, "auto") ?: "auto"
    fun setAgentMode(mode: String) = prefs.edit().putString(KEY_AGENT_MODE, mode).apply()

    fun getSelectedModel(): String = prefs.getString(KEY_SELECTED_MODEL, "default") ?: "default"
    fun setSelectedModel(model: String) = prefs.edit().putString(KEY_SELECTED_MODEL, model).apply()

    fun getCachedModels(serverId: String): Pair<List<String>, String>? {
        if (serverId.isBlank()) return null
        val jsonStr = prefs.getString(KEY_CACHED_MODELS_PREFIX + serverId, null) ?: return null
        return runCatching {
            val obj = JSONObject(jsonStr)
            val arr = obj.optJSONArray("ids") ?: JSONArray()
            val ids = (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).takeIf { it.isNotBlank() }
            }
            val raw = obj.optString("raw", "")
            if (ids.isEmpty() && raw.isBlank()) null else (ids to raw)
        }.getOrNull()
    }

    fun saveCachedModels(serverId: String, ids: List<String>, raw: String) {
        if (serverId.isBlank() || (ids.isEmpty() && raw.isBlank())) return
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        val obj = JSONObject()
            .put("ids", arr)
            .put("raw", raw)
            .put("saved_at", System.currentTimeMillis())
        prefs.edit().putString(KEY_CACHED_MODELS_PREFIX + serverId, obj.toString()).apply()
    }

    fun getBlockPhoneGitPush(): Boolean = prefs.getBoolean(KEY_BLOCK_PHONE_GIT_PUSH, true)
    fun setBlockPhoneGitPush(blocked: Boolean) = prefs.edit().putBoolean(KEY_BLOCK_PHONE_GIT_PUSH, blocked).apply()

    fun loadThemeConfig(): LiquidThemeConfig = LiquidThemeConfig(
        presetId = prefs.getString(KEY_THEME_PRESET, "ice_mist") ?: "ice_mist",
        glassAlpha = prefs.getFloat(KEY_GLASS_ALPHA, 0.78f),
        bgTintAlpha = prefs.getFloat(KEY_BG_TINT, 0.16f),
        highRefreshRate = prefs.getBoolean(KEY_HIGH_REFRESH, true),
        darkMode = prefs.getString(KEY_DARK_MODE, "system") ?: "system",
        fontFamilyKey = prefs.getString(KEY_FONT_FAMILY, "default") ?: "default",
        fontScale = prefs.getFloat(KEY_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.25f)
    )

    fun saveThemeConfig(cfg: LiquidThemeConfig) {
        prefs.edit()
            .putString(KEY_THEME_PRESET, cfg.presetId)
            .putFloat(KEY_GLASS_ALPHA, cfg.glassAlpha)
            .putFloat(KEY_BG_TINT, cfg.bgTintAlpha)
            .putBoolean(KEY_HIGH_REFRESH, cfg.highRefreshRate)
            .putString(KEY_DARK_MODE, cfg.darkMode)
            .putString(KEY_FONT_FAMILY, cfg.fontFamilyKey)
            .putFloat(KEY_FONT_SCALE, cfg.fontScale.coerceIn(0.85f, 1.25f))
            .apply()
    }
}
