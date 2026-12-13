package com.cleanmind.ai

import com.cleanmind.ai.ai.LlmClient
import com.cleanmind.ai.ai.VisionPhotoCleaner
import com.cleanmind.ai.model.FileCategory
import com.cleanmind.ai.model.VisionVerdict
import com.cleanmind.ai.shizuku.ShizukuManager
import com.cleanmind.ai.storage.StorageScanner
import com.cleanmind.ai.util.AppUpdateChecker
import com.cleanmind.ai.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test
    fun formatBytesFormatsExpectedUnits() {
        assertEquals("0 B", FormatUtils.formatBytes(0))
        assertEquals("512 B", FormatUtils.formatBytes(512))
        assertEquals("1.00 KB", FormatUtils.formatBytes(1024))
        assertEquals("1.50 MB", FormatUtils.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", FormatUtils.formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun shortenPathStripsStorageRoot() {
        assertEquals("/", FormatUtils.shortenPath("/storage/emulated/0", "/storage/emulated/0"))
        assertEquals("/Download/test.apk", FormatUtils.shortenPath("/storage/emulated/0/Download/test.apk", "/storage/emulated/0"))
    }

    @Test
    fun classifyFileIdentifiesCommonTypes() {
        assertEquals(FileCategory.APK, StorageScanner.classifyFile("apk"))
        assertEquals(FileCategory.VIDEO, StorageScanner.classifyFile("MP4"))
        assertEquals(FileCategory.IMAGE, StorageScanner.classifyFile("jpeg"))
        assertEquals(FileCategory.ARCHIVE, StorageScanner.classifyFile("zip"))
        assertEquals(FileCategory.CACHE_LOG, StorageScanner.classifyFile("log"))
        assertEquals(FileCategory.DOCUMENT, StorageScanner.classifyFile("pdf"))
    }

    @Test
    fun parseVisionJsonHandlesMarkdownCodeFence() {
        val sample = """
            ```json
            [
              {"index": 0, "verdict": "DELETE_RECOMMENDED", "tag": "验证码截图", "reason": "过期的短信验证码截图"},
              {"index": 1, "verdict": "KEEP", "tag": "家人合影", "reason": "清晰的人物合影建议保留"},
              {"index": 2, "verdict": "REVIEW_CAREFULLY", "tag": "资料截图", "reason": "包含文字笔记，请人工确认"}
            ]
            ```
        """.trimIndent()

        val parsed = VisionPhotoCleaner.parseVisionJson(sample)
        assertEquals(3, parsed.size)
        assertEquals(VisionVerdict.DELETE_RECOMMENDED, parsed[0]?.first)
        assertEquals("验证码截图", parsed[0]?.second)
        assertEquals(VisionVerdict.KEEP, parsed[1]?.first)
        assertEquals(VisionVerdict.REVIEW_CAREFULLY, parsed[2]?.first)
        assertTrue(parsed[2]?.third?.contains("人工确认") == true)
    }

    @Test
    fun parseOpenAiModelsFiltersNonChatModels() {
        val raw = """
            {
              "data": [
                {"id": "gpt-4o-mini"},
                {"id": "text-embedding-3-small"},
                {"id": "whisper-1"},
                {"id": "deepseek-chat"},
                {"id": "models/gemini-2.5-flash"}
              ]
            }
        """.trimIndent()

        val models = LlmClient.parseOpenAiModelsJson(raw)
        assertEquals(listOf("deepseek-chat", "gemini-2.5-flash", "gpt-4o-mini"), models)
        assertFalse(models.contains("whisper-1"))
    }

    @Test
    fun parseGeminiModelsFiltersGenerateContent() {
        val raw = """
            {
              "models": [
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-2.5-pro", "supportedGenerationMethods": ["generateContent", "countTokens"]}
              ]
            }
        """.trimIndent()

        val models = LlmClient.parseGeminiModelsJson(raw)
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"), models)
    }

    @Test
    fun openAiEndpointBuildersSupportV1Fallback() {
        assertEquals(
            listOf("https://my-proxy.com/models", "https://my-proxy.com/v1/models"),
            LlmClient.buildOpenAiModelsEndpoints("https://my-proxy.com")
        )
        assertEquals(
            listOf("https://api.openai.com/v1/models"),
            LlmClient.buildOpenAiModelsEndpoints("https://api.openai.com/v1/chat/completions")
        )
        assertEquals(
            listOf("https://my-proxy.com/chat/completions", "https://my-proxy.com/v1/chat/completions"),
            LlmClient.buildOpenAiChatEndpoints("https://my-proxy.com/")
        )
    }

    @Test
    fun updateCheckerComparesVersionsAndExtractsTags() {
        assertTrue(AppUpdateChecker.compareVersions("1.2.0", "1.1.0") > 0)
        assertTrue(AppUpdateChecker.compareVersions("v1.10.0", "1.2.0") > 0)
        assertEquals(0, AppUpdateChecker.compareVersions("v1.2.0", "1.2.0"))
        assertTrue(AppUpdateChecker.compareVersions("1.0.0", "1.2.0") < 0)
        assertEquals(
            "v1.2.0",
            AppUpdateChecker.extractTagFromUrl("https://github.com/wky32768/phone_ai_cleaning/releases/tag/v1.2.0")
        )
    }

    @Test
    fun socialBucketAndAndroidDataPathClassificationWorks() {
        assertEquals("wechat", StorageScanner.classifySocialBucket("/storage/emulated/0/Download/WeiXin/report.pdf"))
        assertEquals("qq", StorageScanner.classifySocialBucket("/storage/emulated/0/Tencent/QQfile_recv/demo.zip"))
        assertEquals("screenrecord", StorageScanner.classifySocialBucket("/storage/emulated/0/DCIM/ScreenRecorder/rec.mp4"))
        assertEquals("short_video", StorageScanner.classifySocialBucket("/storage/emulated/0/Movies/Bilibili/v1.mp4"))
        assertEquals("downloads", StorageScanner.classifySocialBucket("/storage/emulated/0/Download/file.apk"))

        assertTrue(ShizukuManager.isRestrictedAndroidPath("/storage/emulated/0/Android/data/com.tencent.mm/cache"))
        assertTrue(ShizukuManager.isRestrictedAndroidPath("/storage/emulated/0/Android/obb/com.game.foo"))
        assertFalse(ShizukuManager.isRestrictedAndroidPath("/storage/emulated/0/Download/a.apk"))
    }
}
