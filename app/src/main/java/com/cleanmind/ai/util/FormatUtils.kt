package com.cleanmind.ai.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")
    private val dateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    private val shortDateFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.2f %s", value, units[digitGroups])
        }
    }

    fun formatDateTime(timestamp: Long): String {
        if (timestamp <= 0L) return "未知时间"
        return dateFormatter.format(Date(timestamp))
    }

    fun formatShortDate(timestamp: Long): String {
        if (timestamp <= 0L) return "未知"
        return shortDateFormatter.format(Date(timestamp))
    }

    fun shortenPath(path: String, rootPath: String = "/storage/emulated/0"): String {
        return if (path.startsWith(rootPath)) {
            val rel = path.removePrefix(rootPath)
            if (rel.isEmpty()) "/" else rel
        } else {
            path
        }
    }
}
