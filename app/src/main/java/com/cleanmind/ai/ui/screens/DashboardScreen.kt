package com.cleanmind.ai.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.CleanupSource
import com.cleanmind.ai.model.FileCategory
import com.cleanmind.ai.model.FileNode
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.storage.CompressPreset
import com.cleanmind.ai.ui.DashboardSubView
import com.cleanmind.ai.ui.MainUiState
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FormatUtils
import java.io.File

@Composable
fun DashboardScreen(
    state: MainUiState,
    onRequestAllFilesPermission: () -> Unit,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onOpenSubView: (DashboardSubView) -> Unit,
    onBrowseDirectory: (String) -> Unit,
    onNavigateUp: () -> Boolean,
    onToggleNodeInQueue: (FileNode, RiskLevel, String, CleanupSource) -> Unit,
    onToggleItemInQueue: (CleanupItem) -> Unit,
    onAddItemsToQueue: (List<CleanupItem>) -> Unit,
    onCompressPhotos: (List<FileNode>, CompressPreset) -> Unit,
    onCancelCompress: () -> Unit,
    onPreviewFile: (FileNode) -> Unit,
    onJumpToAiAgent: () -> Unit,
    onJumpToAppsAndAndroidData: () -> Unit,
    onJumpToQueue: () -> Unit,
    onOpenUpdateDownload: (String) -> Unit,
    onExportReport: () -> Unit
) {
    var inlineImagePreview by remember { mutableStateOf<FileNode?>(null) }

    fun handlePreview(node: FileNode) {
        if (!node.isDirectory && node.category == FileCategory.IMAGE) {
            inlineImagePreview = node
        } else {
            onPreviewFile(node)
        }
    }

    BackHandler(enabled = state.dashboardSubView != DashboardSubView.OVERVIEW) {
        if (state.dashboardSubView == DashboardSubView.FOLDER_TREE) {
            if (!onNavigateUp()) {
                onOpenSubView(DashboardSubView.OVERVIEW)
            }
        } else {
            onOpenSubView(DashboardSubView.OVERVIEW)
        }
    }

    when (state.dashboardSubView) {
        DashboardSubView.OVERVIEW -> DashboardOverviewContent(
            state = state,
            onRequestAllFilesPermission = onRequestAllFilesPermission,
            onStartScan = onStartScan,
            onCancelScan = onCancelScan,
            onOpenSubView = onOpenSubView,
            onBrowseDirectory = onBrowseDirectory,
            onJumpToAiAgent = onJumpToAiAgent,
            onJumpToAppsAndAndroidData = onJumpToAppsAndAndroidData,
            onOpenUpdateDownload = onOpenUpdateDownload,
            onExportReport = onExportReport
        )
        DashboardSubView.LARGE_FILES -> LargeFilesSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onToggleNodeInQueue = onToggleNodeInQueue,
            onPreviewFile = ::handlePreview,
            onJumpToQueue = onJumpToQueue
        )
        DashboardSubView.DUPLICATES -> DuplicatesSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onToggleItemInQueue = onToggleItemInQueue,
            onAddItemsToQueue = onAddItemsToQueue,
            onJumpToQueue = onJumpToQueue
        )
        DashboardSubView.JUNK_AND_APKS -> JunkSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onToggleItemInQueue = onToggleItemInQueue,
            onAddItemsToQueue = onAddItemsToQueue,
            onJumpToQueue = onJumpToQueue
        )
        DashboardSubView.SOCIAL_RADAR -> SocialRadarSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onToggleNodeInQueue = onToggleNodeInQueue,
            onPreviewFile = ::handlePreview,
            onJumpToQueue = onJumpToQueue
        )
        DashboardSubView.PHOTO_COMPRESSOR -> PhotoCompressorSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onCompressPhotos = onCompressPhotos,
            onCancelCompress = onCancelCompress,
            onPreviewFile = ::handlePreview
        )
        DashboardSubView.FOLDER_TREE -> FolderTreeSubScreen(
            state = state,
            onBack = { onOpenSubView(DashboardSubView.OVERVIEW) },
            onBrowseDirectory = onBrowseDirectory,
            onNavigateUp = { onNavigateUp() },
            onToggleNodeInQueue = onToggleNodeInQueue,
            onPreviewFile = ::handlePreview,
            onJumpToQueue = onJumpToQueue
        )
    }

    val previewImg = inlineImagePreview
    if (previewImg != null) {
        Dialog(
            onDismissRequest = { inlineImagePreview = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(previewImg.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FormatUtils.formatBytes(previewImg.sizeBytes)} · ${FormatUtils.formatDateTime(previewImg.lastModified)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { inlineImagePreview = null }) {
                            Icon(Icons.Default.Close, contentDescription = "关闭")
                        }
                    }
                    AsyncImage(
                        model = File(previewImg.path),
                        contentDescription = previewImg.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkedQueueBottomBar(state: MainUiState, onJumpToQueue: () -> Unit) {
    if (state.selectedQueueCount <= 0) return
    Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "已标红 ${state.selectedQueueCount} 项待删",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = DangerRed
                )
                Text(
                    "预计释放 ${FormatUtils.formatBytes(state.selectedQueueBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onJumpToQueue,
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("去确认删除")
            }
        }
    }
}

