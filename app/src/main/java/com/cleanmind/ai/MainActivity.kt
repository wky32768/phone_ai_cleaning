package com.cleanmind.ai

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.cleanmind.ai.shizuku.ShizukuManager
import com.cleanmind.ai.ui.MainViewModel
import com.cleanmind.ai.ui.screens.AiAgentScreen
import com.cleanmind.ai.ui.screens.AppsAndDeepScanScreen
import com.cleanmind.ai.ui.screens.CleanupQueueScreen
import com.cleanmind.ai.ui.screens.DashboardScreen
import com.cleanmind.ai.ui.screens.SettingsDialog
import com.cleanmind.ai.ui.screens.VisionCleanerScreen
import com.cleanmind.ai.ui.theme.CautionAmber
import com.cleanmind.ai.ui.theme.CleanMindTheme
import com.cleanmind.ai.ui.theme.DangerRed
import com.cleanmind.ai.ui.theme.SafeGreen
import com.cleanmind.ai.util.FilePreviewHelper
import java.io.File

private data class NavTab(
    val label: String,
    val icon: ImageVector
)

private val NAV_TABS = listOf(
    NavTab("概览", Icons.Default.Dashboard),
    NavTab("AI 侦探", Icons.Default.AutoAwesome),
    NavTab("AI 识图", Icons.Default.PhotoLibrary),
    NavTab("应用/深度", Icons.Default.Apps),
    NavTab("待删", Icons.Default.CleaningServices)
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CleanMindTheme {
                CleanMindApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAllOnResume()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CleanMindApp(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }

    val legacyStoragePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshAllOnResume()
    }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.scanSafTree(uri)
        }
    }

    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.startActivity(viewModel.appAnalyzer.buildAllFilesAccessIntent()) }
        } else {
            legacyStoragePermLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    fun openUrlInBrowser(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = when (selectedTab) {
                                0 -> "智清 AI"
                                1 -> "AI 侦探"
                                2 -> "AI 识图"
                                3 -> "应用与 Android/data"
                                else -> "待删确认"
                            },
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    Surface(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showSettings = true },
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (state.aiConfig.isConfigured) SafeGreen else CautionAmber)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.aiConfig.isConfigured) state.aiConfig.modelName else "配置 AI",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 115.dp)
                            )
                        }
                    }
                    IconButton(onClick = { showSettings = true }) {
                        if (state.updateInfo?.hasUpdate == true) {
                            BadgedBox(badge = { Badge(containerColor = DangerRed) }) {
                                Icon(Icons.Default.Settings, contentDescription = "设置与更新")
                            }
                        } else {
                            Icon(Icons.Default.Settings, contentDescription = "设置与更新")
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NAV_TABS.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {
                            if (index == 4 && state.selectedQueueCount > 0) {
                                BadgedBox(badge = {
                                    Badge(containerColor = DangerRed) {
                                        Text("${state.selectedQueueCount}")
                                    }
                                }) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label, maxLines = 1) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> DashboardScreen(
                    state = state,
                    onRequestAllFilesPermission = { requestStoragePermission() },
                    onStartScan = { viewModel.startFullScan() },
                    onCancelScan = { viewModel.cancelFullScan() },
                    onOpenSubView = { viewModel.openDashboardSubView(it) },
                    onBrowseDirectory = { viewModel.browseDirectory(it) },
                    onNavigateUp = { viewModel.navigateUpDirectory() },
                    onToggleNodeInQueue = { node, risk, reason, src ->
                        viewModel.toggleNodeInQueue(node, risk, reason, src)
                    },
                    onToggleItemInQueue = { viewModel.toggleItemInCleanupQueue(it) },
                    onAddItemsToQueue = { viewModel.addItemsToCleanupQueue(it) },
                    onCompressPhotos = { photos, preset -> viewModel.compressPhotos(photos, preset) },
                    onCancelCompress = { viewModel.cancelPhotoCompression() },
                    onPreviewFile = { node ->
                        FilePreviewHelper.openFileWithSystemViewer(context, node.path)
                    },
                    onJumpToAiAgent = { selectedTab = 1 },
                    onJumpToAppsAndAndroidData = { selectedTab = 3 },
                    onJumpToQueue = { selectedTab = 4 },
                    onOpenUpdateDownload = { url -> openUrlInBrowser(url) },
                    onExportReport = {
                        val report = viewModel.buildDiagnosticReport()
                        if (report != null) {
                            runCatching {
                                val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
                                val reportFile = File(reportsDir, "phone_storage_report.md")
                                reportFile.writeText(report)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    reportFile
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/markdown"
                                    putExtra(Intent.EXTRA_SUBJECT, "手机存储空间诊断报告 (智清 AI)")
                                    putExtra(Intent.EXTRA_TEXT, report.take(8000))
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "分享空间诊断报告"))
                            }
                        }
                    }
                )
                1 -> AiAgentScreen(
                    state = state,
                    onSendPrompt = { viewModel.sendAgentPrompt(it) },
                    onCancelTurn = { viewModel.cancelAgentTurn() },
                    onClearHistory = { viewModel.clearChatHistory() },
                    onToggleProposedItem = { viewModel.toggleItemInCleanupQueue(it) },
                    onAddProposedItems = { viewModel.addItemsToCleanupQueue(it) },
                    onJumpToQueue = { selectedTab = 4 },
                    onOpenSettings = { showSettings = true }
                )
                2 -> VisionCleanerScreen(
                    state = state,
                    onSelectMode = { viewModel.setVisionMode(it) },
                    onSelectBatchLimit = { viewModel.setVisionBatchLimit(it) },
                    onToggleSortBySize = { viewModel.toggleVisionSortBySize() },
                    onResetReviewed = { viewModel.resetVisionReviewed() },
                    onStartAnalysis = { viewModel.runVisionAnalysis() },
                    onToggleItem = { viewModel.toggleVisionItemSelection(it) },
                    onAddSelectedToQueue = { viewModel.addSelectedVisionPhotosToQueue() },
                    onJumpToQueue = { selectedTab = 4 },
                    onOpenSettings = { showSettings = true }
                )
                3 -> AppsAndDeepScanScreen(
                    state = state,
                    onRequestAllFiles = { requestStoragePermission() },
                    onRequestUsageStats = {
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildUsageStatsIntent()) }
                    },
                    onOpenSelfPermissions = {
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildSelfAppPermissionsIntent()) }
                    },
                    onOpenShizukuApp = {
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildShizukuLaunchOrDownloadIntent()) }
                    },
                    onRequestShizukuPermission = { viewModel.requestShizukuPermission() },
                    onScanAndroidData = { viewModel.scanAndroidData() },
                    onTrimAllCaches = { viewModel.trimAllAppCachesViaShizuku() },
                    onBrowseAndroidDataDir = { path ->
                        selectedTab = 0
                        viewModel.browseDirectory(path)
                    },
                    onPickSafAndroidData = { pkg ->
                        val initialUri = ShizukuManager.buildSafAndroidDataInitialUri(pkg)
                        safLauncher.launch(initialUri)
                    },
                    onDeleteSafItem = { uri, name -> viewModel.deleteSafItem(uri, name) },
                    onToggleCleanupItem = { viewModel.toggleItemInCleanupQueue(it) },
                    onAddCleanupItems = { viewModel.addItemsToCleanupQueue(it) },
                    onJumpToQueue = { selectedTab = 4 },
                    onRefreshApps = { includeSys -> viewModel.loadApps(includeSys) },
                    onOpenAppStorageSettings = { pkg ->
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildAppStorageDetailsIntent(pkg)) }
                    }
                )
                4 -> CleanupQueueScreen(
                    state = state,
                    onToggleItem = { viewModel.toggleQueueItem(it) },
                    onSelectAll = { viewModel.selectAllQueueItems(it) },
                    onRemoveItem = { viewModel.removeQueueItem(it) },
                    onClearQueue = { viewModel.clearQueue() },
                    onExecuteCleanup = { moveToTrash -> viewModel.executeSelectedCleanup(moveToTrash) },
                    onRestoreTrash = { viewModel.restoreTrashItem(it) },
                    onDeleteTrash = { viewModel.permanentlyDeleteTrashItem(it) },
                    onEmptyTrash = { viewModel.emptyTrash() }
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            initialConfig = state.aiConfig,
            appVersionLabel = state.appVersionLabel,
            isCheckingUpdate = state.isCheckingUpdate,
            updateInfo = state.updateInfo,
            updateStatusMessage = state.updateStatusMessage,
            availableModels = state.availableModels,
            isFetchingModels = state.isFetchingModels,
            modelsFetchMessage = state.modelsFetchMessage,
            isTesting = state.isTestingConnection,
            testMessage = state.connectionTestMessage,
            onCheckUpdate = { viewModel.checkForAppUpdate(silent = false) },
            onOpenDownloadUrl = { url -> openUrlInBrowser(url) },
            onFetchModels = { cfg, cb -> viewModel.fetchAvailableModels(cfg, cb) },
            onTestConnection = { viewModel.testAiConnection(it) },
            onSave = { viewModel.saveAiConfig(it) },
            onDismiss = { showSettings = false }
        )
    }
}
