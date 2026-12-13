package com.cleanmind.ai.ui.screens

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
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleanmind.ai.model.TrashEntry
import com.cleanmind.ai.ui.MainUiState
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
    var moveToTrashMode by remember { mutableStateOf(true) }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }

    val selectedItems = state.cleanupQueue.filter { it.selected }
    val selectedBytes = selectedItems.sumOf { it.sizeBytes }
    val trashBytes = state.trashEntries.sumOf { it.sizeBytes }
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"

    Column(modifier = Modifier.fillMaxSize()) {
        // Tab switcher
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !showTrashTab,
                    onClick = { showTrashTab = false },
                    label = { Text("待确认清单 (${state.cleanupQueue.size})") }
                )
                FilterChip(
                    selected = showTrashTab,
                    onClick = { showTrashTab = true },
                    label = { Text("安全回收站 (${state.trashEntries.size})") }
                )
            }
        }

        if (!showTrashTab) {
            if (state.cleanupQueue.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        Text("清理清单为空", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "你可以去「AI 侦探」让 AI 生成清理方案，或在「概览 / AI 识图」中勾选要清理的文件加入这里，最后再统一安全执行。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Controls row
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val allSelected = selectedItems.size == state.cleanupQueue.size
                    TextButton(onClick = { onSelectAll(!allSelected) }) {
                        Text(if (allSelected) "取消全选" else "全选 (${state.cleanupQueue.size})")
                    }
                    TextButton(onClick = onClearQueue) {
                        Text("清空列表", color = DangerRed)
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.cleanupQueue, key = { it.id }) { item ->
                        Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = item.selected, onCheckedChange = { onToggleItem(item.id) })
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        RiskBadge(item.risk)
                                        Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                IconButton(onClick = { onRemoveItem(item.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "移出清单", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // Bottom safe-mode & execute bar
                Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = if (moveToTrashMode) SafeGreen else DangerRed, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(
                                        if (moveToTrashMode) "安全模式：先移入软件内回收站（随时可还原）" else "彻底删除模式：直接永久删除释放空间",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Switch(checked = moveToTrashMode, onCheckedChange = { moveToTrashMode = it })
                        }

                        Button(
                            onClick = { showConfirmDialog = true },
                            enabled = selectedItems.isNotEmpty() && !state.isExecutingCleanup,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (moveToTrashMode) MaterialTheme.colorScheme.primary else DangerRed
                            )
                        ) {
                            if (state.isExecutingCleanup) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text("正在清理...")
                            } else {
                                Text(
                                    if (moveToTrashMode) {
                                        "移入回收站：${selectedItems.size} 项 (${FormatUtils.formatBytes(selectedBytes)})"
                                    } else {
                                        "永久删除：${selectedItems.size} 项 (${FormatUtils.formatBytes(selectedBytes)})"
                                    }
                                )
                            }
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
                        Text("安全回收站为空", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "在安全模式下清理的文件会先暂存在这里，确认无误后可点击「清空回收站」彻底释放空间。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                                        "${FormatUtils.formatBytes(entry.sizeBytes)} · 移入于 ${FormatUtils.formatDateTime(entry.deletedAt)}",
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

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text(if (moveToTrashMode) "确认移入安全回收站？" else "确认永久删除？") },
            text = {
                Text(
                    if (moveToTrashMode) {
                        "将把已选的 ${selectedItems.size} 个项目（共 ${FormatUtils.formatBytes(selectedBytes)}）移入安全回收站。\n\n注意：如需立刻释放手机磁盘可用空间，移入后可在回收站点击「清空释放空间」。"
                    } else {
                        "即将永久删除 ${selectedItems.size} 个项目，立即释放 ${FormatUtils.formatBytes(selectedBytes)}，删除后无法恢复！请确认清单中不含重要个人文件。"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        onExecuteCleanup(moveToTrashMode)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (moveToTrashMode) MaterialTheme.colorScheme.primary else DangerRed
                    )
                ) {
                    Text(if (moveToTrashMode) "确认移入" else "确认永久删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) { Text("取消") }
            }
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            title = { Text("清空安全回收站？") },
            text = { Text("将永久删除回收站中的 ${state.trashEntries.size} 个项目，立刻释放 ${FormatUtils.formatBytes(trashBytes)}，无法恢复。") },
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
