package com.agypocket.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsSortingAndChoiceTest {

    @Test
    fun parseModelFamilies_ordersGeminiStrongestFirstThenOrchestratorThenClaude() {
        val raw = """
            claude-sonnet-4-6	Claude Sonnet 4.6
            claude-opus-4-6	Claude Opus 4.6
            gemini-4-hydrogen-low	Gemini 4 Hydrogen (Low)
            gemini-4-hydrogen-high	Gemini 4 Hydrogen (High)
            gemini-4-carbon-medium	Gemini 4 Carbon (Medium)
            gemini-4-carbon-high	Gemini 4 Carbon (High)
            gemini-4-helium-high	Gemini 4 Helium (High)
            gemini-4-neon-low	Gemini 4 Neon (Low)
            gemini-4-neon-medium	Gemini 4 Neon (Medium)
            gemini-4-neon-high	Gemini 4 Neon (High)
            gemini-4-neon-xhigh	Gemini 4 Neon (XHigh)
            gemini-pro-orchestrator	Orchestrator (Carbon)
            gemini-pro-orchestrator-neon	Orchestrator (Neon)
        """.trimIndent()

        val groups = parseModelFamilies(emptyList(), raw)
        assertEquals(
            listOf(
                "Gemini 4 Neon",
                "Gemini 4 Carbon",
                "Gemini 4 Helium",
                "Gemini 4 Hydrogen",
                "Orchestrator",
                "Claude Opus 4.6",
                "Claude Sonnet 4.6"
            ),
            groups.map { it.familyName }
        )

        val neonVariants = groups[0].variants.map { it.variantLabel }
        assertEquals(listOf("XHigh", "High", "Medium", "Low"), neonVariants)

        val orchVariants = groups[4].variants.map { it.variantLabel }
        assertEquals(listOf("Neon", "Carbon"), orchVariants)
    }

    @Test
    fun extractInlineChoicePrompt_parsesExactTwoQuestionFallbackAndIgnoresPlainLists() {
        val screenshotText = """
            语音里说的“把所有的描述啥的都删掉”，具体是指删哪一部分？（会基于「口语精修版」另存新文件，原版保留不覆盖）
            - [1] (Recommended) 只删掉每页底部的演讲者备注 (Notes)，页面正文、图表和表格原样保留
            - [2] 保留演讲者备注，精简/删掉幻灯片页面里的文字描述（只留标题、图表、表格和关键词）
            - [3] 演讲者备注和页面里的大段文字描述都删掉/精简
            新版本 PPT 的文件名和保存位置确认：
            - [1] (Recommended) 直接命名为 12月22日.pptx，保存到 riscv-lab/docs/ 下
            - [2] 命名为 组会汇报_12月22日.pptx，保存到 riscv-lab/docs/ 下
            - [3] 命名为 12月22日.pptx，保存到当前仓库 riscv-bench/docs/ 下
        """.trimIndent()

        val parsed = extractInlineChoicePrompt("msg_42", screenshotText)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.fields.size)
        assertEquals(3, parsed.fields[0].options.size)
        assertTrue(parsed.fields[0].options[0].recommended)
        assertEquals(3, parsed.fields[1].options.size)
        assertTrue(parsed.fields[1].title.contains("文件名"))

        val normalList = """
            我完成了以下三步修改：
            1. 修复了模型排序
            2. 增加了缓存
            3. 完成了编译测试
        """.trimIndent()
        assertNull(extractInlineChoicePrompt("msg_43", normalList))
    }
}
