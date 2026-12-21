package com.agypocket.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

object FileOpener {

    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
    private val AUDIO_EXTS = setOf("m4a", "mp3", "wav", "ogg", "aac", "opus", "flac", "webm")
    private val TEXT_CODE_EXTS = setOf(
        "v", "sv", "vh", "svh", "py", "kt", "kts", "java", "c", "h", "cpp", "hpp", "cc",
        "md", "markdown", "sh", "bash", "json", "yml", "yaml", "toml", "xml", "txt", "log",
        "scala", "sbt", "rs", "go", "ts", "tsx", "js", "jsx", "css", "html", "htm", "mk",
        "cmake", "gradle", "pro", "cfg", "ini", "conf", "csv", "sql", "tcl", "xdc", "sdc",
        "bat", "ps1", "gitignore", "env", "properties"
    )
    private val TEXT_SPECIAL_NAMES = setOf("makefile", "dockerfile", "cmakelists.txt", ".gitignore", "license", "readme")

    private val EXPLICIT_MIME_MAP = mapOf(
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "ppsx" to "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pdf" to "application/pdf",
        "m4a" to "audio/mp4",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "aac" to "audio/aac",
        "flac" to "audio/flac",
        "webm" to "audio/webm",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "mp4" to "video/mp4",
        "mov" to "video/quicktime",
        "mkv" to "video/x-matroska",
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "apk" to "application/vnd.android.package-archive",
        "epub" to "application/epub+zip",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "csv" to "text/csv",
        "json" to "application/json",
        "html" to "text/html"
    )

    private val LINE_SUFFIX_REGEX = Regex(""":(\d+(?:-\d+|:\d+)?)$""")

    private fun cleanBaseName(pathOrName: String): String {
        var clean = pathOrName.trim().substringBefore('#').substringBefore('?')
        val m = LINE_SUFFIX_REGEX.find(clean)
        if (m != null && m.range.first > 2) {
            clean = clean.substring(0, m.range.first)
        }
        return clean.replace('\\', '/').substringAfterLast('/')
    }

    fun extractExt(pathOrName: String): String {
        val base = cleanBaseName(pathOrName)
        return base.substringAfterLast('.', "").lowercase()
    }

    fun isImage(pathOrName: String): Boolean = extractExt(pathOrName) in IMAGE_EXTS

    fun isAudio(pathOrName: String): Boolean = extractExt(pathOrName) in AUDIO_EXTS

    fun isVcd(pathOrName: String): Boolean = extractExt(pathOrName) == "vcd"

    fun isTextCode(pathOrName: String): Boolean {
        val base = cleanBaseName(pathOrName).lowercase()
        if (base in TEXT_SPECIAL_NAMES) return true
        return extractExt(base) in TEXT_CODE_EXTS
    }

    fun guessMimeType(fileNameOrPath: String): String {
        val ext = extractExt(fileNameOrPath)
        if (ext.isBlank()) return "*/*"
        EXPLICIT_MIME_MAP[ext]?.let { return it }
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun openWithExternalApp(context: Context, file: File): Result<Unit> = runCatching {
        if (!file.isFile) throw IllegalStateException("本地缓存文件不存在")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = guessMimeType(file.name)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(Intent.createChooser(viewIntent, "选择应用打开 ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(fallback, "打开 ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    fun shareFile(context: Context, file: File): Result<Unit> = runCatching {
        if (!file.isFile) throw IllegalStateException("本地缓存文件不存在")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = guessMimeType(file.name)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "分享 ${file.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun openWebUrl(context: Context, url: String): Result<Unit> = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
