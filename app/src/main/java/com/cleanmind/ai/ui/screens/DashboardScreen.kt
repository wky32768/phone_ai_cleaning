package com.cleanmind.ai.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.CleanupSource
import com.cleanmind.ai.model.FileCategory
import com.cleanmind.ai.model.FileNode
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.ui.DashboardSubView
import com.cleanmind.ai.ui.MainUiState
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FormatUtils

@Composable
fun DashboardScreen(
    state: MainUiState,
    onRequestAllFilesPermission: () -> Unit,
    onStartScan: () -> Unit,
    onOpenSubView: (DashboardSubView) -> Unit,
    onBrowseDirectory: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onAddNodeToQueue: (FileNode, RiskLevel, String, CleanupSource) -> Unit,
    onAddItemsToQueue: (List<CleanupItem>) -> Unit,
    onJumpToAiAgent: () -> Unit,
    onExportReport: () -> Unit
) {
    when (state.dashboardSubView) {
        DashboardSubView.OVERVIEW -> DashboardOverviewContent(
            state = state,
            onRequestAllFilesPermission = onRequestAllFilesPermission,
            onStartScan = onStartScan,
            onOpenSubView = onOpenSubView,
            onBrowseDirectory = onBrowseDirectory,
            onJumpToAiAgent = onJumpToAiAgent,
            onExportReport = onExportReport
        )
        DashboardSubView.LARGE_FILES -> LargeFilesSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onAddNodeToQueue = onAddNodeToQueue
        )
        DashboardSubView.DUPLICATES -> DuplicatesSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onAddItemsToQueue = onAddItemsToQueue
        )
        DashboardSubView.JUNK_AND_APKS -> JunkSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onAddItemsToQueue = onAddItemsToQueue
        )
        DashboardSubView.FOLDER_TREE -> FolderTreeSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onBrowseDirectory = onBrowseDirectory,
            onNavigateUp = onNavigateUp,
            onAddNodeToQueue = onAddNodeToQueue
        )
    }
}

