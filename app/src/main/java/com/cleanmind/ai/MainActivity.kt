package com.cleanmind.ai

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.FileProvider
import com.cleanmind.ai.ui.MainViewModel
import com.cleanmind.ai.ui.screens.AiAgentScreen
import com.cleanmind.ai.ui.screens.AppsAndDeepScanScreen
import com.cleanmind.ai.ui.screens.CleanupQueueScreen
import com.cleanmind.ai.ui.screens.DashboardScreen
import com.cleanmind.ai.ui.screens.SettingsDialog
import com.cleanmind.ai.ui.screens.VisionCleanerScreen
import com.cleanmind.ai.ui.theme.CleanMindTheme
import java.io.File

private data class NavTab(
    val label: String,
    val icon: ImageVector
)

private val NAV_TABS = listOf(
    NavTab("概览", Icons.Default.Dashboard),
    NavTab("AI 侦探", Icons.Default.AutoAwesome),
    NavTab("AI 识图", Icons.Default.PhotoLibrary),
    NavTab("应用", Icons.Default.Apps),
    NavTab("清单", Icons.Default.CleaningServices)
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
                    Text(
                        text = when (selectedTab) {
                            0 -> "智清 AI · 空间全景"
                            1 -> "AI 空间侦探"
                            2 -> "AI 视觉识图清理"
                            3 -> "应用占用与深度扫描"
                            else -> "清理清单与回收站"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "AI 模型设置")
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
                            if (index == 4 && state.cleanupQueue.isNotEmpty()) {
                                BadgedBox(badge = { Badge { Text("${state.cleanupQueue.size}") } }) {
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
                    onRequestAllFilesPermission = {
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildAllFilesAccessIntent()) }
                    },
                    onStartScan = { viewModel.startFullScan() },
                    onOpenSubView = { viewModel.openDashboardSubView(it) },
                    onBrowseDirectory = { viewModel.browseDirectory(it) },
                    onNavigateUp = { viewModel.navigateUpDirectory() },
                    onAddNodeToQueue = { node, risk, reason, src ->
                        viewModel.addNodeToQueue(node, risk, reason, src)
                    },
                    onAddItemsToQueue = { viewModel.addItemsToCleanupQueue(it) },
                    onJumpToAiAgent = { selectedTab = 1 },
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
                    onAddProposedItems = { viewModel.addItemsToCleanupQueue(it) },
                    onOpenSettings = { showSettings = true }
                )
                2 -> VisionCleanerScreen(
                    state = state,
                    onSelectMode = { viewModel.setVisionMode(it) },
                    onSelectBatchLimit = { viewModel.setVisionBatchLimit(it) },
                    onStartAnalysis = { viewModel.runVisionAnalysis() },
                    onToggleItem = { viewModel.toggleVisionItemSelection(it) },
                    onAddSelectedToQueue = { viewModel.addSelectedVisionPhotosToQueue() },
                    onOpenSettings = { showSettings = true }
                )
                3 -> AppsAndDeepScanScreen(
                    state = state,
                    onRequestAllFiles = {
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildAllFilesAccessIntent()) }
                    },
                    onRequestUsageStats = {
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildUsageStatsIntent()) }
                    },
                    onOpenShizuku = {
                        runCatching { context.startActivity(viewModel.appAnalyzer.buildShizukuLaunchOrDownloadIntent()) }
                    },
                    onPickSafDirectory = { safLauncher.launch(null) },
                    onDeleteSafItem = { uri, name -> viewModel.deleteSafItem(uri, name) },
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
            isTesting = state.isTestingConnection,
            testMessage = state.connectionTestMessage,
            onTestConnection = { viewModel.testAiConnection(it) },
            onSave = { viewModel.saveAiConfig(it) },
            onDismiss = { showSettings = false }
        )
    }
}
