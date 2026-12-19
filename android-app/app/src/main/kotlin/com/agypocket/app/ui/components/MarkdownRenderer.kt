package com.agypocket.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private val INLINE_TOKEN_REGEX = Regex(
    """(`[^`\n]+`)|(\*\*[^*\n]+\*\*)|(__[^_\n]+__)|(~~[^~\n]+~~)|(\[[^\]\n]+\]\([^)\n]+\))|(\*[^*\n]+\*)"""
)

private val SHELL_LANGS = setOf("bash", "sh", "shell", "zsh", "console", "terminal", "cmd", "powershell", "ps1")

private val CLICKABLE_FILE_EXTS = setOf(
    "v", "sv", "vh", "svh", "vcd", "py", "kt", "kts", "java", "c", "h", "cpp", "hpp", "cc",
    "md", "markdown", "sh", "bash", "json", "yml", "yaml", "toml", "xml", "txt", "log",
    "scala", "sbt", "rs", "go", "ts", "tsx", "js", "jsx", "css", "html", "mk", "cmake",
    "gradle", "pro", "cfg", "ini", "conf", "csv", "sql", "tcl", "xdc", "sdc"
)

private val CLICKABLE_SPECIAL_FILES = setOf("makefile", "dockerfile", "cmakelists.txt", ".gitignore")

private fun extractClickableFilePath(rawToken: String): String? {
    val trimmed = rawToken.trim().trim('"', '\'')
    if (trimmed.length !in 3..140) return null
    if (trimmed.contains(' ') || trimmed.contains('\t') || trimmed.contains('\n')) return null
    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return null
    if (trimmed.any { it in "|&;><$*?[]{}()" }) return null
    // Strip optional line suffix like `alu.v:42` or `alu.v#L42-L50`
    val clean = trimmed.substringBefore('#').let { s ->
        val idx = s.lastIndexOf(':')
        if (idx > 2 && s.substring(idx + 1).all { it.isDigit() || it == '-' }) s.substring(0, idx) else s
    }.replace('\\', '/').trimStart('/').removePrefix("./")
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
                val label = token.substring(1, token.indexOf("]("))
                withStyle(
                    SpanStyle(
                        color = primaryBlue,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline
                    )
                ) {
                    append(label)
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
                    val annotated = remember(block.text, palette, inlineCodeSp, onOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, onOpenFilePath)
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
                    val annotated = remember(block.text, palette, inlineCodeSp, onOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, onOpenFilePath)
                    }
                    Text(
                        text = annotated,
                        fontSize = scaledBase.sp,
                        lineHeight = (scaledBase * 1.50f).sp,
                        color = TextPrimary
                    )
                }

                is MdBlock.BulletItem -> {
                    val annotated = remember(block.text, palette, inlineCodeSp, onOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, onOpenFilePath)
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
                    val annotated = remember(block.text, palette, inlineCodeSp, onOpenFilePath) {
                        parseInlineMarkdown(block.text, palette.primaryBlue, palette.primaryBlueSoft, palette.textPrimary, palette.textTertiary, inlineCodeSp, onOpenFilePath)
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
                    val isShell = block.lang.lowercase() in SHELL_LANGS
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
                                text = block.lang.ifBlank { "code" },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextTertiary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isShell && onRunShellCode != null && block.code.isNotBlank()) {
                                    Surface(
                                        color = SuccessGreenSoft,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onRunShellCode(block.code.trim()) }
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
                                if (onCopyCode != null && block.code.isNotBlank()) {
                                    Surface(
                                        color = PrimaryBlueSoft.copy(alpha = 0.85f),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onCopyCode(block.code) }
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
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        ) {
                            Text(
                                text = block.code,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                lineHeight = 17.sp,
                                color = CodeTextLight
                            )
                        }
                    }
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
                            onOpenFilePath = onOpenFilePath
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
