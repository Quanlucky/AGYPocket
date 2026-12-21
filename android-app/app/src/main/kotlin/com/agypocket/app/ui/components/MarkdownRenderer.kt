package com.agypocket.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.agypocket.app.ui.theme.BorderHairline
import com.agypocket.app.ui.theme.CodeBgLight
import com.agypocket.app.ui.theme.CodeTextLight
import com.agypocket.app.ui.theme.LocalAppFontScale
import com.agypocket.app.ui.theme.LocalAppPalette
import com.agypocket.app.ui.theme.PrimaryBlue
import com.agypocket.app.ui.theme.PrimaryBlueSoft
import com.agypocket.app.ui.theme.SuccessGreen
import com.agypocket.app.ui.theme.SuccessGreenSoft
import com.agypocket.app.ui.theme.SurfaceMuted
import com.agypocket.app.ui.theme.SurfaceWhite
import com.agypocket.app.ui.theme.TextPrimary
import com.agypocket.app.ui.theme.TextSecondary
import com.agypocket.app.ui.theme.TextTertiary

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    data class CodeBlock(val lang: String, val code: String) : MdBlock()
    data class BulletItem(val indent: Int, val marker: String, val text: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock()
    data object Divider : MdBlock()
}

private val TABLE_SEP_REGEX = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?\\s*$")
private val ORDERED_LIST_REGEX = Regex("^(\\s*)(\\d+\\.)\\s+(.*)$")
private val UNORDERED_LIST_REGEX = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.*)$")
private val HR_REGEX = Regex("^\\s*([-*_]){3,}\\s*$")

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MdBlock>()
    val paraBuf = mutableListOf<String>()

    fun flushPara() {
        if (paraBuf.isNotEmpty()) {
            val joined = paraBuf.joinToString("\n").trim()
            if (joined.isNotEmpty()) {
                blocks.add(MdBlock.Paragraph(joined))
            }
            paraBuf.clear()
        }
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // 1. Fenced code block
        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim().take(24)
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++ // consume closing ```
            blocks.add(MdBlock.CodeBlock(lang = lang, code = codeLines.joinToString("\n").trimEnd()))
            continue
        }

        // 2. Blank line
        if (trimmed.isEmpty()) {
            flushPara()
            i++
            continue
        }

        // 3. Horizontal rule
        if (HR_REGEX.matches(trimmed)) {
            flushPara()
            blocks.add(MdBlock.Divider)
            i++
            continue
        }

        // 4. Heading (# .. ####)
        val hm = HEADING_REGEX.matchEntire(trimmed)
        if (hm != null) {
            flushPara()
            blocks.add(MdBlock.Heading(level = hm.groupValues[1].length, text = hm.groupValues[2].trim()))
            i++
            continue
        }

        // 5. Markdown Table (header | ... followed by |---|---|)
        if (line.contains('|') && i + 1 < lines.size && TABLE_SEP_REGEX.matches(lines[i + 1])) {
            flushPara()
            val headers = splitTableRow(line)
            i += 2
            val tableRows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].contains('|') && lines[i].trim().isNotEmpty()) {
                tableRows.add(splitTableRow(lines[i]))
                i++
            }
            blocks.add(MdBlock.Table(headers = headers, rows = tableRows))
            continue
        }

        // 6. Blockquote (> ...)
        if (trimmed.startsWith(">")) {
            flushPara()
            val qLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                qLines.add(lines[i].trim().removePrefix(">").trim())
                i++
            }
            blocks.add(MdBlock.Quote(qLines.joinToString("\n")))
            continue
        }

        // 7. Unordered list (- / * / +)
        val ulm = UNORDERED_LIST_REGEX.matchEntire(line)
        if (ulm != null) {
            flushPara()
            val indent = (ulm.groupValues[1].length / 2).coerceIn(0, 3)
            blocks.add(MdBlock.BulletItem(indent = indent, marker = "•", text = ulm.groupValues[2].trim()))
            i++
            continue
        }

        // 8. Ordered list (1. 2. ...)
        val olm = ORDERED_LIST_REGEX.matchEntire(line)
        if (olm != null) {
            flushPara()
            val indent = (olm.groupValues[1].length / 2).coerceIn(0, 3)
            blocks.add(MdBlock.BulletItem(indent = indent, marker = olm.groupValues[2], text = olm.groupValues[3].trim()))
            i++
            continue
        }

        // 9. Regular paragraph line
        paraBuf.add(line)
        i++
    }
    flushPara()
    return blocks
}

private fun splitTableRow(line: String): List<String> {
    val clean = line.trim().removePrefix("|").removeSuffix("|")
    return clean.split('|').map { it.trim() }
}

// Possessive, disjoint quantifiers guarantee strictly linear O(N) time even on unclosed streamed links
// (prevents catastrophic ReDoS backtracking on the Main Thread when streaming `[file](file:///long/path...`).
internal val INLINE_TOKEN_REGEX = Regex(
    """(`[^`\n]++`)|(\*\*[^*\n]++\*\*)|(__[^_\n]++__)|(~~[^~\n]++~~)|(\[[^\]\n]++\]\((?!\))[^()\n]*+(?:\([^()\n]*+\)[^()\n]*+)*+\))|(\*[^*\n]++\*)"""
)