@Composable
private fun DashboardOverviewContent(
    state: MainUiState,
    onRequestAllFilesPermission: () -> Unit,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onOpenSubView: (DashboardSubView) -> Unit,
    onBrowseDirectory: (String) -> Unit,
    onJumpToAiAgent: () -> Unit,
    onJumpToAppsAndAndroidData: () -> Unit,
    onOpenUpdateDownload: (String) -> Unit,
    onExportReport: () -> Unit
) {
    val snapshot = state.snapshot

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Update available banner
        val upd = state.updateInfo
        if (upd != null && upd.hasUpdate) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("发现新版本 ${upd.latestVersion}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("当前 v${upd.currentVersion}，点击下载可直接覆盖更新", style = MaterialTheme.typography.labelSmall)
                        }
                        Button(onClick = { onOpenUpdateDownload(upd.apkDownloadUrl) }) {
                            Text("更新")
                        }
                    }
                }
            }
        }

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
                            Text("立即前往开启权限")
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
                                if (state.lifetimeStats.totalFreedBytes > 0L) {
                                    Text(
                                        text = "已累计帮手机腾出 ${FormatUtils.formatBytes(state.lifetimeStats.totalFreedBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SafeGreen,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Text(
                                    text = "点击下方开始扫描，全面分析目录体积、微信/QQ/录屏大户、大文件、重复文件与垃圾。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (state.scanProgress.isScanning) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${state.scanProgress.stage} (${state.scanProgress.scannedFiles} 文件 · ${FormatUtils.formatBytes(state.scanProgress.scannedBytes)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onCancelScan, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("取消", style = MaterialTheme.typography.labelSmall, color = DangerRed)
                                }
                            }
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
                            Text("导出空间诊断报告 (发给电脑端 AI 零费用分析)")
                        }
                    }
                }
            }
        }

        // Quick Module Grid (3x2 including Social/WeChat Radar & Android/data!)
        item {
            val largeCount = snapshot?.largeFiles?.size ?: 0
            val largeBytes = snapshot?.largeFiles?.sumOf { it.sizeBytes } ?: 0L
            val dupCount = snapshot?.duplicates?.size ?: 0
            val dupBytes = snapshot?.duplicates?.sumOf { it.reclaimableBytes } ?: 0L
            val junkCount = snapshot?.junkCandidates?.size ?: 0
            val junkBytes = snapshot?.junkCandidates?.sumOf { it.sizeBytes } ?: 0L
            val socialBytes = snapshot?.socialBuckets?.sumOf { it.totalBytes } ?: 0L
            val socialCount = snapshot?.socialBuckets?.size ?: 0
            val dirCount = snapshot?.topDirectories?.size ?: 0

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickModuleCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.Forum,
                        accent = Color(0xFF07C160),
                        title = "微信/QQ/录屏大户",
                        subtitle = if (snapshot != null) "$socialCount 类 · ${FormatUtils.formatBytes(socialBytes)}" else "专项排查",
                        onClick = { onOpenSubView(DashboardSubView.SOCIAL_RADAR) }
                    )
                    QuickModuleCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.FolderSpecial,
                        accent = DangerRed,
                        title = "Android/data 深清",
                        subtitle = state.androidDataResult?.let { FormatUtils.formatBytes(it.totalBytes) } ?: state.shizukuStatus.label,
                        onClick = onJumpToAppsAndAndroidData
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickModuleCard(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.Storage,
                        accent = Color(0xFFEA580C),
                        title = "大文件雷达",
                        subtitle = if (snapshot != null) "$largeCount 个 · ${FormatUtils.formatBytes(largeBytes)}" else "支持预览播放",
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
                // High-impact Photo Compressor card (reclaim GBs without deleting a single photo!)
                val bigJpegs = snapshot?.largePhotos?.filter { it.extension.lowercase() in setOf("jpg", "jpeg") }.orEmpty()
                val bigJpegBytes = bigJpegs.sumOf { it.sizeBytes }
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenSubView(DashboardSubView.PHOTO_COMPRESSOR) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.PhotoSizeSelectLarge, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("大图无损观感瘦身（一张照片都不删！）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                if (snapshot != null && bigJpegs.isNotEmpty()) {
                                    "发现 ${bigJpegs.size} 张 ≥2MB 大图（共 ${FormatUtils.formatBytes(bigJpegBytes)}），压缩可省约 60%~80% 空间"
                                } else {
                                    "保留全部回忆和相册拍摄时间，仅缩小超高体积 JPG 照片"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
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
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun SocialRadarSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onToggleNodeInQueue: (FileNode, RiskLevel, String, CleanupSource) -> Unit,
    onPreviewFile: (FileNode) -> Unit,
    onJumpToQueue: () -> Unit
) {
    val buckets = state.snapshot?.socialBuckets.orEmpty()
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    val queuedPaths = state.queuedPaths
    var selectedBucketId by remember(buckets) { mutableStateOf(buckets.firstOrNull()?.id) }
    val activeBucket = buckets.firstOrNull { it.id == selectedBucketId } ?: buckets.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader("微信 / QQ / 录屏 / 下载大户", "点击条目直接标红待删，点预览图标可先看内容", onBack)
        if (buckets.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("暂无社交与下载专项记录，请先全盘扫描", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(buckets, key = { it.id }) { b ->
                    FilterChip(
                        selected = activeBucket?.id == b.id,
                        onClick = { selectedBucketId = b.id },
                        label = { Text("${b.title} (${FormatUtils.formatBytes(b.totalBytes)})") }
                    )
                }
            }
            if (activeBucket != null) {
                Text(
                    text = "${activeBucket.subtitle} · 共 ${activeBucket.fileCount} 个文件，显示体积最大的 ${activeBucket.files.size} 个",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(activeBucket.files, key = { it.path }) { node ->
                        FileActionCard(
                            node = node,
                            rootPath = rootPath,
                            isMarked = node.path in queuedPaths,
                            onToggle = {
                                onToggleNodeInQueue(
                                    node,
                                    RiskLevel.CAUTION,
                                    "[${activeBucket.title}] ${FormatUtils.formatBytes(node.sizeBytes)}",
                                    CleanupSource.DASHBOARD
                                )
                            },
                            onPreview = { onPreviewFile(node) }
                        )
                    }
                }
            }
        }
        MarkedQueueBottomBar(state, onJumpToQueue)
    }
}

