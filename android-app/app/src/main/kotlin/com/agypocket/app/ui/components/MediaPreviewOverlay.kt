package com.agypocket.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaPlayer
import android.media.PlaybackParams
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agypocket.app.model.MediaPreviewTarget
import com.agypocket.app.ui.theme.AppIcons
import com.agypocket.app.ui.theme.BorderHairline
import com.agypocket.app.ui.theme.PrimaryBlue
import com.agypocket.app.ui.theme.PrimaryBlueBorder
import com.agypocket.app.ui.theme.PrimaryBlueSoft
import com.agypocket.app.ui.theme.SolidBlueButton
import com.agypocket.app.ui.theme.SurfaceMuted
import com.agypocket.app.ui.theme.SurfaceWhite
import com.agypocket.app.ui.theme.TextPrimary
import com.agypocket.app.ui.theme.TextSecondary
import com.agypocket.app.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun GlobalMediaPreviewOverlays(
    previewTarget: MediaPreviewTarget?,
    downloadingFileName: String?,
    onDismissPreview: () -> Unit,
    onOpenExternal: (File) -> Unit,
    onShareFile: (File) -> Unit
) {
    when (previewTarget) {
        is MediaPreviewTarget.ImagePreview -> {
            FullScreenImagePreviewDialog(
                fileName = previewTarget.fileName,
                localFilePath = previewTarget.localFilePath,
                onDismiss = onDismissPreview,
                onOpenExternal = onOpenExternal,
                onShareFile = onShareFile
            )
        }
        is MediaPreviewTarget.AudioPreview -> {
            NativeAudioPlayerDialog(
                fileName = previewTarget.fileName,
                localFilePath = previewTarget.localFilePath,
                onDismiss = onDismissPreview,
                onOpenExternal = onOpenExternal,
                onShareFile = onShareFile
            )
        }
        null -> Unit
    }

    if (!downloadingFileName.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = SurfaceWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, BorderHairline),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.4.dp,
                        color = PrimaryBlue
                    )
                    Column {
                        Text(
                            text = "正在拉取文件...",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = downloadingFileName,
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun decodeSampledBitmapWithOrientation(file: File, maxDim: Int = 2400): Bitmap? {
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    val rotation = runCatching {
        when (ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    if (rotation == 0f) return raw
    val m = Matrix().apply { postRotate(rotation) }
    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    if (rotated !== raw) raw.recycle()
    return rotated
}

@Composable
private fun FullScreenImagePreviewDialog(
    fileName: String,
    localFilePath: String,
    onDismiss: () -> Unit,
    onOpenExternal: (File) -> Unit,
    onShareFile: (File) -> Unit
) {
    val file = remember(localFilePath) { File(localFilePath) }
    var bitmap by remember(localFilePath) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(localFilePath) { mutableStateOf(false) }
    var scale by remember(localFilePath) { mutableFloatStateOf(1f) }
    var offset by remember(localFilePath) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(localFilePath) {
        loadError = false
        val decoded = withContext(Dispatchers.IO) {
            runCatching { decodeSampledBitmapWithOrientation(file) }.getOrNull()
        }
        if (decoded != null) {
            bitmap = decoded
        } else {
            loadError = true
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF5090D16))
        ) {
            // Zoomable image canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(localFilePath) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(localFilePath) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset = if (newScale > 1.02f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                when {
                    bmp != null -> {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        )
                    }
                    loadError -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("无法解码该图片", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text("可点击下方按钮尝试使用系统相册打开", color = Color(0xFFB0BAC9), fontSize = 12.sp)
                        }
                    }
                    else -> {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                    }
                }
            }

            // Top bar
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fileName,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "双指缩放 / 双击放大",
                        color = Color(0xFFB8C4D8),
                        fontSize = 11.sp
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "关闭预览", tint = Color.White)
                }
            }

            // Bottom action bar
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.58f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .clickable { onOpenExternal(file) }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(AppIcons.ImagePicker, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("外部应用打开", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Surface(
                    color = SolidBlueButton,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .clickable { onShareFile(file) }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("分享 / 保存", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun formatAudioTimeMs(ms: Int): String {
    val totalSec = (ms.coerceAtLeast(0) + 500) / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return "%02d:%02d".format(m, s)
}

@Composable
private fun NativeAudioPlayerDialog(
    fileName: String,
    localFilePath: String,
    onDismiss: () -> Unit,
    onOpenExternal: (File) -> Unit,
    onShareFile: (File) -> Unit
) {
    val file = remember(localFilePath) { File(localFilePath) }
    var player by remember(localFilePath) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(localFilePath) { mutableStateOf(false) }
    var durationMs by remember(localFilePath) { mutableIntStateOf(0) }
    var currentPosMs by remember(localFilePath) { mutableIntStateOf(0) }
    var playbackSpeed by remember(localFilePath) { mutableFloatStateOf(1.0f) }
    var errorMsg by remember(localFilePath) { mutableStateOf<String?>(null) }
    var isSeeking by remember(localFilePath) { mutableStateOf(false) }

    DisposableEffect(localFilePath) {
        var mp: MediaPlayer? = null
        try {
            if (!file.isFile || file.length() <= 0L) {
                errorMsg = "音频文件不存在或为空"
            } else {
                mp = MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    prepare()
                    durationMs = duration.coerceAtLeast(1)
                    setOnCompletionListener {
                        isPlaying = false
                        currentPosMs = 0
                        runCatching { seekTo(0) }
                    }
                    start()
                }
                player = mp
                isPlaying = true
                errorMsg = null
            }
        } catch (e: Exception) {
            errorMsg = "无法播放音频：${e.message}"
            runCatching { mp?.release() }
        }

        onDispose {
            runCatching {
                if (mp?.isPlaying == true) mp.stop()
            }
            runCatching { mp?.release() }
            player = null
            isPlaying = false
        }
    }

    LaunchedEffect(player, isPlaying, isSeeking) {
        while (player != null && isPlaying && !isSeeking) {
            val pos = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
            currentPosMs = pos.coerceIn(0, durationMs.coerceAtLeast(1))
            delay(120L)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = SurfaceWhite,
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, BorderHairline),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = PrimaryBlueSoft,
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Mic, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(19.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "语音 / 音频预览",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = fileName,
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        fontSize = 12.5.sp,
                        color = Color(0xFFDC2626),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    // Slider & timing
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Slider(
                            value = currentPosMs.toFloat(),
                            onValueChange = { v ->
                                isSeeking = true
                                currentPosMs = v.toInt()
                            },
                            onValueChangeFinished = {
                                runCatching { player?.seekTo(currentPosMs) }
                                isSeeking = false
                            },
                            valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = PrimaryBlue,
                                activeTrackColor = PrimaryBlue,
                                inactiveTrackColor = PrimaryBlueSoft
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatAudioTimeMs(currentPosMs), fontSize = 11.5.sp, color = TextSecondary)
                            Text(formatAudioTimeMs(durationMs), fontSize = 11.5.sp, color = TextTertiary)
                        }
                    }

                    // Play/Pause + Speed controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Speed toggle pill
                        Surface(
                            color = SurfaceMuted,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    val nextSpeed = when {
                                        playbackSpeed < 1.25f -> 1.5f
                                        playbackSpeed < 1.75f -> 2.0f
                                        else -> 1.0f
                                    }
                                    playbackSpeed = nextSpeed
                                    runCatching {
                                        val p = player ?: return@runCatching
                                        val wasPlaying = p.isPlaying
                                        p.playbackParams = PlaybackParams().setSpeed(nextSpeed)
                                        if (!wasPlaying && p.isPlaying) {
                                            p.pause()
                                        }
                                    }
                                }
                        ) {
                            Text(
                                text = "${if (playbackSpeed == 1.0f) "1.0" else if (playbackSpeed == 1.5f) "1.5" else "2.0"}x 倍速",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }

                        // Central Play / Pause button
                        Surface(
                            color = SolidBlueButton,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val p = player ?: return@clickable
                                    runCatching {
                                        if (p.isPlaying) {
                                            p.pause()
                                            isPlaying = false
                                        } else {
                                            p.start()
                                            isPlaying = true
                                        }
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isPlaying) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.5.dp)
                                                .height(17.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(Color.White)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(4.5.dp)
                                                .height(17.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(Color.White)
                                        )
                                    }
                                } else {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "播放",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }

                        // Replay button
                        Surface(
                            color = SurfaceMuted,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    val p = player ?: return@clickable
                                    runCatching {
                                        p.seekTo(0)
                                        currentPosMs = 0
                                        if (!p.isPlaying) {
                                            p.start()
                                            isPlaying = true
                                        }
                                    }
                                }
                        ) {
                            Text(
                                text = "从头播放",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                // Bottom quick external open & share
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = PrimaryBlueSoft.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PrimaryBlueBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenExternal(file) }
                    ) {
                        Box(modifier = Modifier.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text("外部应用打开", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = PrimaryBlue)
                        }
                    }
                    Surface(
                        color = SurfaceMuted,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onShareFile(file) }
                    ) {
                        Box(modifier = Modifier.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text("分享文件", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                        }
                    }
                }
            }
        }
    }
}