private val SHELL_LANGS = setOf("bash", "sh", "shell", "zsh", "console", "terminal", "cmd", "powershell", "ps1")

private val CLICKABLE_FILE_EXTS = setOf(
    "v", "sv", "vh", "svh", "vcd", "py", "kt", "kts", "java", "c", "h", "cpp", "hpp", "cc",
    "md", "markdown", "sh", "bash", "json", "yml", "yaml", "toml", "xml", "txt", "log",
    "scala", "sbt", "rs", "go", "ts", "tsx", "js", "jsx", "css", "html", "htm", "mk", "cmake",
    "gradle", "pro", "cfg", "ini", "conf", "csv", "sql", "tcl", "xdc", "sdc",
    "jpg", "jpeg", "png", "webp", "gif", "bmp",
    "m4a", "mp3", "wav", "ogg", "aac", "opus", "flac", "webm",
    "pdf", "ppt", "pptx", "ppsx", "doc", "docx", "xls", "xlsx",
    "mp4", "mov", "mkv", "zip", "apk", "epub"
)

private val CLICKABLE_SPECIAL_FILES = setOf("makefile", "dockerfile", "cmakelists.txt", ".gitignore")
private val FILE_LINE_SUFFIX_REGEX = Regex(""":(\d+(?:-\d+|:\d+)?)$""")

private fun extractClickableFilePath(rawToken: String): String? {
    val trimmed = rawToken.trim().trim('"', '\'')
    if (trimmed.length !in 3..260) return null
    if (trimmed.contains('\t') || trimmed.contains('\n')) return null
    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return null
    if (trimmed.startsWith("file://", true)) return trimmed
    // Allow up to 3 spaces and balanced parentheses for filenames like "组会汇报 (精修版).pptx"
    if (trimmed.count { it == ' ' } > 3) return null
    if (trimmed.any { it in "|&;><$*?[]{}" }) return null
    if (trimmed.count { it == '(' } != trimmed.count { it == ')' }) return null
    // Strip optional line/col suffix like `alu.v:42`, `alu.v:42:8`, or `alu.v#L42-L50`
    val withoutHash = trimmed.substringBefore('#')
    val cleanLine = FILE_LINE_SUFFIX_REGEX.find(withoutHash)?.let { m ->
        if (m.range.first > 2) withoutHash.substring(0, m.range.first) else withoutHash
    } ?: withoutHash
    val normalizedLine = cleanLine.replace('\\', '/')
    val isAbsolute = normalizedLine.startsWith("/") || (normalizedLine.length >= 3 && normalizedLine[1] == ':')
    val clean = if (isAbsolute) normalizedLine else normalizedLine.removePrefix("./")
    if (clean.isBlank()) return null
    val baseName = clean.substringAfterLast('/').lowercase()
    if (baseName in CLICKABLE_SPECIAL_FILES) return clean
    val ext = baseName.substringAfterLast('.', "")
    if (ext in CLICKABLE_FILE_EXTS && baseName.length > ext.length + 1) return clean
    return null
}

private fun parseInlineMarkdown(
    text: String,
    primaryBlue: Color,
    primaryBlueSoft: Color,
    textPrimary: Color,
    textTertiary: Color,
    codeFontSizeSp: Float,
    onOpenFilePath: ((String) -> Unit)? = null
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in INLINE_TOKEN_REGEX.findAll(text)) {
        val start = match.range.first
        if (start > cursor) {
            append(text.substring(cursor, start))
        }
        val token = match.value
        when {
            token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                val inner = token.substring(1, token.length - 1)
                val clickablePath = if (onOpenFilePath != null) extractClickableFilePath(inner) else null
                if (clickablePath != null && onOpenFilePath != null) {
                    val linkStyle = SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = codeFontSizeSp.sp,
                        fontWeight = FontWeight.Medium,
                        color = primaryBlue,
                        background = primaryBlueSoft.copy(alpha = 0.85f),
                        textDecoration = TextDecoration.Underline
                    )
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "file_path",
                            styles = TextLinkStyles(style = linkStyle),
                            linkInteractionListener = { onOpenFilePath(clickablePath) }
                        )
                    ) {
                        append(" $inner ")
                    }
                } else {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = codeFontSizeSp.sp,
                            color = primaryBlue,
                            background = primaryBlueSoft.copy(alpha = 0.72f)
                        )
                    ) {
                        append(" $inner ")
                    }
                }
            }
            (token.startsWith("**") && token.endsWith("**")) || (token.startsWith("__") && token.endsWith("__")) -> {
                val inner = token.substring(2, token.length - 2)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = textPrimary)) {
                    append(inner)
                }
            }
            token.startsWith("~~") && token.endsWith("~~") -> {
                val inner = token.substring(2, token.length - 2)
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = textTertiary)) {
                    append(inner)
                }
            }
            token.startsWith("[") && token.contains("](") && token.endsWith(")") -> {
                val sepIdx = token.indexOf("](")
                val label = token.substring(1, sepIdx)
                val rawTarget = token.substring(sepIdx + 2, token.length - 1).trim()
                val linkStyle = SpanStyle(
                    color = primaryBlue,
                    fontWeight = FontWeight.Medium,
                    textDecoration = TextDecoration.Underline
                )
                if (rawTarget.isNotBlank() && onOpenFilePath != null) {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "md_link",
                            styles = TextLinkStyles(style = linkStyle),
                            linkInteractionListener = { onOpenFilePath(rawTarget) }
                        )
                    ) {
                        append(label)
                    }
                } else {
                    withStyle(linkStyle) {
                        append(label)
                    }
                }
            }
            token.startsWith("*") && token.endsWith("*") && token.length >= 3 -> {
                val inner = token.substring(1, token.length - 1)
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(inner)
                }
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

