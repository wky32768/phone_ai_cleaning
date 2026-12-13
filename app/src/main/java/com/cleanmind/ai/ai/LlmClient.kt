package com.cleanmind.ai.ai

import com.cleanmind.ai.model.AiConfig
import com.cleanmind.ai.model.AiProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class LlmTurnResponse(
    val textContent: String,
    val toolCalls: List<LlmToolCall>
)

data class VisionImagePayload(
    val base64Jpeg: String,
    val caption: String
)

class LlmClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Fetches the list of available models from the configured provider after the user fills
     * Base URL and API Key, so they can pick models from a selector instead of typing IDs manually.
     */
    suspend fun fetchAvailableModels(config: AiConfig): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = config.baseUrl.trim()
            val apiKey = config.apiKey.trim()
            if (baseUrl.isBlank()) error("请先填写 API 地址 (Base URL)")
            if (apiKey.isBlank()) error("请先填写 API Key")

            when (config.providerType) {
                AiProviderType.OPENAI_COMPAT -> fetchOpenAiModels(baseUrl, apiKey)
                AiProviderType.GEMINI_NATIVE -> fetchGeminiModels(baseUrl, apiKey)
            }
        }
    }

    private fun fetchOpenAiModels(baseUrl: String, apiKey: String): List<String> {
        val candidates = buildOpenAiModelsEndpoints(baseUrl)
        var lastError = ""

        for (url in candidates) {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val models = parseOpenAiModelsJson(body)
                    if (models.isNotEmpty()) return models
                    lastError = "接口返回成功但未解析到模型列表"
                } else {
                    lastError = extractErrorMessage(body).ifBlank { "HTTP ${resp.code}: ${resp.message}" }
                    if (resp.code != 404) {
                        error("拉取模型列表失败 ($lastError)")
                    }
                }
            }
        }
        error("拉取模型列表失败 ($lastError)")
    }

    private fun fetchGeminiModels(baseUrl: String, apiKey: String): List<String> {
        val clean = baseUrl.trimEnd('/')
        val url = "$clean/v1beta/models?key=$apiKey&pageSize=100"
        val req = Request.Builder().url(url).get().build()

        val rawBody = httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val err = extractErrorMessage(body).ifBlank { "HTTP ${resp.code}: ${resp.message}" }
                error("拉取 Gemini 模型列表失败 ($err)")
            }
            body
        }
        val models = parseGeminiModelsJson(rawBody)
        if (models.isEmpty()) error("未获取到支持对话的 Gemini 模型")
        return models
    }

    suspend fun testConnection(config: AiConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!config.isConfigured) error("请先填写 API 地址、API Key 并选择模型")
            val response = when (config.providerType) {
                AiProviderType.OPENAI_COMPAT -> {
                    val messages = JSONArray().put(
                        JSONObject().put("role", "user").put("content", "请只回复：连接成功")
                    )
                    callOpenAiChat(config, config.modelName, messages, tools = null)
                }
                AiProviderType.GEMINI_NATIVE -> {
                    val contents = JSONArray().put(
                        JSONObject().put("role", "user").put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", "请只回复：连接成功"))
                        )
                    )
                    callGeminiGenerate(config, config.modelName, systemInstruction = null, contents = contents, functionDeclarations = null)
                }
            }
            response.textContent.ifBlank { "连接成功（模型返回空文本）" }
        }
    }

    suspend fun callOpenAiChat(
        config: AiConfig,
        model: String,
        messages: JSONArray,
        tools: JSONArray?
    ): LlmTurnResponse = withContext(Dispatchers.IO) {
        val bodyObj = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.3)
            if (tools != null && tools.length() > 0) {
                put("tools", tools)
                put("tool_choice", "auto")
            }
        }
        val payload = bodyObj.toString()
        val endpoints = buildOpenAiChatEndpoints(config.baseUrl)
        var rawBody: String? = null
        var lastError = ""

        for (url in endpoints) {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${config.apiKey.trim()}")
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val str = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    rawBody = str
                } else {
                    val errMsg = extractErrorMessage(str).ifBlank { "HTTP ${resp.code}: ${resp.message}" }
                    lastError = errMsg
                    if (resp.code != 404) {
                        val toolHint = if (tools != null && (errMsg.contains("tool", ignoreCase = true) || errMsg.contains("function", ignoreCase = true))) {
                            "\n（提示：当前模型可能不支持工具调用，请在设置中换一个支持 Function Calling 的模型）"
                        } else {
                            ""
                        }
                        error("API 请求失败 ($errMsg)$toolHint")
                    }
                }
            }
            if (rawBody != null) break
        }

        val bodyText = rawBody ?: error("API 请求失败 ($lastError)")
        val root = JSONObject(bodyText)
        val choices = root.optJSONArray("choices") ?: error("API 响应缺少 choices 字段")
        if (choices.length() == 0) error("API 返回空 choices")
        val msg = choices.getJSONObject(0).getJSONObject("message")

        val content = extractOpenAiMessageContent(msg)

        val toolCalls = mutableListOf<LlmToolCall>()
        val tcArr = msg.optJSONArray("tool_calls")
        if (tcArr != null) {
            for (i in 0 until tcArr.length()) {
                val tc = tcArr.getJSONObject(i)
                val fn = tc.getJSONObject("function")
                val rawArgs = fn.opt("arguments")
                val argsString = when (rawArgs) {
                    is JSONObject -> rawArgs.toString()
                    is String -> rawArgs.ifBlank { "{}" }
                    else -> "{}"
                }
                toolCalls.add(
                    LlmToolCall(
                        id = tc.optString("id", "call_$i"),
                        name = fn.getString("name"),
                        argumentsJson = argsString
                    )
                )
            }
        }

        LlmTurnResponse(textContent = content.trim(), toolCalls = toolCalls)
    }

    suspend fun callGeminiGenerate(
        config: AiConfig,
        model: String,
        systemInstruction: String?,
        contents: JSONArray,
        functionDeclarations: JSONArray?
    ): LlmTurnResponse = withContext(Dispatchers.IO) {
        val base = config.baseUrl.trimEnd('/')
        val cleanModel = model.removePrefix("models/")
        val url = "$base/v1beta/models/$cleanModel:generateContent?key=${config.apiKey.trim()}"

        val bodyObj = JSONObject().apply {
            if (!systemInstruction.isNullOrBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
            }
            put("contents", contents)
            if (functionDeclarations != null && functionDeclarations.length() > 0) {
                put(
                    "tools",
                    JSONArray().put(
                        JSONObject().put("functionDeclarations", functionDeclarations)
                    )
                )
            }
            put("generationConfig", JSONObject().put("temperature", 0.3))
        }

        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(bodyObj.toString().toRequestBody(jsonMediaType))
            .build()

        val rawBody = httpClient.newCall(request).execute().use { resp ->
            val str = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = extractErrorMessage(str).ifBlank { "HTTP ${resp.code}: ${resp.message}" }
                error("Gemini API 请求失败 ($errMsg)")
            }
            str
        }

        val root = JSONObject(rawBody)
        val candidates = root.optJSONArray("candidates") ?: error("Gemini 响应缺少 candidates")
        if (candidates.length() == 0) error("Gemini 返回空 candidates")
        val contentObj = candidates.getJSONObject(0).optJSONObject("content") ?: JSONObject()
        val parts = contentObj.optJSONArray("parts") ?: JSONArray()

        val textSb = StringBuilder()
        val toolCalls = mutableListOf<LlmToolCall>()
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            if (part.has("text")) {
                textSb.append(part.optString("text", ""))
            }
            if (part.has("functionCall")) {
                val fc = part.getJSONObject("functionCall")
                val argsObj = fc.optJSONObject("args") ?: JSONObject()
                toolCalls.add(
                    LlmToolCall(
                        id = "gemini_call_${System.currentTimeMillis()}_$i",
                        name = fc.getString("name"),
                        argumentsJson = argsObj.toString()
                    )
                )
            }
        }
        LlmTurnResponse(textContent = textSb.toString().trim(), toolCalls = toolCalls)
    }

    suspend fun callVisionBatch(
        config: AiConfig,
        systemPrompt: String,
        userPrompt: String,
        images: List<VisionImagePayload>
    ): String = withContext(Dispatchers.IO) {
        val model = config.visionModelName.ifBlank { config.modelName }
        when (config.providerType) {
            AiProviderType.OPENAI_COMPAT -> {
                val contentParts = JSONArray()
                contentParts.put(JSONObject().put("type", "text").put("text", userPrompt))
                images.forEach { img ->
                    contentParts.put(JSONObject().put("type", "text").put("text", img.caption))
                    contentParts.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put(
                                "image_url",
                                JSONObject()
                                    .put("url", "data:image/jpeg;base64,${img.base64Jpeg}")
                                    .put("detail", "low")
                            )
                    )
                }
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", contentParts))
                callOpenAiChat(config, model, messages, tools = null).textContent
            }
            AiProviderType.GEMINI_NATIVE -> {
                val parts = JSONArray()
                parts.put(JSONObject().put("text", userPrompt))
                images.forEach { img ->
                    parts.put(JSONObject().put("text", img.caption))
                    parts.put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject()
                                .put("mimeType", "image/jpeg")
                                .put("data", img.base64Jpeg)
                        )
                    )
                }
                val contents = JSONArray().put(
                    JSONObject().put("role", "user").put("parts", parts)
                )
                callGeminiGenerate(config, model, systemInstruction = systemPrompt, contents = contents, functionDeclarations = null).textContent
            }
        }
    }

    private fun extractOpenAiMessageContent(msg: JSONObject): String {
        val raw = msg.opt("content")
        val text = when (raw) {
            is String -> raw
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val part = raw.optJSONObject(i) ?: continue
                    val t = part.optString("text", "")
                    if (t.isNotEmpty()) append(t)
                }
            }
            else -> ""
        }
        if (text.isNotBlank()) return text
        // Fallback for reasoning-only relays
        return msg.optString("reasoning_content", "")
    }

    private fun extractErrorMessage(body: String): String {
        return runCatching {
            val obj = JSONObject(body)
            val err = obj.optJSONObject("error")
            err?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: body.take(200)
        }.getOrDefault(body.take(200))
    }

    companion object {
        internal fun buildOpenAiChatEndpoints(baseUrl: String): List<String> {
            val clean = baseUrl.trim().trimEnd('/')
            if (clean.endsWith("/chat/completions")) return listOf(clean)
            val primary = "$clean/chat/completions"
            val needsV1Fallback = !clean.endsWith("/v1") && !clean.endsWith("/openai") && !clean.contains("/v1/")
            return if (needsV1Fallback) listOf(primary, "$clean/v1/chat/completions") else listOf(primary)
        }

        internal fun buildOpenAiModelsEndpoints(baseUrl: String): List<String> {
            val clean = baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions").trimEnd('/')
            val primary = "$clean/models"
            val needsV1Fallback = !clean.endsWith("/v1") && !clean.endsWith("/openai") && !clean.contains("/v1/")
            return if (needsV1Fallback) listOf(primary, "$clean/v1/models") else listOf(primary)
        }

        internal fun parseOpenAiModelsJson(rawJson: String): List<String> {
            val result = LinkedHashSet<String>()
            runCatching {
                val root = JSONObject(rawJson)
                val data = root.optJSONArray("data") ?: root.optJSONArray("models")
                if (data != null) {
                    for (i in 0 until data.length()) {
                        val item = data.opt(i)
                        val id = when (item) {
                            is JSONObject -> item.optString("id").ifBlank { item.optString("name") }
                            is String -> item
                            else -> ""
                        }.trim().removePrefix("models/")
                        if (id.isNotBlank() && !isNonChatModel(id)) {
                            result.add(id)
                        }
                    }
                }
            }
            return result.sorted()
        }

        internal fun parseGeminiModelsJson(rawJson: String): List<String> {
            val result = LinkedHashSet<String>()
            runCatching {
                val root = JSONObject(rawJson)
                val models = root.optJSONArray("models") ?: return emptyList()
                for (i in 0 until models.length()) {
                    val obj = models.optJSONObject(i) ?: continue
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    var supportsGenerate = methods == null
                    if (methods != null) {
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                    }
                    if (!supportsGenerate) continue
                    val id = obj.optString("name").removePrefix("models/").trim()
                    if (id.isNotBlank() && !isNonChatModel(id)) {
                        result.add(id)
                    }
                }
            }
            return result.sorted()
        }

        private fun isNonChatModel(id: String): Boolean {
            val lower = id.lowercase()
            return lower.contains("embedding") ||
                lower.contains("whisper") ||
                lower.contains("tts") ||
                lower.contains("dall-e") ||
                lower.contains("moderation") ||
                lower.contains("rerank") ||
                lower.startsWith("bge-") ||
                lower.startsWith("text-embedding")
        }
    }
}
