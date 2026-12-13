package com.cleanmind.ai.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.cleanmind.ai.ui.MainUiState
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FormatUtils

@Composable
fun AppsAndDeepScanScreen(
    state: MainUiState,
    onRequestAllFiles: () -> Unit,
    onRequestUsageStats: () -> Unit,
    onOpenShizuku: () -> Unit,
    onPickSafDirectory: () -> Unit,
    onDeleteSafItem: (Uri, String) -> Unit,
    onRefreshApps: (Boolean) -> Unit,
    onOpenAppStorageSettings: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredApps = remember(state.appList, searchQuery) {
        if (searchQuery.isBlank()) state.appList
        else state.appList.filter {
            it.appName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Permission & Shizuku & SAF Deep Scan Center
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("深度权限与 Shizuku / SAF 引导", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(state.permissionHealth.androidVersionLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    PermissionStatusRow(
                        title = "所有文件访问权限",
                        desc = "用于 AI 扫描内部存储、大文件与重复文件",
                        granted = state.permissionHealth.hasAllFilesAccess,
                        actionLabel = "去开启",
                        onAction = onRequestAllFiles
                    )
                    HorizontalDivider()
                    PermissionStatusRow(
                        title = "应用使用情况访问 (PACKAGE_USAGE_STATS)",
                        desc = "用于精确统计每个 App 的本体、数据、缓存占用",
                        granted = state.permissionHealth.hasUsageStatsAccess,
                        actionLabel = "去授权",
                        onAction = onRequestUsageStats
                    )
                    HorizontalDivider()
                    PermissionStatusRow(
                        title = "Shizuku 深度服务",
                        desc = if (state.permissionHealth.isShizukuInstalled) {
                            "已检测到 Shizuku，可用于在 Android 11+ 高权限管理 Android/data 目录"
                        } else {
                            "未安装 Shizuku（可选：如需深度访问 Android/data 缓存，可安装并开启无线调试）"
                        },
                        granted = state.permissionHealth.isShizukuInstalled,
                        actionLabel = if (state.permissionHealth.isShizukuInstalled) "打开 Shizuku" else "了解 Shizuku",
                        onAction = onOpenShizuku
                    )

                    Spacer(Modifier.height(4.dp))
                    FilledTonalButton(
                        onClick = onPickSafDirectory,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("通过 SAF 授权扫描指定目录 (如 Android/data 子目录或 SD 卡)")
                    }
                }
            }
        }

        // SAF Scan Result Card
        if (state.isScanningSaf || state.safScanResult != null) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.isScanningSaf) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("正在扫描已授权 SAF 目录...", style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            val res = state.safScanResult!!
                            Text(
                                "SAF 目录：${res.rootName}（总计 ${FormatUtils.formatBytes(res.totalBytes)} · ${res.totalFiles} 文件）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            res.topItems.take(15).forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${if (entry.isDirectory) "文件夹" else "文件"} · ${FormatUtils.formatBytes(entry.sizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onDeleteSafItem(entry.uri, entry.name) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "删除", tint = DangerRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // App Storage Ranking Header
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("应用存储占用排行", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { onRefreshApps(state.includeSystemApps) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新")
                        }
                    }

                    if (!state.permissionHealth.hasUsageStatsAccess) {
                        Text(
                            "微信、抖音、B站、游戏等通常占据了手机一半以上的空间。授予「使用情况访问权限」后，即可查看每个 App 的数据与缓存排行，并让 AI 侦探一同分析！",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onRequestUsageStats) {
                            Text("授予应用空间统计权限")
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = !state.includeSystemApps,
                                onClick = { onRefreshApps(false) },
                                label = { Text("用户应用") }
                            )
                            FilterChip(
                                selected = state.includeSystemApps,
                                onClick = { onRefreshApps(true) },
                                label = { Text("含系统应用") }
                            )
                        }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("搜索应用名或包名...") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
        }

        if (state.isLoadingApps) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (state.permissionHealth.hasUsageStatsAccess) {
            val maxAppBytes = filteredApps.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
            items(filteredApps, key = { it.packageName }) { app ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                FormatUtils.formatBytes(app.totalBytes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(6.dp))
                            OutlinedButton(
                                onClick = { onOpenAppStorageSettings(app.packageName) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("清缓存", style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.width(2.dp))
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        }

                        LinearProgressIndicator(
                            progress = { (app.totalBytes.toFloat() / maxAppBytes.toFloat()).coerceIn(0.02f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("本体 ${FormatUtils.formatBytes(app.appBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("数据 ${FormatUtils.formatBytes(app.dataBytes)}", style = MaterialTheme.typography.labelSmall, color = CautionAmber, fontWeight = FontWeight.Medium)
                            Text("缓存 ${FormatUtils.formatBytes(app.cacheBytes)}", style = MaterialTheme.typography.labelSmall, color = SafeGreen, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    desc: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (granted) SafeGreen else CautionAmber,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        if (!granted || actionLabel.contains("Shizuku")) {
            OutlinedButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Text(actionLabel, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Surface(color = SafeGreen.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                Text("已就绪", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = SafeGreen, fontWeight = FontWeight.Bold)
            }
        }
    }
}
