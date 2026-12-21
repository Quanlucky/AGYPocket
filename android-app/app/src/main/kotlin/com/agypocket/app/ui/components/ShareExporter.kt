package com.agypocket.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports any AI reply as either:
 * 1) A clean .md Markdown file, or
 * 2) A crisp 1080px-wide Liquid Glass styled PNG card ready for WeChat/QQ/Notes sharing.
 */
object ShareExporter {

    private fun shareDir(context: Context): File {
        return File(context.cacheDir, "share_exports").apply { mkdirs() }
    }

    fun shareAsMarkdown(context: Context, title: String, content: String): Boolean {
        return runCatching {
            val safeName = title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(32).ifBlank { "antigravity_note" }
            val outFile = File(shareDir(context), "${safeName}_${System.currentTimeMillis() % 10000}.md")
            val full = "# $title\n\n$content\n"
            outFile.writeText(full, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/markdown"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "分享 Markdown 文档"))
            true
        }.getOrDefault(false)
    }

    fun shareAsLiquidCardImage(
        context: Context,
        title: String,
        subtitle: String,
        content: String
    ): Boolean {
        return runCatching {
            val width = 1080
            val outerPad = 52f
            val cardPadH = 54f
            val cardPadV = 56f
            val textWidth = (width - (outerPad + cardPadH) * 2).toInt()

            // Clean up raw markdown tokens slightly for crisp card readability
            val normalizedBody = content
                .replace(Regex("```[a-zA-Z0-9_-]*\\n"), "\n")
                .replace("```", "")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            val cleanBody = if (normalizedBody.length > 4800) {
                normalizedBody.take(4800) + "\n\n…（回复较长，长图已截断；完整内容请使用「导出 .md 文档」）"
            } else {
                normalizedBody
            }

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 42f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 28f
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 33f
            }
            val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 24f
            }

            val titleLayout = StaticLayout.Builder.obtain(title.ifBlank { "Antigravity 回复" }, 0, title.ifBlank { "Antigravity 回复" }.length, titlePaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1.15f)
                .build()

            val bodyLayout = StaticLayout.Builder.obtain(cleanBody, 0, cleanBody.length, bodyPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(10f, 1.28f)
                .build()

            val headerHeight = titleLayout.height + 54f
            val footerHeight = 72f
            val cardHeight = cardPadV * 2 + headerHeight + 28f + bodyLayout.height + footerHeight
            val totalHeight = (outerPad * 2 + cardHeight).toInt().coerceIn(520, 7200)

            val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            // Soft Liquid Glass fluid gradient backdrop
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), totalHeight.toFloat(),
                    intArrayOf(
                        Color.parseColor("#E3F0FF"),
                        Color.parseColor("#EEF4FF"),
                        Color.parseColor("#E6FAF5")
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), totalHeight.toFloat(), bgPaint)

            // Frosted Glass Card Surface
            val cardRect = RectF(outerPad, outerPad, width - outerPad, totalHeight - outerPad)
            val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(242, 255, 255, 255)
            }
            canvas.drawRoundRect(cardRect, 48f, 48f, cardFill)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = Color.parseColor("#CBD5E1")
            }
            canvas.drawRoundRect(cardRect, 48f, 48f, borderPaint)

            val contentX = outerPad + cardPadH
            var cursorY = outerPad + cardPadV

            // Brand tag
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2563EB")
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("ANTIGRAVITY  ·  AGY POCKET", contentX, cursorY + 22f, badgePaint)
            cursorY += 46f

            // Title
            canvas.save()
            canvas.translate(contentX, cursorY)
            titleLayout.draw(canvas)
            canvas.restore()
            cursorY += titleLayout.height + 10f

            // Subtitle
            if (subtitle.isNotBlank()) {
                canvas.drawText(subtitle, contentX, cursorY + 26f, subPaint)
                cursorY += 42f
            }

            // Divider
            val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E2E8F0")
                strokeWidth = 2f
            }
            canvas.drawLine(contentX, cursorY + 6f, width - contentX, cursorY + 6f, divPaint)
            cursorY += 32f

            // Body text
            canvas.save()
            canvas.translate(contentX, cursorY)
            bodyLayout.draw(canvas)
            canvas.restore()
            cursorY += bodyLayout.height + 40f

            // Footer timestamp
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            canvas.drawText("导出自 AGY Pocket · $stamp", contentX, (totalHeight - outerPad - 32f).coerceAtLeast(cursorY), footerPaint)

            val outFile = File(shareDir(context), "agy_card_${System.currentTimeMillis()}.png")
            outFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
            bitmap.recycle()

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "分享精美卡片长图"))
            true
        }.getOrDefault(false)
    }
}
