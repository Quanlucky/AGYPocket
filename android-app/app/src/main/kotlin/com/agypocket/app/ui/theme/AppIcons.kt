package com.agypocket.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.agypocket.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crisp minimal monochrome line icons (Lucide / Apple SF Symbols aesthetic).
 * Consistent 24x24 viewport, 1.75f stroke width, rounded caps & joins.
 */
object AppIcons {
    private val stroke = SolidColor(Color.Black)

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()

    private fun ImageVector.Builder.strokePath(d: String, width: Float = 1.75f) {
        path(
            fill = null,
            stroke = stroke,
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero
        ) {
            // Helper unused directly; individual vectors use native path builder below
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 7f)
                curveTo(3f, 5.895f, 3.895f, 5f, 5f, 5f)
                horizontalLineTo(9.2f)
                curveTo(9.75f, 5f, 10.26f, 5.27f, 10.57f, 5.72f)
                lineTo(11.43f, 7f)
                horizontalLineTo(19f)
                curveTo(20.105f, 7f, 21f, 7.895f, 21f, 9f)
                verticalLineTo(17f)
                curveTo(21f, 18.105f, 20.105f, 19f, 19f, 19f)
                horizontalLineTo(5f)
                curveTo(3.895f, 19f, 3f, 18.105f, 3f, 17f)
                close()
            }
        }
    }

    val FolderOpen: ImageVector by lazy {
        icon("FolderOpen") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 17f)
                verticalLineTo(7f)
                curveTo(3f, 5.895f, 3.895f, 5f, 5f, 5f)
                horizontalLineTo(9f)
                lineTo(11f, 7.5f)
                horizontalLineTo(18f)
                curveTo(19.105f, 7.5f, 20f, 8.395f, 20f, 9.5f)
                verticalLineTo(11f)
            }
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.2f, 17.6f)
                lineTo(5.2f, 11.8f)
                curveTo(5.45f, 11.1f, 6.1f, 10.6f, 6.85f, 10.6f)
                horizontalLineTo(20.1f)
                curveTo(21.1f, 10.6f, 21.8f, 11.55f, 21.5f, 12.5f)
                lineTo(19.7f, 17.8f)
                curveTo(19.45f, 18.52f, 18.78f, 19f, 18f, 19f)
                horizontalLineTo(4.7f)
                curveTo(3.6f, 19f, 2.85f, 18.55f, 3.2f, 17.6f)
                close()
            }
        }
    }

    val FileDoc: ImageVector by lazy {
        icon("FileDoc") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 3f)
                horizontalLineTo(7f)
                curveTo(5.895f, 3f, 5f, 3.895f, 5f, 5f)
                verticalLineTo(19f)
                curveTo(5f, 20.105f, 5.895f, 21f, 7f, 21f)
                horizontalLineTo(17f)
                curveTo(18.105f, 21f, 19f, 20.105f, 19f, 19f)
                verticalLineTo(8f)
                close()
                moveTo(14f, 3f)
                verticalLineTo(8f)
                horizontalLineTo(19f)
                moveTo(9f, 13f)
                horizontalLineTo(15f)
                moveTo(9f, 16.5f)
                horizontalLineTo(13f)
            }
        }
    }

    val ServerNode: ImageVector by lazy {
        icon("ServerNode") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                // Top rack
                moveTo(4f, 6f)
                curveTo(4f, 4.895f, 4.895f, 4f, 6f, 4f)
                horizontalLineTo(18f)
                curveTo(19.105f, 4f, 20f, 4.895f, 20f, 6f)
                verticalLineTo(8.5f)
                curveTo(20f, 9.605f, 19.105f, 10.5f, 18f, 10.5f)
                horizontalLineTo(6f)
                curveTo(4.895f, 10.5f, 4f, 9.605f, 4f, 8.5f)
                close()
                // Bottom rack
                moveTo(4f, 15.5f)
                curveTo(4f, 14.395f, 4.895f, 13.5f, 6f, 13.5f)
                horizontalLineTo(18f)
                curveTo(19.105f, 13.5f, 20f, 14.395f, 20f, 15.5f)
                verticalLineTo(18f)
                curveTo(20f, 19.105f, 19.105f, 20f, 18f, 20f)
                horizontalLineTo(6f)
                curveTo(4.895f, 20f, 4f, 19.105f, 4f, 18f)
                close()
                // Status dots
                moveTo(7.5f, 7.25f)
                horizontalLineTo(7.55f)
                moveTo(7.5f, 16.75f)
                horizontalLineTo(7.55f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        icon("Sliders") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(10f)
                moveTo(14f, 7f)
                horizontalLineTo(20f)
                moveTo(12f, 5f)
                curveTo(13.105f, 5f, 14f, 5.895f, 14f, 7f)
                curveTo(14f, 8.105f, 13.105f, 9f, 12f, 9f)
                curveTo(10.895f, 9f, 10f, 8.105f, 10f, 7f)
                curveTo(10f, 5.895f, 10.895f, 5f, 12f, 5f)
                close()

                moveTo(4f, 17f)
                horizontalLineTo(14f)
                moveTo(18f, 17f)
                horizontalLineTo(20f)
                moveTo(16f, 15f)
                curveTo(17.105f, 15f, 18f, 15.895f, 18f, 17f)
                curveTo(18f, 18.105f, 17.105f, 19f, 16f, 19f)
                curveTo(14.895f, 19f, 14f, 18.105f, 14f, 17f)
                curveTo(14f, 15.895f, 14.895f, 15f, 16f, 15f)
                close()
            }
        }
    }

    val GitBranch: ImageVector by lazy {
        icon("GitBranch") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                // Trunk line
                moveTo(7f, 8.5f)
                verticalLineTo(15.5f)
                // Top-left node
                moveTo(7f, 4f)
                curveTo(8.38f, 4f, 9.5f, 5.12f, 9.5f, 6.5f)
                curveTo(9.5f, 7.88f, 8.38f, 9f, 7f, 9f)
                curveTo(5.62f, 9f, 4.5f, 7.88f, 4.5f, 6.5f)
                curveTo(4.5f, 5.12f, 5.62f, 4f, 7f, 4f)
                close()
                // Bottom-left node
                moveTo(7f, 15f)
                curveTo(8.38f, 15f, 9.5f, 16.12f, 9.5f, 17.5f)
                curveTo(9.5f, 18.88f, 8.38f, 20f, 7f, 20f)
                curveTo(5.62f, 20f, 4.5f, 18.88f, 4.5f, 17.5f)
                curveTo(4.5f, 16.12f, 5.62f, 15f, 7f, 15f)
                close()
                // Top-right branch node
                moveTo(17f, 5f)
                curveTo(18.38f, 5f, 19.5f, 6.12f, 19.5f, 7.5f)
                curveTo(19.5f, 8.88f, 18.38f, 10f, 17f, 10f)
                curveTo(15.62f, 10f, 14.5f, 8.88f, 14.5f, 7.5f)
                curveTo(14.5f, 6.12f, 15.62f, 5f, 17f, 5f)
                close()
                // Smooth curve from bottom trunk into right branch
                moveTo(17f, 10f)
                curveTo(17f, 13.8f, 13.5f, 15.5f, 9.5f, 16.5f)
            }
        }
    }

    val GitMerge: ImageVector by lazy {
        icon("GitMerge") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 9f)
                verticalLineTo(19f)
                moveTo(7f, 4f)
                curveTo(8.38f, 4f, 9.5f, 5.12f, 9.5f, 6.5f)
                curveTo(9.5f, 7.88f, 8.38f, 9f, 7f, 9f)
                curveTo(5.62f, 9f, 4.5f, 7.88f, 4.5f, 6.5f)
                curveTo(4.5f, 5.12f, 5.62f, 4f, 7f, 4f)
                close()
                moveTo(17f, 15f)
                curveTo(18.38f, 15f, 19.5f, 16.12f, 19.5f, 17.5f)
                curveTo(19.5f, 18.88f, 18.38f, 20f, 17f, 20f)
                curveTo(15.62f, 20f, 14.5f, 18.88f, 14.5f, 17.5f)
                curveTo(14.5f, 16.12f, 15.62f, 15f, 17f, 15f)
                close()
                moveTo(7f, 9f)
                curveTo(7f, 13.2f, 10.5f, 17.5f, 14.5f, 17.5f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp") {
            path(
                stroke = stroke, strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f)
                verticalLineTo(5f)
                moveTo(6f, 11f)
                lineTo(12f, 5f)
                lineTo(18f, 11f)
            }
        }
    }

    val StopSquare: ImageVector by lazy {
        icon("StopSquare") {
            path(
                fill = stroke
            ) {
                moveTo(7.5f, 7.5f)
                curveTo(7.5f, 6.67f, 8.17f, 6f, 9f, 6f)
                horizontalLineTo(15f)
                curveTo(15.83f, 6f, 16.5f, 6.67f, 16.5f, 7.5f)
                verticalLineTo(15.5f)
                curveTo(16.5f, 16.33f, 15.83f, 17f, 15f, 17f)
                horizontalLineTo(9f)
                curveTo(8.17f, 17f, 7.5f, 16.33f, 7.5f, 15.5f)
                close()
            }
        }
    }

    val Menu: ImageVector by lazy {
        icon("Menu") {
            path(
                stroke = stroke, strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                moveTo(4f, 12f)
                horizontalLineTo(16f)
                moveTo(4f, 17f)
                horizontalLineTo(20f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            path(
                stroke = stroke, strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val ImagePicker: ImageVector by lazy {
        icon("ImagePicker") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 4f)
                horizontalLineTo(19f)
                curveTo(20.1f, 4f, 21f, 4.9f, 21f, 6f)
                verticalLineTo(18f)
                curveTo(21f, 19.1f, 20.1f, 20f, 19f, 20f)
                horizontalLineTo(5f)
                curveTo(3.9f, 20f, 3f, 19.1f, 3f, 18f)
                verticalLineTo(6f)
                curveTo(3f, 4.9f, 3.9f, 4f, 5f, 4f)
                close()
                moveTo(8.5f, 9.5f)
                curveTo(9.33f, 9.5f, 10f, 8.83f, 10f, 8f)
                curveTo(10f, 7.17f, 9.33f, 6.5f, 8.5f, 6.5f)
                curveTo(7.67f, 6.5f, 7f, 7.17f, 7f, 8f)
                curveTo(7f, 8.83f, 7.67f, 9.5f, 8.5f, 9.5f)
                close()
                moveTo(21f, 15.5f)
                lineTo(16f, 10.5f)
                lineTo(6.5f, 20f)
            }
        }
    }

    val Terminal: ImageVector by lazy {
        icon("Terminal") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6f)
                lineTo(10f, 12f)
                lineTo(4f, 18f)
                moveTo(12f, 18f)
                horizontalLineTo(20f)
            }
        }
    }

    val ShieldLock: ImageVector by lazy {
        icon("ShieldLock") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(19f, 6f)
                verticalLineTo(11.5f)
                curveTo(19f, 16.2f, 16f, 19.6f, 12f, 21f)
                curveTo(8f, 19.6f, 5f, 16.2f, 5f, 11.5f)
                verticalLineTo(6f)
                close()
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 12f)
                curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f)
                curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f)
                curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f)
                curveTo(14.8f, 4f, 17.25f, 5.43f, 18.68f, 7.6f)
                moveTo(19f, 4f)
                verticalLineTo(8f)
                horizontalLineTo(15f)
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            path(
                stroke = stroke, strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(6f, 13f)
                lineTo(12f, 19f)
                lineTo(18f, 13f)
            }
        }
    }

    val Camera: ImageVector by lazy {
        icon("Camera") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 8.5f)
                curveTo(4f, 7.4f, 4.9f, 6.5f, 6f, 6.5f)
                horizontalLineTo(8.2f)
                lineTo(9.6f, 4.5f)
                horizontalLineTo(14.4f)
                lineTo(15.8f, 6.5f)
                horizontalLineTo(18f)
                curveTo(19.1f, 6.5f, 20f, 7.4f, 20f, 8.5f)
                verticalLineTo(17.5f)
                curveTo(20f, 18.6f, 19.1f, 19.5f, 18f, 19.5f)
                horizontalLineTo(6f)
                curveTo(4.9f, 19.5f, 4f, 18.6f, 4f, 17.5f)
                close()
                moveTo(12f, 16f)
                curveTo(13.66f, 16f, 15f, 14.66f, 15f, 13f)
                curveTo(15f, 11.34f, 13.66f, 10f, 12f, 10f)
                curveTo(10.34f, 10f, 9f, 11.34f, 9f, 13f)
                curveTo(9f, 14.66f, 10.34f, 16f, 12f, 16f)
                close()
            }
        }
    }

    val Mic: ImageVector by lazy {
        icon("Mic") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                curveTo(13.66f, 3.5f, 15f, 4.84f, 15f, 6.5f)
                verticalLineTo(11.5f)
                curveTo(15f, 13.16f, 13.66f, 14.5f, 12f, 14.5f)
                curveTo(10.34f, 14.5f, 9f, 13.16f, 9f, 11.5f)
                verticalLineTo(6.5f)
                curveTo(9f, 4.84f, 10.34f, 3.5f, 12f, 3.5f)
                close()
                moveTo(6f, 11f)
                curveTo(6f, 14.31f, 8.69f, 17f, 12f, 17f)
                curveTo(15.31f, 17f, 18f, 14.31f, 18f, 11f)
                moveTo(12f, 17f)
                verticalLineTo(20.5f)
                moveTo(9f, 20.5f)
                horizontalLineTo(15f)
            }
        }
    }

    val ComposeNew: ImageVector by lazy {
        icon("ComposeNew") {
            path(
                stroke = stroke, strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4.5f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 4.5f, 4.5f, 5.4f, 4.5f, 6.5f)
                verticalLineTo(17.5f)
                curveTo(4.5f, 18.6f, 5.4f, 19.5f, 6.5f, 19.5f)
                horizontalLineTo(17.5f)
                curveTo(18.6f, 19.5f, 19.5f, 18.6f, 19.5f, 17.5f)
                verticalLineTo(12f)
                moveTo(18.3f, 5.7f)
                curveTo(18.9f, 6.3f, 18.9f, 7.2f, 18.3f, 7.8f)
                lineTo(11.6f, 14.5f)
                lineTo(8.5f, 15.5f)
                lineTo(9.5f, 12.4f)
                lineTo(16.2f, 5.7f)
                curveTo(16.8f, 5.1f, 17.7f, 5.1f, 18.3f, 5.7f)
                close()
            }
        }
    }

    /** Minimalist monochrome desktop monitor icon (Lucide / SF Symbols style) */
    val Monitor: ImageVector by lazy {
        icon("Monitor") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 4f)
                horizontalLineTo(19.5f)
                curveTo(20.6f, 4f, 21.5f, 4.9f, 21.5f, 6f)
                verticalLineTo(14.5f)
                curveTo(21.5f, 15.6f, 20.6f, 16.5f, 19.5f, 16.5f)
                horizontalLineTo(4.5f)
                curveTo(3.4f, 16.5f, 2.5f, 15.6f, 2.5f, 14.5f)
                verticalLineTo(6f)
                curveTo(2.5f, 4.9f, 3.4f, 4f, 4.5f, 4f)
                close()
                moveTo(12f, 16.5f)
                verticalLineTo(20f)
                moveTo(8f, 20f)
                horizontalLineTo(16f)
            }
        }
    }

    /** Minimalist monochrome smartphone icon (Lucide / SF Symbols style) */
    val Smartphone: ImageVector by lazy {
        icon("Smartphone") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 3f)
                horizontalLineTo(15.5f)
                curveTo(16.75f, 3f, 17.75f, 4f, 17.75f, 5.25f)
                verticalLineTo(18.75f)
                curveTo(17.75f, 20f, 16.75f, 21f, 15.5f, 21f)
                horizontalLineTo(8.5f)
                curveTo(7.25f, 21f, 6.25f, 20f, 6.25f, 18.75f)
                verticalLineTo(5.25f)
                curveTo(6.25f, 4f, 7.25f, 3f, 8.5f, 3f)
                close()
                moveTo(11.3f, 17.75f)
                horizontalLineTo(12.7f)
            }
        }
    }

    /** Classic crisp monochrome Settings Gear (Lucide / Material / Gemini style, centered at 12,12) */
    val SettingsGear: ImageVector by lazy {
        icon("SettingsGear") {
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12.22f, 3f)
                horizontalLineTo(11.78f)
                curveTo(10.82f, 3f, 10.02f, 3.71f, 9.89f, 4.66f)
                lineTo(9.72f, 5.92f)
                curveTo(9.12f, 6.15f, 8.56f, 6.47f, 8.07f, 6.87f)
                lineTo(6.9f, 6.38f)
                curveTo(6.02f, 6.01f, 5.0f, 6.36f, 4.52f, 7.19f)
                lineTo(4.3f, 7.57f)
                curveTo(3.82f, 8.4f, 4.04f, 9.46f, 4.8f, 10.03f)
                lineTo(5.8f, 10.8f)
                curveTo(5.74f, 11.12f, 5.7f, 11.45f, 5.7f, 11.78f)
                verticalLineTo(12.22f)
                curveTo(5.7f, 12.55f, 5.74f, 12.88f, 5.8f, 13.2f)
                lineTo(4.8f, 13.97f)
                curveTo(4.04f, 14.54f, 3.82f, 15.6f, 4.3f, 16.43f)
                lineTo(4.52f, 16.81f)
                curveTo(5.0f, 17.64f, 6.02f, 17.99f, 6.9f, 17.62f)
                lineTo(8.07f, 17.13f)
                curveTo(8.56f, 17.53f, 9.12f, 17.85f, 9.72f, 18.08f)
                lineTo(9.89f, 19.34f)
                curveTo(10.02f, 20.29f, 10.82f, 21f, 11.78f, 21f)
                horizontalLineTo(12.22f)
                curveTo(13.18f, 21f, 13.98f, 20.29f, 14.11f, 19.34f)
                lineTo(14.28f, 18.08f)
                curveTo(14.88f, 17.85f, 15.44f, 17.53f, 15.93f, 17.13f)
                lineTo(17.1f, 17.62f)
                curveTo(17.98f, 17.99f, 19.0f, 17.64f, 19.48f, 16.81f)
                lineTo(19.7f, 16.43f)
                curveTo(20.18f, 15.6f, 19.96f, 14.54f, 19.2f, 13.97f)
                lineTo(18.2f, 13.2f)
                curveTo(18.26f, 12.88f, 18.3f, 12.55f, 18.3f, 12.22f)
                verticalLineTo(11.78f)
                curveTo(18.3f, 11.45f, 18.26f, 11.12f, 18.2f, 10.8f)
                lineTo(19.2f, 10.03f)
                curveTo(19.96f, 9.46f, 20.18f, 8.4f, 19.7f, 7.57f)
                lineTo(19.48f, 7.19f)
                curveTo(19.0f, 6.36f, 17.98f, 6.01f, 17.1f, 6.38f)
                lineTo(15.93f, 6.87f)
                curveTo(15.44f, 6.47f, 14.88f, 6.15f, 14.28f, 5.92f)
                lineTo(14.11f, 4.66f)
                curveTo(13.98f, 3.71f, 13.18f, 3f, 12.22f, 3f)
                close()
            }
            path(
                stroke = stroke, strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 9f)
                curveTo(13.66f, 9f, 15f, 10.34f, 15f, 12f)
                curveTo(15f, 13.66f, 13.66f, 15f, 12f, 15f)
                curveTo(10.34f, 15f, 9f, 13.66f, 9f, 12f)
                curveTo(9f, 10.34f, 10.34f, 9f, 12f, 9f)
                close()
            }
        }
    }
}

