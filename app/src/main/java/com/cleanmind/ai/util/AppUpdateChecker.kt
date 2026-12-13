package com.cleanmind.ai.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val hasUpdate: Boolean,
    val releasePageUrl: String,
    val apkDownloadUrl: String,
    val releaseNotes: String
)

class AppUpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * Checks GitHub Releases for a newer version.
     * Uses the web `/releases/latest` redirect first (never subject to GitHub API rate limits),
     * then optionally enriches release notes from the GitHub Releases API.
     */
    suspend fun checkForUpdate(currentVersion: String): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val latestPageReq = Request.Builder()
                .url(RELEASES_LATEST_WEB_URL)
                .header("User-Agent", "CleanMindAI-Android/$currentVersion")
                .head()
                .build()

            var tagFromRedirect: String? = null
            runCatching {
                client.newCall(latestPageReq).execute().use { resp ->
                    tagFromRedirect = extractTagFromUrl(resp.request.url.toString())
                }
            }

            var apiTag: String? = null
            var apiNotes = ""
            var apiApkUrl: String? = null

            runCatching {
                val apiReq = Request.Builder()
                    .url(RELEASES_LATEST_API_URL)
                    .header("User-Agent", "CleanMindAI-Android/$currentVersion")
                    .header("Accept", "application/vnd.github+json")
                    .get()
                    .build()
                client.newCall(apiReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = JSONObject(resp.body?.string().orEmpty())
                        apiTag = obj.optString("tag_name").takeIf { it.isNotBlank() }
                        apiNotes = obj.optString("body", "").trim()
                        val assets = obj.optJSONArray("assets")
                        if (assets != null) {
                            for (i in 0 until assets.length()) {
                                val a = assets.optJSONObject(i) ?: continue
                                val name = a.optString("name")
                                if (name.endsWith(".apk", ignoreCase = true)) {
                                    apiApkUrl = a.optString("browser_download_url")
                                    if (!name.contains("latest")) break
                                }
                            }
                        }
                    }
                }
            }

            val rawTag = apiTag ?: tagFromRedirect ?: error("无法获取最新版本号，请检查网络连接（可能需要代理访问 GitHub）")
            val latestVer = rawTag.removePrefix("v").removePrefix("V").trim()
            val hasUpdate = if (latestVer.equals("latest", ignoreCase = true)) {
                false
            } else {
                compareVersions(latestVer, currentVersion) > 0
            }

            val downloadUrl = apiApkUrl
                ?: "https://github.com/$REPO_SLUG/releases/download/$rawTag/CleanMindAI-latest.apk"

            UpdateInfo(
                currentVersion = currentVersion,
                latestVersion = if (latestVer.equals("latest", ignoreCase = true)) rawTag else "v$latestVer",
                hasUpdate = hasUpdate,
                releasePageUrl = "https://github.com/$REPO_SLUG/releases/latest",
                apkDownloadUrl = downloadUrl,
                releaseNotes = apiNotes.ifBlank { "点击下方按钮直接在浏览器下载最新 APK 安装包并覆盖更新。" }
            )
        }
    }

    companion object {
        const val REPO_SLUG = "wky32768/phone_ai_cleaning"
        const val RELEASES_LATEST_WEB_URL = "https://github.com/$REPO_SLUG/releases/latest"
        const val RELEASES_LATEST_API_URL = "https://api.github.com/repos/$REPO_SLUG/releases/latest"

        internal fun extractTagFromUrl(finalUrl: String): String? {
            val marker = "/releases/tag/"
            val idx = finalUrl.indexOf(marker)
            if (idx < 0) return null
            return finalUrl.substring(idx + marker.length)
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
                .takeIf { it.isNotBlank() }
        }

        internal fun compareVersions(a: String, b: String): Int {
            val partsA = a.removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
            val partsB = b.removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(partsA.size, partsB.size)
            for (i in 0 until maxLen) {
                val va = partsA.getOrElse(i) { 0 }
                val vb = partsB.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }
    }
}
