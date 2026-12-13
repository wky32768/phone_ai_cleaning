package com.cleanmind.ai.storage

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.cleanmind.ai.model.AppStorageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PermissionHealth(
    val hasAllFilesAccess: Boolean,
    val hasUsageStatsAccess: Boolean,
    val isShizukuInstalled: Boolean,
    val androidVersionLabel: String
)

data class AppRankingResult(
    val apps: List<AppStorageInfo>,
    val totalDiscoveredPackages: Int,
    val hasFullStatsAccess: Boolean,
    val usedApkFallbackCount: Int,
    val diagnosticHint: String?
)

class AppStorageAnalyzer(private val context: Context) {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val readOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readOk && writeOk
        }
    }

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        val opAllowed = if (appOps != null) {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } else {
            false
        }
        if (opAllowed) return true

        // Some OEM ROMs return MODE_DEFAULT even when StorageStatsManager works; verify directly
        val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            ?: return false
        return runCatching {
            statsManager.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                context.packageName,
                Process.myUserHandle()
            )
            true
        }.getOrDefault(false)
    }

    fun isShizukuInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)
    }

    fun getPermissionHealth(): PermissionHealth {
        return PermissionHealth(
            hasAllFilesAccess = hasAllFilesAccess(),
            hasUsageStatsAccess = hasUsageStatsPermission(),
            isShizukuInstalled = isShizukuInstalled(),
            androidVersionLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        )
    }

    fun buildAllFilesAccessIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            }.getOrElse {
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    fun buildUsageStatsIntent(): Intent {
        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    }

    fun buildSelfAppPermissionsIntent(): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    fun buildAppStorageDetailsIntent(packageName: String): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
    }

    fun buildShizukuLaunchOrDownloadIntent(): Intent {
        val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        return launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/zh-hans/"))
    }

    /**
     * Discovers installed apps robustly across stock Android and Chinese OEM ROMs (MIUI/HyperOS/ColorOS/OriginOS/HarmonyOS).
     * Never silently returns empty: merges getInstalledApplications + launcher Intent discovery + APK size fallback.
     */
    suspend fun loadAppStorageRanking(includeSystemApps: Boolean = false): AppRankingResult =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            val hasUsage = hasUsageStatsPermission()
            val userHandle = Process.myUserHandle()

            // Source 1: getInstalledApplications
            val appMap = LinkedHashMap<String, ApplicationInfo>()
            runCatching {
                pm.getInstalledApplications(PackageManager.GET_META_DATA).forEach { info ->
                    appMap[info.packageName] = info
                }
            }

            // Source 2: Launcher activities (works on some OEMs even when getInstalledApplications is restricted)
            runCatching {
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val resolved = pm.queryIntentActivities(launcherIntent, 0)
                for (ri in resolved) {
                    val info = ri.activityInfo?.applicationInfo ?: continue
                    appMap.putIfAbsent(info.packageName, info)
                }
            }

            val totalDiscovered = appMap.size
            val result = ArrayList<AppStorageInfo>(appMap.size)
            var fallbackCount = 0
            var securityFailures = 0

            for (appInfo in appMap.values) {
                val isPureSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                val hasLaunchIcon = pm.getLaunchIntentForPackage(appInfo.packageName) != null

                // In user-apps mode, include user-installed apps AND launchable updated/preinstalled apps
                if (!includeSystemApps && isPureSystem && !hasLaunchIcon) continue
                if (!includeSystemApps && isPureSystem && appInfo.packageName.startsWith("com.android.")) continue

                val label = runCatching {
                    pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                }.getOrNull() ?: appInfo.packageName

                var appBytes = 0L
                var dataBytes = 0L
                var cacheBytes = 0L
                var usedStatsOk = false

                if (hasUsage && statsManager != null) {
                    runCatching {
                        val stats = statsManager.queryStatsForPackage(
                            StorageManager.UUID_DEFAULT,
                            appInfo.packageName,
                            userHandle
                        )
                        appBytes = stats.appBytes
                        dataBytes = stats.dataBytes
                        cacheBytes = stats.cacheBytes
                        usedStatsOk = true
                    }.onFailure { err ->
                        if (err is SecurityException) securityFailures++
                    }
                }

                if (!usedStatsOk) {
                    fallbackCount++
                    appBytes = runCatching {
                        val src = appInfo.sourceDir
                        if (!src.isNullOrBlank()) File(src).length() else 0L
                    }.getOrDefault(0L)
                }

                result.add(
                    AppStorageInfo(
                        packageName = appInfo.packageName,
                        appName = label,
                        appBytes = appBytes,
                        dataBytes = dataBytes,
                        cacheBytes = cacheBytes,
                        isSystemApp = isPureSystem
                    )
                )
            }

            val sorted = result.sortedByDescending { it.totalBytes }
            val diagnostic = when {
                totalDiscovered <= 3 ->
                    "检测到系统仅返回了 $totalDiscovered 个应用！小米/红米(HyperOS/MIUI)、OPPO、vivo、华为手机默认限制「获取应用列表」隐私权限，请点下方「打开本应用权限页」开启「获取应用列表」后返回即可看到全部 App。"
                !hasUsage ->
                    "当前仅按安装包体积估算（数据/缓存显示为 0）。请开启上方「应用使用情况访问权限」以查看每个 App 真实的数据和缓存大小。"
                securityFailures > 0 && fallbackCount == result.size ->
                    "系统拒绝了应用空间读取（SecurityException），请重新开关一次「使用情况访问权限」后再点刷新。"
                else -> null
            }

            AppRankingResult(
                apps = sorted,
                totalDiscoveredPackages = totalDiscovered,
                hasFullStatsAccess = hasUsage && securityFailures == 0,
                usedApkFallbackCount = fallbackCount,
                diagnosticHint = diagnostic
            )
        }
}
