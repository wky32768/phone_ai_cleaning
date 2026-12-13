package com.cleanmind.ai

import com.cleanmind.ai.ai.VisionPhotoCleaner
import com.cleanmind.ai.model.FileCategory
import com.cleanmind.ai.model.VisionVerdict
import com.cleanmind.ai.storage.StorageScanner
import com.cleanmind.ai.util.FormatUtils
import org.junit.Assert.assertEquals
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
}
