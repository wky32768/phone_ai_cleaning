package com.cleanmind.ai.shizuku

import androidx.annotation.Keep
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell process (uid=2000) to inspect and clean
 * /storage/emulated/0/Android/data, /Android/obb, system bugreports, and global app caches
 * on Android 11-15 without Root.
 *
 * Includes 30+ battle-tested hidden junk rules validated on real Android 14 Xiaomi hardware.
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
            val seenCleanPaths = HashSet<String>()

            fun addCleanable(target: File, displayName: String, sizeBytes: Long, reason: String) {
                if (sizeBytes < 1024 * 1024L) return
                if (!seenCleanPaths.add(target.absolutePath)) return
                cleanableList.add(
                    JSONObject()
                        .put("path", target.absolutePath)
                        .put("name", displayName)
                        .put("sizeBytes", sizeBytes)
                        .put("reason", reason)
                )
            }

            // Special case: MIUI system ad cache whole package
            if (pkgName == "com.miui.systemAdSolution") {
                val sz = computeDirSize(pkgDir)
                addCleanable(pkgDir, "系统广告缓存", sz, "小米系统广告缓存目录，可直接清理")
            }

            // Direct standard cache dir inside Android/data/<pkg>/cache
            val directCache = File(pkgDir, "cache")
            if (directCache.exists() && directCache.isDirectory) {
                val cSize = computeDirSize(directCache)
                addCleanable(directCache, "cache", cSize, "应用标准外部缓存目录，清理后可自动重建")
            }

            // Walk package subtree with symlink guard and detect battle-tested non-standard junk folders
            val visited = HashSet<String>()
            fun walk(dir: File, depth: Int, inCacheOrLog: Boolean) {
                if (depth > 6) return
                val canon = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                if (!visited.add(canon)) return
                val children = dir.listFiles() ?: return

                val nameLower = dir.name.lowercase(Locale.US)
                val knownReason = KNOWN_SUBDIR_REASONS[nameLower]
                    ?: if (nameLower.startsWith("cache_sql_")) "高德地图渲染临时缓存，可安全清理" else null
                val isJunkFolder = inCacheOrLog || knownReason != null || nameLower in CACHE_LOG_DIR_NAMES

                if (!inCacheOrLog && depth in 1..4 && knownReason != null && dir != directCache) {
                    val subSize = computeDirSize(dir)
                    addCleanable(dir, dir.name, subSize, knownReason)
                }

                for (child in children) {
                    if (child.isDirectory) {
                        walk(child, depth + 1, isJunkFolder)
                    } else if (child.isFile) {
                        val sz = child.length()
                        pkgTotal += sz
                        pkgFileCount++
                        val ext = child.extension.lowercase(Locale.US)
                        val fnameLower = child.name.lowercase(Locale.US)

                        if (isJunkFolder || ext in LOG_EXTS || fnameLower.startsWith("persist_log")) {
                            pkgCache += sz
                        }

                        // Detect hidden APK installers or giant log files dropped directly inside Android/data/<pkg>/files/
                        if (!isJunkFolder && depth in 1..3) {
                            if (ext == "apk" && sz >= 5L * 1024 * 1024) {
                                addCleanable(child, child.name, sz, "隐藏在应用目录里的旧版 APK 安装包，可直接清理")
                            } else if ((ext in LOG_EXTS || fnameLower.startsWith("persist_log")) && sz >= 5L * 1024 * 1024) {
                                addCleanable(child, child.name, sz, "隐藏的大体积调试日志文件，可直接清理")
                            }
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

        // Scan hidden Android shell bugreports (/data/user_de/0/com.android.shell/files/bugreports)
        val bugreportsDir = File(BUGREPORTS_ROOT)
        var bugreportsBytes = 0L
        var bugreportsCount = 0
        if (bugreportsDir.exists() && bugreportsDir.isDirectory) {
            bugreportsDir.listFiles()?.forEach { f ->
                if (f.isFile) {
                    bugreportsBytes += f.length()
                    bugreportsCount++
                }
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
            .put("bugreportsPath", BUGREPORTS_ROOT)
            .put("bugreportsBytes", bugreportsBytes)
            .put("bugreportsCount", bugreportsCount)
            .put("packageCount", pkgArray.length())
            .put("packages", pkgArray)
            .put("largeFiles", largeArr)
            .toString()
    }

    override fun listDirectory(dirPath: String): String {
        val dir = File(dirPath)
        if (!isAllowedPath(dir.absolutePath, allowRoot = true) || !dir.exists() || !dir.isDirectory) {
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

    /**
     * Best-effort recursive deletion that accounts for Android 14 FUSE 0700 locked subdirs:
     * deletes every writable file/subdir and returns exact freed bytes instead of failing everything.
     */
    override fun deletePath(targetPath: String): Long {
        val file = File(targetPath)
        val isBugreportsRoot = targetPath.trimEnd('/') == BUGREPORTS_ROOT
        if (!isBugreportsRoot && !isAllowedPath(file.absolutePath, allowRoot = false)) {
            return -1L
        }
        if (!file.exists()) return 0L

        if (isBugreportsRoot) {
            var freed = 0L
            file.listFiles()?.forEach { child ->
                freed += deleteBestEffort(child)
            }
            return freed
        }

        return deleteBestEffort(file)
    }

    override fun trimAllAppCaches(): String {
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", "pm trim-caches 999999999999 2>&1"))
            val out = proc.inputStream.bufferedReader().readText().trim()
            val exitCode = proc.waitFor()
            // Also sweep standard external /Android/data/*/cache contents safely
            var externalFreed = 0L
            val dataDir = File("/storage/emulated/0/Android/data")
            dataDir.listFiles()?.forEach { pkgDir ->
                val cacheDir = File(pkgDir, "cache")
                if (cacheDir.exists() && cacheDir.isDirectory) {
                    cacheDir.listFiles()?.forEach { child ->
                        externalFreed += deleteBestEffort(child)
                    }
                }
            }
            JSONObject()
                .put("ok", exitCode == 0)
                .put("output", out)
                .put("externalCacheFreedBytes", externalFreed)
                .toString()
        }.getOrElse { err ->
            JSONObject().put("ok", false).put("error", err.message ?: "trim-caches failed").toString()
        }
    }

    /**
     * Parses `dumpsys diskstats` from shell uid=2000 to retrieve exact App/Data/Cache sizes
     * for all installed packages even on OEM ROMs (MIUI/HyperOS/ColorOS/OriginOS) that restrict PackageManager.
     */
    override fun getDiskStatsAppRanking(): String {
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("dumpsys", "diskstats"))
            val txt = proc.inputStream.bufferedReader().readText()
            proc.waitFor()

            fun extractArray(prefix: String): JSONArray? {
                val line = txt.lineSequence().firstOrNull { it.startsWith(prefix) } ?: return null
                val jsonStr = line.removePrefix(prefix).trim()
                return runCatching { JSONArray(jsonStr) }.getOrNull()
            }

            val pkgs = extractArray("Package Names:") ?: return JSONArray().toString()
            val apps = extractArray("App Sizes:") ?: return JSONArray().toString()
            val data = extractArray("App Data Sizes:") ?: return JSONArray().toString()
            val cache = extractArray("Cache Sizes:") ?: return JSONArray().toString()

            val count = minOf(pkgs.length(), apps.length(), data.length(), cache.length())
            val list = ArrayList<JSONObject>(count)
            for (i in 0 until count) {
                val a = apps.optLong(i, 0L)
                val d = data.optLong(i, 0L)
                val c = cache.optLong(i, 0L)
                if (a + d + c <= 0L) continue
                list.add(
                    JSONObject()
                        .put("packageName", pkgs.optString(i))
                        .put("appBytes", a)
                        .put("dataBytes", d)
                        .put("cacheBytes", c)
                )
            }
            list.sortByDescending { it.optLong("appBytes") + it.optLong("dataBytes") + it.optLong("cacheBytes") }
            val result = JSONArray()
            list.take(250).forEach { result.put(it) }
            result.toString()
        }.getOrDefault(JSONArray().toString())
    }

    private fun deleteBestEffort(target: File): Long {
        if (!target.exists()) return 0L
        if (target.isFile) {
            val sz = target.length()
            return if (runCatching { target.delete() }.getOrDefault(false)) sz else 0L
        }
        var freed = 0L
        val children = target.listFiles()
        if (children != null) {
            for (child in children) {
                freed += deleteBestEffort(child)
            }
        }
        runCatching { target.delete() }
        return freed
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

    private fun isAllowedPath(path: String, allowRoot: Boolean): Boolean {
        val canon = runCatching { File(path).canonicalPath }.getOrDefault(path).trimEnd('/')
        if (canon == BUGREPORTS_ROOT || canon.startsWith("$BUGREPORTS_ROOT/")) return true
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
        const val BUGREPORTS_ROOT = "/data/user_de/0/com.android.shell/files/bugreports"

        private val CACHE_LOG_DIR_NAMES = setOf(
            "cache", "caches", "image_cache", "imagecache", "video_cache", "videocache",
            "diskcache", "httpcache", "webviewcache", "adcache", "splashad", "logs", "log",
            "xlog", "mainlog", "msflogs", "debug_log", "hellologretrieve", "temp", "tmp",
            "crash", "tombstones", "thumbnails", ".thumbnails", ".apollocache", "rescache",
            "live_photo_netcache", "local_image_cache", "hbplayercache"
        )

        // Battle-tested non-standard hidden junk folder dictionary validated on real Android 14 hardware
        private val KNOWN_SUBDIR_REASONS = mapOf(
            "gallery_disk_cache" to "小米相册缩略图磁盘缓存（绝不删原图，打开相册自动按需重建）",
            "multi_image_disk_cache" to "小米相册多图预览缓存（不删原图，可安全清理）",
            "datatransport" to "QQ 音乐在线听歌临时流缓存（不影响歌单与收藏）",
            "res_platform" to "QQ 音乐皮肤/动效/彩蛋资源缓存（不含本地歌曲）",
            "down_c" to "酷狗在线听歌临时缓存",
            "xcdn_apk" to "钉钉隐藏的旧版升级安装包（APK），可直接清理",
            "self-upgrade" to "应用自升级残留安装包目录，可直接清理",
            "nebuladownload" to "银行/小程序旧版离线资源缓存包",
            "wxanewfiles" to "微信小程序临时缓存文件（不碰任何聊天记录）",
            "web_preload_image" to "微信公众号网页预加载图片缓存（不碰聊天记录）",
            "textstatus" to "好友微信状态临时背景缓存（不碰聊天记录）",
            "msflogs" to "QQ 网络层调试日志文件，可直接清理",
            "wxminiapp" to "QQ 内置小程序临时缓存（不碰聊天记录）",
            "amap" to "第三方 App 偷塞的高德地图 SDK 缓存，可安全清理",
            "babel_amapcn" to "淘宝内置高德地图 SDK 缓存，可安全清理",
            "httpcache" to "应用网络请求缓存目录，可安全清理",
            "hbplayercache" to "小黑盒视频播放器缓存，可安全清理",
            "cmsvideo" to "应用商店宣传视频缓存，可直接清理",
            "rescache" to "小红书资源与动图缓存，可安全清理",
            "live_photo_netcache" to "实况图网络缓存，可安全清理",
            "local_image_cache" to "本地图片缓存，可安全清理",
            "raw_swift_data" to "应用临时缓存数据，可安全清理",
            ".apollocache" to "浏览器内核缓存目录，可安全清理",
            "sandbox" to "支付宝小程序沙盒临时缓存",
            "emojifiles" to "应用活动贴纸与表情资源缓存",
            "xlog" to "应用运行日志文件 (xlog)，可直接清理",
            "mainlog" to "应用主日志文件，可直接清理",
            "debug_log" to "应用调试日志文件，可直接清理",
            "hellologretrieve" to "哈啰出行日志缓存，可直接清理",
            "log" to "应用运行日志目录，可直接清理",
            "logs" to "应用运行日志目录，可直接清理",
            "imagecache" to "应用图片缓存目录，可安全清理",
            "videocache" to "应用视频缓存目录，可安全清理",
            "adcache" to "开屏与信息流广告缓存，可直接清理",
            "splashad" to "开屏广告缓存，可直接清理",
            "thumbnails" to "缩略图缓存目录，可安全清理"
        )

        private val LOG_EXTS = setOf("log", "xlog", "clog", "tmp", "temp", "dmp", "bak", "cache")
    }
}