@Composable
private fun LargeFilesSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onToggleNodeInQueue: (FileNode, RiskLevel, String, CleanupSource) -> Unit,
    onPreviewFile: (FileNode) -> Unit,
    onJumpToQueue: () -> Unit
) {
    val allFiles = state.snapshot?.largeFiles.orEmpty()
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    val queuedPaths = state.queuedPaths

    var filterCategory by remember { mutableStateOf<FileCategory?>(null) }
    var sortByOldest by remember { mutableStateOf(false) }

    val displayed = remember(allFiles, filterCategory, sortByOldest) {
        val f = if (filterCategory == null) allFiles else allFiles.filter { it.category == filterCategory }
        if (sortByOldest) f.sortedBy { it.lastModified } else f.sortedByDescending { it.sizeBytes }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "大文件雷达 (${displayed.size})",
            subtitle = "点条目直接标红待删，点右侧按钮可先预览/播放",
            onBack = onBack,
            trailing = {
                TextButton(onClick = { sortByOldest = !sortByOldest }) {
                    Text(if (sortByOldest) "最久未动" else "体积最大")
                }
            }
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = filterCategory == null,
                    onClick = { filterCategory = null },
                    label = { Text("全部 (${allFiles.size})") }
                )
            }
            items(listOf(FileCategory.VIDEO, FileCategory.IMAGE, FileCategory.APK, FileCategory.ARCHIVE, FileCategory.DOCUMENT, FileCategory.OTHER)) { cat ->
                val cnt = allFiles.count { it.category == cat }
                if (cnt > 0) {
                    FilterChip(
                        selected = filterCategory == cat,
                        onClick = { filterCategory = cat },
                        label = { Text("${cat.label} ($cnt)") }
                    )
                }
            }
        }

        if (displayed.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("当前分类暂无大文件", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(displayed, key = { it.path }) { node ->
                    FileActionCard(
                        node = node,
                        rootPath = rootPath,
                        isMarked = node.path in queuedPaths,
                        onToggle = {
                            onToggleNodeInQueue(node, RiskLevel.CAUTION, "大文件 (${FormatUtils.formatBytes(node.sizeBytes)})", CleanupSource.DASHBOARD)
                        },
                        onPreview = { onPreviewFile(node) }
                    )
                }
            }
        }
        MarkedQueueBottomBar(state, onJumpToQueue)
    }
}

