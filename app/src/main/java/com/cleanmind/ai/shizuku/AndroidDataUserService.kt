package com.cleanmind.ai.shizuku

import androidx.annotation.Keep
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell process (uid=2000) to inspect and clean
 * /storage/emulated/0/Android/data and /storage/emulated/0/Android/obb on Android 11-15 without Root.
 */
@Keep
class AndroidDataUserService : IAndroidDataService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun scanAndroidData(rootDir: String): String {
        val dataDir = File(rootDir)
        if (!dataDir.exists() || !dataDir.isDirectory) {
            return JSONObject().put("error", "目录不存在: $rootDir").toString()
        }

        val pkgDirs = dataDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        val pkgList = ArrayList<JSONObject>()
        val largeFiles = ArrayList<JSONObject>()
        var grandTotalBytes = 0L
        var grandCacheBytes = 0L

        for (pkgDir in pkgDirs) {
            val pkgName = pkgDir.name
            var pkgTotal = 0L
            var pkgCache = 0L
            var pkgFileCount = 0
            val cleanableList = ArrayList<JSONObject>()

            // Direct cache dir inside Android/data/<pkg>/cache
            val directCache = File(pkgDir, "cache")
            if (directCache.exists() && directCache.isDirectory) {
                val cSize = computeDirSize(directCache)
                if (cSize > 0L) {
                    cleanableList.add(
                        JSONObject()
                            .put("path", directCache.absolutePath)
                            .put("name", "cache")
                            .put("sizeBytes", cSize)
                            .put("reason", "应用标准外部缓存目录，清理后可自动重建")
                    )
                }
            }

            // Walk package subtree with symlink guard
            val visited = HashSet<String>()
            fun walk(dir: File, depth: Int, inCacheOrLog: Boolean) {
                if (depth > 8) return
                val canon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                if (!visited.add(canon)) return
                val children = dir.listFiles() ?: return

                val nameLower = dir.name.lowercase(Locale.US)
                val isJunkFolder = inCacheOrLog || nameLower in CACHE_LOG_DIR_NAMES

                if (!inCacheOrLog && depth in 2..4 && nameLower in EXTRA_CLEANABLE_SUBDIRS) {
                    val subSize = computeDirSize(dir)
                    if (subSize >= 2L * 1024 * 1024) {
                        cleanableList.add(
                            JSONObject()
                                .put("path", dir.absolutePath)
                                .put("name", dir.name)
                                .put("sizeBytes", subSize)
                                .put("reason", "应用内缓存/日志目录 (${dir.name})，通常可安全清理")
                        )
                    }
                }

                for (child in children) {
                    if (child.isDirectory) {
                        walk(child, depth + 1, isJunkFolder)
                    } else if (child.isFile) {
                        val sz = child.length()
                        pkgTotal += sz
                        pkgFileCount++
                        if (isJunkFolder || child.extension.lowercase(Locale.US) in LOG_EXTS) {
                            pkgCache += sz
                        }
                        if (sz >= 20L * 1024 * 1024) {
                            largeFiles.add(
                                JSONObject()
                                    .put("path", child.absolutePath)
                                    .put("name", child.name)
                                    .put("packageName", pkgName)
                                    .put("sizeBytes", sz)
                                    .put("lastModified", child.lastModified())
                                    .put("inCache", isJunkFolder)
                            )
                        }
                    }
                }
            }

            walk(pkgDir, 0, false)
            grandTotalBytes += pkgTotal
            grandCacheBytes += pkgCache

            if (pkgTotal > 0L || pkgFileCount > 0) {
                val cleanableDirs = JSONArray()
                cleanableList.sortedByDescending { it.optLong("sizeBytes", 0L) }.take(12).forEach {
                    cleanableDirs.put(it)
                }
                pkgList.add(
                    JSONObject()
                        .put("packageName", pkgName)
                        .put("path", pkgDir.absolutePath)
                        .put("totalBytes", pkgTotal)
                        .put("cacheBytes", pkgCache)
                        .put("fileCount", pkgFileCount)
                        .put("lastModified", pkgDir.lastModified())
                        .put("cleanableDirs", cleanableDirs)
                )
            }
        }

