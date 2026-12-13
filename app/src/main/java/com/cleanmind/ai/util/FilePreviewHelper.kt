package com.cleanmind.ai.util

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

object FilePreviewHelper {

    fun openFileWithSystemViewer(context: Context, path: String): Result<Unit> {
        return runCatching {
            val file = File(path)
            if (!file.exists()) error("文件不存在")
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val ext = file.extension.lowercase(Locale.US)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: when (ext) {
                    "mp4", "mkv", "mov", "avi", "webm" -> "video/*"
                    "jpg", "jpeg", "png", "webp", "gif", "heic" -> "image/*"
                    "mp3", "flac", "wav", "m4a", "aac" -> "audio/*"
                    "pdf" -> "application/pdf"
                    "apk" -> "application/vnd.android.package-archive"
                    "txt", "log", "md", "json", "xml" -> "text/plain"
                    else -> "*/*"
                }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "打开预览 ${file.name}"))
        }
    }
}