/**
 * Lightweight, 120Hz-friendly Native Compose Markdown Renderer.
 * Supports headings, bold/italic/code/strikethrough/links, fenced code blocks (with 1-tap Copy & Run!),
 * bullet & numbered lists, blockquotes, horizontal dividers, and Dark/Light tables.
 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    baseTextSizeSp: Float = 14.5f,
    onCopyCode: ((String) -> Unit)? = null,
    onRunShellCode: ((String) -> Unit)? = null,
    onOpenFilePath: ((String) -> Unit)? = null
) {
    val palette = LocalAppPalette.current
    val fontScale = LocalAppFontScale.current
    val scaledBase = baseTextSizeSp * fontScale
    val inlineCodeSp = 12.5f * fontScale
    val hasOpenFilePath = onOpenFilePath != null
    val currentOnOpenFilePath by rememberUpdatedState(onOpenFilePath)
    val stableOpenFilePath: ((String) -> Unit)? = remember(hasOpenFilePath) {
        if (hasOpenFilePath) { path -> currentOnOpenFilePath?.invoke(path) } else null
    }
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val sizeSp = when (block.level) {
                        1 -> (scaledBase + 4.5f).sp
                        2 -> (scaledBase + 2.8f).sp
                        3 -> (scaledBase + 1.3f).sp
                        else -> (scaledBase + 0.5f).sp
                    }
                    val annotated = remember(block.text, palette, inlineCodeSp, stableOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, stableOpenFilePath)
                    }
                    Text(
                        text = annotated,
                        fontSize = sizeSp,
                        lineHeight = (sizeSp.value * 1.35f).sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp)
                    )
                }

                is MdBlock.Paragraph -> {
                    val annotated = remember(block.text, palette, inlineCodeSp, stableOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, stableOpenFilePath)
                    }
                    Text(
                        text = annotated,
                        fontSize = scaledBase.sp,
                        lineHeight = (scaledBase * 1.50f).sp,
                        color = TextPrimary
                    )
                }

                is MdBlock.BulletItem -> {
                    val annotated = remember(block.text, palette, inlineCodeSp, stableOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, stableOpenFilePath)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indent * 14).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            fontSize = scaledBase.sp,
                            lineHeight = (scaledBase * 1.50f).sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryBlue,
                            modifier = Modifier.widthIn(min = 16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = annotated,
                            fontSize = scaledBase.sp,
                            lineHeight = (scaledBase * 1.50f).sp,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.Quote -> {
                    val annotated = remember(block.text, palette, inlineCodeSp, stableOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, stableOpenFilePath)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(10.dp))
                            .background(PrimaryBlueSoft.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .fillMaxHeight()
                                .background(PrimaryBlue.copy(alpha = 0.75f))
                        )
                        Text(
                            text = annotated,
                            fontSize = (scaledBase - 0.5f).sp,
                            lineHeight = (scaledBase * 1.45f).sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                is MdBlock.CodeBlock -> {
                    MarkdownCodeBlockCard(
                        lang = block.lang,
                        code = block.code,
                        onCopyCode = onCopyCode,
                        onRunShellCode = onRunShellCode
                    )
                }

                is MdBlock.Table -> {
                    val colCount = maxOf(block.headers.size, block.rows.maxOfOrNull { it.size } ?: 0)
                    if (colCount > 0) {
                        MarkdownTable(
                            headers = block.headers,
                            rows = block.rows,
                            colCount = colCount,
                            fontScale = fontScale,
                            inlineCodeSp = inlineCodeSp,
                            onOpenFilePath = stableOpenFilePath
                        )
                    }
                }

                MdBlock.Divider -> {
                    HorizontalDivider(
                        color = BorderHairline,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlockCard(
    lang: String,
    code: String,
    onCopyCode: ((String) -> Unit)?,
    onRunShellCode: ((String) -> Unit)?
) {
    val isShell = lang.lowercase() in SHELL_LANGS
    val isDiagram = remember(code) { looksLikeAsciiDiagram(code) }
    val diagramLines = remember(code, isDiagram) { if (isDiagram) code.lines() else emptyList() }
    val diagramMaxCols = remember(diagramLines) {
        diagramLines.maxOfOrNull { lineTerminalCols(it.trimEnd()) } ?: 0
    }
    var fitToWidth by remember(code) { mutableStateOf(isDiagram) }
    var showFullscreen by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val codeTextColor = CodeTextLight
    val baseCodeStyle = remember(codeTextColor) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = codeTextColor
        )
    }

    val diagramBaseFontPx = with(density) { 12.dp.toPx() }
    val diagramBaseCellW = diagramBaseFontPx * 0.60f
    val diagramBaseRowH = diagramBaseFontPx * 1.42f

    // Measure exact true unbounded pixel width/height (exact terminal grid for ASCII diagrams, TextMeasurer for code)
    val measuredSize = remember(code, isDiagram, baseCodeStyle, density.density, density.fontScale) {
        if (code.isEmpty() || isDiagram) null
        else textMeasurer.measure(
            text = code,
            style = baseCodeStyle,
            softWrap = false,
            constraints = Constraints()
        ).size
    }
    val naturalWidthPx = if (isDiagram) {
        (diagramMaxCols * diagramBaseCellW).roundToInt()
    } else {
        measuredSize?.width ?: 0
    }
    val naturalHeightPx = if (isDiagram) {
        (diagramLines.size.coerceAtLeast(1) * diagramBaseRowH).roundToInt()
    } else {
        measuredSize?.height ?: 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cardWidthPx = with(density) { maxWidth.toPx() }
        val innerPadPx = with(density) { 20.dp.toPx() }
        val availWidthPx = (cardWidthPx - innerPadPx).coerceAtLeast(120f)
        val isOverflowing = naturalWidthPx > availWidthPx + 2f
        val effectiveFit = fitToWidth && isOverflowing

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CodeBgLight.copy(alpha = 0.94f))
                .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceMuted.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = lang.ifBlank { "code" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextTertiary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isShell && onRunShellCode != null && code.isNotBlank()) {
                        Surface(
                            color = SuccessGreenSoft,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onRunShellCode(code.trim()) }
                        ) {
                            Text(
                                text = "▶ 运行",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SuccessGreen,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if ((isOverflowing || isDiagram) && code.isNotBlank()) {
                        if (isOverflowing) {
                            Surface(
                                color = if (effectiveFit) PrimaryBlueSoft else SurfaceWhite.copy(alpha = 0.75f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { fitToWidth = !effectiveFit }
                            ) {
                                Text(
                                    text = if (effectiveFit) "原大" else "适配",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (effectiveFit) PrimaryBlue else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Surface(
                            color = SurfaceWhite.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { showFullscreen = true }
                        ) {
                            Text(
                                text = "全屏",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (onCopyCode != null && code.isNotBlank()) {
                        Surface(
                            color = PrimaryBlueSoft.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onCopyCode(code) }
                        ) {
                            Text(
                                text = "复制",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            if (isDiagram && diagramMaxCols > 0) {
                val targetCellW = if (effectiveFit) {
                    (availWidthPx / diagramMaxCols.toFloat()).coerceIn(with(density) { 3.2.dp.toPx() }, diagramBaseCellW)
                } else {
                    diagramBaseCellW
                }
                val targetFontPx = targetCellW / 0.60f
                val targetRowH = targetFontPx * 1.42f
                val canvasWdp = with(density) { (diagramMaxCols * targetCellW).toDp() }
                val canvasHdp = with(density) { (diagramLines.size.coerceAtLeast(1) * targetRowH).toDp() }
                DisableSelection {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        AsciiDiagramCanvas(
                            lines = diagramLines,
                            cellWidthPx = targetCellW,
                            rowHeightPx = targetRowH,
                            fontSizePx = targetFontPx,
                            textColor = codeTextColor,
                            modifier = Modifier
                                .width(canvasWdp)
                                .height(canvasHdp)
                        )
                    }
                }
            } else if (effectiveFit && naturalWidthPx > 0) {
                val fitScale = (availWidthPx / naturalWidthPx.toFloat()).coerceIn(0.28f, 1.0f)
                DisableSelection {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Layout(
                            content = {
                                Text(
                                    text = code,
                                    style = baseCodeStyle,
                                    softWrap = false,
                                    maxLines = Int.MAX_VALUE,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = fitScale
                                        scaleY = fitScale
                                        transformOrigin = TransformOrigin(0f, 0f)
                                    }
                                )
                            }
                        ) { measurables, _ ->
                            val placeable = measurables.first().measure(Constraints())
                            val w = (placeable.width * fitScale).roundToInt().coerceAtLeast(1)
                            val h = (placeable.height * fitScale).roundToInt().coerceAtLeast(1)
                            layout(w, h) {
                                placeable.place(0, 0)
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = code,
                        style = baseCodeStyle,
                        softWrap = false,
                        maxLines = Int.MAX_VALUE
                    )
                }
            }
        }
    }

    if (showFullscreen) {
        CodeBlockFullscreenDialog(
            lang = lang,
            code = code,
            isDiagram = isDiagram,
            diagramLines = diagramLines,
            diagramMaxCols = diagramMaxCols,
            baseCodeStyle = baseCodeStyle,
            naturalWidthPx = naturalWidthPx,
            naturalHeightPx = naturalHeightPx,
            onCopyCode = onCopyCode,
            onDismiss = { showFullscreen = false }
        )
    }
}

@Composable
private fun CodeBlockFullscreenDialog(
    lang: String,
    code: String,
    isDiagram: Boolean,
    diagramLines: List<String>,
    diagramMaxCols: Int,
    baseCodeStyle: TextStyle,
    naturalWidthPx: Int,
    naturalHeightPx: Int,
    onCopyCode: ((String) -> Unit)?,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val codeTextColor = CodeTextLight
    val diagramBaseFontPx = with(density) { 12.dp.toPx() }
    val diagramBaseCellW = diagramBaseFontPx * 0.60f
    val diagramBaseRowH = diagramBaseFontPx * 1.42f

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = SurfaceWhite,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.86f)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val padPx = with(density) { 14.dp.toPx() }
                val dialogWpx = with(density) { maxWidth.toPx() }
                val dialogHpx = with(density) { (maxHeight - 88.dp).toPx() }.coerceAtLeast(240f)
                val availWpx = (dialogWpx - padPx * 2).coerceAtLeast(160f)
                val naturalFitScale = remember(availWpx, naturalWidthPx) {
                    if (naturalWidthPx <= 0) 1f
                    else (availWpx / naturalWidthPx.toFloat()).coerceIn(0.25f, 1.0f)
                }
                var scale by remember(code, naturalFitScale) { mutableFloatStateOf(naturalFitScale) }
                var offset by remember(code) { mutableStateOf(Offset.Zero) }

                fun clampOffset(raw: Offset, targetScale: Float): Offset {
                    val scaledW = naturalWidthPx * targetScale
                    val scaledH = naturalHeightPx * targetScale
                    val minX = (availWpx - scaledW).coerceAtMost(0f)
                    val minY = (dialogHpx - scaledH - padPx * 2).coerceAtMost(0f)
                    return Offset(
                        x = raw.x.coerceIn(minX, 0f),
                        y = raw.y.coerceIn(minY, 0f)
                    )
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceMuted.copy(alpha = 0.7f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = lang.ifBlank { "code" },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "${(scale * 100).toInt()}%",
                                fontSize = 11.sp,
                                color = TextTertiary
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = PrimaryBlueSoft,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        scale = naturalFitScale
                                        offset = Offset.Zero
                                    }
                            ) {
                                Text(
                                    text = "适配",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryBlue,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                color = SurfaceWhite,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        scale = 1f
                                        offset = Offset.Zero
                                    }
                            ) {
                                Text(
                                    text = "1:1",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            if (onCopyCode != null) {
                                Surface(
                                    color = PrimaryBlueSoft,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onCopyCode(code) }
                                ) {
                                    Text(
                                        text = "复制",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PrimaryBlue,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "关闭",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    DisableSelection {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(CodeBgLight)
                                .clipToBounds()
                                .pointerInput(naturalFitScale, naturalWidthPx, naturalHeightPx) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (scale < 0.95f) {
                                                scale = 1.15f
                                                offset = clampOffset(offset, 1.15f)
                                            } else {
                                                scale = naturalFitScale
                                                offset = Offset.Zero
                                            }
                                        }
                                    )
                                }
                                .pointerInput(naturalWidthPx, naturalHeightPx, availWpx, dialogHpx) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (scale * zoom).coerceIn(0.25f, 3.2f)
                                        scale = nextScale
                                        offset = clampOffset(Offset(offset.x + pan.x, offset.y + pan.y), nextScale)
                                    }
                                }
                        ) {
                            // Explicit unbounded Layout guarantees 100% full width/height before graphicsLayer scaling/panning!
                            Layout(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                content = {
                                    if (isDiagram && diagramMaxCols > 0) {
                                        val fullWdp = with(density) { (diagramMaxCols * diagramBaseCellW).toDp() }
                                        val fullHdp = with(density) { (diagramLines.size.coerceAtLeast(1) * diagramBaseRowH).toDp() }
                                        AsciiDiagramCanvas(
                                            lines = diagramLines,
                                            cellWidthPx = diagramBaseCellW,
                                            rowHeightPx = diagramBaseRowH,
                                            fontSizePx = diagramBaseFontPx,
                                            textColor = codeTextColor,
                                            modifier = Modifier
                                                .width(fullWdp)
                                                .height(fullHdp)
                                                .graphicsLayer {
                                                    scaleX = scale
                                                    scaleY = scale
                                                    translationX = offset.x
                                                    translationY = offset.y
                                                    transformOrigin = TransformOrigin(0f, 0f)
                                                }
                                        )
                                    } else {
                                        Text(
                                            text = code,
                                            style = baseCodeStyle,
                                            softWrap = false,
                                            maxLines = Int.MAX_VALUE,
                                            modifier = Modifier.graphicsLayer {
                                                scaleX = scale
                                                scaleY = scale
                                                translationX = offset.x
                                                translationY = offset.y
                                                transformOrigin = TransformOrigin(0f, 0f)
                                            }
                                        )
                                    }
                                }
                            ) { measurables, constraints ->
                                val placeable = measurables.first().measure(Constraints())
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.place(0, 0)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceMuted.copy(alpha = 0.5f))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "双指缩放 · 单指自由拖动 · 双击切换适配/放大",
                            fontSize = 11.sp,
                            color = TextTertiary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exact 1-col ASCII / 2-col CJK terminal grid renderer for ASCII architecture diagrams.
 * Draws Unicode box-drawing lines and triangle arrows as crisp vectors so Android's missing
 * monospace box-drawing glyphs (which otherwise fall back to full-width CJK) NEVER misalign boxes!
 */
