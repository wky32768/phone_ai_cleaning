package com.cleanmind.ai.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cleanmind.ai.BuildConfig
import com.cleanmind.ai.ai.AiCleanupAgent
import com.cleanmind.ai.ai.LlmClient
import com.cleanmind.ai.ai.StorageTools
import com.cleanmind.ai.ai.VisionPhotoCleaner
import com.cleanmind.ai.data.AppStateStore
import com.cleanmind.ai.data.LifetimeCleanupStats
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
import com.cleanmind.ai.shizuku.AndroidDataScanResult
import com.cleanmind.ai.shizuku.ShizukuManager
import com.cleanmind.ai.shizuku.ShizukuStatus
import com.cleanmind.ai.storage.AppStorageAnalyzer
import com.cleanmind.ai.storage.CompressPreset
import com.cleanmind.ai.storage.PermissionHealth
import com.cleanmind.ai.storage.PhotoCompressor
import com.cleanmind.ai.storage.SafDirectoryScanner
import com.cleanmind.ai.storage.SafScanResult
import com.cleanmind.ai.storage.StorageScanner
import com.cleanmind.ai.util.AppUpdateChecker
import com.cleanmind.ai.util.FormatUtils
import com.cleanmind.ai.util.UpdateInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.io.File

enum class DashboardSubView {
    OVERVIEW,
    LARGE_FILES,
    DUPLICATES,
    JUNK_AND_APKS,
    SOCIAL_RADAR,
    PHOTO_COMPRESSOR,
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
    val lifetimeStats: LifetimeCleanupStats = LifetimeCleanupStats(),

    // Photo Compressor
    val isCompressingPhotos: Boolean = false,
    val compressProgressText: String = "",

    // App Version & Update Checker
    val appVersionLabel: String = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
    val isCheckingUpdate: Boolean = false,
    val updateInfo: UpdateInfo? = null,
    val updateStatusMessage: String? = null,

    // AI Config, Model Picker & Agent
    val aiConfig: AiConfig = AiConfig(),
    val availableModels: List<String> = emptyList(),
    val isFetchingModels: Boolean = false,
    val modelsFetchMessage: String? = null,
    val isTestingConnection: Boolean = false,
    val connectionTestMessage: String? = null,
    val chatMessages: List<ChatMessage> = emptyList(),
    val isAgentRunning: Boolean = false,
    val agentLiveStatus: String = "",

    // Vision Photo Cleaner
    val visionMode: VisionPoolMode = VisionPoolMode.SCREENSHOTS,
    val visionBatchLimit: Int = 10,
    val visionSortBySize: Boolean = false,
    val reviewedVisionPaths: Set<String> = emptySet(),
    val isVisionAnalyzing: Boolean = false,
    val visionProgressText: String = "",
    val visionResults: List<VisionAnalysisItem> = emptyList(),
    val visionError: String? = null,

    // App Storage Ranking, Shizuku Android/data & SAF Deep Scan
    val appList: List<AppStorageInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
    val includeSystemApps: Boolean = false,
    val appRankingDiagnostic: String? = null,
    val appRankingHasFullStats: Boolean = false,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val isScanningAndroidData: Boolean = false,
    val isTrimmingAllCaches: Boolean = false,
    val androidDataResult: AndroidDataScanResult? = null,
    val androidDataError: String? = null,
    val isScanningSaf: Boolean = false,
    val safScanResult: SafScanResult? = null,

    // Cleanup Queue & Trash
    val cleanupQueue: List<CleanupItem> = emptyList(),
    val trashEntries: List<TrashEntry> = emptyList(),
    val isExecutingCleanup: Boolean = false,

