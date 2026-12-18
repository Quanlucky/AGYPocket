package com.agypocket.app.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class FontOption(
    val key: String,          // "default", system family name ("casual", "serif"...), or "file:/abs/path.ttf"
    val displayName: String,
    val isCustomFile: Boolean = false
)

object FontManager {
    private val cache = ConcurrentHashMap<String, FontFamily>()

    private val builtInSystemFonts = listOf(
        FontOption("casual", "casual"),
        FontOption("cursive", "cursive"),
        FontOption("monospace", "monospace"),
        FontOption("roboto-flex", "roboto-flex"),
        FontOption("sans-serif", "sans-serif"),
        FontOption("sans-serif-condensed", "sans-serif-condensed"),
        FontOption("sans-serif-smallcaps", "SANS-SERIF-SMALLCAPS"),
        FontOption("serif", "serif"),
        FontOption("serif-monospace", "serif-monospace"),
        FontOption("source-sans-pro", "source-sans-pro")
    )

    fun customFontsDir(context: Context): File =
        File(context.filesDir, "custom_fonts").apply { mkdirs() }

    fun resolveFontFamily(key: String): FontFamily {
        if (key.isBlank() || key == "default") return FontFamily.Default
        return cache.getOrPut(key) {
            runCatching {
                when {
                    key.startsWith("file:") -> {
                        val file = File(key.removePrefix("file:"))
                        if (file.isFile) FontFamily(Typeface.createFromFile(file)) else FontFamily.Default
                    }
                    key == "sans-serif" -> FontFamily.SansSerif
                    key == "serif" -> FontFamily.Serif
                    key == "monospace" -> FontFamily.Monospace
                    key == "cursive" -> FontFamily.Cursive
                    else -> FontFamily(Typeface.create(key, Typeface.NORMAL))
                }
            }.getOrDefault(FontFamily.Default)
        }
    }

    fun displayNameForKey(key: String): String {
        if (key.isBlank() || key == "default") return "默认（跟随系统）"
        if (key.startsWith("file:")) {
            return File(key.removePrefix("file:")).nameWithoutExtension
        }
        return builtInSystemFonts.firstOrNull { it.key == key }?.displayName ?: key
    }

    fun loadInstalledSystemFonts(): List<FontOption> {
        // Keep only the clean curated system font families (no noisy OEM clock/numeric fonts like MiClock!)
        return builtInSystemFonts
    }

    fun loadCustomFonts(context: Context): List<FontOption> {
        val dir = customFontsDir(context)
        val files = dir.listFiles()?.filter {
            it.isFile && (it.name.endsWith(".ttf", true) || it.name.endsWith(".otf", true) || it.name.endsWith(".ttc", true))
        }?.sortedBy { it.name.lowercase() } ?: emptyList()
        return files.map { f ->
            FontOption(
                key = "file:${f.absolutePath}",
                displayName = f.nameWithoutExtension,
                isCustomFile = true
            )
        }
    }

    fun importFontUri(context: Context, uri: Uri): Result<FontOption> = runCatching {
        val cr = context.contentResolver
        val rawName = runCatching {
            cr.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "custom_font_${System.currentTimeMillis() % 10000}.ttf"

        val ext = rawName.substringAfterLast('.', "ttf").lowercase()
        if (ext !in setOf("ttf", "otf", "ttc")) {
            throw IllegalArgumentException("仅支持 .ttf / .otf / .ttc 字体文件")
        }
        val safeName = rawName.replace(Regex("""[^\p{L}\p{N}._-]+"""), "_")
        val dest = File(customFontsDir(context), safeName)
        cr.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("无法读取字体文件")

        // Verify valid typeface before keeping
        val tf = runCatching { Typeface.createFromFile(dest) }.getOrNull()
        if (tf == null) {
            dest.delete()
            throw IllegalArgumentException("无效或已损坏的字体文件")
        }
        val key = "file:${dest.absolutePath}"
        cache[key] = FontFamily(tf)
        FontOption(key = key, displayName = dest.nameWithoutExtension, isCustomFile = true)
    }

    fun deleteCustomFont(key: String) {
        if (!key.startsWith("file:")) return
        val file = File(key.removePrefix("file:"))
        runCatching { file.delete() }
        cache.remove(key)
    }
}

/**
 * Full-screen clean Font Picker Dialog modeled after native Android/iOS typography selector:
 * - Top "默认" card with checkmark
 * - Custom imported .ttf/.otf section + "+ 导入" button
 * - "已安装字体" card rendering every font in its OWN real typeface
 * - Bottom floating Search pill
 */
@Composable
fun FontPickerDialog(
    selectedFontKey: String,
    fontScale: Float,
    customFontsVersion: Int,
    onSelectFont: (String) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onImportCustomFont: () -> Unit,
    onDeleteCustomFont: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    val systemFonts = remember { FontManager.loadInstalledSystemFonts() }
    val customFonts = remember(customFontsVersion) { FontManager.loadCustomFonts(context) }

    val filteredSystem = remember(systemFonts, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) systemFonts else systemFonts.filter {
            it.displayName.contains(q, ignoreCase = true) || it.key.contains(q, ignoreCase = true)
        }
    }
    val filteredCustom = remember(customFonts, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) customFonts else customFonts.filter {
            it.displayName.contains(q, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgLight)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = SurfaceWhite,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { onDismiss() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("字体", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                }

                Surface(
                    color = PrimaryBlueSoft,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, PrimaryBlueBorder),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onImportCustomFont() }
                ) {
                    Text(
                        text = "+ 导入字体",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryBlue,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Live Preview + Font Size Scale Card
                item {
                    val activeFf = remember(selectedFontKey) { FontManager.resolveFontFamily(selectedFontKey) }
                    Surface(
                        color = SurfaceWhite,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Antigravity 字体效果预览 · Verilog 123",
                                fontFamily = activeFf,
                                fontSize = (15f * fontScale).sp,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary
                            )
                            Text(
                                text = "正文字号缩放 ${(fontScale * 100).toInt()}%（代码块始终保持等宽清晰）",
                                fontSize = 11.5.sp,
                                color = TextSecondary
                            )
                            Slider(
                                value = fontScale,
                                onValueChange = onFontScaleChange,
                                valueRange = 0.85f..1.25f,
                                steps = 7,
                                colors = SliderDefaults.colors(
                                    thumbColor = PrimaryBlue,
                                    activeTrackColor = PrimaryBlue,
                                    inactiveTrackColor = SurfaceMuted
                                )
                            )
                        }
                    }
                }