/**
 * Authentic Brand Emblem for AI Models:
 * - Gemini / Orchestrator / Default: Official Google Gemini App PNG asset (ic_gemini_brand.png)
 * - Claude: Anthropic's iconic 12-ray Sunburst emblem in warm terracotta (#D97757)
 */
@Composable
fun ModelBrandIcon(
    modelIdOrName: String,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val isClaude = modelIdOrName.contains("claude", ignoreCase = true) ||
        modelIdOrName.contains("opus", ignoreCase = true) ||
        modelIdOrName.contains("sonnet", ignoreCase = true)

    if (!isClaude) {
        Image(
            painter = painterResource(id = R.drawable.ic_gemini_brand),
            contentDescription = "Gemini",
            modifier = modifier.size(size)
        )
        return
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val claudeColor = Color(0xFFD97757)
        val outerR = minOf(w, h) * 0.48f
        val innerR = minOf(w, h) * 0.14f
        val rays = 12
        val strokeW = (minOf(w, h) * 0.115f).coerceAtLeast(1.5f)
        for (i in 0 until rays) {
            val angle = (i * 2.0 * PI / rays) - (PI / 2.0)
            val sx = cx + (innerR * cos(angle)).toFloat()
            val sy = cy + (innerR * sin(angle)).toFloat()
            val ex = cx + (outerR * cos(angle)).toFloat()
            val ey = cy + (outerR * sin(angle)).toFloat()
            drawLine(
                color = claudeColor,
                start = Offset(sx, sy),
                end = Offset(ex, ey),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
        drawCircle(color = claudeColor, radius = innerR * 1.15f, center = Offset(cx, cy))
    }
}