@Composable
private fun FileActionCard(
    node: FileNode,
    rootPath: String,
    isMarked: Boolean,
    onToggle: () -> Unit,
    onPreview: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        border = if (isMarked) BorderStroke(1.5.dp, DangerRed) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (isMarked) DangerRed.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!node.isDirectory && node.category == FileCategory.IMAGE) {
                AsyncImage(
                    model = File(node.path),
                    contentDescription = node.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background((if (isMarked) DangerRed else categoryColor(node.category)).copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (node.category == FileCategory.VIDEO) Icons.Default.PlayArrow else Icons.AutoMirrored.Filled.InsertDriveFile,
                        contentDescription = null,
                        tint = if (isMarked) DangerRed else categoryColor(node.category)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    node.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isMarked) DangerRed else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                    color = if (isMarked) DangerRed else MaterialTheme.colorScheme.primary
                )
            }
            if (!node.isDirectory) {
                IconButton(onClick = onPreview, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Visibility, contentDescription = "预览", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(
                imageVector = if (isMarked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (isMarked) "已标红待删" else "标红待删",
                tint = if (isMarked) DangerRed else MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun DuplicatesSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onToggleItemInQueue: (CleanupItem) -> Unit,
    onAddItemsToQueue: (List<CleanupItem>) -> Unit,
    onJumpToQueue: () -> Unit
) {
    val groups = state.snapshot?.duplicates.orEmpty()
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    val queuedPaths = state.queuedPaths

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "重复文件 (${groups.size} 组)",
            subtitle = "自动保留最早的 1 份，点击副本可标红待删",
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
                        Text("一键标红副本", color = DangerRed)
                    }
                }
            }
        )
        if (groups.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("未发现重复文件（≥100KB）", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                                val isMarked = file.path in queuedPaths
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = idx > 0) {
                                            onToggleItemInQueue(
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
                                        },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isMarked) DangerRed.copy(alpha = 0.12f) else Color.Transparent
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            when {
                                                idx == 0 -> "[保留]"
                                                isMarked -> "[待删]"
                                                else -> "[副本]"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                idx == 0 -> SafeGreen
                                                isMarked -> DangerRed
                                                else -> CautionAmber
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            FormatUtils.shortenPath(file.path, rootPath),
                                            modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isMarked) DangerRed else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (idx > 0) {
                                            Icon(
                                                imageVector = if (isMarked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (isMarked) DangerRed else MaterialTheme.colorScheme.outline,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        MarkedQueueBottomBar(state, onJumpToQueue)
    }
}

@Composable
private fun JunkSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onToggleItemInQueue: (CleanupItem) -> Unit,
    onAddItemsToQueue: (List<CleanupItem>) -> Unit,
    onJumpToQueue: () -> Unit
) {
    val items = state.snapshot?.junkCandidates.orEmpty()
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    val queuedPaths = state.queuedPaths

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "安装包与垃圾候选 (${items.size})",
            subtitle = "点击条目即可标红待删",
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
                        Text("全选安全项", color = DangerRed)
                    }
                }
            }
        )
        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("非常干净！未发现冗余安装包或垃圾文件", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.path }) { j ->
                    val isMarked = j.path in queuedPaths
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onToggleItemInQueue(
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
                            },
                        shape = RoundedCornerShape(14.dp),
                        border = if (isMarked) BorderStroke(1.5.dp, DangerRed) else null,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isMarked) DangerRed.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (j.isDirectory) Icons.Default.Folder else Icons.Default.Android,
                                contentDescription = null,
                                tint = if (isMarked) DangerRed else if (j.risk == RiskLevel.SAFE) SafeGreen else CautionAmber
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    j.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isMarked) DangerRed else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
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
                                    color = if (isMarked) DangerRed else if (j.risk == RiskLevel.SAFE) SafeGreen else CautionAmber,
                                    maxLines = 2
                                )
                            }
                            Icon(
                                imageVector = if (isMarked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isMarked) DangerRed else MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        }
        MarkedQueueBottomBar(state, onJumpToQueue)
    }
}