        // Cap IPC payload size well under Android Binder's 1MB TransactionTooLargeException limit
        val pkgArray = JSONArray()
        pkgList.sortedByDescending { it.optLong("totalBytes", 0L) }.take(80).forEach {
            pkgArray.put(it)
        }

        val topLarge = largeFiles.sortedByDescending { it.optLong("sizeBytes", 0L) }.take(50)
        val largeArr = JSONArray()
        topLarge.forEach { largeArr.put(it) }

        return JSONObject()
            .put("rootDir", rootDir)
            .put("totalBytes", grandTotalBytes)
            .put("totalCacheBytes", grandCacheBytes)
            .put("packageCount", pkgArray.length())
            .put("packages", pkgArray)
            .put("largeFiles", largeArr)
            .toString()
    }

    override fun listDirectory(dirPath: String): String {
        val dir = File(dirPath)
        if (!isAllowedAndroidDataPath(dir.absolutePath, allowRoot = true) || !dir.exists() || !dir.isDirectory) {
            return JSONArray().toString()
        }
        val children = dir.listFiles() ?: return JSONArray().toString()
        val list = children.map { child ->
            val size = if (child.isDirectory) computeDirSize(child, maxDepth = 5) else child.length()
            JSONObject()
                .put("path", child.absolutePath)
                .put("name", child.name)
                .put("isDirectory", child.isDirectory)
                .put("sizeBytes", size)
                .put("lastModified", child.lastModified())
                .put("fileCount", if (child.isDirectory) (child.listFiles()?.size ?: 0) else 1)
        }.sortedByDescending { it.optLong("sizeBytes", 0L) }

        val arr = JSONArray()
        list.take(150).forEach { arr.put(it) }
        return arr.toString()
    }

    override fun deletePath(targetPath: String): Long {
        val file = File(targetPath)
        if (!isAllowedAndroidDataPath(file.absolutePath, allowRoot = false)) {
            return -1L
        }
        if (!file.exists()) return 0L
        val size = computeDirSize(file, maxDepth = 12)
        val ok = runCatching {
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        }.getOrDefault(false)
        return if (ok) size else -1L
    }

    private fun computeDirSize(file: File, maxDepth: Int = 8): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        var visitedCount = 0
        fun walk(d: File, depth: Int) {
            if (depth > maxDepth || visitedCount > 15000) return
            val children = d.listFiles() ?: return
            for (c in children) {
                visitedCount++
                if (c.isFile) total += c.length() else if (c.isDirectory) walk(c, depth + 1)
            }
        }
        walk(file, 0)
        return total
    }

    private fun isAllowedAndroidDataPath(path: String, allowRoot: Boolean): Boolean {
        val canon = runCatching { File(path).canonicalPath }.getOrDefault(path).trimEnd('/')
        val allowedRoots = listOf(
            "/storage/emulated/0/Android/data",
            "/storage/emulated/0/Android/obb",
            "/sdcard/Android/data",
            "/sdcard/Android/obb"
        )
        for (root in allowedRoots) {
            if (allowRoot && canon == root) return true
            if (canon.startsWith("$root/") && canon.length > root.length + 1) return true
        }
        return false
    }

    companion object {
        private val CACHE_LOG_DIR_NAMES = setOf(
            "cache", "caches", "image_cache", "imagecache", "video_cache", "videocache",
            "diskcache", "httpcache", "webviewcache", "adcache", "splashad", "logs", "log",
            "xlog", "temp", "tmp", "crash", "tombstones", "thumbnails", ".thumbnails"
        )
        private val EXTRA_CLEANABLE_SUBDIRS = setOf(
            "xlog", "log", "logs", "imagecache", "videocache", "adcache", "splashad",
            "temp", "tmp", "crash", "webviewcache", "httpcache", "diskcache", "thumbnails"
        )
        private val LOG_EXTS = setOf("log", "xlog", "tmp", "temp", "dmp", "bak", "cache")
    }
}