@Composable
private fun AsciiDiagramCanvas(
    lines: List<String>,
    cellWidthPx: Float,
    rowHeightPx: Float,
    fontSizePx: Float,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    val textArgb = textColor.toArgb()
    val lineColor = textColor.copy(alpha = 0.72f)
    val arrowColor = textColor.copy(alpha = 0.88f)
    val asciiPaint = remember(fontSizePx, textArgb) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = textArgb
            textSize = fontSizePx
            typeface = android.graphics.Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    val cjkPaint = remember(fontSizePx, textArgb) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = textArgb
            textSize = fontSizePx * 0.94f
            typeface = android.graphics.Typeface.DEFAULT
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    Canvas(modifier = modifier) {
        val strokeW = (cellWidthPx * 0.14f).coerceIn(1.1f, 2.8f)
        val dblOff = (rowHeightPx * 0.11f).coerceIn(1.3f, 3.0f)
        val asciiFm = asciiPaint.fontMetrics
        val cjkFm = cjkPaint.fontMetrics
        val asciiBaselineOffset = rowHeightPx / 2f - (asciiFm.ascent + asciiFm.descent) / 2f
        val cjkBaselineOffset = rowHeightPx / 2f - (cjkFm.ascent + cjkFm.descent) / 2f
        val native = drawContext.canvas.nativeCanvas

        lines.forEachIndexed { rowIdx, rawLine ->
            val line = rawLine.trimEnd()
            val y = rowIdx * rowHeightPx
            var col = 0
            for (ch in line) {
                val cols = charTerminalCols(ch)
                if (cols <= 0) continue
                val x = col * cellWidthPx
                if (ch != ' ') {
                    if (!drawBoxOrArrowGlyph(ch, x, y, cellWidthPx, rowHeightPx, strokeW, dblOff, lineColor, arrowColor)) {
                        val centerX = x + (cols * cellWidthPx) / 2f
                        if (cols >= 2) {
                            native.drawText(ch.toString(), centerX, y + cjkBaselineOffset, cjkPaint)
                        } else {
                            val p = if (ch.code <= 0x7E) asciiPaint else cjkPaint
                            val baseOff = if (ch.code <= 0x7E) asciiBaselineOffset else cjkBaselineOffset
                            native.drawText(ch.toString(), centerX, y + baseOff, p)
                        }
                    }
                }
                col += cols
            }
        }
    }
}

