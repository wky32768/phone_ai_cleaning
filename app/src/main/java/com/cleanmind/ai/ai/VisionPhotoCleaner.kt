package com.cleanmind.ai.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.cleanmind.ai.model.AiConfig
import com.cleanmind.ai.model.FileNode
import com.cleanmind.ai.model.VisionAnalysisItem
import com.cleanmind.ai.model.VisionVerdict
import com.cleanmind.ai.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.max

class VisionPhotoCleaner(
    private val llmClient: LlmClient
) {

    suspend fun analyzePhotos(
        config: AiConfig,
        photos: List<FileNode>,
        modeDescription: String,
        onProgress: (completed: Int, total: Int, status: String) -> Unit
    ): Result<List<VisionAnalysisItem>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!config.isConfigured) {
                error("请先在右上角「设置」中配置支持多模态视觉的 AI 模型（如 Gemini 2.5 Flash、GPT-4o-mini、Qwen-VL）。")
            }
            if (photos.isEmpty()) {
                error("当前分组没有可分析的图片。")
            }

            val results = mutableListOf<VisionAnalysisItem>()
            val batchSize = 5
            val batches = photos.chunked(batchSize)
            var completed = 0

            for ((batchIdx, batch) in batches.withIndex()) {
                coroutineContext.ensureActive()
                onProgress(completed, photos.size, "正在压缩并发送第 ${batchIdx + 1}/${batches.size} 批图片给视觉模型...")

                val payloads = mutableListOf<VisionImagePayload>()
                val validFiles = mutableListOf<FileNode>()

                for (node in batch) {
                    val b64 = encodeThumbnailBase64(File(node.path), maxDim = 512, jpegQuality = 72)
                    if (b64 != null) {
                        val idx = validFiles.size
                        validFiles.add(node)
                        payloads.add(
                            VisionImagePayload(
                                base64Jpeg = b64,
                                caption = "图片[$idx]: 文件名=${node.name}, 体积=${FormatUtils.formatBytes(node.sizeBytes)}, 时间=${FormatUtils.formatDateTime(node.lastModified)}"
                            )
                        )
                    }
                }

                if (payloads.isEmpty()) {
                    completed += batch.size
                    continue
                }

                val userPrompt = """
                    当前分析场景：$modeDescription
                    共 ${validFiles.size} 张图片，编号从 0 到 ${validFiles.lastIndex}。
                    请逐张判断每张图是否建议清理，严格返回 JSON 数组（不要输出任何额外说明或 Markdown 代码块之外的文字）：
                    [
                      {
                        "index": 0,
                        "verdict": "DELETE_RECOMMENDED" | "REVIEW_CAREFULLY" | "KEEP",
                        "tag": "简短标签，如 验证码截图 / 快递单截图 / 糊片误拍 / 重复连拍 / 聊天废图 / 重要人像 / 证件票据 / 风景原图",
                        "reason": "15-30字中文理由"
                      }
                    ]
                """.trimIndent()

                val rawText = llmClient.callVisionBatch(
                    config = config,
                    systemPrompt = VISION_SYSTEM_PROMPT,
                    userPrompt = userPrompt,
                    images = payloads
                )

                val parsedMap = parseVisionJson(rawText)
                validFiles.forEachIndexed { idx, fileNode ->
                    val entry = parsedMap[idx]
                    if (entry != null) {
                        results.add(
                            VisionAnalysisItem(
                                file = fileNode,
                                verdict = entry.first,
                                tag = entry.second,
                                reason = entry.third,
                                selected = entry.first == VisionVerdict.DELETE_RECOMMENDED
                            )
                        )
                    } else {
                        results.add(
                            VisionAnalysisItem(
                                file = fileNode,
                                verdict = VisionVerdict.REVIEW_CAREFULLY,
                                tag = "需人工确认",
                                reason = "模型未返回该图明确结论，建议手动查看",
                                selected = false
                            )
                        )
                    }
                }

                completed += batch.size
                onProgress(completed, photos.size, "已分析 $completed / ${photos.size} 张")
            }

            results.sortedBy {
                when (it.verdict) {
                    VisionVerdict.DELETE_RECOMMENDED -> 0
                    VisionVerdict.REVIEW_CAREFULLY -> 1
                    VisionVerdict.KEEP -> 2
                }
            }
        }
    }

    private fun encodeThumbnailBase64(file: File, maxDim: Int, jpegQuality: Int): String? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            val srcW = opts.outWidth
            val srcH = opts.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var inSampleSize = 1
            while (max(srcW / inSampleSize, srcH / inSampleSize) > maxDim * 2) {
                inSampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
            val scale = maxDim.toFloat() / max(decoded.width, decoded.height).toFloat()
            val finalBmp = if (scale < 1f) {
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val baos = ByteArrayOutputStream()
            finalBmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
            finalBmp.recycle()
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    companion object {
        private val VISION_SYSTEM_PROMPT = """
            你是手机相册智能清理助手，负责帮助用户筛选出占空间的无用截图、模糊废片、误拍黑屏/口袋照和重复连拍。
            判断原则（保守、宁缺毋滥）：
            - DELETE_RECOMMENDED：明显过时的临时截图（验证码、支付成功页、快递取件码、临时聊天碎片、外卖订单、广告弹窗）、严重模糊/过曝/全黑误拍照、同一批连拍中构图更差或眨眼的冗余张。
            - REVIEW_CAREFULLY：内容可能有参考价值的截图（攻略、账单、资料摘录）、普通风景或相似照片但不确定用户偏好。
            - KEEP：清晰的人像/家人朋友合影、宠物照、身份证/证件/合同/发票/密码备忘、高质量旅行纪念照。
            请始终输出合法的纯 JSON 数组。
        """.trimIndent()

        internal fun parseVisionJson(rawText: String): Map<Int, Triple<VisionVerdict, String, String>> {
            val cleaned = rawText
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val startIdx = cleaned.indexOf('[')
            val endIdx = cleaned.lastIndexOf(']')
            if (startIdx == -1 || endIdx <= startIdx) return emptyMap()

            val jsonSlice = cleaned.substring(startIdx, endIdx + 1)
            val result = HashMap<Int, Triple<VisionVerdict, String, String>>()
            runCatching {
                val arr = JSONArray(jsonSlice)
                for (i in 0 until arr.length()) {
                    val obj: JSONObject = arr.optJSONObject(i) ?: continue
                    val idx = obj.optInt("index", -1)
                    if (idx < 0) continue
                    val verdictStr = obj.optString("verdict", "REVIEW_CAREFULLY").uppercase(Locale.US)
                    val verdict = when {
                        verdictStr.contains("DELETE") -> VisionVerdict.DELETE_RECOMMENDED
                        verdictStr.contains("KEEP") -> VisionVerdict.KEEP
                        else -> VisionVerdict.REVIEW_CAREFULLY
                    }
                    val tag = obj.optString("tag", "照片").ifBlank { "照片" }
                    val reason = obj.optString("reason", "AI 已完成识别").ifBlank { "AI 已完成识别" }
                    result[idx] = Triple(verdict, tag, reason)
                }
            }
            return result
        }
    }
}
