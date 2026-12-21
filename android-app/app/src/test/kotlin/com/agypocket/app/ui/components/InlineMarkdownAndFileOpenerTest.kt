package com.agypocket.app.ui.components

import com.agypocket.app.util.FileOpener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineMarkdownAndFileOpenerTest {

    @Test
    fun unclosedLongMarkdownLinkDoesNotBacktrack() {
        val longUnclosed =
            "1. **服务端统一跨系统路径解析**（[workspace.py](file:///home/user/projects/AGYPocket/server/agy_gateway/workspace.py#L167-L548" +
                "/extra/path/segments/".repeat(20)
        val startNs = System.nanoTime()
        val matches = INLINE_TOKEN_REGEX.findAll(longUnclosed).map { it.value }.toList()
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(listOf("**服务端统一跨系统路径解析**"), matches)
        assertTrue("Expected linear-time regex (<200ms), took ${elapsedMs}ms", elapsedMs < 200L)
    }

    @Test
    fun closedMarkdownLinksWithBalancedParensStillMatch() {
        val sample =
            "查看 [workspace.py](file:///home/user/projects/AGYPocket/server/agy_gateway/workspace.py#L10-L20) 与 [汇报](组会汇报 (精修版).pptx)"
        val matches = INLINE_TOKEN_REGEX.findAll(sample).map { it.value }.toList()
        assertEquals(
            listOf(
                "[workspace.py](file:///home/user/projects/AGYPocket/server/agy_gateway/workspace.py#L10-L20)",
                "[汇报](组会汇报 (精修版).pptx)"
            ),
            matches
        )
    }

    @Test
    fun fileOpenerHandlesLineAndColumnSuffixes() {
        assertEquals("py", FileOpener.extractExt("file:///D:/AntigravityProjects/AGYPocket/server/agy_gateway/workspace.py:42:8"))
        assertEquals("v", FileOpener.extractExt("src/alu.v:10-25"))
        assertEquals("pptx", FileOpener.extractExt("file:///D:/AntigravityProjects/riscv-lab/docs/12月22日.pptx#page=1"))
        assertTrue(FileOpener.isTextCode("D:\\AntigravityProjects\\AGYPocket\\server\\agy_gateway\\workspace.py:42:8"))
        assertFalse(FileOpener.isTextCode("file:///D:/AntigravityProjects/riscv-lab/docs/12月22日.pptx"))
    }
}