@Composable
private fun FolderTreeSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onBrowseDirectory: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onToggleNodeInQueue: (FileNode, RiskLevel, String, CleanupSource) -> Unit,
    onPreviewFile: (FileNode) -> Unit,
    onJumpToQueue: () -> Unit
) {
    val rootPath = state.snapshot?.rootPath ?: "/storage/emulated/0"
    val shortCurrent = FormatUtils.shortenPath(state.currentBrowsePath, rootPath)
    val queuedPaths = state.queuedPaths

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
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.currentBrowseItems, key = { it.path }) { node ->
                val isMarked = node.path in queuedPaths
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (node.isDirectory) {
                                onBrowseDirectory(node.path)
                            } else {
                                onToggleNodeInQueue(node, RiskLevel.CAUTION, "目录树选取 ($shortCurrent)", CleanupSource.MANUAL)
                            }
                        },
                    shape = RoundedCornerShape(14.dp),
                    border = if (isMarked) BorderStroke(1.5.dp, DangerRed) else null,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isMarked) DangerRed.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (node.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = if (isMarked) DangerRed else if (node.isDirectory) MaterialTheme.colorScheme.primary else categoryColor(node.category)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                node.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isMarked) DangerRed else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                        if (!node.isDirectory) {
                            IconButton(onClick = { onPreviewFile(node) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Visibility, contentDescription = "预览", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = {
                            onToggleNodeInQueue(
                                node,
                                RiskLevel.CAUTION,
                                "从目录树手动选取 ($shortCurrent)",
                                CleanupSource.MANUAL
                            )
                        }) {
                            Icon(
                                imageVector = if (isMarked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = if (isMarked) "已标红待删" else "标红待删",
                                tint = if (isMarked) DangerRed else MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        }
        MarkedQueueBottomBar(state, onJumpToQueue)
    }
}

@Composable
private fun PhotoCompressorSubScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onCompressPhotos: (List<FileNode>, CompressPreset) -> Unit,
    onCancelCompress: () -> Unit,
    onPreviewFile: (FileNode) -> Unit
) {
    val candidates = remember(state.snapshot) {
        state.snapshot?.largePhotos
            ?.filter { it.extension.lowercase() in setOf("jpg", "jpeg") }
            .orEmpty()
    }
    var preset by remember { mutableStateOf(CompressPreset.HIGH_QUALITY) }
    var selectedPaths by remember(candidates) {
        mutableStateOf(candidates.take(50).mapTo(LinkedHashSet()) { it.path })
    }
    var showConfirm by remember { mutableStateOf(false) }

    val selectedList = remember(candidates, selectedPaths) {
        candidates.filter { it.path in selectedPaths }
    }
    val selectedBytes = selectedList.sumOf { it.sizeBytes }
    val estimatedSaving = (selectedBytes * if (preset == CompressPreset.HIGH_QUALITY) 0.62 else 0.76).toLong()

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "大图无损观感瘦身 (${candidates.size} 张)",
            subtitle = "保留相册时间顺序与方向，不删除任何照片",
            onBack = onBack,
            trailing = {
                if (candidates.isNotEmpty()) {
                    TextButton(onClick = {
                        selectedPaths = if (selectedPaths.size == candidates.size) {
                            LinkedHashSet()
                        } else {
                            candidates.mapTo(LinkedHashSet()) { it.path }
                        }
                    }) {
                        Text(if (selectedPaths.size == candidates.size) "全不选" else "全选")
                    }
                }
            }
        )

        Surface(tonalElevation = 1.dp, color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompressPreset.entries.forEach { p ->
                        FilterChip(
                            selected = preset == p,
                            onClick = { preset = p },
                            label = { Text("${p.label} (${p.maxEdgePx}px)") }
                        )
                    }
                }
                Text(preset.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.isCompressingPhotos) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            state.compressProgressText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = onCancelCompress) { Text("停止", color = DangerRed) }
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("未发现 ≥2MB 的 JPG 大图，你的相册已经很精简啦！", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(candidates, key = { it.path }) { node ->
                    val checked = node.path in selectedPaths
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = LinkedHashSet(selectedPaths)
                                if (checked) next.remove(node.path) else next.add(node.path)
                                selectedPaths = next
                            },
                        shape = RoundedCornerShape(14.dp),
                        border = if (checked) BorderStroke(1.5.dp, SafeGreen) else null,
                        colors = CardDefaults.cardColors(
                            containerColor = if (checked) SafeGreen.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = File(node.path),
                                contentDescription = node.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(node.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${FormatUtils.formatBytes(node.sizeBytes)} · ${FormatUtils.formatShortDate(node.lastModified)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SafeGreen
                                )
                            }
                            IconButton(onClick = { onPreviewFile(node) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Visibility, contentDescription = "预览", modifier = Modifier.size(18.dp))
                            }
                            Icon(
                                imageVector = if (checked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (checked) SafeGreen else MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }

            Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("已选 ${selectedList.size} 张 (${FormatUtils.formatBytes(selectedBytes)})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("预计可省约 ${FormatUtils.formatBytes(estimatedSaving)}", style = MaterialTheme.typography.labelSmall, color = SafeGreen)
                    }
                    Button(
                        onClick = { showConfirm = true },
                        enabled = selectedList.isNotEmpty() && !state.isCompressingPhotos
                    ) {
                        Text("开始瘦身")
                    }
                }
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("确认开始照片瘦身？") },
            text = {
                Text(
                    "将以「${preset.label}」模式原地压缩选中的 ${selectedList.size} 张 JPG 大图，保留原始方向与拍摄时间，预计直接腾出约 ${FormatUtils.formatBytes(estimatedSaving)}。\n\n（若单张压缩后节省不足 15%，会自动跳过保留原图。）"
                )
            },
            confirmButton = {
                Button(onClick = {
                    showConfirm = false
                    onCompressPhotos(selectedList, preset)
                }) { Text("开始瘦身") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("取消") }
            }
        )
    }
}
