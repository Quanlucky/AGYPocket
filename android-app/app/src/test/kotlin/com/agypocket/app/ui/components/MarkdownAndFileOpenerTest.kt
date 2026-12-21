package com.agypocket.app.ui.components

import com.agypocket.app.util.FileOpener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownAndFileOpenerTest {

    @Test
    fun inlineTokenRegexDoesNotBacktrackOnUnclosedStreamedLink() {
        val unclosed = "1. **服务端路径解析**（[workspace.py](file:///home/user/projects/AGYPocket/" +
            "a/".repeat(500) + "workspace.py#L167-L548"
        val startNs = System.nanoTime()
        val tokens = INLINE_TOKEN_REGEX.findAll(unclosed).map { it.value }.toList()
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue("Expected linear-time match (<200ms), took ${elapsedMs}ms", elapsedMs < 200L)
        assertEquals(listOf("**服务端路径解析**"), tokens)
    }

    @Test
    fun inlineTokenRegexMatchesValidAndBalancedParenLinks() {
        val text = "查看 [workspace.py](file:///home/user/projects/AGYPocket/server/agy_gateway/workspace.py#L10-L20) " +
            "与 [组会汇报](组会汇报 (精修版).pptx) 以及 [empty]()"
        val tokens = INLINE_TOKEN_REGEX.findAll(text).map { it.value }.toList()

        assertEquals(
            listOf(
                "[workspace.py](file:///home/user/projects/AGYPocket/server/agy_gateway/workspace.py#L10-L20)",
                "[组会汇报](组会汇报 (精修版).pptx)"
            ),
            tokens
        )
    }

    @Test
    fun fileOpenerStripsLineAndColumnSuffixes() {
        assertEquals("py", FileOpener.extractExt("file:///D:/AntigravityProjects/a/workspace.py:42:8"))
        assertEquals("v", FileOpener.extractExt("src/alu.v:10-20"))
        assertEquals("pptx", FileOpener.extractExt("file:///D:/AntigravityProjects/riscv-lab/docs/12月22日.pptx"))
        assertTrue(FileOpener.isTextCode("src/alu.v:42:8"))
        assertFalse(FileOpener.isTextCode("docs/12月22日.pptx"))
    }
}
