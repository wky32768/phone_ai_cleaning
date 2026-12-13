package com.cleanmind.ai.storage

import android.os.Environment
import android.os.StatFs
import com.cleanmind.ai.data.TrashManager
import com.cleanmind.ai.model.AppStorageInfo
import com.cleanmind.ai.model.CategoryStats
import com.cleanmind.ai.model.DuplicateGroup
import com.cleanmind.ai.model.FileCategory
import com.cleanmind.ai.model.FileNode
import com.cleanmind.ai.model.JunkCandidate
import com.cleanmind.ai.model.JunkKind
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.model.ScanProgress
import com.cleanmind.ai.model.ScanSnapshot
import com.cleanmind.ai.model.SocialAppBucket
import com.cleanmind.ai.model.StorageOverview
import com.cleanmind.ai.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.coroutineContext

class StorageScanner {

    fun getRootDirectory(): File = Environment.getExternalStorageDirectory()

    fun getDeviceStorageStats(): Triple<Long, Long, Long> {
        val path = getRootDirectory()
        return runCatching {
            val stat = StatFs(path.absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0L)
            Triple(total, free, used)
        }.getOrDefault(Triple(0L, 0L, 0L))
    }

    suspend fun scanFullStorage(
        onProgress: (ScanProgress) -> Unit = {}
    ): ScanSnapshot = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val root = getRootDirectory()
        val rootPath = root.absolutePath
        val (totalBytes, freeBytes, usedBytes) = getDeviceStorageStats()

        val categorySizes = HashMap<FileCategory, Long>()
        val categoryCounts = HashMap<FileCategory, Int>()
        FileCategory.entries.forEach {
            categorySizes[it] = 0L
            categoryCounts[it] = 0
        }

        val dirSizes = HashMap<String, Long>()
        val dirFileCounts = HashMap<String, Int>()
        val visitedCanonicalDirs = HashSet<String>()
        val allFiles = ArrayList<FileNode>(4096)
        val junkCandidates = ArrayList<JunkCandidate>()
        val screenshots = ArrayList<FileNode>()
        val largePhotos = ArrayList<FileNode>()
        val allCameraImages = ArrayList<FileNode>()

        var scannedFiles = 0
        var scannedDirs = 0
        var scannedBytes = 0L
        var lastEmit = 0L

        val now = System.currentTimeMillis()
        val ninetyDaysMs = 90L * 24L * 3600L * 1000L

        suspend fun walkDir(dir: File): Pair<Long, Int> {
            coroutineContext.ensureActive()
            val dirPath = dir.absolutePath
            val dirNameLower = dir.name.lowercase(Locale.US)

            // Skip our own recycle bin
            if (dir.name == TrashManager.TRASH_DIR_NAME) {
                return 0L to 0
            }

            // Symlink cycle guard
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dirPath)
            if (!visitedCanonicalDirs.add(canonical)) {
                return 0L to 0
            }

            scannedDirs++
            val children = dir.listFiles() ?: return 0L to 0

            // Detect thumbnail/cache directories
            if (dirNameLower == ".thumbnails" || dirNameLower == "thumbnails" ||
                dirNameLower == "imagecache" || dirNameLower == "videocache" ||
                dirNameLower == "adcache" || dirNameLower == "splashad"
            ) {
                var cacheBytes = 0L
                var cacheFiles = 0
                dir.walkTopDown().forEach { f ->
                    if (f.isFile) {
                        cacheBytes += f.length()
                        cacheFiles++
                    }
                }
                if (cacheBytes > 512 * 1024L) {
                    junkCandidates.add(
                        JunkCandidate(
                            path = dirPath,
                            name = dir.name,
                            sizeBytes = cacheBytes,
                            isDirectory = true,
                            kind = JunkKind.THUMBNAIL_CACHE,
                            reason = "应用/系统缓存或缩略图目录（共 $cacheFiles 个文件），清理后可自动重建",
                            risk = RiskLevel.SAFE,
                            lastModified = dir.lastModified()
                        )
                    )
                }
            }

            var subtreeBytes = 0L
            var subtreeFileCount = 0

