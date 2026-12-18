package com.agypocket.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agypocket.app.model.VcdSignal
import com.agypocket.app.model.VcdWaveformData
import com.agypocket.app.ui.theme.AppHaptics
import com.agypocket.app.ui.theme.SolidBlueButton
import kotlin.math.abs
import kotlin.math.max

private val WAVE_BG = Color(0xFF0B1120)
private val WAVE_PANEL = Color(0xFF111827)
private val WAVE_BORDER = Color(0xFF1E293B)
private val WAVE_GRID = Color(0xFF1E293B)
private val WAVE_HIGH = Color(0xFF34D399)
private val WAVE_BUS = Color(0xFF38BDF8)
private val WAVE_UNKNOWN = Color(0xFFF87171)
private val WAVE_Z = Color(0xFFFBBF24)
private val WAVE_CURSOR_A = Color(0xFF60A5FA)
private val WAVE_CURSOR_B = Color(0xFFF59E0B)

private fun formatBusValue(raw: String, width: Int, radix: Int): String {
    if (width <= 1 || raw.isBlank() || raw == "-") return raw
    val low = raw.lowercase()
    if (low.contains('x') || low.contains('z')) return raw
    // Server returns values like "0x1a" or binary string
    val bigVal = runCatching {
        when {
            low.startsWith("0x") -> java.math.BigInteger(low.removePrefix("0x"), 16)
            low.all { it == '0' || it == '1' } -> java.math.BigInteger(low, 2)
            else -> null
        }
    }.getOrNull() ?: return raw
    return when (radix) {
        1 -> bigVal.toString(10) // Dec
        2 -> "b" + bigVal.toString(2).padStart(minOf(width, 16), '0') // Bin
        else -> "0x" + bigVal.toString(16).uppercase() // Hex
    }
}

private fun sampleSignalAt(sig: VcdSignal, time: Long): String {
    val ch = sig.changes
    if (ch.isEmpty()) return "-"
    // Binary search for last change <= time
    var lo = 0
    var hi = ch.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (ch[mid].time <= time) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return if (ans >= 0) ch[ans].value else ch.first().value
}

/**
 * Native 120Hz GPU-accelerated VCD Digital Waveform Viewer for RISC-V / Verilog simulation!
 * Supports pinch-to-zoom, horizontal pan, tap-to-place cursor, live signal bus values,
 * hexagonal bus envelopes, and 1-tap "Send Waveform Snapshot to AI" debugging.
 */