                // Default System Font Card
                if (searchQuery.isBlank() || "默认".contains(searchQuery)) {
                    item {
                        val isDef = selectedFontKey.isBlank() || selectedFontKey == "default"
                        Surface(
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isDef) PrimaryBlue.copy(alpha = 0.45f) else BorderHairline.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { onSelectFont("default") }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "默认",
                                    fontFamily = FontFamily.Default,
                                    fontSize = 16.sp,
                                    fontWeight = if (isDef) FontWeight.SemiBold else FontWeight.Normal,
                                    color = TextPrimary
                                )
                                if (isDef) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "已选中",
                                        tint = PrimaryBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // User Imported Custom Fonts (.ttf/.otf)
                if (filteredCustom.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "已导入字体",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary,
                                modifier = Modifier.padding(start = 10.dp)
                            )
                            Surface(
                                color = SurfaceWhite,
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    filteredCustom.forEachIndexed { idx, fontOpt ->
                                        val selected = selectedFontKey == fontOpt.key
                                        val ff = remember(fontOpt.key) { FontManager.resolveFontFamily(fontOpt.key) }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectFont(fontOpt.key) }
                                                .padding(horizontal = 18.dp, vertical = 15.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = fontOpt.displayName,
                                                fontFamily = ff,
                                                fontSize = 16.sp,
                                                color = if (selected) PrimaryBlue else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (selected) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(20.dp))
                                                }
                                                IconButton(
                                                    onClick = { onDeleteCustomFont(fontOpt.key) },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "删除字体", tint = TextTertiary, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                        if (idx < filteredCustom.lastIndex) {
                                            HorizontalDivider(
                                                color = BorderHairline.copy(alpha = 0.55f),
                                                modifier = Modifier.padding(horizontal = 18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Installed System Fonts Card (casual, cursive, monospace, roboto-flex, sans-serif, serif, source-sans-pro, etc.)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "已安装字体",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                        Surface(
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (filteredSystem.isEmpty()) {
                                Text(
                                    text = "未找到匹配「$searchQuery」的字体",
                                    fontSize = 13.sp,
                                    color = TextTertiary,
                                    modifier = Modifier.padding(18.dp)
                                )
                            } else {
                                Column {
                                    filteredSystem.forEachIndexed { idx, fontOpt ->
                                        val selected = selectedFontKey == fontOpt.key
                                        val ff = remember(fontOpt.key) { FontManager.resolveFontFamily(fontOpt.key) }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectFont(fontOpt.key) }
                                                .padding(horizontal = 18.dp, vertical = 16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = fontOpt.displayName,
                                                fontFamily = ff,
                                                fontSize = 16.sp,
                                                color = if (selected) PrimaryBlue else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (selected) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = "已选中",
                                                    tint = PrimaryBlue,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        if (idx < filteredSystem.lastIndex) {
                                            HorizontalDivider(
                                                color = BorderHairline.copy(alpha = 0.55f),
                                                modifier = Modifier.padding(horizontal = 18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(10.dp)) }
            }

            // Bottom Floating Search Pill (modeled directly after user's reference screenshot)
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Search, contentDescription = "搜索字体", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text("搜索", fontSize = 14.5.sp, color = TextTertiary)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.5.sp, color = TextPrimary),
                            cursorBrush = SolidColor(PrimaryBlue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "清除",
                            tint = TextTertiary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }
        }
    }
}
