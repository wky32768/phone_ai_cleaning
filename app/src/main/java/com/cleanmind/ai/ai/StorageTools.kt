package com.cleanmind.ai.ai

import com.cleanmind.ai.data.TrashManager
import com.cleanmind.ai.model.AppStorageInfo
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.CleanupSource
import com.cleanmind.ai.model.JunkKind
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.model.ScanSnapshot
import com.cleanmind.ai.shizuku.AndroidDataScanResult
import com.cleanmind.ai.shizuku.ShizukuManager
import com.cleanmind.ai.storage.StorageScanner
import com.cleanmind.ai.util.FormatUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class ToolExecutionOutput(
    val jsonResult: String,
    val traceArgsSummary: String,
    val traceResultSummary: String,
    val proposedItems: List<CleanupItem> = emptyList()
)

class StorageTools(
    private val scanner: StorageScanner,
    private val trashManager: TrashManager,
    private val shizukuManager: ShizukuManager,
    private val snapshotProvider: () -> ScanSnapshot?,
    private val appsProvider: () -> List<AppStorageInfo>,
    private val androidDataProvider: () -> AndroidDataScanResult?
) {

    fun openAiToolDefinitions(): JSONArray {
        val defs = toolSpecs()
        val arr = JSONArray()
        for (spec in defs) {
            arr.put(
                JSONObject().apply {
                    put("type", "function")
                    put("function", spec)
                }
            )
        }
        return arr
    }

    fun geminiFunctionDeclarations(): JSONArray {
        val defs = toolSpecs()
        val arr = JSONArray()
        for (spec in defs) {
            arr.put(spec)
        }
        return arr
    }

    private fun toolSpecs(): List<JSONObject> = listOf(
        fnSpec(
            name = "get_storage_overview",
            description = "获取手机存储总容量、已用/剩余空间、各类文件(视频/图片/安装包等)占比、顶级目录排行和可清理空间估算。",
            properties = JSONObject(),
            required = emptyList()
        ),
        fnSpec(
            name = "list_directory",
            description = "像电脑文件管理器一样查看手机内部存储中某个目录的子文件夹与文件列表，按大小或修改时间排序。",
            properties = JSONObject().apply {
                put("path", prop("string", "相对路径或绝对路径，如 '/'、'/Download'、'/DCIM/Camera'、'/Android/media'"))
                put("sort_by", prop("string", "排序方式: 'size' (默认，按大小降序) 或 'modified' (按修改时间降序)"))
                put("limit", prop("integer", "最多返回条目数，默认 30，最大 60"))
            },
            required = listOf("path")
        ),
        fnSpec(
            name = "find_large_files",
            description = "查找手机中占用空间最大的文件，可指定最小体积(MB)和目录前缀。",
            properties = JSONObject().apply {
                put("min_mb", prop("number", "最小文件体积(MB)，默认 20"))
                put("limit", prop("integer", "最多返回数量，默认 25"))
                put("path_prefix", prop("string", "可选目录过滤前缀，如 '/Download' 或 '/Movies'"))
            },
            required = emptyList()
        ),
        fnSpec(
            name = "find_duplicates",
            description = "查找内容完全相同的重复文件分组（按文件大小与哈希去重），列出可释放空间。",
            properties = JSONObject().apply {
                put("min_mb", prop("number", "最小单文件体积(MB)，默认 1"))
                put("limit", prop("integer", "最多返回分组数，默认 20"))
            },
            required = emptyList()
        ),
        fnSpec(
            name = "find_junk_candidates",
            description = "查找扫描到的垃圾与冗余候选：安装包(APK)、日志临时文件、缩略图缓存、陈旧大下载、空文件夹。",
            properties = JSONObject().apply {
                put("kind", prop("string", "可选筛选: ALL / APK / LOG_TEMP / THUMBNAIL_CACHE / OLD_LARGE_DOWNLOAD / EMPTY_DIR"))
                put("limit", prop("integer", "最多返回条数，默认 30"))
            },
            required = emptyList()
        ),
        fnSpec(
            name = "search_files",
            description = "按文件名关键字或扩展名搜索手机内部存储中的文件或文件夹。",
            properties = JSONObject().apply {
                put("query", prop("string", "文件名包含的关键词，不区分大小写"))
                put("extension", prop("string", "可选文件后缀，如 'apk'、'mp4'、'zip'、'log'"))
                put("limit", prop("integer", "最多返回条数，默认 25"))
            },
            required = listOf("query")
        ),
        fnSpec(
            name = "inspect_file_info",
            description = "查看单个文件或目录的详细信息（真实路径、体积、修改时间、子项数；若是小文本/日志文件可预览前几行）。",
            properties = JSONObject().apply {
                put("path", prop("string", "文件路径或目录路径"))
                put("preview_text", prop("boolean", "是否为文本/日志文件读取前 800 字符预览，默认 false"))
            },
            required = listOf("path")
        ),
        fnSpec(
            name = "get_app_storage_ranking",
            description = "获取已安装 App 的存储占用排行榜（包含应用本体、用户数据、缓存大小）。",
            properties = JSONObject().apply {
                put("limit", prop("integer", "最多返回应用数，默认 20"))
                put("include_system", prop("boolean", "是否包含系统应用，默认 false"))
            },
            required = emptyList()
        ),
        fnSpec(
            name = "get_social_and_download_breakdown",
            description = "专项统计微信保存文件、QQ接收文件、手机录屏视频、短视频缓存及浏览器/网盘下载目录的占用与大文件列表。",
            properties = JSONObject().apply {
                put("top_files_per_bucket", prop("integer", "每个分类返回的最大文件数，默认 8"))
            },
            required = emptyList()
        ),
        fnSpec(
            name = "scan_android_data",
            description = "通过 Shizuku 深度读取 /storage/emulated/0/Android/data（包含微信、QQ、B站、抖音等 App 的隐藏缓存目录、大文件、以及已卸载应用残留目录）。",
            properties = JSONObject().apply {
                put("limit", prop("integer", "返回最占空间的包目录数量，默认 20"))
            },
            required = emptyList()
        ),
        fnSpec(
            name = "propose_cleanup_plan",
            description = "向用户提交结构化的清理建议清单卡片（不会直接删除文件，用户会在界面确认并可选择移入回收站）。每次给出具体清理推荐时请调用此工具。",
            properties = JSONObject().apply {
                put(
                    "items",
                    JSONObject().apply {
                        put("type", "array")
                        put("description", "待清理文件或目录列表")
                        put(
                            "items",
                            JSONObject().apply {
                                put("type", "object")
                                put(
                                    "properties",
                                    JSONObject().apply {
                                        put("path", prop("string", "文件或目录路径"))
                                        put("risk", prop("string", "风险等级: SAFE / CAUTION / DANGER"))
                                        put("reason", prop("string", "简明中文清理理由，说明它是什么及为什么可删"))
                                    }
                                )
                                put("required", JSONArray(listOf("path", "risk", "reason")))
                            }
                        )
                    }
                )
            },
            required = listOf("items")
        )
    )

    private fun fnSpec(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        put(
            "parameters",
            JSONObject().apply {
                put("type", "object")
                put("properties", properties)
                if (required.isNotEmpty()) {
                    put("required", JSONArray(required))
                }
            }
        )
    }

    private fun prop(type: String, description: String): JSONObject = JSONObject().apply {
        put("type", type)
        put("description", description)
    }

    fun describeToolAction(toolName: String, argsJson: String): String {
        val args = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        return when (toolName) {
            "get_storage_overview" -> "正在读取手机存储总览..."
            "list_directory" -> "正在查看目录 ${args.optString("path", "/")}..."
            "find_large_files" -> "正在检索大文件..."
            "find_duplicates" -> "正在检索重复文件..."
            "find_junk_candidates" -> "正在排查安装包与缓存垃圾..."
            "search_files" -> "正在搜索「${args.optString("query", "")}」..."
            "inspect_file_info" -> "正在检查 ${args.optString("path", "")}..."
            "get_app_storage_ranking" -> "正在分析各 App 空间占用..."
            "get_social_and_download_breakdown" -> "正在排查微信/QQ/录屏/下载专项占用..."
            "scan_android_data" -> "正在通过 Shizuku 深度排查 Android/data 隐藏垃圾..."
            "propose_cleanup_plan" -> "正在生成可视化清理建议清单..."
            else -> "正在执行 $toolName..."
        }
    }

    suspend fun execute(toolName: String, argsJson: String): ToolExecutionOutput {
        val args = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        return when (toolName) {
            "get_storage_overview" -> execStorageOverview()
            "list_directory" -> execListDirectory(args)
            "find_large_files" -> execFindLargeFiles(args)
            "find_duplicates" -> execFindDuplicates(args)
            "find_junk_candidates" -> execFindJunk(args)
            "search_files" -> execSearchFiles(args)
            "inspect_file_info" -> execInspectFile(args)
            "get_app_storage_ranking" -> execAppRanking(args)
            "get_social_and_download_breakdown" -> execSocialBreakdown(args)
            "scan_android_data" -> execScanAndroidData(args)
            "propose_cleanup_plan" -> execProposeCleanup(args)
            else -> ToolExecutionOutput(
                jsonResult = JSONObject().put("error", "Unknown tool: $toolName").toString(),
                traceArgsSummary = argsJson.take(60),
                traceResultSummary = "未知工具"
            )
        }
    }

    private fun resolveSandboxedFile(rawPath: String): File? {
        val root = scanner.getRootDirectory()
        val rootCanonical = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        val trimmed = rawPath.trim()
        val target = when {
            trimmed.isEmpty() || trimmed == "/" -> root
            trimmed.startsWith(rootCanonical) -> File(trimmed)
            trimmed.startsWith("/storage/emulated/0") -> File(trimmed)
            trimmed.startsWith("/") -> File(root, trimmed.removePrefix("/"))
            else -> File(root, trimmed)
        }
        val canonical = runCatching { target.canonicalPath }.getOrNull() ?: return null
        return if (canonical == rootCanonical || canonical.startsWith("$rootCanonical/")) {
            File(canonical)
        } else {
            null
        }
    }

    private fun execStorageOverview(): ToolExecutionOutput {
        val snapshot = snapshotProvider()
        val (total, free, used) = scanner.getDeviceStorageStats()
        val rootPath = scanner.getRootDirectory().absolutePath
        val out = JSONObject().apply {
            put("root_path", rootPath)
            put("total_size", FormatUtils.formatBytes(total))
            put("used_size", FormatUtils.formatBytes(used))
            put("free_size", FormatUtils.formatBytes(free))
            put("used_percent", if (total > 0) String.format(Locale.US, "%.1f%%", used * 100.0 / total) else "unknown")
            if (snapshot != null) {
                put("scanned_size", FormatUtils.formatBytes(snapshot.overview.scannedBytes))
                put("total_files", snapshot.overview.totalFiles)
                put("total_dirs", snapshot.overview.totalDirs)
                put("reclaimable_estimate", FormatUtils.formatBytes(snapshot.reclaimableEstimateBytes))
                val cats = JSONArray()
                snapshot.overview.categories.forEach { c ->
                    cats.put(
                        JSONObject()
                            .put("category", c.category.label)
                            .put("size", FormatUtils.formatBytes(c.totalBytes))
                            .put("count", c.fileCount)
                    )
                }
                put("categories", cats)
                val dirs = JSONArray()
                snapshot.topDirectories.take(15).forEach { d ->
                    dirs.put(
                        JSONObject()
                            .put("path", FormatUtils.shortenPath(d.path, rootPath))
                            .put("size", FormatUtils.formatBytes(d.sizeBytes))
                            .put("file_count", d.fileCount)
                    )
                }
                put("top_directories", dirs)
            } else {
                put("note", "尚未执行全盘深度扫描，仅返回系统容量统计；可调用 list_directory 实时浏览目录。")
            }
        }
        return ToolExecutionOutput(
            jsonResult = out.toString(),
            traceArgsSummary = "存储总览",
            traceResultSummary = "已用 ${FormatUtils.formatBytes(used)} / ${FormatUtils.formatBytes(total)}"
        )
    }

    private suspend fun execListDirectory(args: JSONObject): ToolExecutionOutput {
        val rawPath = args.optString("path", "/")
        val sortBy = args.optString("sort_by", "size")
        val limit = args.optInt("limit", 30).coerceIn(1, 60)
        val dir = resolveSandboxedFile(rawPath)
        val rootPath = scanner.getRootDirectory().absolutePath

        if (dir == null) {
            return ToolExecutionOutput(
                jsonResult = JSONObject().put("error", "目录超出允许访问范围: $rawPath").toString(),
                traceArgsSummary = rawPath,
                traceResultSummary = "不可访问"
            )
        }

        // Delegate Android/data & Android/obb listing to Shizuku privileged service when available
        val children = if (ShizukuManager.isRestrictedAndroidPath(dir.absolutePath)) {
            val shizukuItems = shizukuManager.listDirectory(dir.absolutePath)
            if (shizukuItems.isEmpty()) {
                return ToolExecutionOutput(
                    jsonResult = JSONObject().put(
                        "error",
                        "无法直接读取 ${FormatUtils.shortenPath(dir.absolutePath, rootPath)}（Android 11+ 受限目录）。请提示用户在「应用与深度」页开启 Shizuku 授权或使用 SAF 直达扫描。"
                    ).toString(),
                    traceArgsSummary = FormatUtils.shortenPath(dir.absolutePath, rootPath),
                    traceResultSummary = "需 Shizuku 授权"
                )
            }
            shizukuItems
        } else {
            if (!dir.exists() || !dir.isDirectory) {
                return ToolExecutionOutput(
                    jsonResult = JSONObject().put("error", "目录不存在或无权限访问: $rawPath").toString(),
                    traceArgsSummary = rawPath,
                    traceResultSummary = "目录不可访问"
                )
            }
            scanner.listDirectoryChildren(dir.absolutePath, snapshotProvider())
        }
        val sorted = when (sortBy.lowercase(Locale.US)) {
            "modified" -> children.sortedByDescending { it.lastModified }
            else -> children.sortedByDescending { it.sizeBytes }
        }
        val items = JSONArray()
        sorted.take(limit).forEach { node ->
            items.put(
                JSONObject().apply {
                    put("name", node.name)
                    put("path", FormatUtils.shortenPath(node.path, rootPath))
                    put("type", if (node.isDirectory) "dir" else "file")
                    put("size", FormatUtils.formatBytes(node.sizeBytes))
                    put("size_bytes", node.sizeBytes)
                    put("modified", FormatUtils.formatShortDate(node.lastModified))
                    if (node.isDirectory) put("file_count", node.fileCount)
                }
            )
        }
        val out = JSONObject().apply {
            put("directory", FormatUtils.shortenPath(dir.absolutePath, rootPath))
            put("total_children", children.size)
            put("returned", items.length())
            put("entries", items)
        }
        return ToolExecutionOutput(
            jsonResult = out.toString(),
            traceArgsSummary = FormatUtils.shortenPath(dir.absolutePath, rootPath),
            traceResultSummary = "共 ${children.size} 项"
        )
    }

    private fun execFindLargeFiles(args: JSONObject): ToolExecutionOutput {
        val minMb = args.optDouble("min_mb", 20.0).coerceAtLeast(1.0)
        val limit = args.optInt("limit", 25).coerceIn(1, 60)
        val prefix = args.optString("path_prefix", "").trim()
        val minBytes = (minMb * 1024 * 1024).toLong()
        val rootPath = scanner.getRootDirectory().absolutePath
        val snapshot = snapshotProvider()

        val candidates = if (snapshot != null) {
            snapshot.largeFiles
        } else {
            // Live quick walk fallback if snapshot not ready
            val live = mutableListOf<com.cleanmind.ai.model.FileNode>()
            scanner.getRootDirectory().walkTopDown().maxDepth(5).forEach { f ->
                if (f.isFile && f.length() >= minBytes && !f.absolutePath.contains(TrashManager.TRASH_DIR_NAME)) {
                    live.add(
                        com.cleanmind.ai.model.FileNode(
                            path = f.absolutePath,
                            name = f.name,
                            isDirectory = false,
                            sizeBytes = f.length(),
                            lastModified = f.lastModified(),
                            extension = f.extension
                        )
                    )
                }
            }
            live.sortedByDescending { it.sizeBytes }
        }

        val filtered = candidates.filter { node ->
            val shortPath = FormatUtils.shortenPath(node.path, rootPath)
            node.sizeBytes >= minBytes &&
                (prefix.isEmpty() || shortPath.startsWith(prefix, ignoreCase = true) || node.path.contains(prefix, ignoreCase = true))
        }.take(limit)

        val arr = JSONArray()
        filtered.forEach { f ->
            arr.put(
                JSONObject()
                    .put("path", FormatUtils.shortenPath(f.path, rootPath))
                    .put("name", f.name)
                    .put("size", FormatUtils.formatBytes(f.sizeBytes))
                    .put("size_bytes", f.sizeBytes)
                    .put("modified", FormatUtils.formatShortDate(f.lastModified))
                    .put("category", f.category.label)
            )
        }
        val out = JSONObject()
            .put("min_mb", minMb)
            .put("count", arr.length())
            .put("files", arr)

        return ToolExecutionOutput(
            jsonResult = out.toString(),
            traceArgsSummary = "≥${minMb.toInt()}MB" + if (prefix.isNotEmpty()) " @ $prefix" else "",
            traceResultSummary = "找到 ${arr.length()} 个大文件"
        )
    }

    private fun execFindDuplicates(args: JSONObject): ToolExecutionOutput {
        val minMb = args.optDouble("min_mb", 1.0).coerceAtLeast(0.1)
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        val minBytes = (minMb * 1024 * 1024).toLong()
        val snapshot = snapshotProvider()
        val rootPath = scanner.getRootDirectory().absolutePath

        if (snapshot == null) {
            return ToolExecutionOutput(
                jsonResult = JSONObject().put("note", "尚未完成全盘扫描，请先在概览页点击「开始扫描」以生成重复文件索引。").toString(),
                traceArgsSummary = "重复文件",
                traceResultSummary = "需先全盘扫描"
            )
        }

        val groups = snapshot.duplicates.filter { it.fileSize >= minBytes }.take(limit)
        val arr = JSONArray()
        groups.forEach { g ->
            val filesArr = JSONArray()
            g.files.forEach { f ->
                filesArr.put(
                    JSONObject()
                        .put("path", FormatUtils.shortenPath(f.path, rootPath))
                        .put("modified", FormatUtils.formatShortDate(f.lastModified))
                )
            }
            arr.put(
                JSONObject()
                    .put("file_size", FormatUtils.formatBytes(g.fileSize))
                    .put("reclaimable", FormatUtils.formatBytes(g.reclaimableBytes))
                    .put("copies", g.files.size)
                    .put("files", filesArr)
            )
        }
        val totalReclaimable = groups.sumOf { it.reclaimableBytes }
        val out = JSONObject()
            .put("group_count", arr.length())
            .put("total_reclaimable", FormatUtils.formatBytes(totalReclaimable))
            .put("groups", arr)

        return ToolExecutionOutput(
            jsonResult = out.toString(),
            traceArgsSummary = "≥${minMb}MB",
            traceResultSummary = "${arr.length()} 组，可省 ${FormatUtils.formatBytes(totalReclaimable)}"
        )
    }

    private fun execFindJunk(args: JSONObject): ToolExecutionOutput {
        val kindStr = args.optString("kind", "ALL").uppercase(Locale.US)
        val limit = args.optInt("limit", 30).coerceIn(1, 60)
        val snapshot = snapshotProvider()
        val rootPath = scanner.getRootDirectory().absolutePath

        if (snapshot == null) {
            return ToolExecutionOutput(
                jsonResult = JSONObject().put("note", "尚未完成全盘扫描，请提示用户先点击扫描或使用 list_directory 检查。").toString(),
                traceArgsSummary = kindStr,
                traceResultSummary = "需先全盘扫描"
            )
        }

        val targetKind = runCatching { JunkKind.valueOf(kindStr) }.getOrNull()
        val list = snapshot.junkCandidates
            .filter { targetKind == null || it.kind == targetKind }
            .take(limit)

        val arr = JSONArray()
        list.forEach { j ->
            arr.put(
                JSONObject()
                    .put("path", FormatUtils.shortenPath(j.path, rootPath))
                    .put("kind", j.kind.label)
                    .put("risk", j.risk.name)
                    .put("size", FormatUtils.formatBytes(j.sizeBytes))
                    .put("size_bytes", j.sizeBytes)
                    .put("reason", j.reason)
            )
        }
        val out = JSONObject()
            .put("count", arr.length())
            .put("total_size", FormatUtils.formatBytes(list.sumOf { it.sizeBytes }))
            .put("items", arr)

        return ToolExecutionOutput(
            jsonResult = out.toString(),
            traceArgsSummary = kindStr,
            traceResultSummary = "发现 ${arr.length()} 项候选"
        )
    }

    private fun execSearchFiles(args: JSONObject): ToolExecutionOutput {
        val query = args.optString("query", "").trim().lowercase(Locale.US)
        val ext = args.optString("extension", "").trim().lowercase(Locale.US).removePrefix(".")
        val limit = args.optInt("limit", 25).coerceIn(1, 50)
        val root = scanner.getRootDirectory()
        val rootPath = root.absolutePath

        val matches = mutableListOf<File>()
        var visited = 0
        root.walkTopDown().maxDepth(6).forEach { f ->
            visited++
            if (visited > 30000 || matches.size >= limit * 3) return@forEach
            if (f.absolutePath.contains(TrashManager.TRASH_DIR_NAME)) return@forEach
            val nameMatch = query.isEmpty() || f.name.lowercase(Locale.US).contains(query)
            val extMatch = ext.isEmpty() || (!f.isDirectory && f.extension.lowercase(Locale.US) == ext)
            if (nameMatch && extMatch && f != root) {
                matches.add(f)
            }
        }

        val sorted = matches.sortedByDescending { if (it.isFile) it.length() else 0L }.take(limit)
        val arr = JSONArray()
        sorted.forEach { f ->
            arr.put(
                JSONObject()
                    .put("path", FormatUtils.shortenPath(f.absolutePath, rootPath))
                    .put("type", if (f.isDirectory) "dir" else "file")
                    .put("size", FormatUtils.formatBytes(if (f.isFile) f.length() else 0L))
                    .put("modified", FormatUtils.formatShortDate(f.lastModified()))
            )
        }
        return ToolExecutionOutput(
            jsonResult = JSONObject().put("count", arr.length()).put("matches", arr).toString(),
            traceArgsSummary = "\"$query\"" + if (ext.isNotEmpty()) " .$ext" else "",
            traceResultSummary = "匹配 ${arr.length()} 项"
        )
    }

    private fun execInspectFile(args: JSONObject): ToolExecutionOutput {
        val rawPath = args.optString("path", "")
        val previewText = args.optBoolean("preview_text", false)
        val file = resolveSandboxedFile(rawPath)
        val rootPath = scanner.getRootDirectory().absolutePath

        if (file == null || !file.exists()) {
            return ToolExecutionOutput(
                jsonResult = JSONObject().put("error", "文件或目录不存在: $rawPath").toString(),
                traceArgsSummary = rawPath,
                traceResultSummary = "不存在"
            )
        }

        val out = JSONObject().apply {
            put("path", FormatUtils.shortenPath(file.absolutePath, rootPath))
            put("name", file.name)
            put("type", if (file.isDirectory) "dir" else "file")
            put("modified", FormatUtils.formatDateTime(file.lastModified()))
            put("protected_from_delete", trashManager.isProtectedPath(file.absolutePath))
            if (file.isDirectory) {
                val children = file.listFiles()
                put("direct_children_count", children?.size ?: 0)
                val cachedSize = snapshotProvider()?.dirSizes?.get(file.absolutePath)
                if (cachedSize != null) {
                    put("total_size", FormatUtils.formatBytes(cachedSize))
                }
            } else {
                put("size", FormatUtils.formatBytes(file.length()))
                put("extension", file.extension)
                if (previewText && file.length() <= 512 * 1024L) {
                    val snippet = runCatching {
                        file.inputStream().bufferedReader().use { reader ->
                            val chars = CharArray(800)
                            val read = reader.read(chars)
                            if (read > 0) String(chars, 0, read) else ""
                        }
                    }.getOrDefault("")
                    put("text_preview", snippet)
                }
            }
        }

        return ToolExecutionOutput(
            jsonResult = out.toString(),
            traceArgsSummary = FormatUtils.shortenPath(file.absolutePath, rootPath),
            traceResultSummary = if (file.isDirectory) "目录信息" else FormatUtils.formatBytes(file.length())
        )
    }

    private fun execAppRanking(args: JSONObject): ToolExecutionOutput {
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        val includeSystem = args.optBoolean("include_system", false)
        val apps = appsProvider()
        if (apps.isEmpty()) {
            return ToolExecutionOutput(
                jsonResult = JSONObject().put(
                    "note",
                    "暂无应用空间数据。用户需要在「应用」页面授予「使用情况访问权限(PACKAGE_USAGE_STATS)」并刷新。"
                ).toString(),
                traceArgsSummary = "Top $limit 应用",
                traceResultSummary = "未授权应用统计"
            )
        }

        val filtered = apps.filter { includeSystem || !it.isSystemApp }.take(limit)
        val arr = JSONArray()
        filtered.forEach { app ->
            arr.put(
                JSONObject()
                    .put("app_name", app.appName)
                    .put("package_name", app.packageName)
                    .put("total", FormatUtils.formatBytes(app.totalBytes))
                    .put("app_size", FormatUtils.formatBytes(app.appBytes))
                    .put("data_size", FormatUtils.formatBytes(app.dataBytes))
                    .put("cache_size", FormatUtils.formatBytes(app.cacheBytes))
            )
        }
        return ToolExecutionOutput(
            jsonResult = JSONObject().put("count", arr.length()).put("apps", arr).toString(),
            traceArgsSummary = "Top $limit 应用",
            traceResultSummary = "已分析 ${arr.length()} 个应用"
        )
    }

    private fun execSocialBreakdown(args: JSONObject): ToolExecutionOutput {
        val topPerBucket = args.optInt("top_files_per_bucket", 8).coerceIn(1, 20)
        val snapshot = snapshotProvider()
        val rootPath = scanner.getRootDirectory().absolutePath
        if (snapshot == null) {
            return ToolExecutionOutput(
                jsonResult = JSONObject().put("note", "尚未执行全盘扫描，请先在概览页扫描存储。").toString(),
                traceArgsSummary = "社交与下载专项",
                traceResultSummary = "需先全盘扫描"
            )
        }
        val arr = JSONArray()
        snapshot.socialBuckets.forEach { b ->
            val filesArr = JSONArray()
            b.files.take(topPerBucket).forEach { f ->
                filesArr.put(
                    JSONObject()
                        .put("path", FormatUtils.shortenPath(f.path, rootPath))
                        .put("name", f.name)
                        .put("size", FormatUtils.formatBytes(f.sizeBytes))
                        .put("modified", FormatUtils.formatShortDate(f.lastModified))
                )
            }
            arr.put(
                JSONObject()
                    .put("bucket", b.title)
                    .put("total_size", FormatUtils.formatBytes(b.totalBytes))
                    .put("file_count", b.fileCount)
                    .put("top_files", filesArr)
            )
        }
        val totalBytes = snapshot.socialBuckets.sumOf { it.totalBytes }
        return ToolExecutionOutput(
            jsonResult = JSONObject().put("buckets", arr).put("total_size", FormatUtils.formatBytes(totalBytes)).toString(),
            traceArgsSummary = "微信/QQ/录屏/下载",
            traceResultSummary = "${arr.length()} 类 · 共 ${FormatUtils.formatBytes(totalBytes)}"
        )
    }

    private suspend fun execScanAndroidData(args: JSONObject): ToolExecutionOutput {
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        val rootPath = scanner.getRootDirectory().absolutePath
        val cached = androidDataProvider()
        val result = cached ?: shizukuManager.scanAndroidData().getOrNull()

        if (result == null) {
            return ToolExecutionOutput(
                jsonResult = JSONObject().put(
                    "note",
                    "当前无法直扫 Android/data（Shizuku 状态：${shizukuManager.getStatus().label}）。请提示用户前往「应用与深度」页：1) 安装并开启 Shizuku 无线调试并授权给智清 AI（免 Root，Android 11-15 通用）；或 2) 使用该页的「SAF 直达 Android/data 子目录」按钮。"
                ).toString(),
                traceArgsSummary = "Android/data",
                traceResultSummary = shizukuManager.getStatus().label
            )
        }

        val pkgArr = JSONArray()
        result.packages.take(limit).forEach { p ->
            val cleanArr = JSONArray()
            p.cleanableDirs.forEach { cd ->
                cleanArr.put(
                    JSONObject()
                        .put("path", FormatUtils.shortenPath(cd.path, rootPath))
                        .put("size", FormatUtils.formatBytes(cd.sizeBytes))
                        .put("reason", cd.reason)
                )
            }
            pkgArr.put(
                JSONObject()
                    .put("app_name", p.appName)
                    .put("package", p.packageName)
                    .put("path", FormatUtils.shortenPath(p.path, rootPath))
                    .put("total_size", FormatUtils.formatBytes(p.totalBytes))
                    .put("cache_size", FormatUtils.formatBytes(p.cacheBytes))
                    .put("is_uninstalled_residual", p.isUninstalledResidual)
                    .put("cleanable_dirs", cleanArr)
            )
        }
        val largeArr = JSONArray()
        result.largeFiles.take(15).forEach { f ->
            largeArr.put(
                JSONObject()
                    .put("app_name", f.appName)
                    .put("path", FormatUtils.shortenPath(f.path, rootPath))
                    .put("size", FormatUtils.formatBytes(f.sizeBytes))
                    .put("in_cache", f.inCache)
            )
        }
        val out = JSONObject()
            .put("total_size", FormatUtils.formatBytes(result.totalBytes))
            .put("total_cache_size", FormatUtils.formatBytes(result.totalCacheBytes))
            .put("bugreports_path", result.bugreportsPath)
            .put("bugreports_size", FormatUtils.formatBytes(result.bugreportsBytes))
            .put("bugreports_count", result.bugreportsCount)
            .put("uninstalled_residual_count", result.uninstalledResiduals.size)
            .put("packages", pkgArr)
            .put("large_files", largeArr)

        return ToolExecutionOutput(
            jsonResult = out.toString(),
            traceArgsSummary = "Android/data",
            traceResultSummary = "总计 ${FormatUtils.formatBytes(result.totalBytes)}，缓存 ${FormatUtils.formatBytes(result.totalCacheBytes)}"
        )
    }

    private fun execProposeCleanup(args: JSONObject): ToolExecutionOutput {
        val itemsArr = args.optJSONArray("items") ?: JSONArray()
        val proposed = mutableListOf<CleanupItem>()
        val skipped = mutableListOf<String>()
        val androidData = androidDataProvider()

        for (i in 0 until itemsArr.length()) {
            val obj = itemsArr.optJSONObject(i) ?: continue
            val rawPath = obj.optString("path", "").trim()
            val riskStr = obj.optString("risk", "CAUTION").uppercase(Locale.US)
            val reason = obj.optString("reason", "AI 建议清理").trim()

            val isBugreports = rawPath.trimEnd('/') == com.cleanmind.ai.shizuku.AndroidDataUserService.BUGREPORTS_ROOT
            val file = if (isBugreports) File(rawPath) else resolveSandboxedFile(rawPath)
            if (file == null) {
                skipped.add("$rawPath (路径无效)")
                continue
            }
            if (!isBugreports && trashManager.isProtectedPath(file.absolutePath)) {
                skipped.add("$rawPath (受保护的核心目录)")
                continue
            }

            val isAndroidData = isBugreports || ShizukuManager.isRestrictedAndroidPath(file.absolutePath)
            if (!isAndroidData && !file.exists()) {
                skipped.add("$rawPath (路径不存在)")
                continue
            }

            val size = if (isBugreports) {
                androidData?.bugreportsBytes ?: 0L
            } else if (isAndroidData) {
                val matchedPkg = androidData?.packages?.firstOrNull { it.path == file.absolutePath }
                val matchedClean = androidData?.packages?.flatMap { it.cleanableDirs }?.firstOrNull { it.path == file.absolutePath }
                val matchedLarge = androidData?.largeFiles?.firstOrNull { it.path == file.absolutePath }
                matchedClean?.sizeBytes ?: matchedLarge?.sizeBytes ?: matchedPkg?.totalBytes ?: 0L
            } else if (file.isDirectory) {
                snapshotProvider()?.dirSizes?.get(file.absolutePath)
                    ?: file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            } else {
                file.length()
            }

            val isDir = if (isAndroidData) {
                androidData?.largeFiles?.none { it.path == file.absolutePath } ?: true
            } else {
                file.isDirectory
            }

            val matchedPkgRoot = if (isAndroidData) {
                androidData?.packages?.firstOrNull { it.path == file.absolutePath }
            } else {
                null
            }
            val isInstalledPkgRoot = matchedPkgRoot != null && !matchedPkgRoot.isUninstalledResidual
            val parsedRisk = runCatching { RiskLevel.valueOf(riskStr) }.getOrDefault(RiskLevel.CAUTION)
            val finalRisk = if (isInstalledPkgRoot) RiskLevel.DANGER else parsedRisk
            val finalReason = if (isInstalledPkgRoot) {
                "⚠️ 这是已安装应用(${matchedPkgRoot!!.appName})的完整数据目录，删除会清空应用数据/聊天记录！建议仅清理其 cache 子目录。原理由：$reason"
            } else {
                reason
            }
            proposed.add(
                CleanupItem(
                    path = file.absolutePath,
                    name = file.name,
                    sizeBytes = size,
                    isDirectory = isDir,
                    risk = finalRisk,
                    reason = finalReason,
                    source = CleanupSource.AI_AGENT,
                    selected = finalRisk == RiskLevel.SAFE
                )
            )
        }

        val totalSize = proposed.sumOf { it.sizeBytes }
        val resultJson = JSONObject().apply {
            put("accepted_count", proposed.size)
            put("estimated_reclaimable", FormatUtils.formatBytes(totalSize))
            if (skipped.isNotEmpty()) put("skipped", JSONArray(skipped))
            put("status", "清理建议卡片已推送给用户确认，未执行任何删除操作。")
        }

        return ToolExecutionOutput(
            jsonResult = resultJson.toString(),
            traceArgsSummary = "${itemsArr.length()} 项建议",
            traceResultSummary = "生成 ${proposed.size} 项 (${FormatUtils.formatBytes(totalSize)})",
            proposedItems = proposed
        )
    }
}
