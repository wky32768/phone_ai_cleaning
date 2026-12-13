package com.cleanmind.ai.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.model.TrashEntry
import com.cleanmind.ai.ui.MainUiState
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FormatUtils

@Composable
fun CleanupQueueScreen(
    state: MainUiState,
    onToggleItem: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearQueue: () -> Unit,
    onExecuteCleanup: (moveToTrash: Boolean) -> Unit,
    onRestoreTrash: (TrashEntry) -> Unit,
    onDeleteTrash: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit
) {
    var showTrashTab by remember { mutableStateOf(false) }
    // Default false: direct delete with 1 confirmation round frees disk space immediately!
    var useTrashInstead by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }

    val selectedItems = state.cleanupQueue.filter { it.selected }
    val selectedBytes = selectedItems.sumOf { it.sizeBytes }
    val trashBytes = state.trashEntries.sumOf { it.sizeBytes }
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"

    Column(modifier = Modifier.fillMaxSize()) {
        // Show secondary Trash switcher only when Trash has items or user opted into Trash
        if (state.trashEntries.isNotEmpty() || showTrashTab) {
            Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showTrashTab,
                        onClick = { showTrashTab = false },
                        label = { Text("待删清单 (${state.cleanupQueue.size})") }
                    )
                    FilterChip(
                        selected = showTrashTab,
                        onClick = { showTrashTab = true },
                        label = { Text("回收站 (${state.trashEntries.size})") }
                    )
                }
            }
        }

        if (!showTrashTab) {
            if (state.cleanupQueue.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        Text("还没有标红待删的文件", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "在「AI 侦探」「AI 识图」或「概览」里选中要清理的项目后会标红汇总到这里，核对一轮确认即可直接删除释放空间。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Top toolbar
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val allSelected = selectedItems.size == state.cleanupQueue.size
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onSelectAll(!allSelected) }) {
                            Text(if (allSelected) "取消全选" else "全选标红 (${state.cleanupQueue.size})")
                        }
                        Text(
                            "· 红色 = 将删除",
                            style = MaterialTheme.typography.labelSmall,
                            color = DangerRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(onClick = onClearQueue) {
                        Text("清空列表", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.cleanupQueue, key = { it.id }) { item ->
                        val markedForDelete = item.selected
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleItem(item.id) },
                            shape = RoundedCornerShape(14.dp),
                            border = if (markedForDelete) BorderStroke(1.5.dp, DangerRed) else null,
                            colors = CardDefaults.cardColors(
                                containerColor = if (markedForDelete) {
                                    DangerRed.copy(alpha = 0.09f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = markedForDelete,
                                    onCheckedChange = { onToggleItem(item.id) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = DangerRed,
                                        checkmarkColor = Color.White
                                    )
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (markedForDelete) {
                                            Surface(color = DangerRed, shape = RoundedCornerShape(5.dp)) {
                                                Text(
                                                    "待删除",
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        RiskBadge(item.risk)
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (markedForDelete) DangerRed else MaterialTheme.colorScheme.onSurface,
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
                                        "${FormatUtils.formatBytes(item.sizeBytes)} · ${item.source.label} · ${item.reason}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (markedForDelete) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onRemoveItem(item.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "移出列表", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // Bottom clean delete action bar
                Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showConfirmDialog = true },
                            enabled = selectedItems.isNotEmpty() && !state.isExecutingCleanup,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                        ) {
                            if (state.isExecutingCleanup) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                Spacer(Modifier.width(8.dp))
                                Text("正在清理...")
                            } else {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (useTrashInstead) {
                                        "移入回收站：已标红 ${selectedItems.size} 项 (${FormatUtils.formatBytes(selectedBytes)})"
                                    } else {
                                        "删除已标红的 ${selectedItems.size} 项（释放 ${FormatUtils.formatBytes(selectedBytes)}）"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { useTrashInstead = !useTrashInstead },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = useTrashInstead,
                                onCheckedChange = { useTrashInstead = it },
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "改为先暂存到回收站（可还原，但清空回收站前不会立刻腾出空间）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            // Trash tab
            if (state.trashEntries.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(56.dp), tint = SafeGreen.copy(alpha = 0.5f))
                        Text("回收站为空", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "回收站占用：${FormatUtils.formatBytes(trashBytes)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = { showEmptyTrashDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("清空释放空间")
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.trashEntries, key = { it.id }) { entry ->
                        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "原路径：${FormatUtils.shortenPath(entry.originalPath, rootPath)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${FormatUtils.formatBytes(entry.sizeBytes)} · ${FormatUtils.formatDateTime(entry.deletedAt)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onRestoreTrash(entry) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("还原", style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(onClick = { onDeleteTrash(entry) }) {
                                    Icon(Icons.Default.DeleteForever, contentDescription = "彻底删除", tint = DangerRed)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // One-round confirmation dialog before deleting
    if (showConfirmDialog) {
        val cautionCount = selectedItems.count { it.risk != RiskLevel.SAFE }
        val previewNames = selectedItems.take(5).joinToString("\n") {
            "• ${it.name} (${FormatUtils.formatBytes(it.sizeBytes)})"
        }
        val extraLine = if (selectedItems.size > 5) "\n… 以及其余 ${selectedItems.size - 5} 项" else ""

        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = {
                Text(
                    if (useTrashInstead) "确认移入回收站？" else "确认删除这 ${selectedItems.size} 项？",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (useTrashInstead) {
                            "共 ${selectedItems.size} 项（${FormatUtils.formatBytes(selectedBytes)}）将暂存到回收站。"
                        } else {
                            "即将彻底删除 ${selectedItems.size} 个标红项目，立即释放 ${FormatUtils.formatBytes(selectedBytes)}（删除后不可恢复）："
                        }
                    )
                    if (cautionCount > 0) {
                        Text(
                            "⚠️ 其中包含 $cautionCount 项「谨慎/高风险」文件，请确认不是重要个人资料。",
                            style = MaterialTheme.typography.labelMedium,
                            color = CautionAmber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        color = DangerRed.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = previewNames + extraLine,
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        onExecuteCleanup(useTrashInstead)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text(if (useTrashInstead) "确认移入" else "确认删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) { Text("再看看") }
            }
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            title = { Text("清空回收站？") },
            text = { Text("将永久删除回收站中的 ${state.trashEntries.size} 个项目，立刻释放 ${FormatUtils.formatBytes(trashBytes)}。") },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyTrashDialog = false
                        onEmptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("彻底清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) { Text("取消") }
            }
        )
    }
}
