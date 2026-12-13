package com.cleanmind.ai.storage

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
import com.cleanmind.ai.model.AppStorageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PermissionHealth(
    val hasAllFilesAccess: Boolean,
    val hasUsageStatsAccess: Boolean,
    val isShizukuInstalled: Boolean,
    val androidVersionLabel: String
)

class AppStorageAnalyzer(private val context: Context) {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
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
        return mode == AppOpsManager.MODE_ALLOWED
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

    fun buildAppStorageDetailsIntent(packageName: String): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
    }

    fun buildShizukuLaunchOrDownloadIntent(): Intent {
        val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        return launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/zh-hans/"))
    }

    suspend fun loadAppStorageRanking(includeSystemApps: Boolean = false): List<AppStorageInfo> =
        withContext(Dispatchers.IO) {
            if (!hasUsageStatsPermission()) return@withContext emptyList()
            val pm = context.packageManager
            val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                ?: return@withContext emptyList()

            val packages = runCatching {
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
            }.getOrDefault(emptyList())

            val result = ArrayList<AppStorageInfo>(packages.size)
            val userHandle = Process.myUserHandle()

            for (appInfo in packages) {
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                if (!includeSystemApps && isSystem) continue

                runCatching {
                    val stats = statsManager.queryStatsForPackage(
                        StorageManager.UUID_DEFAULT,
                        appInfo.packageName,
                        userHandle
                    )
                    val label = pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() }
                        ?: appInfo.packageName
                    result.add(
                        AppStorageInfo(
                            packageName = appInfo.packageName,
                            appName = label,
                            appBytes = stats.appBytes,
                            dataBytes = stats.dataBytes,
                            cacheBytes = stats.cacheBytes,
                            isSystemApp = isSystem
                        )
                    )
                }
            }

            result.sortedByDescending { it.totalBytes }
        }
}
