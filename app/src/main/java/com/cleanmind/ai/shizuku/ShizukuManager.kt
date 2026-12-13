package com.cleanmind.ai.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.DocumentsContract
import com.cleanmind.ai.BuildConfig
import com.cleanmind.ai.model.AppStorageInfo
import com.cleanmind.ai.model.FileCategory
import com.cleanmind.ai.model.FileNode
import com.cleanmind.ai.storage.StorageScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

enum class ShizukuStatus(val label: String) {
    NOT_INSTALLED("未安装 Shizuku"),
    NOT_RUNNING("已安装，但未启动服务"),
    NEED_PERMISSION("服务运行中，待授权"),
    READY("已授权就绪（可直扫 Android/data & 全机缓存）")
}

data class AndroidDataCleanableDir(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val reason: String
)

data class AndroidDataPackageSummary(
    val packageName: String,
    val appName: String,
    val path: String,
    val totalBytes: Long,
    val cacheBytes: Long,
    val fileCount: Int,
    val isUninstalledResidual: Boolean,
    val cleanableDirs: List<AndroidDataCleanableDir>
)

data class AndroidDataLargeFile(
    val path: String,
    val name: String,
    val packageName: String,
    val appName: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val inCache: Boolean
)

data class AndroidDataScanResult(
    val rootDir: String,
    val totalBytes: Long,
    val totalCacheBytes: Long,
    val bugreportsPath: String,
    val bugreportsBytes: Long,
    val bugreportsCount: Int,
    val packages: List<AndroidDataPackageSummary>,
    val largeFiles: List<AndroidDataLargeFile>
) {
    val uninstalledResiduals: List<AndroidDataPackageSummary>
        get() = packages.filter { it.isUninstalledResidual }
}

data class TrimCachesResult(
    val ok: Boolean,
    val externalCacheFreedBytes: Long,
    val message: String
)

class ShizukuManager(private val context: Context) {

    @Volatile
    private var boundService: IAndroidDataService? = null

    private var activeConnection: ServiceConnection? = null

