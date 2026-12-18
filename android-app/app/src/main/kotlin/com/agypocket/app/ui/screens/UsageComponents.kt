package com.agypocket.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agypocket.app.model.QuotaBucket
import com.agypocket.app.model.QuotaGroup
import com.agypocket.app.model.UsageInfo
import com.agypocket.app.ui.theme.AppIcons
import com.agypocket.app.ui.theme.ErrorRed
import com.agypocket.app.ui.theme.LiquidGlassSurface
import com.agypocket.app.ui.theme.PrimaryBlue
import com.agypocket.app.ui.theme.PrimaryBlueSoft
import com.agypocket.app.ui.theme.SuccessGreen
import com.agypocket.app.ui.theme.SurfaceMuted
import com.agypocket.app.ui.theme.TextPrimary
import com.agypocket.app.ui.theme.TextSecondary
import com.agypocket.app.ui.theme.TextTertiary
import com.agypocket.app.ui.theme.WarningAmber
import java.time.Duration
import java.time.Instant

fun formatUsageShortSummary(usage: UsageInfo): String {
    if (!usage.ok || usage.groups.isEmpty()) return ""
    val gemini = usage.groups.firstOrNull { it.name.contains("Gemini", ignoreCase = true) } ?: usage.groups.first()
    val fiveH = gemini.buckets.firstOrNull { it.window.equals("5h", ignoreCase = true) }
    val weekly = gemini.buckets.firstOrNull { it.window.equals("weekly", ignoreCase = true) }
    return buildString {
        if (fiveH != null) append("5h ${(fiveH.remainingFraction * 100).toInt()}%")
        if (weekly != null) {
            if (isNotEmpty()) append(" · ")
            append("周 ${(weekly.remainingFraction * 100).toInt()}%")
        }
    }
}

fun formatResetCountdown(resetTimeIso: String): String {
    if (resetTimeIso.isBlank()) return ""
    return try {
        val target = Instant.parse(resetTimeIso)
        val now = Instant.now()
        val mins = Duration.between(now, target).toMinutes()
        if (mins <= 0) return "即将刷新"
        val days = mins / (60 * 24)
        val hours = (mins % (60 * 24)) / 60
        val remMins = mins % 60
        when {
            days > 0 -> "${days}天${hours}小时后刷新"
            hours > 0 -> "${hours}小时${remMins}分后刷新"
            else -> "${remMins}分钟后刷新"
        }
    } catch (_: Exception) {
        ""
    }
}

private fun localizeGroupName(name: String): String = when {
    name.contains("Gemini", ignoreCase = true) -> "Gemini 系列模型"
    name.contains("Claude", ignoreCase = true) -> "Claude / 第三方模型"
    else -> name
}

private fun localizeBucketName(bucket: QuotaBucket): String = when (bucket.window.lowercase()) {
    "5h" -> "5 小时滚动剩余额度"
    "weekly" -> "每周剩余额度"
    else -> bucket.name
}

@Composable
fun UsageQuotaPanel(
    usage: UsageInfo,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Plan 额度与用量", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                if (usage.account.isNotBlank()) {
                    Text(usage.account, fontSize = 12.sp, color = TextSecondary)
                }
            }
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PrimaryBlue)
            } else {
                IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                    Icon(AppIcons.Refresh, contentDescription = "手动刷新额度", tint = PrimaryBlue, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (!usage.ok) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(18.dp),
                alphaMultiplier = 0.92f,
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = usage.error ?: if (isLoading) "正在查询当前账号额度..." else "点右上角刷新查询当前账号额度",
                    fontSize = 12.sp,
                    color = if (usage.error != null) WarningAmber else TextSecondary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            usage.groups.forEach { group ->
                QuotaGroupCard(group)
            }
        }
    }
}

@Composable
private fun QuotaGroupCard(group: QuotaGroup) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(20.dp),
        alphaMultiplier = 0.96f,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(localizeGroupName(group.name), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                if (group.description.isNotBlank()) {
                    val modelsOnly = group.description.removePrefix("Models within this group:").trim()
                    Text(modelsOnly, fontSize = 11.sp, color = TextTertiary, lineHeight = 15.sp)
                }
            }

            val orderedBuckets = group.buckets.sortedBy { if (it.window == "5h") 0 else 1 }
            orderedBuckets.forEach { bucket ->
                val pct = (bucket.remainingFraction * 100).toInt().coerceIn(0, 100)
                val barColor = when {
                    pct <= 15 -> ErrorRed
                    pct <= 35 -> WarningAmber
                    else -> SuccessGreen
                }
                val resetStr = formatResetCountdown(bucket.resetTime)

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(localizeBucketName(bucket), fontSize = 12.sp, color = TextSecondary)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (resetStr.isNotBlank()) {
                                Text(resetStr, fontSize = 11.sp, color = TextTertiary)
                                Spacer(Modifier.width(8.dp))
                            }
                            Surface(
                                color = if (pct <= 15) ErrorRed.copy(alpha = 0.12f) else PrimaryBlueSoft,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "$pct%",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = barColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { bucket.remainingFraction.toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = barColor,
                        trackColor = SurfaceMuted.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}
