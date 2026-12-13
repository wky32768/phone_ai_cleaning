package com.cleanmind.ai.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.CleanupSource
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.shizuku.ShizukuManager
import com.cleanmind.ai.shizuku.ShizukuStatus
import com.cleanmind.ai.ui.MainUiState
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FormatUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppsAndDeepScanScreen(
    state: MainUiState,
    onRequestAllFiles: () -> Unit,
    onRequestUsageStats: () -> Unit,
    onOpenSelfPermissions: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onScanAndroidData: () -> Unit,
    onTrimAllCaches: () -> Unit,
    onBrowseAndroidDataDir: (String) -> Unit,
    onPickSafAndroidData: (String?) -> Unit,
    onDeleteSafItem: (Uri, String) -> Unit,
    onToggleCleanupItem: (CleanupItem) -> Unit,
    onAddCleanupItems: (List<CleanupItem>) -> Unit,
    onJumpToQueue: () -> Unit,
    onRefreshApps: (Boolean) -> Unit,
    onOpenAppStorageSettings: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var showSafShortcuts by remember { mutableStateOf(false) }

    // Automatically refresh app list when opening this tab
    LaunchedEffect(Unit) {
        if (state.appList.isEmpty() && !state.isLoadingApps) {
            onRefreshApps(state.includeSystemApps)
        }
    }

    val filteredApps = remember(state.appList, searchQuery) {
        if (searchQuery.isBlank()) state.appList
        else state.appList.filter {
            it.appName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }
    val queuedPaths = state.queuedPaths

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Android/data Deep Cleaner Card (Shizuku + SAF Direct Jump)
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = DangerRed)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Android/data 隐藏垃圾深度清理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "突破 Android 11~15 限制，直扫微信/QQ/B站/抖音缓存与卸载残留",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Shizuku status pill & action
                    val shizukuColor = when (state.shizukuStatus) {
                        ShizukuStatus.READY -> SafeGreen
                        ShizukuStatus.NEED_PERMISSION -> CautionAmber
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        color = shizukuColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "方案 1 (推荐，免 Root)：Shizuku — ${state.shizukuStatus.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = shizukuColor
                                )
                                Text(
                                    when (state.shizukuStatus) {
                                        ShizukuStatus.NOT_INSTALLED -> "下载 Shizuku 并用系统「无线调试」启动，即可获得全部 Android/data 读写清理能力（同时 AI 侦探也能直接查看！）"
                                        ShizukuStatus.NOT_RUNNING -> "请先打开 Shizuku App 点击「启动」（无线调试启动，无需电脑和 Root），然后回到这里。"
                                        ShizukuStatus.NEED_PERMISSION -> "Shizuku 已运行！点右侧一键授权给智清 AI，即可立刻扫描 Android/data。"
                                        ShizukuStatus.READY -> "已打通 Android/data 完整读写通道，AI 侦探与下方扫描均可直接清理隐藏垃圾！"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            when (state.shizukuStatus) {
                                ShizukuStatus.NOT_INSTALLED -> OutlinedButton(onClick = onOpenShizukuApp) { Text("下载") }
                                ShizukuStatus.NOT_RUNNING -> OutlinedButton(onClick = onOpenShizukuApp) { Text("去启动") }
                                ShizukuStatus.NEED_PERMISSION -> Button(onClick = onRequestShizukuPermission) { Text("授权") }
                                ShizukuStatus.READY -> Button(
                                    onClick = onScanAndroidData,
                                    enabled = !state.isScanningAndroidData
                                ) {
                                    if (state.isScanningAndroidData) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                    } else {
                                        Text("深扫")
                                    }
                                }
                            }
                        }
                    }

                    if (state.androidDataError != null) {
                        Text(state.androidDataError, style = MaterialTheme.typography.labelSmall, color = DangerRed)
                    }

                    if (state.shizukuStatus == ShizukuStatus.READY) {
                        FilledTonalButton(
                            onClick = onTrimAllCaches,
                            enabled = !state.isTrimmingAllCaches,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (state.isTrimmingAllCaches) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("正在清空全机所有 App 系统缓存...")
                            } else {
                                Text("⚡ 一键清空全机所有 App 缓存 (免 Root，不丢账号/聊天记录)")
                            }
                        }
                    }

                    // Shizuku Android/data scan results!
                    val adResult = state.androidDataResult
                    if (adResult != null) {
                        HorizontalDivider()
                        val residualCount = adResult.uninstalledResiduals.size
                        val residualBytes = adResult.uninstalledResiduals.sumOf { it.totalBytes }
                        Text(
                            "Android/data 总计：${FormatUtils.formatBytes(adResult.totalBytes)} · 隐藏缓存/日志：${FormatUtils.formatBytes(adResult.totalCacheBytes)} · 已卸载残留：$residualCount 个",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        if (adResult.bugreportsBytes > 0L) {
                            val brMarked = adResult.bugreportsPath in queuedPaths
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onToggleCleanupItem(
                                            CleanupItem(
                                                path = adResult.bugreportsPath,
                                                name = "系统隐藏 Bugreport 日志包 (${adResult.bugreportsCount} 个)",
                                                sizeBytes = adResult.bugreportsBytes,
                                                isDirectory = true,
                                                risk = RiskLevel.SAFE,
                                                reason = "系统遗留的崩溃抓取调试 zip 包，100% 纯垃圾，可直接清理",
                                                source = CleanupSource.DASHBOARD
                                            )
                                        )
                                    },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.2.dp, DangerRed),
                                color = DangerRed.copy(alpha = if (brMarked) 0.14f else 0.06f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "发现系统隐藏 Bugreport 垃圾包 (${FormatUtils.formatBytes(adResult.bugreportsBytes)})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = DangerRed
                                        )
                                        Text(
                                            "共 ${adResult.bugreportsCount} 个系统调试日志包，普通清理软件看不到，点此标红删除",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        if (brMarked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = DangerRed
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val allCacheDirs = adResult.packages.flatMap { p ->
                                p.cleanableDirs.map { cd ->
                                    CleanupItem(
                                        path = cd.path,
                                        name = "${p.appName}/${cd.name}",
                                        sizeBytes = cd.sizeBytes,
                                        isDirectory = true,
                                        risk = RiskLevel.SAFE,
                                        reason = "[Android/data] ${cd.reason}",
                                        source = CleanupSource.DASHBOARD
                                    )
                                }
                            }
                            if (allCacheDirs.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = { onAddCleanupItems(allCacheDirs) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("标红全部缓存 (${allCacheDirs.size})", maxLines = 1)
                                }
                            }
                            if (residualCount > 0) {
                                Button(
                                    onClick = {
                                        onAddCleanupItems(
                                            adResult.uninstalledResiduals.map { p ->
                                                CleanupItem(
                                                    path = p.path,
                                                    name = p.appName,
                                                    sizeBytes = p.totalBytes,
                                                    isDirectory = true,
                                                    risk = RiskLevel.SAFE,
                                                    reason = "已卸载应用的 Android/data 残留目录 (${FormatUtils.formatBytes(residualBytes)})",
                                                    source = CleanupSource.DASHBOARD
                                                )
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("标红卸载残留 ($residualCount)", maxLines = 1)
                                }
                            }
                        }

                        // Top 12 packages inside Android/data
                        adResult.packages.take(12).forEach { pkg ->
                            val isPkgMarked = pkg.path in queuedPaths
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                border = if (isPkgMarked) BorderStroke(1.2.dp, DangerRed) else null,
                                color = if (isPkgMarked) DangerRed.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                pkg.appName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (pkg.isUninstalledResidual || isPkgMarked) DangerRed else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${FormatUtils.formatBytes(pkg.totalBytes)}（缓存 ${FormatUtils.formatBytes(pkg.cacheBytes)} · ${pkg.fileCount} 文件）",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { onBrowseAndroidDataDir(pkg.path) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.FolderOpen, contentDescription = "查看目录", modifier = Modifier.size(18.dp))
                                        }
                                        if (pkg.isUninstalledResidual) {
                                            IconButton(
                                                onClick = {
                                                    onToggleCleanupItem(
                                                        CleanupItem(
                                                            path = pkg.path,
                                                            name = pkg.appName,
                                                            sizeBytes = pkg.totalBytes,
                                                            isDirectory = true,
                                                            risk = RiskLevel.SAFE,
                                                            reason = "已卸载应用残留目录",
                                                            source = CleanupSource.DASHBOARD
                                                        )
                                                    )
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    if (isPkgMarked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                    contentDescription = "标红删除残留",
                                                    tint = if (isPkgMarked) DangerRed else MaterialTheme.colorScheme.outline
                                                )
                                            }
                                        }
                                    }
                                    // Direct cleanable cache chips inside this package
                                    if (pkg.cleanableDirs.isNotEmpty()) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            pkg.cleanableDirs.forEach { cd ->
                                                val cdMarked = cd.path in queuedPaths
                                                FilterChip(
                                                    selected = cdMarked,
                                                    onClick = {
                                                        onToggleCleanupItem(
                                                            CleanupItem(
                                                                path = cd.path,
                                                                name = "${pkg.appName}/${cd.name}",
                                                                sizeBytes = cd.sizeBytes,
                                                                isDirectory = true,
                                                                risk = RiskLevel.SAFE,
                                                                reason = "[Android/data] ${cd.reason}",
                                                                source = CleanupSource.DASHBOARD
                                                            )
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            "${if (cdMarked) "✓待删 " else "清 "}${cd.name} (${FormatUtils.formatBytes(cd.sizeBytes)})",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (cdMarked) DangerRed else MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.selectedQueueCount > 0) {
                            Button(
                                onClick = onJumpToQueue,
                                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("去确认删除已标红的 ${state.selectedQueueCount} 项 (${FormatUtils.formatBytes(state.selectedQueueBytes)})")
                            }
                        }
                    }

                    // Method 2: SAF direct jump into Android/data or specific big apps (no Shizuku needed on Android 11-13 & many ROMs)
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showSafShortcuts = !showSafShortcuts },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "方案 2 (免 Shizuku 尝试)：SAF 直达指定 App 的 Android/data",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(if (showSafShortcuts) "收起" else "展开", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (showSafShortcuts) {
                        Text(
                            "适用于 Android 11~13 及部分国产系统：直接跳转到对应应用的 Android/data 目录点击「使用此文件夹」即可授权扫描与删除。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ShizukuManager.POPULAR_ANDROID_DATA_TARGETS.forEach { (label, pkg) ->
                                AssistChip(
                                    onClick = { onPickSafAndroidData(pkg) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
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

        // 2. Permissions status summary
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("基础权限状态 (${state.permissionHealth.androidVersionLabel})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    PermissionStatusRow(
                        title = "所有文件访问权限",
                        desc = "用于扫描内部存储、大文件与重复文件",
                        granted = state.permissionHealth.hasAllFilesAccess,
                        actionLabel = "去开启",
                        onAction = onRequestAllFiles
                    )
                    HorizontalDivider()
                    PermissionStatusRow(
                        title = "应用使用情况访问",
                        desc = "用于读取每个 App 真实的数据与缓存大小",
                        granted = state.permissionHealth.hasUsageStatsAccess,
                        actionLabel = "去授权",
                        onAction = onRequestUsageStats
                    )
                }
            }
        }

        // 3. App Storage Ranking (Always visible with clear OEM diagnostics!)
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
                            Text("应用存储占用排行 (${filteredApps.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { onRefreshApps(state.includeSystemApps) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新")
                        }
                    }

                    if (!state.appRankingDiagnostic.isNullOrBlank()) {
                        Surface(
                            color = CautionAmber.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    state.appRankingDiagnostic,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!state.permissionHealth.hasUsageStatsAccess) {
                                        Button(onClick = onRequestUsageStats) { Text("开启使用情况权限") }
                                    }
                                    OutlinedButton(onClick = onOpenSelfPermissions) {
                                        Text("打开本应用权限页")
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = !state.includeSystemApps,
                            onClick = { onRefreshApps(false) },
                            label = { Text("常用应用") }
                        )
                        FilterChip(
                            selected = state.includeSystemApps,
                            onClick = { onRefreshApps(true) },
                            label = { Text("含全部系统应用") }
                        )
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索应用名或包名（如 微信、抖音、B站）...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }

        if (state.isLoadingApps) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (filteredApps.isEmpty()) {
            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("暂未读取到应用列表", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "如使用小米/红米/OPPO/vivo/华为手机，请点击下方按钮进入「权限管理」开启「获取应用列表」与「使用情况访问」，再点刷新。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onOpenSelfPermissions) { Text("打开应用权限页") }
                            OutlinedButton(onClick = { onRefreshApps(true) }) { Text("重新扫描") }
                        }
                    }
                }
            }
        } else {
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
                                Text("去清理", style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.width(2.dp))
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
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
        if (!granted) {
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
