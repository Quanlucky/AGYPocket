package com.agypocket.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agypocket.app.ui.theme.CodeBgLight
import com.agypocket.app.ui.theme.CodeTextLight
import com.agypocket.app.ui.theme.LocalAppPalette
import com.agypocket.app.ui.theme.TextTertiary

private val LIGHT_KEYWORD = Color(0xFF7C3AED)
private val LIGHT_COMMENT = Color(0xFF64748B)
private val LIGHT_STRING = Color(0xFF059669)
private val LIGHT_NUMBER = Color(0xFF2563EB)
private val LIGHT_MACRO = Color(0xFFD97706)

private val DARK_KEYWORD = Color(0xFFC084FC)
private val DARK_COMMENT = Color(0xFF64748B)
private val DARK_STRING = Color(0xFF34D399)
private val DARK_NUMBER = Color(0xFF60A5FA)
private val DARK_MACRO = Color(0xFFFBBF24)

private val VERILOG_KEYWORDS = setOf(
    "module", "endmodule", "input", "output", "inout", "wire", "reg", "logic", "bit",
    "always", "always_ff", "always_comb", "always_latch", "posedge", "negedge",
    "assign", "begin", "end", "if", "else", "case", "casex", "casez", "endcase", "default",
    "for", "while", "generate", "endgenerate", "genvar", "parameter", "localparam",
    "typedef", "struct", "enum", "packed", "function", "endfunction", "task", "endtask",
    "initial", "integer", "signed", "unsigned", "interface", "endinterface", "modport", "import"
)

private val SCALA_KT_KEYWORDS = setOf(
    "package", "import", "class", "object", "trait", "interface", "extends", "with",
    "def", "fun", "val", "var", "lazy", "override", "private", "protected", "public",
    "sealed", "data", "case", "match", "when", "if", "else", "for", "while", "return",
    "new", "this", "super", "true", "false", "null", "try", "catch", "finally", "suspend",
    "Bundle", "Module", "UInt", "SInt", "Bool", "Reg", "RegInit", "RegNext", "Wire", "Vec", "IO"
)

private val PYTHON_KEYWORDS = setOf(
    "def", "class", "import", "from", "as", "return", "yield", "if", "elif", "else",
    "for", "while", "break", "continue", "pass", "try", "except", "finally", "with",
    "lambda", "and", "or", "not", "in", "is", "None", "True", "False", "async", "await", "nonlocal", "global"
)

private val C_KEYWORDS = setOf(
    "void", "int", "char", "short", "long", "float", "double", "unsigned", "signed",
    "const", "static", "extern", "volatile", "struct", "union", "enum", "typedef",
    "sizeof", "if", "else", "switch", "case", "default", "for", "while", "do",
    "break", "continue", "return", "inline", "uint8_t", "uint16_t", "uint32_t", "uint64_t", "int32_t", "size_t"
)

private val SHELL_KEYWORDS = setOf(
    "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac",
    "function", "export", "local", "echo", "exit", "return", "set", "sudo", "cd", "mkdir", "cp", "mv", "rm"
)

private val TOKEN_REGEX = Regex(
    """(//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*)|("([^"\\]|\\.)*"|'([^'\\]|\\.)*')|(\b\d+'[bBhHdDoO][0-9a-fA-F_xXzZ]+\b|\b0[xX][0-9a-fA-F_]+\b|\b\d+(\.\d+)?\b)|([`$@][A-Za-z_][A-Za-z0-9_]*)|(\b[A-Za-z_][A-Za-z0-9_]*\b)"""
)

