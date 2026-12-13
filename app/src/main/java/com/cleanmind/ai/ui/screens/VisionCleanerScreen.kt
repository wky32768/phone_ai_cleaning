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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
    onStartAnalysis: () -> Unit,
    onToggleItem: (String) -> Unit,
    onAddSelectedToQueue: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var verdictFilter by remember { mutableStateOf<VisionVerdict?>(null) }

    val candidateCount = when (state.visionMode) {
        VisionPoolMode.SCREENSHOTS -> state.snapshot?.screenshots?.size ?: 0
        VisionPoolMode.LARGE_PHOTOS -> state.snapshot?.largePhotos?.size ?: 0
        VisionPoolMode.BURST_PHOTOS -> state.snapshot?.burstPhotos?.size ?: 0
    }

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

                Text(
                    text = "${state.visionMode.description}（当前检测到 $candidateCount 张候选图，将压缩为轻量缩略图识别以省流量）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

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
                        "自动找出临时验证码截图、快递取件码、模糊误拍照、连拍废片。\n建议使用 Gemini 2.5 Flash / GPT-4o-mini / Qwen-VL 等多模态模型。",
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
                    VisionPhotoCard(item = item, onClick = { onToggleItem(item.file.path) })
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
                        Text("已选 $selectedCount 张照片", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("预计释放 ${FormatUtils.formatBytes(selectedBytes)}", style = MaterialTheme.typography.labelSmall, color = SafeGreen)
                    }
                    Button(onClick = onAddSelectedToQueue, enabled = selectedCount > 0) {
                        Icon(Icons.Default.AddTask, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("加入清理清单")
                    }
                }
            }
        }
    }
}

@Composable
private fun VisionPhotoCard(
    item: VisionAnalysisItem,
    onClick: () -> Unit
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
                color = if (item.selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (item.selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (item.selected) Color(0xFF60A5FA) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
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
                    text = item.verdict.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor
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