@Composable
private fun DashboardOverviewContent(
    state: MainUiState,
    onRequestAllFilesPermission: () -> Unit,
    onStartScan: () -> Unit,
    onOpenSubView: (DashboardSubView) -> Unit,
    onBrowseDirectory: (String) -> Unit,
    onJumpToAiAgent: () -> Unit,
    onExportReport: () -> Unit
) {
    val snapshot = state.snapshot

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!state.permissionHealth.hasAllFilesAccess) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text("需要「所有文件访问权限」", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "开启后，智清 AI 才能像电脑端一样完整查看手机里的 Download、DCIM、微信导出文件、残留安装包和重复大文件。",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = onRequestAllFilesPermission) {
                            Text("立即前往系统设置开启")
                        }
                    }
                }
            }
        }

        // Hero Storage Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val ratio = snapshot?.overview?.usedRatio ?: 0f
                        StorageGaugeRing(ratio = ratio)

                        Spacer(Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (snapshot != null) "存储空间全景" else "准备扫描手机空间",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (snapshot != null) {
                                Text(
                                    text = "已用 ${FormatUtils.formatBytes(snapshot.overview.usedBytes)} / ${FormatUtils.formatBytes(snapshot.overview.totalBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "剩余可用：${FormatUtils.formatBytes(snapshot.overview.freeBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (snapshot.overview.usedRatio > 0.88f) DangerRed else SafeGreen
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "发现可回收：约 ${FormatUtils.formatBytes(snapshot.reclaimableEstimateBytes)}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            } else {
                                Text(
                                    text = "点击下方开始扫描，全面分析目录体积、大文件、重复文件与垃圾。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (state.scanProgress.isScanning) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                            Text(
                                text = "${state.scanProgress.stage} (${state.scanProgress.scannedFiles} 个文件 · ${FormatUtils.formatBytes(state.scanProgress.scannedBytes)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (state.scanProgress.currentPath.isNotBlank()) {
                                Text(
                                    text = state.scanProgress.currentPath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onStartScan,
                            enabled = !state.scanProgress.isScanning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (snapshot == null) "开始全盘扫描" else "重新扫描")
                        }
                        FilledTonalButton(
                            onClick = onJumpToAiAgent,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("让 AI 侦探看")
                        }
                    }

                    if (snapshot != null) {
                        OutlinedButton(
                            onClick = onExportReport,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("导出空间诊断报告 (可发给电脑端 AI 零费用分析)")
                        }
                    }
                }
            }
        }

        // Quick Module Grid (2x2)
        item {
            val largeCount = snapshot?.largeFiles?.size ?: 0
            val largeBytes = snapshot?.largeFiles?.sumOf { it.sizeBytes } ?: 0L
            val dupCount = snapshot?.duplicates?.size ?: 0
            val dupBytes = snapshot?.duplicates?.sumOf { it.reclaimableBytes } ?: 0L
            val junkCount = snapshot?.junkCandidates?.size ?: 0
            val junkBytes = snapshot?.junkCandidates?.sumOf { it.sizeBytes } ?: 0L
            val dirCount = snapshot?.topDirectories?.size ?: 0

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickModuleCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.Storage,
                        accent = DangerRed,
                        title = "大文件雷达",
                        subtitle = if (snapshot != null) "$largeCount 个 · ${FormatUtils.formatBytes(largeBytes)}" else "待扫描",
                        onClick = { onOpenSubView(DashboardSubView.LARGE_FILES) }
                    )
                    QuickModuleCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.ContentCopy,
                        accent = CautionAmber,
                        title = "重复文件",
                        subtitle = if (snapshot != null) "$dupCount 组 · 可省 ${FormatUtils.formatBytes(dupBytes)}" else "待扫描",
                        onClick = { onOpenSubView(DashboardSubView.DUPLICATES) }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickModuleCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.CleaningServices,
                        accent = SafeGreen,
                        title = "安装包与垃圾",
                        subtitle = if (snapshot != null) "$junkCount 项 · ${FormatUtils.formatBytes(junkBytes)}" else "待扫描",
                        onClick = { onOpenSubView(DashboardSubView.JUNK_AND_APKS) }
                    )
                    QuickModuleCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.FolderOpen,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "目录占用树",
                        subtitle = if (snapshot != null) "$dirCount 个主目录 · 逐层钻取" else "WizTree 视图",
                        onClick = { onOpenSubView(DashboardSubView.FOLDER_TREE) }
                    )
                }
            }
        }

        // Category breakdown
        if (snapshot != null) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("文件分类占用", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        val maxBytes = snapshot.overview.categories.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
                        snapshot.overview.categories.filter { it.fileCount > 0 }.forEach { stat ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${stat.category.label} (${stat.fileCount})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        FormatUtils.formatBytes(stat.totalBytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (stat.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0.02f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                                    color = categoryColor(stat.category),
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Top directories preview
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("最占空间的主目录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { onOpenSubView(DashboardSubView.FOLDER_TREE) }) {
                                Text("查看全部")
                            }
                        }
                        snapshot.topDirectories.take(8).forEach { dir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onBrowseDirectory(dir.path) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dir.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("${dir.fileCount} 个文件", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    FormatUtils.formatBytes(dir.sizeBytes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageGaugeRing(ratio: Float) {
    val ringColor = when {
        ratio >= 0.90f -> DangerRed
        ratio >= 0.75f -> CautionAmber
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(96.dp)) {
        Canvas(modifier = Modifier.size(92.dp)) {
            val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * ratio.coerceIn(0f, 1f),
                useCenter = false,
                style = stroke
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${(ratio * 100).toInt()}%",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = ringColor
            )
            Text("已用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickModuleCard(
    modifier: Modifier,
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun categoryColor(cat: FileCategory): Color = when (cat) {
    FileCategory.VIDEO -> Color(0xFFEF4444)
    FileCategory.IMAGE -> Color(0xFF3B82F6)
    FileCategory.AUDIO -> Color(0xFF8B5CF6)
    FileCategory.APK -> Color(0xFF10B981)
    FileCategory.ARCHIVE -> Color(0xFFF59E0B)
    FileCategory.DOCUMENT -> Color(0xFF06B6D4)
    FileCategory.CACHE_LOG -> Color(0xFF64748B)
    FileCategory.OTHER -> Color(0xFF94A3B8)
}

@Composable
private fun SubScreenHeader(title: String, subtitle: String, onBack: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            trailing?.invoke()
        }
    }
}

@Composable
private fun LargeFilesSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onAddNodeToQueue: (FileNode, RiskLevel, String, CleanupSource) -> Unit
) {
    val files = state.snapshot?.largeFiles.orEmpty()
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader("大文件雷达 (≥5MB)", "共 ${files.size} 个大文件，点击右侧图标加入清理清单", onBack)
        if (files.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无大文件记录，请先在概览页扫描", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(files, key = { it.path }) { node ->
                    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = categoryColor(node.category))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(node.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    FormatUtils.shortenPath(node.path, rootPath),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${FormatUtils.formatBytes(node.sizeBytes)} · ${node.category.label} · ${FormatUtils.formatShortDate(node.lastModified)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = {
                                onAddNodeToQueue(node, RiskLevel.CAUTION, "大文件 (${FormatUtils.formatBytes(node.sizeBytes)})", CleanupSource.DASHBOARD)
                            }) {
                                Icon(Icons.Default.AddTask, contentDescription = "加入清理清单", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicatesSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onAddItemsToQueue: (List<CleanupItem>) -> Unit
) {
    val groups = state.snapshot?.duplicates.orEmpty()
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "重复文件 (${groups.size} 组)",
            subtitle = "自动保留最早的 1 份，仅建议清理多余副本",
            onBack = onBack,
            trailing = {
                if (groups.isNotEmpty()) {
                    TextButton(onClick = {
                        val extras = groups.flatMap { g ->
                            g.files.drop(1).map { dup ->
                                CleanupItem(
                                    path = dup.path,
                                    name = dup.name,
                                    sizeBytes = dup.sizeBytes,
                                    isDirectory = false,
                                    risk = RiskLevel.SAFE,
                                    reason = "重复文件副本（已保留最早副本 ${g.files.first().name}）",
                                    source = CleanupSource.DASHBOARD
                                )
                            }
                        }
                        onAddItemsToQueue(extras)
                    }) {
                        Text("一键勾选副本")
                    }
                }
            }
        )
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("未发现重复文件（≥100KB）", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(groups, key = { it.hash + it.fileSize }) { group ->
                    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "单文件 ${FormatUtils.formatBytes(group.fileSize)} × ${group.files.size} 份",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "可省 ${FormatUtils.formatBytes(group.reclaimableBytes)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SafeGreen,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            group.files.forEachIndexed { idx, file ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (idx == 0) "[保留]" else "[副本]",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (idx == 0) SafeGreen else CautionAmber,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        FormatUtils.shortenPath(file.path, rootPath),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (idx > 0) {
                                        IconButton(
                                            modifier = Modifier.size(32.dp),
                                            onClick = {
                                                onAddItemsToQueue(
                                                    listOf(
                                                        CleanupItem(
                                                            path = file.path,
                                                            name = file.name,
                                                            sizeBytes = file.sizeBytes,
                                                            isDirectory = false,
                                                            risk = RiskLevel.SAFE,
                                                            reason = "重复文件副本（与 ${group.files.first().name} 内容完全一致）",
                                                            source = CleanupSource.DASHBOARD
                                                        )
                                                    )
                                                )
                                            }
                                        ) {
                                            Icon(Icons.Default.AddTask, contentDescription = "加入清单", modifier = Modifier.size(18.dp))
                                        }
                                    }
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
private fun JunkSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onAddItemsToQueue: (List<CleanupItem>) -> Unit
) {
    val items = state.snapshot?.junkCandidates.orEmpty()
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "安装包与垃圾候选 (${items.size})",
            subtitle = "APK、日志临时文件、缩略图缓存、空文件夹等",
            onBack = onBack,
            trailing = {
                val safeItems = items.filter { it.risk == RiskLevel.SAFE }
                if (safeItems.isNotEmpty()) {
                    TextButton(onClick = {
                        onAddItemsToQueue(
                            safeItems.map { j ->
                                CleanupItem(
                                    path = j.path,
                                    name = j.name,
                                    sizeBytes = j.sizeBytes,
                                    isDirectory = j.isDirectory,
                                    risk = j.risk,
                                    reason = "[${j.kind.label}] ${j.reason}",
                                    source = CleanupSource.DASHBOARD
                                )
                            }
                        )
                    }) {
                        Text("全选安全项")
                    }
                }
            }
        )
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("非常干净！未发现冗余安装包或垃圾文件", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.path }) { j ->
                    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (j.isDirectory) Icons.Default.Folder else Icons.Default.Android,
                                contentDescription = null,
                                tint = if (j.risk == RiskLevel.SAFE) SafeGreen else CautionAmber
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(j.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    FormatUtils.shortenPath(j.path, rootPath),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${j.kind.label} · ${FormatUtils.formatBytes(j.sizeBytes)} · ${j.reason}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (j.risk == RiskLevel.SAFE) SafeGreen else CautionAmber,
                                    maxLines = 2
                                )
                            }
                            IconButton(onClick = {
                                onAddItemsToQueue(
                                    listOf(
                                        CleanupItem(
                                            path = j.path,
                                            name = j.name,
                                            sizeBytes = j.sizeBytes,
                                            isDirectory = j.isDirectory,
                                            risk = j.risk,
                                            reason = "[${j.kind.label}] ${j.reason}",
                                            source = CleanupSource.DASHBOARD
                                        )
                                    )
                                )
                            }) {
                                Icon(Icons.Default.AddTask, contentDescription = "加入清理清单", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderTreeSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onBrowseDirectory: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onAddNodeToQueue: (FileNode, RiskLevel, String, CleanupSource) -> Unit
) {
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    val shortCurrent = FormatUtils.shortenPath(state.currentBrowsePath, rootPath)
    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "目录占用树 (WizTree 模式)",
            subtitle = "当前：$shortCurrent",
            onBack = {
                if (state.currentBrowsePath != rootPath) onNavigateUp() else onBack()
            },
            trailing = {
                if (state.currentBrowsePath != rootPath) {
                    TextButton(onClick = onBack) { Text("回概览") }
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.currentBrowseItems, key = { it.path }) { node ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = node.isDirectory) { onBrowseDirectory(node.path) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (node.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else categoryColor(node.category)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(node.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildString {
                                    append(FormatUtils.formatBytes(node.sizeBytes))
                                    if (node.isDirectory) append(" · ${node.fileCount} 项")
                                    append(" · ${FormatUtils.formatShortDate(node.lastModified)}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            onAddNodeToQueue(
                                node,
                                if (node.isDirectory) RiskLevel.CAUTION else RiskLevel.CAUTION,
                                "从目录树手动选取 (${shortCurrent})",
                                CleanupSource.MANUAL
                            )
                        }) {
                            Icon(Icons.Default.AddTask, contentDescription = "加入清理清单", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
