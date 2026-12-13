package com.cleanmind.ai.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cleanmind.ai.ai.AiCleanupAgent
import com.cleanmind.ai.ai.LlmClient
import com.cleanmind.ai.ai.StorageTools
import com.cleanmind.ai.ai.VisionPhotoCleaner
import com.cleanmind.ai.data.SettingsRepository
import com.cleanmind.ai.data.TrashManager
import com.cleanmind.ai.model.AiConfig
import com.cleanmind.ai.model.AppStorageInfo
import com.cleanmind.ai.model.ChatMessage
import com.cleanmind.ai.model.ChatRole
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.CleanupSource
import com.cleanmind.ai.model.FileNode
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.model.ScanProgress
import com.cleanmind.ai.model.ScanSnapshot
import com.cleanmind.ai.model.TrashEntry
import com.cleanmind.ai.model.VisionAnalysisItem
import com.cleanmind.ai.storage.AppStorageAnalyzer
import com.cleanmind.ai.storage.PermissionHealth
import com.cleanmind.ai.storage.SafDirectoryScanner
import com.cleanmind.ai.storage.SafScanResult
import com.cleanmind.ai.storage.StorageScanner
import com.cleanmind.ai.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class DashboardSubView {
    OVERVIEW,
    LARGE_FILES,
    DUPLICATES,
    JUNK_AND_APKS,
    FOLDER_TREE
}

enum class VisionPoolMode(val label: String, val description: String) {
    SCREENSHOTS("屏幕截图", "筛选过期验证码、快递单、临时聊天和广告截图"),
    LARGE_PHOTOS("大图照片", "排查占空间较大的原图、模糊废片或无用拍摄"),
    BURST_PHOTOS("连拍相似照", "对比短时间连续拍摄的相似照片，挑出多余废片")
}