            for (child in children) {
                coroutineContext.ensureActive()
                if (child.isDirectory) {
                    val (cBytes, cCount) = walkDir(child)
                    subtreeBytes += cBytes
                    subtreeFileCount += cCount
                } else if (child.isFile) {
                    val size = child.length()
                    val ext = child.extension.lowercase(Locale.US)
                    val category = classifyFile(ext, child.absolutePath)
                    val node = FileNode(
                        path = child.absolutePath,
                        name = child.name,
                        isDirectory = false,
                        sizeBytes = size,
                        lastModified = child.lastModified(),
                        fileCount = 1,
                        extension = ext,
                        category = category
                    )
                    allFiles.add(node)
                    subtreeBytes += size
                    subtreeFileCount++
                    scannedFiles++
                    scannedBytes += size

                    categorySizes[category] = (categorySizes[category] ?: 0L) + size
                    categoryCounts[category] = (categoryCounts[category] ?: 0) + 1

                    val pathLower = child.absolutePath.lowercase(Locale.US)

                    // Junk detections
                    when {
                        ext == "apk" -> {
                            junkCandidates.add(
                                JunkCandidate(
                                    path = node.path,
                                    name = node.name,
                                    sizeBytes = size,
                                    isDirectory = false,
                                    kind = JunkKind.APK,
                                    reason = "APK 安装包文件，安装完成后通常不再需要保留",
                                    risk = RiskLevel.SAFE,
                                    lastModified = node.lastModified
                                )
                            )
                        }
                        ext in LOG_TEMP_EXTENSIONS && size > 64 * 1024L -> {
                            junkCandidates.add(
                                JunkCandidate(
                                    path = node.path,
                                    name = node.name,
                                    sizeBytes = size,
                                    isDirectory = false,
                                    kind = JunkKind.LOG_TEMP,
                                    reason = "日志/崩溃转储/临时文件 (.$ext)，通常可直接清理",
                                    risk = RiskLevel.SAFE,
                                    lastModified = node.lastModified
                                )
                            )
                        }
                        pathLower.contains("/download/") && size > 15L * 1024 * 1024 &&
                            (now - node.lastModified) > ninetyDaysMs -> {
                            junkCandidates.add(
                                JunkCandidate(
                                    path = node.path,
                                    name = node.name,
                                    sizeBytes = size,
                                    isDirectory = false,
                                    kind = JunkKind.OLD_LARGE_DOWNLOAD,
                                    reason = "位于 Download 目录且超过 90 天未修改的大文件",
                                    risk = RiskLevel.CAUTION,
                                    lastModified = node.lastModified
                                )
                            )
                        }
                    }

                    // Vision cleaner photo pools
                    if (category == FileCategory.IMAGE && size >= 20 * 1024L && ext in VISION_IMAGE_EXTENSIONS) {
                        if (pathLower.contains("screenshot") || node.name.lowercase(Locale.US).startsWith("screenshot")) {
                            screenshots.add(node)
                        }
                        if (size >= 2L * 1024 * 1024) {
                            largePhotos.add(node)
                        }
                        if (pathLower.contains("/dcim/camera") || pathLower.contains("/pictures/")) {
                            allCameraImages.add(node)
                        }
                    }
                }
            }

            dirSizes[dirPath] = subtreeBytes
            dirFileCounts[dirPath] = subtreeFileCount

            // Empty directory detection (skip root and protected top-level dirs)
            if (children.isEmpty() && dirPath != rootPath && dir.parentFile?.absolutePath != rootPath) {
                junkCandidates.add(
                    JunkCandidate(
                        path = dirPath,
                        name = dir.name,
                        sizeBytes = 0L,
                        isDirectory = true,
                        kind = JunkKind.EMPTY_DIR,
                        reason = "空文件夹，不占用实际数据但会让目录杂乱",
                        risk = RiskLevel.SAFE,
                        lastModified = dir.lastModified()
                    )
                )
            }

