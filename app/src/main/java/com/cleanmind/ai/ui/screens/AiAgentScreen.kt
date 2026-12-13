package com.cleanmind.ai.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleanmind.ai.model.ChatMessage
import com.cleanmind.ai.model.ChatRole
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.ui.MainUiState
import com.cleanmind.ai.ui.components.MarkdownText
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FormatUtils

private val QUICK_PROMPTS = listOf(
    "全面体检：帮我查清手机里什么最占空间，列出安全可删的清理清单",
    "深扫 Android/data 和微信/QQ/录屏，找出最占空间的隐藏缓存和卸载残留",
    "帮我找所有重复文件和超大视频，告诉我哪些可以安全清理",
    "分析已安装 App 的数据和缓存占用，给出瘦身建议"
)

@Composable
fun AiAgentScreen(
    state: MainUiState,
    onSendPrompt: (String) -> Unit,
    onCancelTurn: () -> Unit,
    onClearHistory: () -> Unit,
    onToggleProposedItem: (CleanupItem) -> Unit,
    onAddProposedItems: (List<CleanupItem>) -> Unit,
    onJumpToQueue: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.chatMessages.size, state.isAgentRunning) {
        if (state.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(state.chatMessages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Status strip
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).clickable { onOpenSettings() }
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (state.aiConfig.isConfigured) SafeGreen else CautionAmber)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.aiConfig.isConfigured) {
                            "当前模型：${state.aiConfig.modelName}（点击切换）"
                        } else {
                            "尚未配置 AI，点此填 Key 并选择模型"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.chatMessages.isNotEmpty()) {
                        TextButton(onClick = onClearHistory, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("清空")
                        }
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Settings, contentDescription = "AI 设置", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Chat area
        if (state.chatMessages.isEmpty()) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("AI 手机空间侦探", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                "就像电脑上的 AI 助手一样，我会自主查看手机目录、大文件、重复文件和 App 占用，再把清理建议发给你——点中哪项就标红哪项，最后统一确认一轮直接删除！",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!state.aiConfig.isConfigured) {
                                Button(onClick = onOpenSettings) {
                                    Text("先去配置 API Key 并选择模型")
                                }
                            }
                        }
                    }
                }
                item {
                    Text("试试这样问我：", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                items(QUICK_PROMPTS) { prompt ->
                    Card(
                        onClick = { onSendPrompt(prompt) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Text(
                            text = prompt,
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.chatMessages, key = { it.id }) { msg ->
                    ChatBubbleCard(
                        message = msg,
                        rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0",
                        queuedPaths = state.queuedPaths,
                        onToggleProposedItem = onToggleProposedItem,
                        onAddProposedItems = onAddProposedItems,
                        onJumpToQueue = onJumpToQueue
                    )
                }

                if (state.isAgentRunning) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = state.agentLiveStatus.ifBlank { "AI 正在排查手机存储..." },
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                IconButton(onClick = onCancelTurn, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.StopCircle, contentDescription = "停止", tint = DangerRed)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Input bar
        Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("例如：帮我看看 Download 里哪些大文件可以删？") },
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    enabled = !state.isAgentRunning
                )
                FilledIconButton(
                    onClick = {
                        val toSend = inputText.trim()
                        if (toSend.isNotEmpty()) {
                            inputText = ""
                            onSendPrompt(toSend)
                        }
                    },
                    enabled = !state.isAgentRunning && inputText.isNotBlank()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatBubbleCard(
    message: ChatMessage,
    rootPath: String,
    queuedPaths: Set<String>,
    onToggleProposedItem: (CleanupItem) -> Unit,
    onAddProposedItems: (List<CleanupItem>) -> Unit,
    onJumpToQueue: () -> Unit
) {
    val isUser = message.role == ChatRole.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.98f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    isUser -> MaterialTheme.colorScheme.primary
                    message.isError -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surface
                }
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isUser) 0.dp else 1.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Tool call trace pills
                if (!isUser && message.toolTraces.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        message.toolTraces.forEach { trace ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "${trace.toolName}(${trace.argsSummary}) → ${trace.resultSummary}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Selectable rendered Markdown for AI replies, plain text for user
                SelectionContainer {
                    if (isUser) {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        MarkdownText(
                            markdown = message.content,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Proposed cleanup plan card with red mark toggle
                if (message.proposedItems.isNotEmpty()) {
                    HorizontalDivider()
                    val totalSize = message.proposedItems.sumOf { it.sizeBytes }
                    val markedCount = message.proposedItems.count { it.path in queuedPaths }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "AI 建议清理 (${message.proposedItems.size} 项 · 点击标红)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "可释放 ${FormatUtils.formatBytes(totalSize)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = SafeGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        message.proposedItems.forEach { item ->
                            val isMarked = item.path in queuedPaths
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleProposedItem(item) },
                                color = if (isMarked) DangerRed.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = if (isMarked) BorderStroke(1.2.dp, DangerRed) else null,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            RiskBadge(item.risk)
                                            Text(
                                                item.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isMarked) DangerRed else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            FormatUtils.shortenPath(item.path, rootPath),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${FormatUtils.formatBytes(item.sizeBytes)} · ${item.reason}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = if (isMarked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = if (isMarked) "已标红待删" else "标红待删",
                                        tint = if (isMarked) DangerRed else MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onAddProposedItems(message.proposedItems) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("全部标红待删")
                            }
                            if (markedCount > 0) {
                                Button(
                                    onClick = onJumpToQueue,
                                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("去确认删除 ($markedCount)")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RiskBadge(risk: RiskLevel) {
    val (bg, fg) = when (risk) {
        RiskLevel.SAFE -> SafeGreen.copy(alpha = 0.16f) to SafeGreen
        RiskLevel.CAUTION -> CautionAmber.copy(alpha = 0.16f) to CautionAmber
        RiskLevel.DANGER -> DangerRed.copy(alpha = 0.16f) to DangerRed
    }
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = risk.label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold
        )
    }
}
