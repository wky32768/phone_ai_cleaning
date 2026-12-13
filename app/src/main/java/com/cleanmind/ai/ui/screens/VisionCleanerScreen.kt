package com.cleanmind.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.cleanmind.ai.model.VisionAnalysisItem
import com.cleanmind.ai.model.VisionVerdict
import com.cleanmind.ai.ui.MainUiState
import com.cleanmind.ai.ui.VisionPoolMode
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FormatUtils
import java.io.File

@Composable
fun VisionCleanerScreen(
    state: MainUiState,
    onSelectMode: (VisionPoolMode) -> Unit,
    onSelectBatchLimit: (Int) -> Unit,
    onToggleSortBySize: () -> Unit,
    onResetReviewed: () -> Unit,
    onStartAnalysis: () -> Unit,
    onToggleItem: (String) -> Unit,
    onAddSelectedToQueue: () -> Unit,
    onJumpToQueue: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var verdictFilter by remember { mutableStateOf<VisionVerdict?>(null) }
    var previewItem by remember { mutableStateOf<VisionAnalysisItem?>(null) }

    val allCandidates = when (state.visionMode) {
        VisionPoolMode.SCREENSHOTS -> state.snapshot?.screenshots.orEmpty()
        VisionPoolMode.LARGE_PHOTOS -> state.snapshot?.largePhotos.orEmpty()
        VisionPoolMode.BURST_PHOTOS -> state.snapshot?.burstPhotos.orEmpty()
    }
    val reviewedInMode = allCandidates.count { it.path in state.reviewedVisionPaths }
    val unreviewedCount = (allCandidates.size - reviewedInMode).coerceAtLeast(0)

    val filteredResults = remember(state.visionResults, verdictFilter) {
        if (verdictFilter == null) state.visionResults
        else state.visionResults.filter { it.verdict == verdictFilter }
    }

    val selectedCount = state.visionResults.count { it.selected }
    val selectedBytes = state.visionResults.filter { it.selected }.sumOf { it.file.sizeBytes }

    Column(modifier = Modifier.fillMaxSize()) {
        // Control header card
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VisionPoolMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.visionMode == mode,
                            onClick = { onSelectMode(mode) },
                            label = { Text(mode.label, maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "未审 $unreviewedCount 张（总 ${allCandidates.size} 张，自动跳过已审 $reviewedInMode 张）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = state.visionSortBySize,
                        onClick = onToggleSortBySize,
                        label = { Text(if (state.visionSortBySize) "按体积最大" else "按最新", style = MaterialTheme.typography.labelSmall) }
                    )
                    if (reviewedInMode > 0) {
                        Spacer(Modifier.width(4.dp))
                        androidx.compose.material3.TextButton(onClick = onResetReviewed, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text("重置已审", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(6, 10, 20).forEach { count ->
                        FilterChip(
                            selected = state.visionBatchLimit == count,
                            onClick = { onSelectBatchLimit(count) },
                            label = { Text("${count}张") }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = if (state.aiConfig.isConfigured) onStartAnalysis else onOpenSettings,
                        enabled = !state.isVisionAnalyzing
                    ) {
                        if (state.isVisionAnalyzing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("识图中...")
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.aiConfig.isConfigured) "AI 帮我挑废片" else "先配视觉模型")
                        }
                    }
                }

                if (state.isVisionAnalyzing && state.visionProgressText.isNotBlank()) {
                    Text(
                        text = state.visionProgressText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (state.visionError != null) {
                    Text(
                        text = "提示：${state.visionError}",
                        style = MaterialTheme.typography.bodySmall,
                        color = DangerRed
                    )
                }

                if (state.visionResults.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = verdictFilter == null,
                            onClick = { verdictFilter = null },
                            label = { Text("全部(${state.visionResults.size})") }
                        )
                        VisionVerdict.entries.forEach { v ->
                            val cnt = state.visionResults.count { it.verdict == v }
                            FilterChip(
                                selected = verdictFilter == v,
                                onClick = { verdictFilter = v },
                                label = { Text("${v.label}($cnt)") }
                            )
                        }
                    }
                }
            }
        }

        // Photo Grid or Empty state
        if (state.visionResults.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    Text("AI 视觉识图清理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "自动找出临时验证码截图、快递取件码、模糊误拍照、连拍废片。\n选中要删的图会直接标红，也可以点左下角放大镜查看大图。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredResults, key = { it.file.path }) { item ->
                    VisionPhotoCard(
                        item = item,
                        onToggle = { onToggleItem(item.file.path) },
                        onPreview = { previewItem = item }
                    )
                }
            }
        }

        // Bottom Action Bar when items exist
        if (state.visionResults.isNotEmpty()) {
            Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "已标红 $selectedCount 张照片",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (selectedCount > 0) DangerRed else MaterialTheme.colorScheme.onSurface
                        )
                        Text("预计释放 ${FormatUtils.formatBytes(selectedBytes)}", style = MaterialTheme.typography.labelSmall, color = SafeGreen)
                    }
                    Button(
                        onClick = {
                            onAddSelectedToQueue()
                            onJumpToQueue()
                        },
                        enabled = selectedCount > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("去确认删除")
                    }
                }
            }
        }
    }

    // Full-size photo preview dialog
    val preview = previewItem
    if (preview != null) {
        Dialog(
            onDismissRequest = { previewItem = null },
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
                            Text(preview.file.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FormatUtils.formatBytes(preview.file.sizeBytes)} · ${FormatUtils.formatDateTime(preview.file.lastModified)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { previewItem = null }) {
                            Icon(Icons.Default.Close, contentDescription = "关闭预览")
                        }
                    }
                    AsyncImage(
                        model = File(preview.file.path),
                        contentDescription = preview.file.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Text("[${preview.tag}] ${preview.reason}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun VisionPhotoCard(
    item: VisionAnalysisItem,
    onToggle: () -> Unit,
    onPreview: () -> Unit
) {
    val badgeColor = when (item.verdict) {
        VisionVerdict.DELETE_RECOMMENDED -> DangerRed
        VisionVerdict.REVIEW_CAREFULLY -> CautionAmber
        VisionVerdict.KEEP -> SafeGreen
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (item.selected) 2.5.dp else 0.dp,
                color = if (item.selected) DangerRed else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (item.selected) DangerRed.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.1f)) {
                AsyncImage(
                    model = File(item.file.path),
                    contentDescription = item.file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                )
                Surface(
                    color = badgeColor.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(
                        text = item.tag,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (item.selected) DangerRed else Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (item.selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                // Zoom preview icon at bottom-left
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = onPreview),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ZoomIn, contentDescription = "放大预览", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                ) {
                    Text(
                        text = FormatUtils.formatBytes(item.file.sizeBytes),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (item.selected) "已标红待删 · ${item.verdict.label}" else item.verdict.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.selected) DangerRed else badgeColor
                )
                Text(
                    text = item.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
