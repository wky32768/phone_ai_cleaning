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
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(config: AiConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!config.isConfigured) error("请先填写 Base URL、API Key 和模型名称")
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
        val url = buildOpenAiEndpoint(config.baseUrl)
        val bodyObj = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.3)
            if (tools != null && tools.length() > 0) {
                put("tools", tools)
                put("tool_choice", "auto")
            }
        }

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .header("Content-Type", "application/json")
            .post(bodyObj.toString().toRequestBody(jsonMediaType))
            .build()

        val rawBody = httpClient.newCall(request).execute().use { resp ->
            val str = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = extractErrorMessage(str).ifBlank { "HTTP ${resp.code}: ${resp.message}" }
                error("API 请求失败 ($errMsg)")
            }
            str
        }

        val root = JSONObject(rawBody)
        val choices = root.optJSONArray("choices") ?: error("API 响应缺少 choices 字段")
        if (choices.length() == 0) error("API 返回空 choices")
        val msg = choices.getJSONObject(0).getJSONObject("message")

        val content = when {
            msg.isNull("content") -> ""
            else -> msg.optString("content", "")
        }

        val toolCalls = mutableListOf<LlmToolCall>()
        val tcArr = msg.optJSONArray("tool_calls")
        if (tcArr != null) {
            for (i in 0 until tcArr.length()) {
                val tc = tcArr.getJSONObject(i)
                val fn = tc.getJSONObject("function")
                toolCalls.add(
                    LlmToolCall(
                        id = tc.optString("id", "call_$i"),
                        name = fn.getString("name"),
                        argumentsJson = fn.optString("arguments", "{}")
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

    private fun buildOpenAiEndpoint(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) {
            clean
        } else {
            "$clean/chat/completions"
        }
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
}
