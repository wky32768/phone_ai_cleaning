package com.cleanmind.ai.ai

import com.cleanmind.ai.model.AiConfig
import com.cleanmind.ai.model.AiProviderType
import com.cleanmind.ai.model.ChatMessage
import com.cleanmind.ai.model.ChatRole
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.ToolTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class AiCleanupAgent(
    private val llmClient: LlmClient,
    private val storageTools: StorageTools
) {

    suspend fun runTurn(
        config: AiConfig,
        history: List<ChatMessage>,
        userMessage: String,
        onStatusUpdate: (String) -> Unit
    ): ChatMessage = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext ChatMessage(
                role = ChatRole.ASSISTANT,
                content = "请先点击右上角「设置」配置 AI 模型的 API Key 和接口地址（支持 Gemini、DeepSeek、OpenAI、通义千问及局域网代理）。\n\n如果暂时不想配置 API Key，也可以在「概览」页点击「导出空间报告」，把报告直接发给电脑端 AI 帮你分析！",
                isError = true
            )
        }

        val traces = mutableListOf<ToolTrace>()
        val proposedItems = LinkedHashMap<String, CleanupItem>()

        try {
            val replyText = when (config.providerType) {
                AiProviderType.OPENAI_COMPAT -> runOpenAiLoop(config, history, userMessage, traces, proposedItems, onStatusUpdate)
                AiProviderType.GEMINI_NATIVE -> runGeminiLoop(config, history, userMessage, traces, proposedItems, onStatusUpdate)
            }
            ChatMessage(
                role = ChatRole.ASSISTANT,
                content = replyText.ifBlank { "已完成目录排查，请查看下方的清理建议卡片。" },
                toolTraces = traces,
                proposedItems = proposedItems.values.toList()
            )
        } catch (e: Exception) {
            ChatMessage(
                role = ChatRole.ASSISTANT,
                content = "AI 分析中断：${e.message ?: "未知网络或接口错误"}\n\n请检查右上角设置中的 Base URL、API Key、模型名以及网络连接。",
                toolTraces = traces,
                proposedItems = proposedItems.values.toList(),
                isError = true
            )
        }
    }

    private suspend fun runOpenAiLoop(
        config: AiConfig,
        history: List<ChatMessage>,
        userMessage: String,
        traces: MutableList<ToolTrace>,
        proposedItems: LinkedHashMap<String, CleanupItem>,
        onStatusUpdate: (String) -> Unit
    ): String {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
        for (msg in history.takeLast(12)) {
            if (msg.isError) continue
            messages.put(
                JSONObject()
                    .put("role", if (msg.role == ChatRole.USER) "user" else "assistant")
                    .put("content", msg.content)
            )
        }
        messages.put(JSONObject().put("role", "user").put("content", userMessage))

        val tools = storageTools.openAiToolDefinitions()
        val maxSteps = config.maxToolSteps.coerceIn(3, 15)

        for (step in 1..maxSteps) {
            onStatusUpdate(if (step == 1) "AI 正在思考排查方案..." else "AI 正在综合分析结果 (第 $step 步)...")
            val turn = llmClient.callOpenAiChat(config, config.modelName, messages, tools)

            if (turn.toolCalls.isEmpty()) {
                return turn.textContent
            }

            // Record assistant message with tool_calls
            val assistantMsg = JSONObject().apply {
                put("role", "assistant")
                if (turn.textContent.isNotEmpty()) put("content", turn.textContent) else put("content", JSONObject.NULL)
                val tcJson = JSONArray()
                for (tc in turn.toolCalls) {
                    tcJson.put(
                        JSONObject().apply {
                            put("id", tc.id)
                            put("type", "function")
                            put(
                                "function",
                                JSONObject()
                                    .put("name", tc.name)
                                    .put("arguments", tc.argumentsJson)
                            )
                        }
                    )
                }
                put("tool_calls", tcJson)
            }
            messages.put(assistantMsg)

            // Execute each tool call locally
            for (tc in turn.toolCalls) {
                onStatusUpdate(storageTools.describeToolAction(tc.name, tc.argumentsJson))
                val output = storageTools.execute(tc.name, tc.argumentsJson)
                traces.add(
                    ToolTrace(
                        toolName = tc.name,
                        argsSummary = output.traceArgsSummary,
                        resultSummary = output.traceResultSummary
                    )
                )
                output.proposedItems.forEach { item ->
                    proposedItems[item.path] = item
                }
                messages.put(
                    JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", tc.id)
                        .put("content", output.jsonResult)
                )
            }
        }

        // Final summary call without tools if step budget reached
        onStatusUpdate("AI 正在整理最终分析报告...")
        val finalTurn = llmClient.callOpenAiChat(config, config.modelName, messages, tools = null)
        return finalTurn.textContent
    }

    private suspend fun runGeminiLoop(
        config: AiConfig,
        history: List<ChatMessage>,
        userMessage: String,
        traces: MutableList<ToolTrace>,
        proposedItems: LinkedHashMap<String, CleanupItem>,
        onStatusUpdate: (String) -> Unit
    ): String {
        val contents = JSONArray()
        for (msg in history.takeLast(12)) {
            if (msg.isError) continue
            contents.put(
                JSONObject()
                    .put("role", if (msg.role == ChatRole.USER) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
        )

        val declarations = storageTools.geminiFunctionDeclarations()
        val maxSteps = config.maxToolSteps.coerceIn(3, 15)

        for (step in 1..maxSteps) {
            onStatusUpdate(if (step == 1) "Gemini 正在思考排查方案..." else "Gemini 正在综合分析结果 (第 $step 步)...")
            val turn = llmClient.callGeminiGenerate(config, config.modelName, SYSTEM_PROMPT, contents, declarations)

            if (turn.toolCalls.isEmpty()) {
                return turn.textContent
            }

            // Append model functionCall parts
            val modelParts = JSONArray()
            if (turn.textContent.isNotEmpty()) {
                modelParts.put(JSONObject().put("text", turn.textContent))
            }
            for (tc in turn.toolCalls) {
                val argsObj = runCatching { JSONObject(tc.argumentsJson) }.getOrElse { JSONObject() }
                modelParts.put(
                    JSONObject().put(
                        "functionCall",
                        JSONObject().put("name", tc.name).put("args", argsObj)
                    )
                )
            }
            contents.put(JSONObject().put("role", "model").put("parts", modelParts))

            // Execute tools and append functionResponse parts
            val respParts = JSONArray()
            for (tc in turn.toolCalls) {
                onStatusUpdate(storageTools.describeToolAction(tc.name, tc.argumentsJson))
                val output = storageTools.execute(tc.name, tc.argumentsJson)
                traces.add(
                    ToolTrace(
                        toolName = tc.name,
                        argsSummary = output.traceArgsSummary,
                        resultSummary = output.traceResultSummary
                    )
                )
                output.proposedItems.forEach { item ->
                    proposedItems[item.path] = item
                }
                val parsedResp = runCatching { JSONObject(output.jsonResult) }
                    .getOrElse { JSONObject().put("result", output.jsonResult) }
                respParts.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject()
                            .put("name", tc.name)
                            .put("response", parsedResp)
                    )
                )
            }
            contents.put(JSONObject().put("role", "user").put("parts", respParts))
        }

        onStatusUpdate("Gemini 正在整理最终分析报告...")
        val finalTurn = llmClient.callGeminiGenerate(config, config.modelName, SYSTEM_PROMPT, contents, functionDeclarations = null)
        return finalTurn.textContent
    }

    companion object {
        private val SYSTEM_PROMPT = """
            你是「智清 AI」，一位专业、谨慎、懂 Android 文件系统结构的手机存储清理侦探。
            你的目标就像电脑端的 AI 文件助手一样，主动调用本地只读工具帮用户“看清”手机存储里到底是什么占满了空间，并给出清晰、安全、可落地的清理方案。

            工作准则：
            1. 先调查再下结论：优先调用 get_storage_overview、get_social_and_download_breakdown、scan_android_data、list_directory、find_large_files、find_duplicates、find_junk_candidates、get_app_storage_ranking 等工具真实查看目录和文件，绝不凭空猜测路径。
            2. 像侦探一样深挖大目录与隐藏缓存：主动排查微信/QQ/录屏/下载大户以及 Android/data 下的隐藏缓存与卸载残留目录；若 scan_android_data 返回已授权数据，可直接把其中的缓存目录或已卸载应用残留放入清理建议清单。
            3. 绝对安全第一：你不能直接删除文件。当你找到明确建议清理的具体文件或非核心子目录时，必须调用 propose_cleanup_plan 工具生成结构化清单卡片，让用户在界面里核对后再决定移入回收站或删除。
            4. 准确标注风险等级：
               - SAFE：已安装后的 .apk、日志 .log/.tmp、缩略图缓存、重复文件中的多余副本、空文件夹。
               - CAUTION：很久没动过的大下载包、聊天导出的大视频、不确定是否还需要的压缩包。
               - DANGER：可能包含个人照片原图、重要文档、聊天数据库或应用核心数据的内容（一般不要建议删除，只需提醒用户）。
            5. 如果大量空间在 Android/data 或具体 App 内部数据/缓存（如微信、抖音、B站、游戏），请明确告诉用户各 App 占用情况，并指导他们去「应用」页一键清理缓存或在 App 内清理聊天记录/离线缓存。
            6. 回复简洁清晰、结构化、用中文表达，给出预计可释放空间汇总。
        """.trimIndent()
    }
}