private fun keywordsForFile(filePath: String): Pair<Set<String>, Boolean> {
    val lower = filePath.lowercase()
    return when {
        lower.endsWith(".v") || lower.endsWith(".sv") || lower.endsWith(".vh") || lower.endsWith(".svh") ->
            VERILOG_KEYWORDS to false // false = '#' is NOT comment (Verilog delay #10 / param #())
        lower.endsWith(".scala") || lower.endsWith(".sbt") || lower.endsWith(".kt") || lower.endsWith(".kts") || lower.endsWith(".java") ->
            SCALA_KT_KEYWORDS to false
        lower.endsWith(".py") ->
            PYTHON_KEYWORDS to true
        lower.endsWith(".c") || lower.endsWith(".h") || lower.endsWith(".cpp") || lower.endsWith(".hpp") || lower.endsWith(".cc") ->
            C_KEYWORDS to false
        lower.endsWith(".sh") || lower.endsWith("makefile") || lower.endsWith(".mk") || lower.endsWith(".yml") || lower.endsWith(".yaml") ->
            SHELL_KEYWORDS to true
        else -> emptySet<String>() to false
    }
}

private fun highlightCodeLine(line: String, keywords: Set<String>, hashIsComment: Boolean, isDark: Boolean): AnnotatedString {
    if (line.isEmpty()) return AnnotatedString(" ")
    if (keywords.isEmpty()) return AnnotatedString(line)
    val cKey = if (isDark) DARK_KEYWORD else LIGHT_KEYWORD
    val cCom = if (isDark) DARK_COMMENT else LIGHT_COMMENT
    val cStr = if (isDark) DARK_STRING else LIGHT_STRING
    val cNum = if (isDark) DARK_NUMBER else LIGHT_NUMBER
    val cMac = if (isDark) DARK_MACRO else LIGHT_MACRO

    return buildAnnotatedString {
        var cursor = 0
        for (m in TOKEN_REGEX.findAll(line)) {
            val start = m.range.first
            if (start > cursor) {
                append(line.substring(cursor, start))
            }
            val tok = m.value
            val style: SpanStyle? = when {
                tok.startsWith("//") || tok.startsWith("/*") ->
                    SpanStyle(color = cCom, fontStyle = FontStyle.Italic)
                tok.startsWith("#") ->
                    if (hashIsComment) SpanStyle(color = cCom, fontStyle = FontStyle.Italic)
                    else SpanStyle(color = cMac, fontWeight = FontWeight.Medium)
                tok.startsWith("\"") || tok.startsWith("'") ->
                    SpanStyle(color = cStr)
                tok.startsWith("`") || tok.startsWith("$") || tok.startsWith("@") ->
                    SpanStyle(color = cMac, fontWeight = FontWeight.Medium)
                tok[0].isDigit() ->
                    SpanStyle(color = cNum)
                tok in keywords ->
                    SpanStyle(color = cKey, fontWeight = FontWeight.SemiBold)
                else -> null
            }
            if (style != null) {
                withStyle(style) { append(tok) }
            } else {
                append(tok)
            }
            cursor = m.range.last + 1
        }
        if (cursor < line.length) {
            append(line.substring(cursor))
        }
    }
}

@Composable
fun SyntaxHighlightedCodeViewer(
    filePath: String,
    content: String,
    modifier: Modifier = Modifier
) {
    val isDark = LocalAppPalette.current.isDark
    val lines = remember(content) { content.lines().take(1200) }
    val (keywords, hashIsComment) = remember(filePath) { keywordsForFile(filePath) }
    val highlighted = remember(filePath, lines, isDark) {
        lines.map { highlightCodeLine(it, keywords, hashIsComment, isDark) }
    }
    val lineNumWidth = remember(lines.size) {
        lines.size.toString().length.coerceAtLeast(2)
    }

    Box(
        modifier = modifier
            .background(CodeBgLight)
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(10.dp)
    ) {
        SelectionContainer {
            Column {
                highlighted.forEachIndexed { idx, ann ->
                    Row {
                        Text(
                            text = (idx + 1).toString().padStart(lineNumWidth, ' '),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            color = TextTertiary.copy(alpha = 0.72f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = ann,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = CodeTextLight
                        )
                    }
                }
                if (content.lines().size > 1200) {
                    Text(
                        text = "... (已高亮前 1200 行以保障 120Hz 流畅滚动)",
                        fontSize = 11.sp,
                        color = TextTertiary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}
