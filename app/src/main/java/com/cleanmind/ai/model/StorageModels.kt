package com.cleanmind.ai.model

enum class FileCategory(val label: String) {
    VIDEO("视频"),
    IMAGE("图片"),
    AUDIO("音频"),
    DOCUMENT("文档"),
    APK("安装包"),
    ARCHIVE("压缩包"),
    CACHE_LOG("缓存与日志"),
    OTHER("其他文件")
}

data class CategoryStats(
    val category: FileCategory,
    val totalBytes: Long,
    val fileCount: Int
)

data class StorageOverview(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val scannedBytes: Long,
    val totalFiles: Int,
    val totalDirs: Int,
    val categories: List<CategoryStats>,
    val scanTimestamp: Long = System.currentTimeMillis()
) {
    val usedRatio: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class FileNode(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val fileCount: Int = if (isDirectory) 0 else 1,
    val extension: String = "",
    val category: FileCategory = FileCategory.OTHER
)

data class DuplicateGroup(
    val hash: String,
    val fileSize: Long,
    val files: List<FileNode>
) {
    val reclaimableBytes: Long
        get() = if (files.size > 1) fileSize * (files.size - 1) else 0L
}

enum class JunkKind(val label: String) {
    APK("冗余安装包"),
    EMPTY_DIR("空文件夹"),
    LOG_TEMP("日志与临时文件"),
    THUMBNAIL_CACHE("缩略图/缓存目录"),
    OLD_LARGE_DOWNLOAD("陈旧大下载"),
    RESIDUAL_DIR("疑似卸载残留")
}

data class JunkCandidate(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val kind: JunkKind,
    val reason: String,
    val risk: RiskLevel,
    val lastModified: Long
)

data class AppStorageInfo(
    val packageName: String,
    val appName: String,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val isSystemApp: Boolean
) {
    val totalBytes: Long get() = appBytes + dataBytes + cacheBytes
}

data class ScanProgress(
    val isScanning: Boolean = false,
    val scannedFiles: Int = 0,
    val scannedDirs: Int = 0,
    val scannedBytes: Long = 0L,
    val currentPath: String = "",
    val stage: String = ""
)

data class SocialAppBucket(
    val id: String,
    val title: String,
    val subtitle: String,
    val totalBytes: Long,
    val fileCount: Int,
    val files: List<FileNode>
)

data class ScanSnapshot(
    val rootPath: String,
    val overview: StorageOverview,
    val dirSizes: Map<String, Long>,
    val dirFileCounts: Map<String, Int>,
    val topDirectories: List<FileNode>,
    val largeFiles: List<FileNode>,
    val duplicates: List<DuplicateGroup>,
    val junkCandidates: List<JunkCandidate>,
    val socialBuckets: List<SocialAppBucket>,
    val screenshots: List<FileNode>,
    val largePhotos: List<FileNode>,
    val burstPhotos: List<FileNode>,
    val scanDurationMs: Long
) {
    val reclaimableEstimateBytes: Long
        get() {
            val safeJunk = junkCandidates.filter { it.risk == RiskLevel.SAFE }.sumOf { it.sizeBytes }
            val dupBytes = duplicates.sumOf { it.reclaimableBytes }
            return safeJunk + dupBytes
        }
}
