package com.cleanmind.ai.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cleanmind.ai.model.AiConfig
import com.cleanmind.ai.model.AiProviderType
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.UpdateInfo

private enum class ModelPickerTarget {
    CHAT,
    VISION
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    initialConfig: AiConfig,
    appVersionLabel: String,
    isCheckingUpdate: Boolean,
    updateInfo: UpdateInfo?,
    updateStatusMessage: String?,
    availableModels: List<String>,
    isFetchingModels: Boolean,
    modelsFetchMessage: String?,
    isTesting: Boolean,
    testMessage: String?,
    onCheckUpdate: () -> Unit,
    onOpenDownloadUrl: (String) -> Unit,
    onFetchModels: (AiConfig, (List<String>) -> Unit) -> Unit,
    onTestConnection: (AiConfig) -> Unit,
    onSave: (AiConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var providerType by remember { mutableStateOf(initialConfig.providerType) }
    var baseUrl by remember { mutableStateOf(initialConfig.baseUrl) }
    var apiKey by remember { mutableStateOf(initialConfig.apiKey) }
    var modelName by remember { mutableStateOf(initialConfig.modelName) }
    var visionModelName by remember { mutableStateOf(initialConfig.visionModelName) }
    var maxSteps by remember { mutableFloatStateOf(initialConfig.maxToolSteps.toFloat()) }
    var selectedPresetHint by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var pickerTarget by remember { mutableStateOf<ModelPickerTarget?>(null) }
    var allowManualModelInput by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    fun currentConfig() = AiConfig(
        providerType = providerType,
        baseUrl = baseUrl.trim(),
        apiKey = apiKey.trim(),
        modelName = modelName.trim(),
        visionModelName = visionModelName.trim(),
        maxToolSteps = maxSteps.toInt()
    )

    // Auto-fetch models when opening Settings if API Key is already configured and cache is empty
    LaunchedEffect(Unit) {
        if (availableModels.isEmpty() && baseUrl.isNotBlank() && apiKey.isNotBlank() && !isFetchingModels) {
            onFetchModels(currentConfig()) { fetched ->
                if (fetched.isNotEmpty() && modelName.isBlank()) {
                    modelName = pickBestDefaultChatModel(fetched)
                    if (visionModelName.isBlank()) {
                        visionModelName = pickBestDefaultVisionModel(fetched, fallback = modelName)
                    }
                }
            }
        }
    }

    fun triggerFetchAndAutoSelect(openPickerAfter: ModelPickerTarget? = null) {
        onFetchModels(currentConfig()) { fetched ->
            if (fetched.isNotEmpty()) {
                if (modelName.isBlank() || modelName !in fetched) {
                    modelName = pickBestDefaultChatModel(fetched)
                }
                if (visionModelName.isBlank() || visionModelName !in fetched) {
                    visionModelName = pickBestDefaultVisionModel(fetched, fallback = modelName)
                }
                if (openPickerAfter != null) {
                    pickerTarget = openPickerAfter
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI 模型配置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                // Step 1: Presets
                Text("1. 选择接口预设（或自定义中转站地址）", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AiConfig.PRESETS.forEach { preset ->
                        AssistChip(
                            onClick = {
                                providerType = preset.providerType
                                baseUrl = preset.baseUrl
                                selectedPresetHint = preset.hint
                            },
                            label = { Text(preset.name, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (selectedPresetHint.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = selectedPresetHint,
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiProviderType.entries.forEach { type ->
                        FilterChip(
                            selected = providerType == type,
                            onClick = { providerType = type },
                            label = { Text(type.label) }
                        )
                    }
                }

                // Step 2: Fill Base URL & API Key
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API 地址 (Base URL)") },
                    placeholder = { Text("https://api.openai.com/v1") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API Key") },
                    placeholder = { Text("sk-... 或 AIza...") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "显示/隐藏 Key"
                            )
                        }
                    }
                )

                // Step 3: Fetch models button
                FilledTonalButton(
                    onClick = { triggerFetchAndAutoSelect() },
                    enabled = !isFetchingModels && baseUrl.isNotBlank() && apiKey.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isFetchingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在获取模型列表...")
                    } else {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (availableModels.isEmpty()) "2. 获取可用模型列表"
                            else "重新拉取模型列表 (当前 ${availableModels.size} 个)"
                        )
                    }
                }

                if (!modelsFetchMessage.isNullOrBlank()) {
                    Text(
                        text = modelsFetchMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (modelsFetchMessage.startsWith("已获取")) SafeGreen else MaterialTheme.colorScheme.error
                    )
                }

                // Step 4: Select models from fetched list (no manual typing required!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("3. 选择要使用的模型", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { allowManualModelInput = !allowManualModelInput }) {
                        Text(
                            if (allowManualModelInput) "切回列表选择" else "手动填写",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                if (!allowManualModelInput) {
                    ModelSelectorRow(
                        label = "侦探对话模型（用于目录排查与清理建议）",
                        selectedModel = modelName,
                        availableCount = availableModels.size,
                        onClick = {
                            if (availableModels.isEmpty() && baseUrl.isNotBlank() && apiKey.isNotBlank()) {
                                triggerFetchAndAutoSelect(openPickerAfter = ModelPickerTarget.CHAT)
                            } else {
                                pickerTarget = ModelPickerTarget.CHAT
                            }
                        }
                    )

                    ModelSelectorRow(
                        label = "视觉识图模型（用于相册/截图废片识别）",
                        selectedModel = visionModelName.ifBlank { modelName },
                        availableCount = availableModels.size,
                        onClick = {
                            if (availableModels.isEmpty() && baseUrl.isNotBlank() && apiKey.isNotBlank()) {
                                triggerFetchAndAutoSelect(openPickerAfter = ModelPickerTarget.VISION)
                            } else {
                                pickerTarget = ModelPickerTarget.VISION
                            }
                        }
                    )
                } else {
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("侦探对话模型 ID（手动）") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = visionModelName,
                        onValueChange = { visionModelName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("视觉识图模型 ID（手动）") },
                        singleLine = true
                    )
                }

                Column {
                    Text(
                        "AI 侦探单轮最大排查步数：${maxSteps.toInt()} 步",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = maxSteps,
                        onValueChange = { maxSteps = it },
                        valueRange = 3f..12f,
                        steps = 8
                    )
                }

                if (!testMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = testMessage,
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onTestConnection(currentConfig()) },
                        enabled = !isTesting && currentConfig().isConfigured,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("测试连接")
                    }
                    Button(
                        onClick = {
                            val cfg = currentConfig()
                            val finalCfg = if (cfg.visionModelName.isBlank()) cfg.copy(visionModelName = cfg.modelName) else cfg
                            onSave(finalCfg)
                            onDismiss()
                        },
                        enabled = baseUrl.isNotBlank() && apiKey.isNotBlank() && modelName.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存配置")
                    }
                }

                HorizontalDivider()

                // Version & GitHub In-App Update Card
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("软件版本", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text("当前：$appVersionLabel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = onCheckUpdate, enabled = !isCheckingUpdate) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("检查更新")
                        }
                    }

                    if (!updateStatusMessage.isNullOrBlank()) {
                        Text(
                            text = updateStatusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (updateInfo?.hasUpdate == true) SafeGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (updateInfo?.hasUpdate == true) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { onOpenDownloadUrl(updateInfo.apkDownloadUrl) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("下载 ${updateInfo.latestVersion}")
                            }
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(updateInfo.apkDownloadUrl)) }
                            ) {
                                Text("复制链接")
                            }
                        }
                    } else {
                        TextButton(
                            onClick = { onOpenDownloadUrl("https://github.com/wky32768/phone_ai_cleaning/releases/latest") },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("打开 GitHub Releases 页面", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    val activeTarget = pickerTarget
    if (activeTarget != null) {
        ModelPickerModal(
            title = if (activeTarget == ModelPickerTarget.CHAT) "选择侦探对话模型" else "选择视觉识图模型",
            models = availableModels,
            selectedModel = if (activeTarget == ModelPickerTarget.CHAT) modelName else visionModelName,
            preferVisionHint = activeTarget == ModelPickerTarget.VISION,
            onRefresh = { triggerFetchAndAutoSelect() },
            onSelect = { chosen ->
                if (activeTarget == ModelPickerTarget.CHAT) {
                    modelName = chosen
                    if (visionModelName.isBlank()) visionModelName = chosen
                } else {
                    visionModelName = chosen
                }
                pickerTarget = null
            },
            onDismiss = { pickerTarget = null }
        )
    }
}

@Composable
private fun ModelSelectorRow(
    label: String,
    selectedModel: String,
    availableCount: Int,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = selectedModel.ifBlank {
                        if (availableCount > 0) "点击从 $availableCount 个模型中选择" else "请先填 Key 后点此拉取并选择"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selectedModel.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selectedModel.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = "选择模型")
        }
    }
}

@Composable
private fun ModelPickerModal(
    title: String,
    models: List<String>,
    selectedModel: String,
    preferVisionHint: Boolean,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var visionOnly by remember { mutableStateOf(false) }

    val filtered = remember(models, search, visionOnly) {
        models.filter { id ->
            val qMatch = search.isBlank() || id.contains(search.trim(), ignoreCase = true)
            val vMatch = !visionOnly || isLikelyVisionModel(id)
            qMatch && vMatch
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索模型，如 flash / gpt / qwen / deepseek...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                if (preferVisionHint && models.any { isLikelyVisionModel(it) }) {
                    FilterChip(
                        selected = visionOnly,
                        onClick = { visionOnly = !visionOnly },
                        label = { Text("仅看常见视觉多模态模型") }
                    )
                }

                if (models.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("还没有获取到模型列表", style = MaterialTheme.typography.bodyMedium)
                        FilledTonalButton(onClick = onRefresh) {
                            Text("立即拉取模型列表")
                        }
                    }
                } else if (filtered.isEmpty()) {
                    Text(
                        "未找到匹配「$search」的模型",
                        modifier = Modifier.padding(vertical = 16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(filtered, key = { it }) { id ->
                            val isSelected = id == selectedModel
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(id) }
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = id,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = "已选中", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        }
                    }
                }
            }
        }
    }
}