private fun DrawScope.drawBoxOrArrowGlyph(
    ch: Char,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    strokeW: Float,
    dblOff: Float,
    lineColor: Color,
    arrowColor: Color
): Boolean {
    val cx = x + w * 0.5f
    val cy = y + h * 0.5f
    val pad = 0.5f // Tiny overlap eliminates subpixel hairline gaps between adjacent cells
    val x0 = x - pad
    val x1 = x + w + pad
    val y0 = y - pad
    val y1 = y + h + pad

    fun seg(ax: Float, ay: Float, bx: Float, by: Float, sw: Float = strokeW) {
        drawLine(lineColor, Offset(ax, ay), Offset(bx, by), strokeWidth = sw, cap = StrokeCap.Butt)
    }

    when (ch) {
        '─', '━' -> seg(x0, cy, x1, cy, if (ch == '━') strokeW * 1.6f else strokeW)
        '│', '┃' -> seg(cx, y0, cx, y1, if (ch == '┃') strokeW * 1.6f else strokeW)
        '┌', '┏', '╭' -> {
            val sw = if (ch == '┏') strokeW * 1.6f else strokeW
            seg(cx, cy, x1, cy, sw); seg(cx, cy, cx, y1, sw)
        }
        '┐', '┓', '╮' -> {
            val sw = if (ch == '┓') strokeW * 1.6f else strokeW
            seg(x0, cy, cx, cy, sw); seg(cx, cy, cx, y1, sw)
        }
        '└', '┗', '╰' -> {
            val sw = if (ch == '┗') strokeW * 1.6f else strokeW
            seg(cx, y0, cx, cy, sw); seg(cx, cy, x1, cy, sw)
        }
        '┘', '┛', '╯' -> {
            val sw = if (ch == '┛') strokeW * 1.6f else strokeW
            seg(cx, y0, cx, cy, sw); seg(x0, cy, cx, cy, sw)
        }
        '├', '┣' -> {
            val sw = if (ch == '┣') strokeW * 1.6f else strokeW
            seg(cx, y0, cx, y1, sw); seg(cx, cy, x1, cy, sw)
        }
        '┤', '┫' -> {
            val sw = if (ch == '┫') strokeW * 1.6f else strokeW
            seg(cx, y0, cx, y1, sw); seg(x0, cy, cx, cy, sw)
        }
        '┬', '┳' -> {
            val sw = if (ch == '┳') strokeW * 1.6f else strokeW
            seg(x0, cy, x1, cy, sw); seg(cx, cy, cx, y1, sw)
        }
        '┴', '┻' -> {
            val sw = if (ch == '┻') strokeW * 1.6f else strokeW
            seg(x0, cy, x1, cy, sw); seg(cx, y0, cx, cy, sw)
        }
        '┼', '╋' -> {
            val sw = if (ch == '╋') strokeW * 1.6f else strokeW
            seg(x0, cy, x1, cy, sw); seg(cx, y0, cx, y1, sw)
        }
        '═' -> {
            seg(x0, cy - dblOff, x1, cy - dblOff)
            seg(x0, cy + dblOff, x1, cy + dblOff)
        }
        '║' -> {
            seg(cx - dblOff, y0, cx - dblOff, y1)
            seg(cx + dblOff, y0, cx + dblOff, y1)
        }
        '╔' -> {
            seg(cx - dblOff, cy - dblOff, x1, cy - dblOff)
            seg(cx + dblOff, cy + dblOff, x1, cy + dblOff)
            seg(cx - dblOff, cy - dblOff, cx - dblOff, y1)
            seg(cx + dblOff, cy + dblOff, cx + dblOff, y1)
        }
        '╗' -> {
            seg(x0, cy - dblOff, cx + dblOff, cy - dblOff)
            seg(x0, cy + dblOff, cx - dblOff, cy + dblOff)
            seg(cx + dblOff, cy - dblOff, cx + dblOff, y1)
            seg(cx - dblOff, cy + dblOff, cx - dblOff, y1)
        }
        '╚' -> {
            seg(cx - dblOff, y0, cx - dblOff, cy + dblOff)
            seg(cx + dblOff, y0, cx + dblOff, cy - dblOff)
            seg(cx - dblOff, cy + dblOff, x1, cy + dblOff)
            seg(cx + dblOff, cy - dblOff, x1, cy - dblOff)
        }
        '╝' -> {
            seg(cx + dblOff, y0, cx + dblOff, cy + dblOff)
            seg(cx - dblOff, y0, cx - dblOff, cy - dblOff)
            seg(x0, cy + dblOff, cx + dblOff, cy + dblOff)
            seg(x0, cy - dblOff, cx - dblOff, cy - dblOff)
        }
        '►', '▶' -> {
            val rx = w * 0.44f
            val ry = (h * 0.28f).coerceAtMost(w * 0.55f)
            val p = Path().apply {
                moveTo(cx - rx, cy - ry)
                lineTo(cx + rx, cy)
                lineTo(cx - rx, cy + ry)
                close()
            }
            drawPath(p, color = arrowColor, style = Fill)
        }
        '◄', '◀' -> {
            val rx = w * 0.44f
            val ry = (h * 0.28f).coerceAtMost(w * 0.55f)
            val p = Path().apply {
                moveTo(cx + rx, cy - ry)
                lineTo(cx - rx, cy)
                lineTo(cx + rx, cy + ry)
                close()
            }
            drawPath(p, color = arrowColor, style = Fill)
        }
        '▼', '▾' -> {
            val rx = w * 0.46f
            val ry = (h * 0.26f).coerceAtMost(w * 0.52f)
            val p = Path().apply {
                moveTo(cx - rx, cy - ry)
                lineTo(cx + rx, cy - ry)
                lineTo(cx, cy + ry)
                close()
            }
            drawPath(p, color = arrowColor, style = Fill)
        }
        '▲', '▴' -> {
            val rx = w * 0.46f
            val ry = (h * 0.26f).coerceAtMost(w * 0.52f)
            val p = Path().apply {
                moveTo(cx, cy - ry)
                lineTo(cx + rx, cy + ry)
                lineTo(cx - rx, cy + ry)
                close()
            }
            drawPath(p, color = arrowColor, style = Fill)
        }
        else -> return false
    }
    return true
}

