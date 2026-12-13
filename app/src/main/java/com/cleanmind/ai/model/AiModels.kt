package com.cleanmind.ai.model

import java.util.UUID

enum class AiProviderType(val label: String) {
    OPENAI_COMPAT("OpenAI 兼容接口"),
    GEMINI_NATIVE("Gemini 原生接口")
}

data class AiPreset(
    val id: String,
    val name: String,
    val providerType: AiProviderType,
    val baseUrl: String,
    val defaultModel: String,
    val defaultVisionModel: String,
    val hint: String
)

data class AiConfig(
    val providerType: AiProviderType = AiProviderType.OPENAI_COMPAT,
    val baseUrl: String = "https://api.deepseek.com/v1",
    val apiKey: String = "",
    val modelName: String = "deepseek-chat",
    val visionModelName: String = "gpt-4o-mini",
    val maxToolSteps: Int = 8
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && modelName.isNotBlank()

    companion object {
        val PRESETS = listOf(
            AiPreset(
                id = "gemini_openai",
                name = "Gemini (OpenAI 兼容)",
                providerType = AiProviderType.OPENAI_COMPAT,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                defaultModel = "gemini-2.5-flash",
                defaultVisionModel = "gemini-2.5-flash",
                hint = "支持对话工具调用与多模态识图，填 Google AI Studio Key"
            ),
            AiPreset(
                id = "gemini_native",
                name = "Gemini 原生 API",
                providerType = AiProviderType.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                defaultModel = "gemini-2.5-flash",
                defaultVisionModel = "gemini-2.5-flash",
                hint = "直连 Google Gemini 原生 REST 接口"
            ),
            AiPreset(
                id = "deepseek",
                name = "DeepSeek",
                providerType = AiProviderType.OPENAI_COMPAT,
                baseUrl = "https://api.deepseek.com/v1",
                defaultModel = "deepseek-chat",
                defaultVisionModel = "deepseek-chat",
                hint = "性价比极高，擅长文件目录分析与工具调用（识图需切多模态模型）"
            ),
            AiPreset(
                id = "openai",
                name = "OpenAI / 兼容中转站",
                providerType = AiProviderType.OPENAI_COMPAT,
                baseUrl = "https://api.openai.com/v1",
                defaultModel = "gpt-4o-mini",
                defaultVisionModel = "gpt-4o-mini",
                hint = "同时支持 Agent 工具调用和视觉识图；可替换为任意中转站 Base URL"
            ),
            AiPreset(
                id = "qwen",
                name = "通义千问 (DashScope)",
                providerType = AiProviderType.OPENAI_COMPAT,
                baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
                defaultModel = "qwen-plus",
                defaultVisionModel = "qwen-vl-max",
                hint = "国内直连稳定，视觉模型推荐使用 qwen-vl-max / qwen-vl-plus"
            ),
            AiPreset(
                id = "siliconflow",
                name = "硅基流动 (SiliconFlow)",
                providerType = AiProviderType.OPENAI_COMPAT,
                baseUrl = "https://api.siliconflow.cn/v1",
                defaultModel = "Qwen/Qwen2.5-72B-Instruct",
                defaultVisionModel = "Qwen/Qwen2.5-VL-72B-Instruct",
                hint = "国内聚合平台，多种开源与视觉模型可选"
            ),
            AiPreset(
                id = "local_lan",
                name = "局域网本地代理 / Ollama",
                providerType = AiProviderType.OPENAI_COMPAT,
                baseUrl = "http://192.168.1.100:11434/v1",
                defaultModel = "qwen2.5:14b",
                defaultVisionModel = "llava",
                hint = "连接同一 Wi-Fi 下电脑运行的 Ollama 或本地 OpenAI 兼容代理"
            )
        )
    }
}

enum class ChatRole {
    USER,
    ASSISTANT
}

data class ToolTrace(
    val toolName: String,
    val argsSummary: String,
    val resultSummary: String
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val content: String,
    val toolTraces: List<ToolTrace> = emptyList(),
    val proposedItems: List<CleanupItem> = emptyList(),
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

enum class VisionVerdict(val label: String) {
    DELETE_RECOMMENDED("建议清理"),
    REVIEW_CAREFULLY("请人工核对"),
    KEEP("建议保留")
}

data class VisionAnalysisItem(
    val file: FileNode,
    val verdict: VisionVerdict,
    val tag: String,
    val reason: String,
    val selected: Boolean = verdict == VisionVerdict.DELETE_RECOMMENDED
)