            val ts = System.currentTimeMillis()
            if (ts - lastEmit > 160L) {
                lastEmit = ts
                onProgress(
                    ScanProgress(
                        isScanning = true,
                        scannedFiles = scannedFiles,
                        scannedDirs = scannedDirs,
                        scannedBytes = scannedBytes,
                        currentPath = FormatUtils.shortenPath(dirPath, rootPath),
                        stage = "正在扫描目录结构..."
                    )
                )
            }

            return subtreeBytes to subtreeFileCount
        }

        onProgress(ScanProgress(isScanning = true, stage = "正在遍历手机存储目录..."))
        walkDir(root)

        // Stage 2: Duplicate detection (fast 3-pass: size -> partial hash -> full SHA-256)
        onProgress(
            ScanProgress(
                isScanning = true,
                scannedFiles = scannedFiles,
                scannedDirs = scannedDirs,
                scannedBytes = scannedBytes,
                stage = "正在比对重复文件指纹..."
            )
        )
        val duplicates = findDuplicatesFast(allFiles, minSizeBytes = 100L * 1024L, maxGroups = 80)

        // Stage 3: Detect burst / similar-timestamp photos (within 6 seconds of each other)
        val burstPhotos = detectBurstPhotos(allCameraImages)

        // Stage 4: Group Chinese phone space hogs (WeChat / QQ / Screen Recordings / Downloads & Netdisk / Short Video & Telegram)
        val socialBuckets = buildSocialBuckets(allFiles)

        // Top-level directories sorted by total subtree size
        val topDirs = (root.listFiles() ?: emptyArray())
            .filter { it.isDirectory && it.name != TrashManager.TRASH_DIR_NAME }
            .map { dir ->
                FileNode(
                    path = dir.absolutePath,
                    name = dir.name,
                    isDirectory = true,
                    sizeBytes = dirSizes[dir.absolutePath] ?: 0L,
                    lastModified = dir.lastModified(),
                    fileCount = dirFileCounts[dir.absolutePath] ?: 0,
                    category = FileCategory.OTHER
                )
            }
            .sortedByDescending { it.sizeBytes }

        val largeFiles = allFiles
            .filter { it.sizeBytes >= 5L * 1024 * 1024 }
            .sortedByDescending { it.sizeBytes }
            .take(150)

        val categoryStats = FileCategory.entries
            .map { cat ->
                CategoryStats(
                    category = cat,
                    totalBytes = categorySizes[cat] ?: 0L,
                    fileCount = categoryCounts[cat] ?: 0
                )
            }
            .sortedByDescending { it.totalBytes }

        val overview = StorageOverview(
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            usedBytes = usedBytes,
            scannedBytes = scannedBytes,
            totalFiles = scannedFiles,
            totalDirs = scannedDirs,
            categories = categoryStats
        )

        onProgress(ScanProgress(isScanning = false, scannedFiles = scannedFiles, scannedDirs = scannedDirs, scannedBytes = scannedBytes, stage = "扫描完成"))

        ScanSnapshot(
            rootPath = rootPath,
            overview = overview,
            dirSizes = dirSizes,
            dirFileCounts = dirFileCounts,
            topDirectories = topDirs,
            largeFiles = largeFiles,
            duplicates = duplicates,
            junkCandidates = junkCandidates.sortedByDescending { it.sizeBytes },
            socialBuckets = socialBuckets,
            screenshots = screenshots.sortedByDescending { it.lastModified },
            largePhotos = largePhotos.sortedByDescending { it.sizeBytes },
            burstPhotos = burstPhotos,
            scanDurationMs = System.currentTimeMillis() - startTime
        )
    }

    fun listDirectoryChildren(
        dirPath: String,
        snapshot: ScanSnapshot?
    ): List<FileNode> {
        val dir = File(dirPath)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val children = dir.listFiles() ?: return emptyList()
        return children
            .filter { it.name != TrashManager.TRASH_DIR_NAME }
            .map { child ->
                if (child.isDirectory) {
                    val cachedSize = snapshot?.dirSizes?.get(child.absolutePath)
                    val cachedCount = snapshot?.dirFileCounts?.get(child.absolutePath)
                    FileNode(
                        path = child.absolutePath,
                        name = child.name,
                        isDirectory = true,
                        sizeBytes = cachedSize ?: estimateShallowSize(child),
                        lastModified = child.lastModified(),
                        fileCount = cachedCount ?: (child.listFiles()?.size ?: 0),
                        category = FileCategory.OTHER
                    )
                } else {
                    val ext = child.extension.lowercase(Locale.US)
                    FileNode(
                        path = child.absolutePath,
                        name = child.name,
                        isDirectory = false,
                        sizeBytes = child.length(),
                        lastModified = child.lastModified(),
                        fileCount = 1,
                        extension = ext,
                        category = classifyFile(ext, child.absolutePath)
                    )
                }
            }
            .sortedWith(compareByDescending<FileNode> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.US) })
    }

    private fun estimateShallowSize(dir: File): Long {
        var total = 0L
        var count = 0
        dir.walkTopDown().maxDepth(3).forEach { f ->
            if (f.isFile) {
                total += f.length()
                count++
            }
            if (count > 500) return total
        }
        return total
    }

    private suspend fun findDuplicatesFast(
        files: List<FileNode>,
        minSizeBytes: Long,
        maxGroups: Int
    ): List<DuplicateGroup> {
        // Pass 1: group by exact size
        val bySize = files
            .filter { !it.isDirectory && it.sizeBytes >= minSizeBytes }
            .groupBy { it.sizeBytes }
            .filterValues { it.size > 1 }

        // Pass 2: group by fast partial hash (first 8KB + last 8KB + size)
        val byPartial = HashMap<String, MutableList<FileNode>>()
        for ((size, group) in bySize) {
            coroutineContext.ensureActive()
            for (node in group) {
                val ph = computePartialHash(File(node.path), size) ?: continue
                byPartial.getOrPut(ph) { mutableListOf() }.add(node)
            }
        }

        // Pass 3: confirm exact match via full SHA-256 (cap very huge files > 200MB to sampled multi-block hash)
        val duplicateGroups = ArrayList<DuplicateGroup>()
        for ((_, candidates) in byPartial) {
            if (candidates.size < 2) continue
            coroutineContext.ensureActive()
            val byFull = HashMap<String, MutableList<FileNode>>()
            for (node in candidates) {
                val fh = computeStrongHash(File(node.path)) ?: continue
                byFull.getOrPut(fh) { mutableListOf() }.add(node)
            }
            for ((hash, exact) in byFull) {
                if (exact.size > 1) {
                    duplicateGroups.add(
                        DuplicateGroup(
                            hash = hash.take(12),
                            fileSize = exact.first().sizeBytes,
                            files = exact.sortedBy { it.lastModified }
                        )
                    )
                }
            }
        }

        return duplicateGroups
            .sortedByDescending { it.reclaimableBytes }
            .take(maxGroups)
    }

    private fun computePartialHash(file: File, size: Long): String? {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(size.toString().toByteArray())
            val buf = ByteArray(8192)
            RandomAccessFile(file, "r").use { raf ->
                val headRead = raf.read(buf)
                if (headRead > 0) md.update(buf, 0, headRead)
                if (size > 8192L) {
                    raf.seek((size - 8192L).coerceAtLeast(0L))
                    val tailRead = raf.read(buf)
                    if (tailRead > 0) md.update(buf, 0, tailRead)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun computeStrongHash(file: File): String? {
        return runCatching {
            val size = file.length()
            val md = MessageDigest.getInstance("SHA-256")
            if (size <= 50L * 1024 * 1024) {
                file.inputStream().buffered().use { input ->
                    val buf = ByteArray(32 * 1024)
                    var read = input.read(buf)
                    while (read != -1) {
                        md.update(buf, 0, read)
                        read = input.read(buf)
                    }
                }
            } else {
                // Multi-point deterministic sample hash for very large videos/archives
                val buf = ByteArray(32 * 1024)
                md.update(size.toString().toByteArray())
                RandomAccessFile(file, "r").use { raf ->
                    val offsets = listOf(0L, size / 4, size / 2, (size * 3) / 4, (size - buf.size).coerceAtLeast(0L))
                    for (offset in offsets) {
                        raf.seek(offset)
                        val r = raf.read(buf)
                        if (r > 0) md.update(buf, 0, r)
                    }
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun detectBurstPhotos(images: List<FileNode>): List<FileNode> {
        if (images.size < 2) return emptyList()
        val sorted = images.sortedByDescending { it.lastModified }
        val result = LinkedHashSet<FileNode>()
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (kotlin.math.abs(a.lastModified - b.lastModified) <= 6_000L) {
                result.add(a)
                result.add(b)
            }
        }
        return result.toList()
    }

    private fun buildSocialBuckets(allFiles: List<FileNode>): List<SocialAppBucket> {
        val grouped = LinkedHashMap<String, MutableList<FileNode>>()
        for (node in allFiles) {
            val bucketId = classifySocialBucket(node.path) ?: continue
            grouped.getOrPut(bucketId) { mutableListOf() }.add(node)
        }
        val meta = mapOf(
            "wechat" to ("微信保存的文件与媒体" to "Download/WeiXin、Pictures/WeiXin、MicroMsg 等"),
            "qq" to ("QQ 接收的文件与图片" to "QQfile_recv、Download/QQ、Pictures/QQ 等"),
            "screenrecord" to ("手机录屏视频" to "ScreenRecorder / ScreenRecord 等超大录屏"),
            "short_video" to ("短视频与 Telegram 媒体" to "抖音、B站、快手、小红书、Telegram 保存的视频/图片"),
            "downloads" to ("浏览器与网盘下载目录" to "Download、夸克、百度网盘、UC 浏览器下载内容")
        )
        return grouped.map { (id, files) ->
            val (title, subtitle) = meta[id] ?: (id to "")
            SocialAppBucket(
                id = id,
                title = title,
                subtitle = subtitle,
                totalBytes = files.sumOf { it.sizeBytes },
                fileCount = files.size,
                files = files.sortedByDescending { it.sizeBytes }.take(120)
            )
        }.filter { it.totalBytes > 0L }.sortedByDescending { it.totalBytes }
    }

    fun exportDiagnosticReport(
        snapshot: ScanSnapshot,
        apps: List<AppStorageInfo>
    ): String {
        val sb = StringBuilder()
        val ov = snapshot.overview
        sb.appendLine("# 手机存储空间诊断报告 (智清 AI 导出)")
        sb.appendLine("生成时间：${FormatUtils.formatDateTime(System.currentTimeMillis())}")
        sb.appendLine()
        sb.appendLine("## 1. 存储总览")
        sb.appendLine("- 设备总容量：${FormatUtils.formatBytes(ov.totalBytes)}")
        sb.appendLine("- 已使用空间：${FormatUtils.formatBytes(ov.usedBytes)} (${"%.1f".format(ov.usedRatio * 100)}%)")
        sb.appendLine("- 剩余可用：${FormatUtils.formatBytes(ov.freeBytes)}")
        sb.appendLine("- 共享存储已扫描：${FormatUtils.formatBytes(ov.scannedBytes)}（${ov.totalFiles} 个文件，${ov.totalDirs} 个目录）")
        sb.appendLine("- 预估可直接回收：${FormatUtils.formatBytes(snapshot.reclaimableEstimateBytes)}")
        sb.appendLine()
        sb.appendLine("## 2. 文件分类统计")
        for (cat in ov.categories) {
            sb.appendLine("- ${cat.category.label}：${FormatUtils.formatBytes(cat.totalBytes)} (${cat.fileCount} 个)")
        }
        sb.appendLine()
        sb.appendLine("## 3. 顶级目录占用排行")
        snapshot.topDirectories.take(20).forEach { dir ->
            sb.appendLine("- `${FormatUtils.shortenPath(dir.path, snapshot.rootPath)}` — ${FormatUtils.formatBytes(dir.sizeBytes)} (${dir.fileCount} 文件)")
        }
        sb.appendLine()
        sb.appendLine("## 4. Top 30 大文件")
        snapshot.largeFiles.take(30).forEach { f ->
            sb.appendLine("- `${FormatUtils.shortenPath(f.path, snapshot.rootPath)}` | ${FormatUtils.formatBytes(f.sizeBytes)} | 修改于 ${FormatUtils.formatShortDate(f.lastModified)}")
        }
        sb.appendLine()
        sb.appendLine("## 5. 重复文件分组 (Top 15)")
        if (snapshot.duplicates.isEmpty()) {
            sb.appendLine("- 未发现显著重复文件")
        } else {
            snapshot.duplicates.take(15).forEachIndexed { idx, g ->
                sb.appendLine("- 组 #${idx + 1}：单文件 ${FormatUtils.formatBytes(g.fileSize)} × ${g.files.size} 份（可省 ${FormatUtils.formatBytes(g.reclaimableBytes)}）")
                g.files.forEach { f ->
                    sb.appendLine("  - `${FormatUtils.shortenPath(f.path, snapshot.rootPath)}`")
                }
            }
        }
        sb.appendLine()
        sb.appendLine("## 6. 垃圾与安装包候选 (Top 20)")
        snapshot.junkCandidates.take(20).forEach { j ->
            sb.appendLine("- [${j.kind.label}/${j.risk.label}] `${FormatUtils.shortenPath(j.path, snapshot.rootPath)}` (${FormatUtils.formatBytes(j.sizeBytes)}) — ${j.reason}")
        }
        if (apps.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("## 7. 已安装应用空间排行 (Top 20)")
            apps.take(20).forEach { app ->
                sb.appendLine("- ${app.appName} (`${app.packageName}`): 总计 ${FormatUtils.formatBytes(app.totalBytes)} (本体 ${FormatUtils.formatBytes(app.appBytes)} / 数据 ${FormatUtils.formatBytes(app.dataBytes)} / 缓存 ${FormatUtils.formatBytes(app.cacheBytes)})")
            }
        }
        sb.appendLine()
        sb.appendLine("> 提示：你可以将本报告直接发送给电脑端 AI 助手，请它帮你分析清理优先级。")
        return sb.toString()
    }

    companion object {
        private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "m4v", "ts")
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "raw", "dng")
        private val VISION_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
        private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "wma", "opus", "amr")
        private val DOC_EXTENSIONS = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "epub", "mobi")
        private val ARCHIVE_EXTENSIONS = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")
        private val LOG_TEMP_EXTENSIONS = setOf("log", "tmp", "temp", "bak", "dmp", "chk", "cache", "xlog")

        fun classifyFile(ext: String, path: String = ""): FileCategory {
            val lower = ext.lowercase(Locale.US)
            return when {
                lower == "apk" || lower == "xapk" || lower == "apks" -> FileCategory.APK
                lower in VIDEO_EXTENSIONS -> FileCategory.VIDEO
                lower in IMAGE_EXTENSIONS -> FileCategory.IMAGE
                lower in AUDIO_EXTENSIONS -> FileCategory.AUDIO
                lower in DOC_EXTENSIONS -> FileCategory.DOCUMENT
                lower in ARCHIVE_EXTENSIONS -> FileCategory.ARCHIVE
                lower in LOG_TEMP_EXTENSIONS || path.lowercase(Locale.US).contains("/cache/") -> FileCategory.CACHE_LOG
                else -> FileCategory.OTHER
            }
        }

        fun classifySocialBucket(path: String): String? {
            val p = path.lowercase(Locale.US)
            return when {
                p.contains("/weixin/") || p.contains("/wechat/") || p.contains("micromsg") || p.contains("com.tencent.mm") -> "wechat"
                p.contains("qqfile_recv") || p.contains("/qq/") || p.contains("/qq_images/") || p.contains("mobileqq") -> "qq"
                p.contains("screenrecord") || p.contains("screen_record") || p.contains("screenrecorder") || p.contains("录屏") -> "screenrecord"
                p.contains("/telegram/") || p.contains("/bilibili/") || p.contains("/douyin/") || p.contains("/aweme/") ||
                    p.contains("/kuaishou/") || p.contains("/xhs/") || p.contains("/rednote/") -> "short_video"
                p.contains("/download/") || p.contains("/quark/") || p.contains("/baidunetdisk/") || p.contains("/ucdownloads/") -> "downloads"
                else -> null
            }
        }
    }
}