private fun isLikelyVisionModel(id: String): Boolean {
    val l = id.lowercase()
    return l.contains("vl") || l.contains("vision") || l.contains("gemini") ||
        l.contains("gpt-4o") || l.contains("gpt-4.1") || l.contains("gpt-5") ||
        l.contains("claude-3") || l.contains("claude-4") || l.contains("llava") || l.contains("qvq")
}

private fun pickBestDefaultChatModel(models: List<String>): String {
    val preferred = listOf("gemini-2.5-flash", "deepseek-chat", "gpt-4o-mini", "gpt-4.1-mini", "qwen-plus", "gemini-2.0-flash")
    for (p in preferred) {
        models.firstOrNull { it.equals(p, ignoreCase = true) }?.let { return it }
    }
    for (p in preferred) {
        models.firstOrNull { it.contains(p, ignoreCase = true) }?.let { return it }
    }
    return models.first()
}

private fun pickBestDefaultVisionModel(models: List<String>, fallback: String): String {
    val preferred = listOf("gemini-2.5-flash", "gpt-4o-mini", "qwen-vl-max", "qwen-vl-plus", "gemini-2.0-flash", "gpt-4o")
    for (p in preferred) {
        models.firstOrNull { it.equals(p, ignoreCase = true) }?.let { return it }
    }
    models.firstOrNull { isLikelyVisionModel(it) }?.let { return it }
    return fallback
}