data class MainUiState(
    val permissionHealth: PermissionHealth = PermissionHealth(false, false, false, ""),
    val scanProgress: ScanProgress = ScanProgress(),
    val snapshot: ScanSnapshot? = null,
    val dashboardSubView: DashboardSubView = DashboardSubView.OVERVIEW,
    val currentBrowsePath: String = "/storage/emulated/0",
    val currentBrowseItems: List<FileNode> = emptyList(),

    // AI Config & Agent
    val aiConfig: AiConfig = AiConfig(),
    val isTestingConnection: Boolean = false,
    val connectionTestMessage: String? = null,
    val chatMessages: List<ChatMessage> = emptyList(),
    val isAgentRunning: Boolean = false,
    val agentLiveStatus: String = "",

    // Vision Photo Cleaner
    val visionMode: VisionPoolMode = VisionPoolMode.SCREENSHOTS,
    val visionBatchLimit: Int = 10,
    val isVisionAnalyzing: Boolean = false,
    val visionProgressText: String = "",
    val visionResults: List<VisionAnalysisItem> = emptyList(),
    val visionError: String? = null,

    // App Storage & SAF Deep Scan
    val appList: List<AppStorageInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
    val includeSystemApps: Boolean = false,
    val isScanningSaf: Boolean = false,
    val safScanResult: SafScanResult? = null,

    // Cleanup Queue & Trash
    val cleanupQueue: List<CleanupItem> = emptyList(),
    val trashEntries: List<TrashEntry> = emptyList(),
    val isExecutingCleanup: Boolean = false,

    // One-shot toast/snackbar message
    val snackbarMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val scanner = StorageScanner()
    private val settingsRepo = SettingsRepository(application)
    val trashManager = TrashManager(application)
    val appAnalyzer = AppStorageAnalyzer(application)
    private val safScanner = SafDirectoryScanner(application)
    private val llmClient = LlmClient()

    private val _uiState = MutableStateFlow(
        MainUiState(
            permissionHealth = appAnalyzer.getPermissionHealth(),
            aiConfig = settingsRepo.loadConfig(),
            currentBrowsePath = scanner.getRootDirectory().absolutePath
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val storageTools = StorageTools(
        scanner = scanner,
        trashManager = trashManager,
        snapshotProvider = { _uiState.value.snapshot },
        appsProvider = { _uiState.value.appList }
    )
    private val aiAgent = AiCleanupAgent(llmClient, storageTools)
    private val visionCleaner = VisionPhotoCleaner(llmClient)

    private var scanJob: Job? = null
    private var agentJob: Job? = null
    private var visionJob: Job? = null

    init {
        refreshAllOnResume()
    }

    fun refreshAllOnResume() {
        val health = appAnalyzer.getPermissionHealth()
        _uiState.update { it.copy(permissionHealth = health) }
        loadTrash()
        if (health.hasUsageStatsAccess && _uiState.value.appList.isEmpty()) {
            loadApps()
        }
        if (health.hasAllFilesAccess && _uiState.value.snapshot == null && !_uiState.value.scanProgress.isScanning) {
            startFullScan()
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showSnackbar(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    // ==================== Storage Scan & Browse ====================

    fun startFullScan() {
        if (_uiState.value.scanProgress.isScanning) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            try {
                val snapshot = scanner.scanFullStorage { progress ->
                    _uiState.update { it.copy(scanProgress = progress) }
                }
                val rootPath = snapshot.rootPath
                val rootChildren = scanner.listDirectoryChildren(rootPath, snapshot)
                _uiState.update {
                    it.copy(
                        snapshot = snapshot,
                        currentBrowsePath = rootPath,
                        currentBrowseItems = rootChildren,
                        scanProgress = ScanProgress(isScanning = false, stage = "扫描完成")
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        scanProgress = ScanProgress(isScanning = false),
                        snackbarMessage = "扫描中断：${e.message ?: "请检查存储权限"}"
                    )
                }
            }
        }
    }

    fun openDashboardSubView(subView: DashboardSubView) {
        _uiState.update { state ->
            val items = if (subView == DashboardSubView.FOLDER_TREE) {
                scanner.listDirectoryChildren(state.currentBrowsePath, state.snapshot)
            } else {
                state.currentBrowseItems
            }
            state.copy(dashboardSubView = subView, currentBrowseItems = items)
        }
    }

    fun browseDirectory(path: String) {
        val items = scanner.listDirectoryChildren(path, _uiState.value.snapshot)
        _uiState.update {
            it.copy(
                dashboardSubView = DashboardSubView.FOLDER_TREE,
                currentBrowsePath = path,
                currentBrowseItems = items
            )
        }
    }

    fun navigateUpDirectory(): Boolean {
        val rootPath = scanner.getRootDirectory().absolutePath
        val current = _uiState.value.currentBrowsePath
        if (current == rootPath) return false
        val parent = File(current).parentFile?.absolutePath ?: rootPath
        val target = if (parent.startsWith(rootPath)) parent else rootPath
        browseDirectory(target)
        return true
    }

    fun buildDiagnosticReport(): String? {
        val snapshot = _uiState.value.snapshot ?: return null
        return scanner.exportDiagnosticReport(snapshot, _uiState.value.appList)
    }

    // ==================== AI Config & Agent ====================

    fun saveAiConfig(config: AiConfig) {
        settingsRepo.saveConfig(config)
        _uiState.update { it.copy(aiConfig = config, connectionTestMessage = null) }
        showSnackbar("AI 配置已保存")
    }

    fun testAiConnection(config: AiConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true, connectionTestMessage = "正在测试连接...") }
            val result = llmClient.testConnection(config)
            _uiState.update {
                it.copy(
                    isTestingConnection = false,
                    connectionTestMessage = result.fold(
                        onSuccess = { reply -> "✅ 连接正常：$reply" },
                        onFailure = { err -> "❌ 失败：${err.message}" }
                    )
                )
            }
        }
    }

    fun sendAgentPrompt(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() || _uiState.value.isAgentRunning) return

        val userMsg = ChatMessage(role = ChatRole.USER, content = trimmed)
        val historyBefore = _uiState.value.chatMessages
        _uiState.update {
            it.copy(
                chatMessages = it.chatMessages + userMsg,
                isAgentRunning = true,
                agentLiveStatus = "AI 侦探已启动..."
            )
        }

        agentJob?.cancel()
        agentJob = viewModelScope.launch {
            val reply = aiAgent.runTurn(
                config = _uiState.value.aiConfig,
                history = historyBefore,
                userMessage = trimmed,
                onStatusUpdate = { status ->
                    _uiState.update { it.copy(agentLiveStatus = status) }
                }
            )
            _uiState.update {
                it.copy(
                    chatMessages = it.chatMessages + reply,
                    isAgentRunning = false,
                    agentLiveStatus = ""
                )
            }
        }
    }

    fun cancelAgentTurn() {
        agentJob?.cancel()
        _uiState.update {
            it.copy(
                isAgentRunning = false,
                agentLiveStatus = "",
                snackbarMessage = "已停止当前 AI 排查"
            )
        }
    }

    fun clearChatHistory() {
        agentJob?.cancel()
        _uiState.update {
            it.copy(
                chatMessages = emptyList(),
                isAgentRunning = false,
                agentLiveStatus = ""
            )
        }
    }

    // ==================== Vision Photo Cleaner ====================

    fun setVisionMode(mode: VisionPoolMode) {
        _uiState.update { it.copy(visionMode = mode, visionResults = emptyList(), visionError = null) }
    }

    fun setVisionBatchLimit(limit: Int) {
        _uiState.update { it.copy(visionBatchLimit = limit) }
    }

    fun getCurrentVisionCandidates(): List<FileNode> {
        val snap = _uiState.value.snapshot ?: return emptyList()
        return when (_uiState.value.visionMode) {
            VisionPoolMode.SCREENSHOTS -> snap.screenshots
            VisionPoolMode.LARGE_PHOTOS -> snap.largePhotos
            VisionPoolMode.BURST_PHOTOS -> snap.burstPhotos
        }
    }

    fun runVisionAnalysis() {
        if (_uiState.value.isVisionAnalyzing) return
        val candidates = getCurrentVisionCandidates().take(_uiState.value.visionBatchLimit)
        if (candidates.isEmpty()) {
            showSnackbar("当前分类下暂无图片，请先在概览页扫描存储或切换分类")
            return
        }

        visionJob?.cancel()
        visionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isVisionAnalyzing = true,
                    visionError = null,
                    visionProgressText = "准备分析 ${candidates.size} 张图片..."
                )
            }
            val result = visionCleaner.analyzePhotos(
                config = _uiState.value.aiConfig,
                photos = candidates,
                modeDescription = _uiState.value.visionMode.description,
                onProgress = { _, _, status ->
                    _uiState.update { it.copy(visionProgressText = status) }
                }
            )
            result.fold(
                onSuccess = { items ->
                    _uiState.update {
                        it.copy(
                            isVisionAnalyzing = false,
                            visionProgressText = "",
                            visionResults = items
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isVisionAnalyzing = false,
                            visionProgressText = "",
                            visionError = err.message ?: "视觉分析失败"
                        )
                    }
                }
            )
        }
    }

    fun toggleVisionItemSelection(path: String) {
        _uiState.update { state ->
            state.copy(
                visionResults = state.visionResults.map { item ->
                    if (item.file.path == path) item.copy(selected = !item.selected) else item
                }
            )
        }
    }

    fun addSelectedVisionPhotosToQueue() {
        val selected = _uiState.value.visionResults.filter { it.selected }
        if (selected.isEmpty()) {
            showSnackbar("请先勾选需要清理的照片")
            return
        }
        val items = selected.map { v ->
            CleanupItem(
                path = v.file.path,
                name = v.file.name,
                sizeBytes = v.file.sizeBytes,
                isDirectory = false,
                risk = if (v.verdict.name == "DELETE_RECOMMENDED") RiskLevel.SAFE else RiskLevel.CAUTION,
                reason = "[${v.tag}] ${v.reason}",
                source = CleanupSource.AI_VISION,
                selected = true
            )
        }
        addItemsToCleanupQueue(items)
    }

    // ==================== App Storage & SAF ====================

    fun loadApps(includeSystem: Boolean = _uiState.value.includeSystemApps) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true, includeSystemApps = includeSystem) }
            val apps = appAnalyzer.loadAppStorageRanking(includeSystemApps = includeSystem)
            _uiState.update { it.copy(appList = apps, isLoadingApps = false) }
        }
    }

    fun scanSafTree(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningSaf = true) }
            runCatching {
                safScanner.scanDocumentTree(treeUri)
            }.fold(
                onSuccess = { res ->
                    _uiState.update { it.copy(isScanningSaf = false, safScanResult = res) }
                    showSnackbar("已完成 SAF 目录扫描：${res.rootName}")
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isScanningSaf = false) }
                    showSnackbar("SAF 扫描失败：${err.message}")
                }
            )
        }
    }

    fun deleteSafItem(uri: Uri, name: String) {
        viewModelScope.launch {
            val ok = safScanner.deleteSafEntry(uri)
            if (ok) {
                val rootUri = _uiState.value.safScanResult?.rootUri
                showSnackbar("已删除 SAF 项目：$name")
                if (rootUri != null) scanSafTree(rootUri)
            } else {
                showSnackbar("删除失败：$name")
            }
        }
    }

    // ==================== Cleanup Queue & Trash ====================

    fun addItemsToCleanupQueue(newItems: List<CleanupItem>) {
        if (newItems.isEmpty()) return
        val existingMap = _uiState.value.cleanupQueue.associateBy { it.path }.toMutableMap()
        var addedCount = 0
        for (item in newItems) {
            if (trashManager.isProtectedPath(item.path)) continue
            if (!existingMap.containsKey(item.path)) {
                existingMap[item.path] = item
                addedCount++
            }
        }
        _uiState.update { it.copy(cleanupQueue = existingMap.values.toList()) }
        showSnackbar(
            if (addedCount > 0) "已加入 $addedCount 项到清理清单，请前往「清单」确认执行"
            else "所选项目已在清理清单中"
        )
    }

    fun addNodeToQueue(node: FileNode, risk: RiskLevel, reason: String, source: CleanupSource) {
        addItemsToCleanupQueue(
            listOf(
                CleanupItem(
                    path = node.path,
                    name = node.name,
                    sizeBytes = node.sizeBytes,
                    isDirectory = node.isDirectory,
                    risk = risk,
                    reason = reason,
                    source = source,
                    selected = true
                )
            )
        )
    }

    fun toggleQueueItem(id: String) {
        _uiState.update { state ->
            state.copy(
                cleanupQueue = state.cleanupQueue.map {
                    if (it.id == id) it.copy(selected = !it.selected) else it
                }
            )
        }
    }

    fun selectAllQueueItems(selected: Boolean) {
        _uiState.update { state ->
            state.copy(cleanupQueue = state.cleanupQueue.map { it.copy(selected = selected) })
        }
    }

    fun removeQueueItem(id: String) {
        _uiState.update { state ->
            state.copy(cleanupQueue = state.cleanupQueue.filterNot { it.id == id })
        }
    }

    fun clearQueue() {
        _uiState.update { it.copy(cleanupQueue = emptyList()) }
    }

    fun executeSelectedCleanup(moveToTrash: Boolean) {
        val selected = _uiState.value.cleanupQueue.filter { it.selected }
        if (selected.isEmpty() || _uiState.value.isExecutingCleanup) return

        viewModelScope.launch {
            _uiState.update { it.copy(isExecutingCleanup = true) }
            val result = trashManager.executeCleanup(selected, moveToTrash)
            val selectedPaths = selected.map { it.path }.toSet()
            val updatedTrash = trashManager.loadTrashEntries()
            _uiState.update { state ->
                state.copy(
                    isExecutingCleanup = false,
                    cleanupQueue = state.cleanupQueue.filterNot { it.path in selectedPaths },
                    trashEntries = updatedTrash,
                    snackbarMessage = buildString {
                        append(if (moveToTrash) "已移入安全回收站 " else "已彻底清理 ")
                        append("${result.succeeded} 项，释放 ${FormatUtils.formatBytes(result.freedBytes)}")
                        if (result.failed > 0) append("（${result.failed} 项失败）")
                    }
                )
            }
            // Refresh storage snapshot asynchronously after cleanup
            startFullScan()
        }
    }

    fun loadTrash() {
        viewModelScope.launch {
            val entries = trashManager.loadTrashEntries()
            _uiState.update { it.copy(trashEntries = entries) }
        }
    }

    fun restoreTrashItem(entry: TrashEntry) {
        viewModelScope.launch {
            val res = trashManager.restoreEntry(entry)
            loadTrash()
            res.fold(
                onSuccess = { showSnackbar("已还原：${entry.name}") },
                onFailure = { err -> showSnackbar("还原失败：${err.message}") }
            )
        }
    }

    fun permanentlyDeleteTrashItem(entry: TrashEntry) {
        viewModelScope.launch {
            val res = trashManager.permanentlyDeleteEntry(entry)
            loadTrash()
            res.fold(
                onSuccess = { freed -> showSnackbar("已彻底删除 ${entry.name}（释放 ${FormatUtils.formatBytes(freed)}）") },
                onFailure = { err -> showSnackbar("删除失败：${err.message}") }
            )
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val res = trashManager.emptyTrash()
            loadTrash()
            showSnackbar("回收站已清空，永久释放 ${FormatUtils.formatBytes(res.freedBytes)}")
            startFullScan()
        }
    }
}