internal fun charTerminalCols(ch: Char): Int {
    val c = ch.code
    return when {
        c < 0x20 -> 0
        c <= 0x7E -> 1
        c in 0x2500..0x25FF || c in 0x2190..0x21FF -> 1
        c in 0x1100..0x115F ||
            c in 0x2E80..0xA4CF ||
            c in 0xAC00..0xD7A3 ||
            c in 0xF900..0xFAFF ||
            c in 0xFE10..0xFE6F ||
            c in 0xFF00..0xFF60 ||
            c in 0xFFE0..0xFFE6 -> 2
        else -> 1
    }
}

internal fun lineTerminalCols(line: String): Int {
    var cols = 0
    for (ch in line) cols += charTerminalCols(ch)
    return cols
}

private fun looksLikeAsciiDiagram(code: String): Boolean {
    var hits = 0
    for (ch in code) {
        if (ch in "┌┐└┘├┤┬┴┼─│═║╔╗╚╝►▼▲◄╭╮╰╯") {
            hits++
            if (hits >= 4) return true
        }
    }
    return false
}

@Composable
private fun MarkdownTable(
    headers: List<String>,
    rows: List<List<String>>,
    colCount: Int,
    fontScale: Float,
    inlineCodeSp: Float,
    onOpenFilePath: ((String) -> Unit)?
) {
    val palette = LocalAppPalette.current
    val headerAnnotated = remember(headers, colCount, palette, inlineCodeSp, onOpenFilePath) {
        List(colCount) { c ->
            parseInlineMarkdown(
                headers.getOrElse(c) { "" },
                palette.primaryBlue,
                palette.primaryBlueSoft,
                palette.textPrimary,
                palette.textTertiary,
                inlineCodeSp,
                onOpenFilePath
            )
        }
    }
    val rowsAnnotated = remember(rows, colCount, palette, inlineCodeSp, onOpenFilePath) {
        rows.map { rowCells ->
            List(colCount) { c ->
                parseInlineMarkdown(
                    rowCells.getOrElse(c) { "" },
                    palette.primaryBlue,
                    palette.primaryBlueSoft,
                    palette.textPrimary,
                    palette.textTertiary,
                    inlineCodeSp,
                    onOpenFilePath
                )
            }
        }
    }

    val totalRows = 1 + rowsAnnotated.size
    val dividerCount = rowsAnnotated.size
    val cellsOffset = totalRows + dividerCount

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surfaceWhite)
            .border(1.dp, palette.borderHairline, RoundedCornerShape(12.dp))
    ) {
        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            content = {
                // 1. Row backgrounds (header + data rows)
                Box(Modifier.background(palette.surfaceMuted.copy(alpha = 0.8f)))
                rowsAnnotated.indices.forEach { rIdx ->
                    Box(
                        Modifier.background(
                            if (rIdx % 2 == 1) palette.tableRowAltBg else palette.surfaceWhite
                        )
                    )
                }

                // 2. Horizontal dividers (below header + between data rows)
                for (d in 0 until dividerCount) {
                    val color = if (d == 0) {
                        palette.borderHairline
                    } else {
                        palette.borderHairline.copy(alpha = 0.55f)
                    }
                    Box(Modifier.background(color))
                }

                // 3. Cells in row-major order (header first, then each data row)
                for (c in 0 until colCount) {
                    Text(
                        text = headerAnnotated[c],
                        fontSize = (12f * fontScale).sp,
                        lineHeight = (17f * fontScale).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                }
                rowsAnnotated.forEach { rowCells ->
                    for (c in 0 until colCount) {
                        Text(
                            text = rowCells[c],
                            fontSize = (12f * fontScale).sp,
                            lineHeight = (17f * fontScale).sp,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        ) { measurables, constraints ->
            val expectedCount = cellsOffset + totalRows * colCount
            if (measurables.size < expectedCount) {
                layout(0, 0) {}
            } else {
                val scaleFactor = fontScale.coerceIn(0.85f, 1.5f)
                val minColWidthPx = (64f * scaleFactor).dp.roundToPx()
                val maxColWidthPx = (196f * scaleFactor).dp.roundToPx()
                val horizontalPadPx = 10.dp.roundToPx()
                val colGapPx = 14.dp.roundToPx()
                val headerVertPadPx = 7.dp.roundToPx()
                val rowVertPadPx = 6.dp.roundToPx()
                val dividerHeightPx = 1.dp.roundToPx().coerceAtLeast(1)

                // Compute a single shared width per column across header and all data rows
                val colWidths = IntArray(colCount) { c ->
                    var maxW = minColWidthPx
                    for (r in 0 until totalRows) {
                        val intrinsicW = measurables[cellsOffset + r * colCount + c]
                            .maxIntrinsicWidth(Constraints.Infinity)
                        if (intrinsicW > maxW) maxW = intrinsicW
                    }
                    maxW.coerceIn(minColWidthPx, maxColWidthPx)
                }

                val fixedChromeWidth = horizontalPadPx * 2 + colGapPx * (colCount - 1)
                val naturalColsSum = colWidths.sum()
                val naturalTableWidth = fixedChromeWidth + naturalColsSum
                val tableWidth = maxOf(naturalTableWidth, constraints.minWidth)

                // If table is narrower than the container, distribute extra width proportionally
                val extraWidth = tableWidth - naturalTableWidth
                if (extraWidth > 0 && naturalColsSum > 0) {
                    var distributed = 0
                    for (c in 0 until colCount) {
                        val add = if (c == colCount - 1) {
                            extraWidth - distributed
                        } else {
                            ((extraWidth.toLong() * colWidths[c]) / naturalColsSum).toInt()
                        }
                        colWidths[c] += add
                        distributed += add
                    }
                }

                // Measure each cell once using its column's unified fixed width
                val cellPlaceables = Array(totalRows) { r ->
                    Array(colCount) { c ->
                        measurables[cellsOffset + r * colCount + c].measure(
                            Constraints(
                                minWidth = colWidths[c],
                                maxWidth = colWidths[c],
                                minHeight = 0,
                                maxHeight = Constraints.Infinity
                            )
                        )
                    }
                }

                val rowHeights = IntArray(totalRows) { r ->
                    val vertPad = if (r == 0) headerVertPadPx else rowVertPadPx
                    val maxCellH = cellPlaceables[r].maxOfOrNull { it.height } ?: 0
                    maxCellH + vertPad * 2
                }

                val bgPlaceables = Array(totalRows) { r ->
                    measurables[r].measure(Constraints.fixed(tableWidth, rowHeights[r]))
                }
                val dividerPlaceables = Array(dividerCount) { d ->
                    measurables[totalRows + d].measure(Constraints.fixed(tableWidth, dividerHeightPx))
                }

                val totalHeight = rowHeights.sum() + dividerCount * dividerHeightPx
                layout(
                    width = constraints.constrainWidth(tableWidth),
                    height = constraints.constrainHeight(totalHeight)
                ) {
                    var y = 0
                    for (r in 0 until totalRows) {
                        bgPlaceables[r].placeRelative(x = 0, y = y)

                        val vertPad = if (r == 0) headerVertPadPx else rowVertPadPx
                        var x = horizontalPadPx
                        for (c in 0 until colCount) {
                            val cell = cellPlaceables[r][c]
                            val cellY = if (r == 0) {
                                y + (rowHeights[r] - cell.height) / 2
                            } else {
                                y + vertPad
                            }
                            cell.placeRelative(x = x, y = cellY)
                            x += colWidths[c] + colGapPx
                        }

                        y += rowHeights[r]
                        if (r < dividerCount) {
                            dividerPlaceables[r].placeRelative(x = 0, y = y)
                            y += dividerHeightPx
                        }
                    }
                }
            }
        }
    }
}