    // One-shot toast/snackbar message
    val snackbarMessage: String? = null
) {
    val queuedPaths: Set<String>
        get() = cleanupQueue.mapTo(HashSet()) { it.path }

    val selectedQueueCount: Int
        get() = cleanupQueue.count { it.selected }

    val selectedQueueBytes: Long
        get() = cleanupQueue.filter { it.selected }.sumOf { it.sizeBytes }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val scanner = StorageScanner()
    private val settingsRepo = SettingsRepository(application)
    private val stateStore = AppStateStore(application)
    private val photoCompressor = PhotoCompressor(application)
    val trashManager = TrashManager(application)
    val appAnalyzer = AppStorageAnalyzer(application)
    val shizukuManager = ShizukuManager(application)
    private val safScanner = SafDirectoryScanner(application)
    private val llmClient = LlmClient()
    private val updateChecker = AppUpdateChecker()

    private val _uiState = MutableStateFlow(
        MainUiState(
            permissionHealth = appAnalyzer.getPermissionHealth(),
            shizukuStatus = shizukuManager.getStatus(),
            aiConfig = settingsRepo.loadConfig(),
            availableModels = settingsRepo.loadCachedModels(),
            lifetimeStats = stateStore.loadLifetimeStats(),
            currentBrowsePath = scanner.getRootDirectory().absolutePath
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val storageTools = StorageTools(
        scanner = scanner,
        trashManager = trashManager,
        shizukuManager = shizukuManager,
        snapshotProvider = { _uiState.value.snapshot },
        appsProvider = { _uiState.value.appList },
        androidDataProvider = { _uiState.value.androidDataResult }
    )
    private val aiAgent = AiCleanupAgent(llmClient, storageTools)
    private val visionCleaner = VisionPhotoCleaner(llmClient)

    private var scanJob: Job? = null
    private var agentJob: Job? = null
    private var visionJob: Job? = null
    private var compressJob: Job? = null

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        refreshShizukuStatus()
        if (shizukuManager.getStatus() == ShizukuStatus.READY) {
            scanAndroidData()
        }
    }

    init {
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermissionListener) }
        loadPersistedState()
        refreshAllOnResume()
        checkForAppUpdate(silent = true)
    }

    private fun loadPersistedState() {
        viewModelScope.launch {
            val savedQueue = stateStore.loadCleanupQueue()
            val savedChat = stateStore.loadChatHistory()
            val savedReviewed = stateStore.loadReviewedVisionPaths()
            _uiState.update {
                it.copy(
                    cleanupQueue = savedQueue,
                    chatMessages = savedChat,
                    reviewedVisionPaths = savedReviewed
                )
            }
        }
    }

    private fun persistQueue(queue: List<CleanupItem>) {
        viewModelScope.launch { stateStore.saveCleanupQueue(queue) }
    }

    private fun persistChat(messages: List<ChatMessage>) {
        viewModelScope.launch { stateStore.saveChatHistory(messages) }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) }
        shizukuManager.unbind()
    }

    fun refreshAllOnResume() {
        val health = appAnalyzer.getPermissionHealth()
        val shizukuStatus = shizukuManager.getStatus()
        _uiState.update { it.copy(permissionHealth = health, shizukuStatus = shizukuStatus) }
        loadTrash()
        if (_uiState.value.appList.isEmpty() && !_uiState.value.isLoadingApps) {
            loadApps()
        }
        if (health.hasAllFilesAccess && _uiState.value.snapshot == null && !_uiState.value.scanProgress.isScanning) {
            startFullScan()
        }
    }

    fun refreshShizukuStatus() {
        _uiState.update { it.copy(shizukuStatus = shizukuManager.getStatus()) }
    }

    fun requestShizukuPermission() {
        shizukuManager.requestPermission()
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showSnackbar(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    // ==================== Update Checker ====================

    fun checkForAppUpdate(silent: Boolean = false) {
        if (_uiState.value.isCheckingUpdate) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCheckingUpdate = true,
                    updateStatusMessage = if (silent) it.updateStatusMessage else "正在检查 GitHub 最新版本..."
                )
            }
            val result = updateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
            result.fold(
                onSuccess = { info ->
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            updateInfo = info,
                            updateStatusMessage = if (info.hasUpdate) {
                                "发现新版本 ${info.latestVersion}（当前 v${info.currentVersion}）"
                            } else if (!silent) {
                                "当前已是最新版本 v${info.currentVersion}"
                            } else {
                                null
                            }
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            updateStatusMessage = if (silent) null else "检查更新失败：${err.message}"
                        )
                    }
                }
            )
        }
    }

    // ==================== Storage Scan, Browse & Photo Compressor ====================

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
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(scanProgress = ScanProgress(isScanning = false)) }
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

    fun cancelFullScan() {
        scanJob?.cancel()
        _uiState.update {
            it.copy(
                scanProgress = ScanProgress(isScanning = false),
                snackbarMessage = "已取消扫描"
            )
        }
    }

    fun compressPhotos(photos: List<FileNode>, preset: CompressPreset) {
        if (_uiState.value.isCompressingPhotos || photos.isEmpty()) return
        compressJob?.cancel()
        compressJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCompressingPhotos = true,
                    compressProgressText = "正在瘦身 0 / ${photos.size} 张照片..."
                )
            }
            try {
                val res = photoCompressor.compressPhotos(photos, preset) { done, total, saved, name ->
                    _uiState.update {
                        it.copy(
                            compressProgressText = "进度 $done / $total · 已省 ${FormatUtils.formatBytes(saved)} · $name"
                        )
                    }
                }
                val stats = if (res.savedBytes > 0L) {
                    stateStore.recordFreedSpace(res.savedBytes, compressedPhotos = res.compressed)
                } else {
                    _uiState.value.lifetimeStats
                }
                _uiState.update {
                    it.copy(
                        isCompressingPhotos = false,
                        compressProgressText = "",
                        lifetimeStats = stats,
                        snackbarMessage = "瘦身完成：成功压缩 ${res.compressed} 张照片，直接省出 ${FormatUtils.formatBytes(res.savedBytes)}（跳过 ${res.skipped} 张）"
                    )
                }
                if (res.compressed > 0) startFullScan()
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update {
                    it.copy(
                        isCompressingPhotos = false,
                        compressProgressText = "",
                        snackbarMessage = "已停止照片瘦身"
                    )
                }
            }
        }
    }

    fun cancelPhotoCompression() {
        compressJob?.cancel()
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
        val isRestricted = ShizukuManager.isRestrictedAndroidPath(path)
        if (isRestricted) {
            viewModelScope.launch {
                val items = shizukuManager.listDirectory(path)
                _uiState.update {
                    it.copy(
                        dashboardSubView = DashboardSubView.FOLDER_TREE,
                        currentBrowsePath = path,
                        currentBrowseItems = items,
                        snackbarMessage = if (items.isEmpty()) "该 Android/data 目录为空或需先授权 Shizuku" else null
                    )
                }
            }
            return
        }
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

    // ==================== Shizuku Android/data Deep Scanner ====================

    fun scanAndroidData() {
        if (_uiState.value.isScanningAndroidData) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningAndroidData = true,
                    androidDataError = null,
                    shizukuStatus = shizukuManager.getStatus()
                )
            }
            val res = shizukuManager.scanAndroidData()
            res.fold(
                onSuccess = { data ->
                    _uiState.update {
                        it.copy(
                            isScanningAndroidData = false,
                            androidDataResult = data,
                            snackbarMessage = "Android/data 扫描完成：共 ${data.packages.size} 个应用目录 (${FormatUtils.formatBytes(data.totalBytes)})"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isScanningAndroidData = false,
                            androidDataError = err.message ?: "Android/data 扫描失败"
                        )
                    }
                }
            )
        }
    }

    fun trimAllAppCachesViaShizuku() {
        if (_uiState.value.isTrimmingAllCaches) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTrimmingAllCaches = true) }
            val freeBefore = scanner.getDeviceStorageStats().second
            val res = shizukuManager.trimAllAppCaches()
            res.fold(
                onSuccess = { trimRes ->
                    val freeAfter = scanner.getDeviceStorageStats().second
                    val actualFreed = (freeAfter - freeBefore).coerceAtLeast(trimRes.externalCacheFreedBytes)
                    val stats = if (actualFreed > 0L) {
                        stateStore.recordFreedSpace(actualFreed)
                    } else {
                        _uiState.value.lifetimeStats
                    }
                    _uiState.update {
                        it.copy(
                            isTrimmingAllCaches = false,
                            lifetimeStats = stats,
                            snackbarMessage = if (actualFreed > 0L) {
                                "全机 App 缓存清理完成，实测释放 ${FormatUtils.formatBytes(actualFreed)}！"
                            } else {
                                "全机 App 缓存已清理完毕（当前系统缓存已很干净）"
                            }
                        )
                    }
                    startFullScan()
                    scanAndroidData()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isTrimmingAllCaches = false,
                            snackbarMessage = "全机清缓存失败：${err.message}"
                        )
                    }
                }
            )
        }
    }

    // ==================== AI Config, Models & Agent ====================

    fun fetchAvailableModels(config: AiConfig, onFetched: (List<String>) -> Unit = {}) {
        if (_uiState.value.isFetchingModels) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isFetchingModels = true,
                    modelsFetchMessage = "正在从 API 拉取可用模型列表..."
                )
            }
            val result = llmClient.fetchAvailableModels(config)
            result.fold(
                onSuccess = { models ->
                    settingsRepo.saveCachedModels(models)
                    _uiState.update {
                        it.copy(
                            isFetchingModels = false,
                            availableModels = models,
                            modelsFetchMessage = "已获取 ${models.size} 个可用模型，请在下方直接选择"
                        )
                    }
                    onFetched(models)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isFetchingModels = false,
                            modelsFetchMessage = "拉取失败：${err.message}"
                        )
                    }
                }
            )
        }
    }

    fun saveAiConfig(config: AiConfig) {
        settingsRepo.saveConfig(config)
        _uiState.update { it.copy(aiConfig = config, connectionTestMessage = null) }
        showSnackbar("AI 配置已保存（当前模型：${config.modelName}）")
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
        val updatedWithUser = historyBefore + userMsg
        _uiState.update {
            it.copy(
                chatMessages = updatedWithUser,
                isAgentRunning = true,
                agentLiveStatus = "AI 侦探已启动..."
            )
        }
        persistChat(updatedWithUser)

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
            val finalHistory = _uiState.value.chatMessages + reply
            _uiState.update {
                it.copy(
                    chatMessages = finalHistory,
                    isAgentRunning = false,
                    agentLiveStatus = ""
                )
            }
            persistChat(finalHistory)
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
        persistChat(emptyList())
    }

    // ==================== Vision Photo Cleaner ====================

    fun setVisionMode(mode: VisionPoolMode) {
        _uiState.update { it.copy(visionMode = mode, visionResults = emptyList(), visionError = null) }
    }

    fun setVisionBatchLimit(limit: Int) {
        _uiState.update { it.copy(visionBatchLimit = limit) }
    }

    fun toggleVisionSortBySize() {
        _uiState.update { it.copy(visionSortBySize = !it.visionSortBySize) }
    }

    fun resetVisionReviewed() {
        _uiState.update { it.copy(reviewedVisionPaths = emptySet()) }
        viewModelScope.launch { stateStore.saveReviewedVisionPaths(emptySet()) }
        showSnackbar("已重置识图审阅记录，可从头重新筛选")
    }

    fun getCurrentVisionCandidates(skipReviewed: Boolean = true): List<FileNode> {
        val snap = _uiState.value.snapshot ?: return emptyList()
        val raw = when (_uiState.value.visionMode) {
            VisionPoolMode.SCREENSHOTS -> snap.screenshots
            VisionPoolMode.LARGE_PHOTOS -> snap.largePhotos
            VisionPoolMode.BURST_PHOTOS -> snap.burstPhotos
        }
        val reviewed = _uiState.value.reviewedVisionPaths
        val filtered = if (skipReviewed) raw.filterNot { it.path in reviewed } else raw
        return if (_uiState.value.visionSortBySize) {
            filtered.sortedByDescending { it.sizeBytes }
        } else {
            filtered.sortedByDescending { it.lastModified }
        }
    }

    fun runVisionAnalysis() {
        if (_uiState.value.isVisionAnalyzing) return
        val unreviewed = getCurrentVisionCandidates(skipReviewed = true)
        val candidates = unreviewed.take(_uiState.value.visionBatchLimit)
        if (candidates.isEmpty()) {
            val totalRaw = getCurrentVisionCandidates(skipReviewed = false).size
            showSnackbar(
                if (totalRaw > 0) "本分类所有照片都已筛选过啦，可点「重置已审」重新检查"
                else "当前分类下暂无图片，请先在概览页扫描存储或切换分类"
            )
            return
        }

        visionJob?.cancel()
        visionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isVisionAnalyzing = true,
                    visionError = null,
                    visionProgressText = "准备分析 ${candidates.size} 张未审图片..."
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
                    val newReviewed = _uiState.value.reviewedVisionPaths + items.map { it.file.path }
                    _uiState.update {
                        it.copy(
                            isVisionAnalyzing = false,
                            visionProgressText = "",
                            visionResults = items,
                            reviewedVisionPaths = newReviewed
                        )
                    }
                    stateStore.saveReviewedVisionPaths(newReviewed)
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
            showSnackbar("请先勾选需要删除的照片")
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
            val result = appAnalyzer.loadAppStorageRanking(includeSystemApps = includeSystem)

            // On OEM ROMs (MIUI/HyperOS/OPPO/vivo/Huawei) that restrict PackageManager or UsageStats,
            // automatically use Shizuku `dumpsys diskstats` when Shizuku is ready for 100% accurate ranking!
            val needDiskStatsFallback = shizukuManager.getStatus() == ShizukuStatus.READY &&
                (!result.hasFullStatsAccess || result.apps.size <= 5)

            if (needDiskStatsFallback) {
                val diskStatsApps = shizukuManager.loadAppRankingViaDiskStats(includeSystemApps = includeSystem)
                if (diskStatsApps.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            appList = diskStatsApps,
                            appRankingDiagnostic = null,
                            appRankingHasFullStats = true,
                            permissionHealth = appAnalyzer.getPermissionHealth(),
                            isLoadingApps = false
                        )
                    }
                    return@launch
                }
            }

            _uiState.update {
                it.copy(
                    appList = result.apps,
                    appRankingDiagnostic = result.diagnosticHint,
                    appRankingHasFullStats = result.hasFullStatsAccess,
                    permissionHealth = appAnalyzer.getPermissionHealth(),
                    isLoadingApps = false
                )
            }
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

    fun toggleItemInCleanupQueue(item: CleanupItem) {
        val current = _uiState.value.cleanupQueue
        val updated = if (current.any { it.path == item.path }) {
            current.filterNot { q -> q.path == item.path }
        } else {
            if (trashManager.isProtectedPath(item.path)) {
                showSnackbar("安全保护：禁止直接删除核心根目录 ${item.name}")
                return
            }
            current + item.copy(selected = true)
        }
        _uiState.update { it.copy(cleanupQueue = updated) }
        persistQueue(updated)
    }

    fun toggleNodeInQueue(node: FileNode, risk: RiskLevel, reason: String, source: CleanupSource) {
        toggleItemInCleanupQueue(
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
    }

    fun addItemsToCleanupQueue(newItems: List<CleanupItem>) {
        if (newItems.isEmpty()) return
        val existingMap = _uiState.value.cleanupQueue.associateBy { it.path }.toMutableMap()
        var addedCount = 0
        for (item in newItems) {
            if (trashManager.isProtectedPath(item.path)) continue
            if (!existingMap.containsKey(item.path)) {
                existingMap[item.path] = item.copy(selected = true)
                addedCount++
            }
        }
        val updated = existingMap.values.toList()
        _uiState.update { it.copy(cleanupQueue = updated) }
        persistQueue(updated)
        showSnackbar(
            if (addedCount > 0) "已标红 $addedCount 项待删，点击底部「待删」确认删除"
            else "所选项目均已标红在清理清单中"
        )
    }

    fun toggleQueueItem(id: String) {
        val updated = _uiState.value.cleanupQueue.map {
            if (it.id == id) it.copy(selected = !it.selected) else it
        }
        _uiState.update { it.copy(cleanupQueue = updated) }
        persistQueue(updated)
    }

    fun selectAllQueueItems(selected: Boolean) {
        val updated = _uiState.value.cleanupQueue.map { it.copy(selected = selected) }
        _uiState.update { it.copy(cleanupQueue = updated) }
        persistQueue(updated)
    }

    fun removeQueueItem(id: String) {
        val updated = _uiState.value.cleanupQueue.filterNot { it.id == id }
        _uiState.update { it.copy(cleanupQueue = updated) }
        persistQueue(updated)
    }

    fun clearQueue() {
        _uiState.update { it.copy(cleanupQueue = emptyList()) }
        persistQueue(emptyList())
    }

    fun executeSelectedCleanup(moveToTrash: Boolean) {
        val selected = _uiState.value.cleanupQueue.filter { it.selected }
        if (selected.isEmpty() || _uiState.value.isExecutingCleanup) return
        val hadAndroidData = selected.any { ShizukuManager.isRestrictedAndroidPath(it.path) }

        viewModelScope.launch {
            _uiState.update { it.copy(isExecutingCleanup = true) }
            val result = trashManager.executeCleanup(
                items = selected,
                moveToTrash = moveToTrash,
                shizukuDelete = { path -> shizukuManager.deletePath(path) }
            )
            val selectedPaths = selected.map { it.path }.toSet()
            val remainingQueue = _uiState.value.cleanupQueue.filterNot { it.path in selectedPaths }
            val updatedTrash = trashManager.loadTrashEntries()
            val stats = if (!moveToTrash && result.freedBytes > 0L) {
                stateStore.recordFreedSpace(result.freedBytes, cleanedItems = result.succeeded)
            } else {
                _uiState.value.lifetimeStats
            }
            _uiState.update { state ->
                state.copy(
                    isExecutingCleanup = false,
                    cleanupQueue = remainingQueue,
                    trashEntries = updatedTrash,
                    lifetimeStats = stats,
                    snackbarMessage = buildString {
                        append(if (moveToTrash) "已移入回收站 " else "已彻底删除 ")
                        append("${result.succeeded} 项，释放 ${FormatUtils.formatBytes(result.freedBytes)}")
                        if (result.failed > 0) append("（${result.failed} 项失败）")
                    }
                )
            }
            persistQueue(remainingQueue)
            startFullScan()
            if (hadAndroidData && shizukuManager.getStatus() == ShizukuStatus.READY) {
                scanAndroidData()
            }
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
                onSuccess = { freed ->
                    val stats = stateStore.recordFreedSpace(freed, cleanedItems = 1)
                    _uiState.update { it.copy(lifetimeStats = stats) }
                    showSnackbar("已彻底删除 ${entry.name}（释放 ${FormatUtils.formatBytes(freed)}）")
                },
                onFailure = { err -> showSnackbar("删除失败：${err.message}") }
            )
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val res = trashManager.emptyTrash()
            loadTrash()
            val stats = stateStore.recordFreedSpace(res.freedBytes, cleanedItems = res.succeeded)
            _uiState.update { it.copy(lifetimeStats = stats) }
            showSnackbar("回收站已清空，永久释放 ${FormatUtils.formatBytes(res.freedBytes)}")
            startFullScan()
        }
    }
}
