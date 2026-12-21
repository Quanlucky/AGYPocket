package com.agypocket.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class AsciiDiagramGridTest {

    @Test
    fun boxBordersAndChineseLabelsAlignOnExactTerminalGrid() {
        val topOuter = "┌──────────▼─────────── 主板 soc_top.sv ───────────────────────┐"
        val emptyRow = "│                                                              │"
        val innerTop = "│  ┌──────────────────────┐  AXI4-Lite 导线   ┌──────────────┐ │"
        val innerMid = "│  │  插槽 core_axi_top   │ ═══════════════► │ axi_ram_mmio │  │"
        val innerBot = "│  └──────────────────────┘                  └──────────────┘  │"
        val botOuter = "└──────────────────────────────────────────────────────────────┘"

        assertEquals(64, lineTerminalCols(topOuter))
        assertEquals(64, lineTerminalCols(emptyRow))
        assertEquals(64, lineTerminalCols(innerTop))
        assertEquals(64, lineTerminalCols(innerMid))
        assertEquals(64, lineTerminalCols(innerBot))
        assertEquals(64, lineTerminalCols(botOuter))

        // Verify left inner box right border `┐` / `│` / `┘` lands on the exact same column (col 26)
        assertEquals(27, lineTerminalCols("│  ┌──────────────────────┐"))
        assertEquals(27, lineTerminalCols("│  │  插槽 core_axi_top   │"))
        assertEquals(27, lineTerminalCols("│  │ (Pico / Ibex / Vex)  │"))
        assertEquals(27, lineTerminalCols("│  └──────────────────────┘"))
    }
}
