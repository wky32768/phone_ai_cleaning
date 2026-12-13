package com.cleanmind.ai.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")
    // DateTimeFormatter is immutable and thread-safe across IO and Main threads
    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault())
    private val shortDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())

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
        return runCatching {
            Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(dateFormatter)
        }.getOrDefault("未知时间")
    }

    fun formatShortDate(timestamp: Long): String {
        if (timestamp <= 0L) return "未知"
        return runCatching {
            Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(shortDateFormatter)
        }.getOrDefault("未知")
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