    private val userServiceArgs: Shizuku.UserServiceArgs
        get() = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, AndroidDataUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("android_data_service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

    fun isInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)
    }

    fun getStatus(): ShizukuStatus {
        if (!isInstalled()) return ShizukuStatus.NOT_INSTALLED
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return ShizukuStatus.NOT_RUNNING
        val granted = runCatching {
            if (Shizuku.isPreV11()) false
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) ShizukuStatus.READY else ShizukuStatus.NEED_PERMISSION
    }

    fun requestPermission(requestCode: Int = 10086) {
        runCatching {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
                Shizuku.requestPermission(requestCode)
            }
        }
    }

    private suspend fun ensureService(): IAndroidDataService? = withContext(Dispatchers.Main) {
        boundService?.takeIf { runCatching { it.asBinder().isBinderAlive }.getOrDefault(false) }?.let {
            return@withContext it
        }
        if (getStatus() != ShizukuStatus.READY) return@withContext null

        withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine<IAndroidDataService?> { cont ->
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        val stub = service?.let { IAndroidDataService.Stub.asInterface(it) }
                        boundService = stub
                        if (cont.isActive) cont.resume(stub)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        boundService = null
                    }
                }
                activeConnection = conn
                runCatching {
                    Shizuku.bindUserService(userServiceArgs, conn)
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    fun unbind() {
        runCatching {
            activeConnection?.let { Shizuku.unbindUserService(userServiceArgs, it, true) }
        }
        activeConnection = null
        boundService = null
    }

    suspend fun scanAndroidData(rootDir: String = ANDROID_DATA_ROOT): Result<AndroidDataScanResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val service = ensureService()
                    ?: error("无法连接 Shizuku 服务，请确认 Shizuku 正在运行并已授权给「智清 AI」。")
                val rawJson = service.scanAndroidData(rootDir)
                val obj = JSONObject(rawJson)
                if (obj.has("error")) error(obj.getString("error"))

                val pm = context.packageManager
                val pkgArr = obj.optJSONArray("packages") ?: JSONArray()
                val packages = ArrayList<AndroidDataPackageSummary>(pkgArr.length())
                val appNameCache = HashMap<String, Pair<String, Boolean>>()

                fun resolveApp(pkgName: String): Pair<String, Boolean> {
                    return appNameCache.getOrPut(pkgName) {
                        runCatching {
                            val info = pm.getApplicationInfo(pkgName, 0)
                            val label = pm.getApplicationLabel(info)?.toString()?.takeIf { it.isNotBlank() } ?: pkgName
                            label to false
                        }.getOrElse {
                            val friendly = KNOWN_PACKAGE_LABELS[pkgName] ?: pkgName
                            "$friendly (已卸载残留)" to true
                        }
                    }
                }

                for (i in 0 until pkgArr.length()) {
                    val p = pkgArr.getJSONObject(i)
                    val pkgName = p.getString("packageName")
                    val (label, isResidual) = resolveApp(pkgName)
                    val cArr = p.optJSONArray("cleanableDirs") ?: JSONArray()
                    val cleanDirs = List(cArr.length()) { idx ->
                        val c = cArr.getJSONObject(idx)
                        AndroidDataCleanableDir(
                            path = c.getString("path"),
                            name = c.getString("name"),
                            sizeBytes = c.optLong("sizeBytes", 0L),
                            reason = c.optString("reason", "缓存目录")
                        )
                    }
                    packages.add(
                        AndroidDataPackageSummary(
                            packageName = pkgName,
                            appName = label,
                            path = p.getString("path"),
                            totalBytes = p.optLong("totalBytes", 0L),
                            cacheBytes = p.optLong("cacheBytes", 0L),
                            fileCount = p.optInt("fileCount", 0),
                            isUninstalledResidual = isResidual,
                            cleanableDirs = cleanDirs
                        )
                    )
                }

                val largeArr = obj.optJSONArray("largeFiles") ?: JSONArray()
                val largeFiles = ArrayList<AndroidDataLargeFile>(largeArr.length())
                for (i in 0 until largeArr.length()) {
                    val f = largeArr.getJSONObject(i)
                    val pkgName = f.optString("packageName", "")
                    val (label, _) = resolveApp(pkgName)
                    largeFiles.add(
                        AndroidDataLargeFile(
                            path = f.getString("path"),
                            name = f.getString("name"),
                            packageName = pkgName,
                            appName = label,
                            sizeBytes = f.optLong("sizeBytes", 0L),
                            lastModified = f.optLong("lastModified", 0L),
                            inCache = f.optBoolean("inCache", false)
                        )
                    )
                }

                AndroidDataScanResult(
                    rootDir = rootDir,
                    totalBytes = obj.optLong("totalBytes", 0L),
                    totalCacheBytes = obj.optLong("totalCacheBytes", 0L),
                    bugreportsPath = obj.optString("bugreportsPath", AndroidDataUserService.BUGREPORTS_ROOT),
                    bugreportsBytes = obj.optLong("bugreportsBytes", 0L),
                    bugreportsCount = obj.optInt("bugreportsCount", 0),
                    packages = packages.sortedByDescending { it.totalBytes },
                    largeFiles = largeFiles.sortedByDescending { it.sizeBytes }
                )
            }
        }

    suspend fun trimAllAppCaches(): Result<TrimCachesResult> = withContext(Dispatchers.IO) {
        runCatching {
            val service = ensureService()
                ?: error("请先授权 Shizuku，即可一键清空全机所有 App 缓存（免 Root）")
            val raw = service.trimAllAppCaches()
            val obj = JSONObject(raw)
            val ok = obj.optBoolean("ok", false)
            if (!ok && obj.has("error")) error(obj.getString("error"))
            TrimCachesResult(
                ok = ok,
                externalCacheFreedBytes = obj.optLong("externalCacheFreedBytes", 0L),
                message = obj.optString("output", "已完成全机系统缓存清理")
            )
        }
    }

    suspend fun loadAppRankingViaDiskStats(includeSystemApps: Boolean): List<AppStorageInfo> =
        withContext(Dispatchers.IO) {
            val service = ensureService() ?: return@withContext emptyList()
            val raw = runCatching { service.getDiskStatsAppRanking() }.getOrNull() ?: return@withContext emptyList()
            val pm = context.packageManager
            runCatching {
                val arr = JSONArray(raw)
                val out = ArrayList<AppStorageInfo>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val pkg = o.optString("packageName")
                    if (pkg.isBlank()) continue
                    val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                    val isPureSystem = info != null &&
                        (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (info.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    val hasLauncher = runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
                    if (!includeSystemApps && isPureSystem && !hasLauncher) continue
                    if (!includeSystemApps && (pkg.startsWith("com.android.") || pkg.startsWith("android."))) continue

                    val label = info?.let {
                        runCatching { pm.getApplicationLabel(it)?.toString() }.getOrNull()
                    }?.takeIf { it.isNotBlank() } ?: KNOWN_PACKAGE_LABELS[pkg] ?: pkg

                    out.add(
                        AppStorageInfo(
                            packageName = pkg,
                            appName = label,
                            appBytes = o.optLong("appBytes", 0L),
                            dataBytes = o.optLong("dataBytes", 0L),
                            cacheBytes = o.optLong("cacheBytes", 0L),
                            isSystemApp = isPureSystem
                        )
                    )
                }
                out.sortedByDescending { it.totalBytes }
            }.getOrDefault(emptyList())
        }

    suspend fun listDirectory(dirPath: String): List<FileNode> = withContext(Dispatchers.IO) {
        val service = ensureService() ?: return@withContext emptyList()
        val raw = runCatching { service.listDirectory(dirPath) }.getOrNull() ?: return@withContext emptyList()
        runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                val name = o.getString("name")
                val isDir = o.optBoolean("isDirectory", false)
                val ext = if (!isDir && name.contains('.')) name.substringAfterLast('.') else ""
                FileNode(
                    path = o.getString("path"),
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = o.optLong("sizeBytes", 0L),
                    lastModified = o.optLong("lastModified", 0L),
                    fileCount = o.optInt("fileCount", 1),
                    extension = ext,
                    category = if (isDir) FileCategory.OTHER else StorageScanner.classifyFile(ext, o.getString("path"))
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun deletePath(path: String): Long = withContext(Dispatchers.IO) {
        val service = ensureService() ?: return@withContext -1L
        runCatching { service.deletePath(path) }.getOrDefault(-1L)
    }

    companion object {
        const val ANDROID_DATA_ROOT = "/storage/emulated/0/Android/data"
        const val ANDROID_OBB_ROOT = "/storage/emulated/0/Android/obb"

        fun isRestrictedAndroidPath(path: String): Boolean {
            return path.startsWith("$ANDROID_DATA_ROOT/") || path == ANDROID_DATA_ROOT ||
                path.startsWith("$ANDROID_OBB_ROOT/") || path == ANDROID_OBB_ROOT ||
                path == AndroidDataUserService.BUGREPORTS_ROOT ||
                path.startsWith("${AndroidDataUserService.BUGREPORTS_ROOT}/")
        }

        fun buildSafAndroidDataInitialUri(subPackage: String? = null): Uri? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
            val docId = if (subPackage.isNullOrBlank()) {
                "primary:Android/data"
            } else {
                "primary:Android/data/$subPackage"
            }
            return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
        }

        val POPULAR_ANDROID_DATA_TARGETS = listOf(
            "Android/data 根目录" to null,
            "小米相册 (miui.gallery)" to "com.miui.gallery",
            "微信 (com.tencent.mm)" to "com.tencent.mm",
            "QQ (com.tencent.mobileqq)" to "com.tencent.mobileqq",
            "QQ音乐 (qqmusic)" to "com.tencent.qqmusic",
            "哔哩哔哩 (tv.danmaku.bili)" to "tv.danmaku.bili",
            "抖音 (aweme)" to "com.ss.android.ugc.aweme",
            "小红书 (xhs)" to "com.xingin.xhs"
        )

        private val KNOWN_PACKAGE_LABELS = mapOf(
            "com.tencent.mm" to "微信",
            "com.tencent.mobileqq" to "QQ",
            "com.miui.gallery" to "小米相册",
            "com.miui.systemAdSolution" to "小米系统广告组件",
            "tv.danmaku.bili" to "哔哩哔哩",
            "com.ss.android.ugc.aweme" to "抖音",
            "com.xingin.xhs" to "小红书",
            "com.smile.gifmaker" to "快手",
            "com.zhihu.android" to "知乎",
            "com.taobao.taobao" to "淘宝",
            "com.jingdong.app.mall" to "京东",
            "com.sankuai.meituan" to "美团",
            "com.dianping.v1" to "大众点评",
            "com.eg.android.AlipayGphone" to "支付宝",
            "com.netease.cloudmusic" to "网易云音乐",
            "com.tencent.qqmusic" to "QQ音乐",
            "com.kugou.android.lite" to "酷狗概念版",
            "com.baidu.netdisk" to "百度网盘",
            "com.quark.browser" to "夸克浏览器",
            "com.alibaba.android.rimet" to "钉钉",
            "com.max.xiaoheihe" to "小黑盒",
            "com.taptap" to "TapTap",
            "com.autonavi.minimap" to "高德地图",
            "com.tencent.weread" to "微信读书",
            "com.miHoYo.Yuanshen" to "原神",
            "com.tencent.jkchess" to "金铲铲之战",
            "com.tencent.tmgp.sgame" to "王者荣耀",
            "org.telegram.messenger" to "Telegram"
        )
    }
}