@Composable
fun VcdWaveformViewerDialog(
    data: VcdWaveformData,
    onDismiss: () -> Unit,
    onAskAiWithSnapshot: (String) -> Unit
) {
    val view = LocalView.current
    val totalSpan = remember(data.minTime, data.maxTime) {
        max(1L, data.maxTime - data.minTime).toFloat()
    }
    var viewStart by remember(data.path) { mutableFloatStateOf(data.minTime.toFloat()) }
    var viewSpan by remember(data.path) { mutableFloatStateOf(totalSpan) }
    var cursorATime by remember(data.path) { mutableLongStateOf((data.minTime + data.maxTime) / 2L) }
    var cursorBTime by remember(data.path) { mutableStateOf<Long?>(null) }
    var activeCursorMode by remember(data.path) { mutableIntStateOf(0) } // 0 = Cursor A (Blue), 1 = Cursor B (Amber)
    var radixMode by remember(data.path) { mutableIntStateOf(0) } // 0 = Hex, 1 = Dec, 2 = Bin
    var signalQuery by remember(data.path) { mutableStateOf("") }

    val filteredSignals = remember(data.signals, signalQuery) {
        val q = signalQuery.trim()
        if (q.isBlank()) data.signals else data.signals.filter {
            it.name.contains(q, ignoreCase = true) || it.scope.contains(q, ignoreCase = true)
        }
    }

    val rowHeightDp = 44.dp
    val rulerHeightDp = 26.dp
    val totalCanvasHeight = remember(filteredSignals.size) {
        rulerHeightDp + rowHeightDp * max(1, filteredSignals.size) + 12.dp
    }

    val labelPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#E2E8F0")
            textSize = 24f
            typeface = android.graphics.Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    val rulerPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = 22f
            typeface = android.graphics.Typeface.MONOSPACE
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WAVE_BG)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Engineering Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WAVE_PANEL)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = data.path.substringAfterLast('/'),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val deltaLabel = cursorBTime?.let { tb ->
                        " · B:#$tb · Δt=${abs(tb - cursorATime)}"
                    } ?: ""
                    Text(
                        text = "${data.timescale} · ${filteredSignals.size}/${data.signals.size} 路 · A:#${cursorATime}$deltaLabel",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "关闭波形", tint = Color.White)
                }
            }

            // Signal Filter + Dual-Cursor Mode + Radix Switcher Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WAVE_PANEL)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (signalQuery.isEmpty()) {
                                Text("过滤信号 (如 pc / valid)...", fontSize = 11.5.sp, color = Color(0xFF64748B))
                            }
                            BasicTextField(
                                value = signalQuery,
                                onValueChange = { signalQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 11.5.sp, color = Color.White, fontFamily = FontFamily.Monospace),
                                cursorBrush = SolidColor(WAVE_CURSOR_A),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (signalQuery.isNotEmpty()) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "清除",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(14.dp).clickable { signalQuery = "" }
                            )
                        }
                    }
                }
                WaveModePill(
                    text = "A",
                    active = activeCursorMode == 0,
                    activeColor = WAVE_CURSOR_A
                ) {
                    AppHaptics.tick(view)
                    activeCursorMode = 0
                }
                WaveModePill(
                    text = if (cursorBTime != null) "B" else "+B",
                    active = activeCursorMode == 1,
                    activeColor = WAVE_CURSOR_B
                ) {
                    AppHaptics.tick(view)
                    if (activeCursorMode == 1 && cursorBTime != null) {
                        cursorBTime = null
                        activeCursorMode = 0
                    } else {
                        activeCursorMode = 1
                        if (cursorBTime == null) cursorBTime = cursorATime
                    }
                }
                WaveModePill(
                    text = when (radixMode) { 1 -> "Dec"; 2 -> "Bin"; else -> "Hex" },
                    active = true,
                    activeColor = WAVE_BUS
                ) {
                    AppHaptics.tick(view)
                    radixMode = (radixMode + 1) % 3
                }
            }
            HorizontalDivider(color = WAVE_BORDER)

            // Main Split Gutter + 120Hz Interactive Waveform Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(modifier = Modifier.fillMaxWidth().height(totalCanvasHeight)) {
                    // Left Signal Names + Live Cursor Values Gutter
                    Column(
                        modifier = Modifier
                            .width(126.dp)
                            .fillMaxHeight()
                            .background(WAVE_PANEL)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rulerHeightDp)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text("信号 / 当前值", fontSize = 10.sp, color = Color(0xFF64748B), fontWeight = FontWeight.Medium)
                        }
                        filteredSignals.forEach { sig ->
                            val rawVal = remember(sig.id, cursorATime) { sampleSignalAt(sig, cursorATime) }
                            val curVal = remember(rawVal, sig.width, radixMode) { formatBusValue(rawVal, sig.width, radixMode) }
                            val valColor = when {
                                rawVal.contains("x", ignoreCase = true) -> WAVE_UNKNOWN
                                rawVal.contains("z", ignoreCase = true) -> WAVE_Z
                                sig.width == 1 && rawVal == "1" -> WAVE_HIGH
                                sig.width > 1 -> WAVE_BUS
                                else -> Color(0xFF94A3B8)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeightDp)
                                    .padding(horizontal = 8.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = if (sig.width > 1) "${sig.name}[${sig.width - 1}:0]" else sig.name,
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = curVal,
                                    color = valColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            HorizontalDivider(color = WAVE_BORDER.copy(alpha = 0.6f))
                        }
                    }

                    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(WAVE_BORDER))

                    // Right GPU 120Hz Pinch/Pan/Cursor Canvas
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pointerInput(data.path, totalSpan) {
                                detectTransformGestures { centroid, pan, zoom, _ ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val oldSpan = viewSpan
                                    val newSpan = (oldSpan / zoom.coerceIn(0.5f, 2.5f))
                                        .coerceIn(max(4f, totalSpan / 500f), totalSpan)
                                    val anchorRatio = (centroid.x / w).coerceIn(0f, 1f)
                                    val anchorTime = viewStart + anchorRatio * oldSpan
                                    val panDeltaTime = -(pan.x / w) * newSpan
                                    val minStart = data.minTime.toFloat()
                                    val maxStart = (data.maxTime.toFloat() - newSpan).coerceAtLeast(minStart)
                                    viewSpan = newSpan
                                    viewStart = (anchorTime - anchorRatio * newSpan + panDeltaTime).coerceIn(minStart, maxStart)
                                }
                            }
                            .pointerInput(data.path, activeCursorMode) {
                                detectTapGestures { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val t = (viewStart + (offset.x / w) * viewSpan).toLong()
                                        .coerceIn(data.minTime, data.maxTime)
                                    if (activeCursorMode == 1) {
                                        cursorBTime = t
                                    } else {
                                        cursorATime = t
                                    }
                                    AppHaptics.tick(view)
                                }
                            }
                    ) {
                        val w = size.width
                        val rulerPx = rulerHeightDp.toPx()
                        val rowPx = rowHeightDp.toPx()
                        val vStart = viewStart
                        val vEnd = viewStart + viewSpan

                        fun timeToX(t: Long): Float = ((t.toFloat() - vStart) / viewSpan) * w

                        // Ruler background + vertical gridlines
                        drawRect(color = WAVE_PANEL, topLeft = Offset.Zero, size = Size(w, rulerPx))
                        val ticks = 5
                        for (i in 0..ticks) {
                            val ratio = i.toFloat() / ticks
                            val gx = ratio * w
                            val gt = (vStart + ratio * viewSpan).toLong()
                            drawLine(
                                color = WAVE_GRID,
                                start = Offset(gx, rulerPx),
                                end = Offset(gx, size.height),
                                strokeWidth = 1f
                            )
                            if (i < ticks) {
                                drawContext.canvas.nativeCanvas.drawText("#$gt", gx + 6f, rulerPx - 8f, rulerPaint)
                            }
                        }

                        // Draw every signal wave row
                        filteredSignals.forEachIndexed { idx, sig ->
                            val rowTop = rulerPx + idx * rowPx
                            val yHigh = rowTop + rowPx * 0.22f
                            val yMid = rowTop + rowPx * 0.50f
                            val yLow = rowTop + rowPx * 0.78f

                            drawLine(
                                color = WAVE_BORDER.copy(alpha = 0.5f),
                                start = Offset(0f, rowTop + rowPx),
                                end = Offset(w, rowTop + rowPx),
                                strokeWidth = 1f
                            )

                            val ch = sig.changes
                            if (ch.isEmpty()) return@forEachIndexed

                            if (sig.width == 1) {
                                // 1-bit crisp digital square wave
                                val wavePath = Path()
                                var started = false
                                var prevY = yLow

                                for (k in ch.indices) {
                                    val cur = ch[k]
                                    val nextTime = if (k + 1 < ch.size) ch[k + 1].time else data.maxTime
                                    if (nextTime < vStart.toLong()) continue
                                    if (cur.time > vEnd.toLong()) break

                                    val x1 = timeToX(cur.time).coerceIn(0f, w)
                                    val x2 = timeToX(nextTime).coerceIn(0f, w)
                                    val isUnknown = cur.value == "x"
                                    val isZ = cur.value == "z"
                                    val y = when (cur.value) {
                                        "1" -> yHigh
                                        "0" -> yLow
                                        else -> yMid
                                    }

                                    if (cur.value == "1" && x2 > x1) {
                                        drawRect(
                                            color = WAVE_HIGH.copy(alpha = 0.10f),
                                            topLeft = Offset(x1, yHigh),
                                            size = Size(x2 - x1, yLow - yHigh)
                                        )
                                    } else if ((isUnknown || isZ) && x2 > x1) {
                                        drawRect(
                                            color = (if (isUnknown) WAVE_UNKNOWN else WAVE_Z).copy(alpha = 0.16f),
                                            topLeft = Offset(x1, yHigh),
                                            size = Size(x2 - x1, yLow - yHigh)
                                        )
                                    }

                                    if (!started) {
                                        wavePath.moveTo(x1, y)
                                        started = true
                                    } else if (prevY != y) {
                                        wavePath.lineTo(x1, prevY)
                                        wavePath.lineTo(x1, y)
                                    }
                                    wavePath.lineTo(x2, y)
                                    prevY = y
                                }
                                if (started) {
                                    drawPath(wavePath, color = WAVE_HIGH, style = Stroke(width = 2.6f))
                                }
                            } else {
                                // Multi-bit bus hexagonal envelope with hex labels
                                for (k in ch.indices) {
                                    val cur = ch[k]
                                    val nextTime = if (k + 1 < ch.size) ch[k + 1].time else data.maxTime
                                    if (nextTime < vStart.toLong()) continue
                                    if (cur.time > vEnd.toLong()) break

                                    val x1 = timeToX(cur.time).coerceIn(0f, w)
                                    val x2 = timeToX(nextTime).coerceIn(0f, w)
                                    val segW = x2 - x1
                                    if (segW < 1f) continue

                                    val slope = minOf(6f, segW * 0.25f)
                                    val busColor = when {
                                        cur.value.contains("x") -> WAVE_UNKNOWN
                                        cur.value.contains("z") -> WAVE_Z
                                        else -> WAVE_BUS
                                    }
                                    val hexPath = Path().apply {
                                        moveTo(x1, yMid)
                                        lineTo(x1 + slope, yHigh)
                                        lineTo(x2 - slope, yHigh)
                                        lineTo(x2, yMid)
                                        lineTo(x2 - slope, yLow)
                                        lineTo(x1 + slope, yLow)
                                        close()
                                    }
                                    drawPath(hexPath, color = busColor.copy(alpha = 0.12f))
                                    drawPath(hexPath, color = busColor, style = Stroke(width = 2.0f))

                                    if (segW > 56f) {
                                        val txt = formatBusValue(cur.value, sig.width, radixMode).take(12)
                                        val tw = labelPaint.measureText(txt)
                                        if (tw + 14f < segW) {
                                            drawContext.canvas.nativeCanvas.drawText(
                                                txt,
                                                (x1 + x2) / 2f,
                                                yMid + 8f,
                                                labelPaint
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Dual-Cursor Delta Band & Glowing Hairlines (A = Blue, B = Amber)
                        val cxA = timeToX(cursorATime)
                        val cxB = cursorBTime?.let { timeToX(it) }
                        if (cxB != null) {
                            val leftX = minOf(cxA, cxB).coerceIn(0f, w)
                            val rightX = maxOf(cxA, cxB).coerceIn(0f, w)
                            if (rightX > leftX) {
                                drawRect(
                                    color = WAVE_CURSOR_B.copy(alpha = 0.08f),
                                    topLeft = Offset(leftX, rulerPx),
                                    size = Size(rightX - leftX, size.height - rulerPx)
                                )
                            }
                        }
                        if (cxA in 0f..w) {
                            drawLine(
                                color = WAVE_CURSOR_A,
                                start = Offset(cxA, 0f),
                                end = Offset(cxA, size.height),
                                strokeWidth = 2.8f
                            )
                        }
                        if (cxB != null && cxB in 0f..w) {
                            drawLine(
                                color = WAVE_CURSOR_B,
                                start = Offset(cxB, 0f),
                                end = Offset(cxB, size.height),
                                strokeWidth = 2.8f
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = WAVE_BORDER)

            // Bottom Zoom + Ask AI Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WAVE_PANEL)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WaveControlPill("缩小") {
                    AppHaptics.tick(view)
                    val next = (viewSpan * 1.6f).coerceAtMost(totalSpan)
                    val center = viewStart + viewSpan / 2f
                    val minS = data.minTime.toFloat()
                    viewSpan = next
                    viewStart = (center - next / 2f).coerceIn(minS, (data.maxTime.toFloat() - next).coerceAtLeast(minS))
                }
                WaveControlPill("全览") {
                    AppHaptics.tick(view)
                    viewStart = data.minTime.toFloat()
                    viewSpan = totalSpan
                }
                WaveControlPill("放大") {
                    AppHaptics.tick(view)
                    val next = (viewSpan * 0.6f).coerceAtLeast(max(4f, totalSpan / 500f))
                    val center = cursorATime.toFloat()
                    val minS = data.minTime.toFloat()
                    viewSpan = next
                    viewStart = (center - next / 2f).coerceIn(minS, (data.maxTime.toFloat() - next).coerceAtLeast(minS))
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        AppHaptics.confirm(view)
                        val snapLines = filteredSignals.take(18).joinToString("\n") { s ->
                            val vA = formatBusValue(sampleSignalAt(s, cursorATime), s.width, radixMode)
                            val vB = cursorBTime?.let { formatBusValue(sampleSignalAt(s, it), s.width, radixMode) }
                            val wTag = if (s.width > 1) "[${s.width - 1}:0]" else ""
                            if (vB != null) "- `${s.name}$wTag`: A=`$vA` -> B=`$vB`" else "- `${s.name}$wTag` = `$vA`"
                        }
                        val timeRangeText = cursorBTime?.let { tb ->
                            "游标 A=`#$cursorATime` 与 游标 B=`#$tb`（Δt = `${abs(tb - cursorATime)}` ${data.timescale}）"
                        } ?: "`#$cursorATime` (${data.timescale})"
                        val prompt = "我在手机 VCD 波形器查看 `${data.path}` 的 $timeRangeText，信号采样如下：\n$snapLines\n\n请帮我分析此时刻的时序状态是否有异常（如 X 态、握手卡死、延迟或对齐问题）并结合 RTL 代码定位原因。"
                        onAskAiWithSnapshot(prompt)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SolidBlueButton),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text("发给 AI 查时序", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun WaveModePill(text: String, active: Boolean, activeColor: Color, onClick: () -> Unit) {
    Surface(
        color = if (active) activeColor.copy(alpha = 0.22f) else Color(0xFF1E293B),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (active) activeColor else Color(0xFF334155)),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable { onClick() }
    ) {
        Text(
            text = text,
            color = if (active) activeColor else Color(0xFF94A3B8),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun WaveControlPill(text: String, onClick: () -> Unit) {
    Surface(
        color = Color(0xFF1E293B),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color(0xFF334155)),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable { onClick() }
    ) {
        Text(
            text = text,
            color = Color(0xFFE2E8F0),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}
