package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.model.DocumentEntity
import com.example.localization.LocalAppStrings
import com.example.localization.stringsFor
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.AppLockOverlay
import com.example.ui.screens.CameraScannerScreen
import com.example.ui.screens.CloudBackupScreen
import com.example.ui.screens.DocumentEditorScreen
import com.example.ui.screens.DocumentsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageToolsScreen
import com.example.ui.screens.OcrViewerScreen
import com.example.ui.screens.PdfToolsScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.QrToolsScreen
import com.example.ui.screens.SecureVaultScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.DocuScanTheme
import com.example.ui.viewmodel.MainViewModel

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DocuScanRoot()
        }
    }
}

private data class TopTabItem(
    val route: AppRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun DocuScanRoot(mainVm: MainViewModel = viewModel()) {
    val settings by mainVm.settings.collectAsStateWithLifecycle()
    val isAppUnlocked by mainVm.isAppUnlocked.collectAsStateWithLifecycle()
    val isBusy by mainVm.isBusy.collectAsStateWithLifecycle()
    val statusMessage by mainVm.statusMessage.collectAsStateWithLifecycle()
    val strings = stringsFor(settings.language)

    DocuScanTheme(themeMode = settings.themeMode, language = settings.language) {
        CompositionLocalProvider(LocalAppStrings provides strings) {
            if (settings.appLockEnabled && !isAppUnlocked) {
                AppLockOverlay(vm = mainVm, onUnlocked = { mainVm.unlockApp() })
            } else {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentDest = backStackEntry?.destination
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(statusMessage) {
                    statusMessage?.let {
                        snackbarHostState.showSnackbar(it)
                        mainVm.clearMessage()
                    }
                }

                val tabs = listOf(
                    TopTabItem(AppRoute.Home, strings.navHome, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
                    TopTabItem(AppRoute.Documents, strings.navDocuments, Icons.Filled.Folder, Icons.Outlined.Folder, "nav_documents"),
                    TopTabItem(AppRoute.Tools, strings.navTools, Icons.Filled.Build, Icons.Outlined.Build, "nav_tools"),
                    TopTabItem(AppRoute.Settings, strings.navSettings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
                )

                val showPrimaryNav = currentDest?.let { dest ->
                    dest.hasRoute(AppRoute.Home::class) ||
                        dest.hasRoute(AppRoute.Documents::class) ||
                        dest.hasRoute(AppRoute.Tools::class) ||
                        dest.hasRoute(AppRoute.Settings::class)
                } ?: true

                fun openDocumentSmart(doc: DocumentEntity) {
                    if (doc.isPasswordProtected) {
                        navController.navigate(AppRoute.PdfViewer(doc.id))
                    } else {
                        navController.navigate(AppRoute.DocumentEditor(doc.id))
                    }
                }

                fun navigateToTab(route: AppRoute) {
                    navController.navigate(route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    Scaffold(
                        contentWindowInsets = if (showPrimaryNav) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (showPrimaryNav && !useRail) {
                                NavigationBar {
                                    tabs.forEach { tab ->
                                        val selected = currentDest?.hasRoute(tab.route::class) == true
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateToTab(tab.route) },
                                            icon = {
                                                Icon(
                                                    if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }
                        },
                        floatingActionButton = {
                            if (showPrimaryNav && (currentDest?.hasRoute(AppRoute.Home::class) == true || currentDest?.hasRoute(AppRoute.Documents::class) == true)) {
                                FloatingActionButton(
                                    onClick = {
                                        navController.navigate(
                                            AppRoute.CameraScanner(
                                                folderId = mainVm.currentFolderId.value ?: -1L
                                            )
                                        )
                                    },
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.testTag("fab_scan_document")
                                ) {
                                    Icon(Icons.Default.DocumentScanner, contentDescription = strings.scanDocument)
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (showPrimaryNav && useRail) {
                                NavigationRail {
                                    tabs.forEach { tab ->
                                        val selected = currentDest?.hasRoute(tab.route::class) == true
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { navigateToTab(tab.route) },
                                            icon = {
                                                Icon(
                                                    if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = AppRoute.Home,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    composable<AppRoute.Home> {
                                        HomeScreen(
                                            vm = mainVm,
                                            onScanDocument = {
                                                navController.navigate(AppRoute.CameraScanner())
                                            },
                                            onOpenDocument = { doc -> openDocumentSmart(doc) },
                                            onOpenFolder = { folderId ->
                                                mainVm.openFolder(folderId)
                                                navigateToTab(AppRoute.Documents)
                                            },
                                            onOpenPdfTool = { toolId ->
                                                navController.navigate(AppRoute.PdfTools(toolId))
                                            },
                                            onOpenImageTools = { navController.navigate(AppRoute.ImageTools) },
                                            onOpenQrTools = { navController.navigate(AppRoute.QrTools(0)) },
                                            onOpenSecureVault = { navController.navigate(AppRoute.SecureVault) }
                                        )
                                    }

                                    composable<AppRoute.Documents> {
                                        DocumentsScreen(
                                            vm = mainVm,
                                            onOpenDocument = { doc -> openDocumentSmart(doc) },
                                            onOpenSecureVault = { navController.navigate(AppRoute.SecureVault) }
                                        )
                                    }

                                    composable<AppRoute.Tools> {
                                        ToolsScreen(
                                            onOpenPdfTool = { toolId -> navController.navigate(AppRoute.PdfTools(toolId)) },
                                            onOpenImageTools = { navController.navigate(AppRoute.ImageTools) },
                                            onOpenQrTools = { tab -> navController.navigate(AppRoute.QrTools(tab)) },
                                            onOpenCloudBackup = { navController.navigate(AppRoute.CloudBackup) }
                                        )
                                    }

                                    composable<AppRoute.Settings> {
                                        SettingsScreen(
                                            vm = mainVm,
                                            onOpenSecureVault = { navController.navigate(AppRoute.SecureVault) },
                                            onOpenCloudBackup = { navController.navigate(AppRoute.CloudBackup) }
                                        )
                                    }

                                    composable<AppRoute.CameraScanner> { entry ->
                                        val route = entry.toRoute<AppRoute.CameraScanner>()
                                        CameraScannerScreen(
                                            targetDocId = route.targetDocId,
                                            replacePageId = route.replacePageId,
                                            folderId = route.folderId,
                                            isSecure = route.isSecure,
                                            defaultAutoCapture = settings.autoCaptureEnabled,
                                            defaultPdfQuality = settings.defaultPdfQuality,
                                            onBack = { navController.popBackStack() },
                                            onCompletedDocument = { docId ->
                                                mainVm.refreshStorageStats()
                                                navController.popBackStack()
                                                navController.navigate(AppRoute.DocumentEditor(docId)) {
                                                    launchSingleTop = true
                                                }
                                            }
                                        )
                                    }

                                    composable<AppRoute.DocumentEditor> { entry ->
                                        val route = entry.toRoute<AppRoute.DocumentEditor>()
                                        DocumentEditorScreen(
                                            documentId = route.documentId,
                                            userSettings = settings,
                                            onBack = { navController.popBackStack() },
                                            onAddPageCamera = { docId ->
                                                navController.navigate(AppRoute.CameraScanner(targetDocId = docId))
                                            },
                                            onRetakePageCamera = { docId, pageId ->
                                                navController.navigate(
                                                    AppRoute.CameraScanner(targetDocId = docId, replacePageId = pageId)
                                                )
                                            },
                                            onOpenOcr = { docId -> navController.navigate(AppRoute.OcrViewer(docId)) },
                                            onOpenPdfViewer = { docId -> navController.navigate(AppRoute.PdfViewer(docId)) }
                                        )
                                    }

                                    composable<AppRoute.PdfViewer> { entry ->
                                        val route = entry.toRoute<AppRoute.PdfViewer>()
                                        PdfViewerScreen(
                                            documentId = route.documentId,
                                            onBack = { navController.popBackStack() },
                                            onOpenEditor = { docId ->
                                                navController.navigate(AppRoute.DocumentEditor(docId)) {
                                                    launchSingleTop = true
                                                }
                                            },
                                            onOpenOcr = { docId -> navController.navigate(AppRoute.OcrViewer(docId)) }
                                        )
                                    }

                                    composable<AppRoute.OcrViewer> { entry ->
                                        val route = entry.toRoute<AppRoute.OcrViewer>()
                                        OcrViewerScreen(
                                            documentId = route.documentId,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable<AppRoute.PdfTools> { entry ->
                                        val route = entry.toRoute<AppRoute.PdfTools>()
                                        PdfToolsScreen(
                                            initialTool = route.initialTool,
                                            onBack = { navController.popBackStack() },
                                            onOpenDocument = { docId ->
                                                mainVm.refreshStorageStats()
                                                navController.navigate(AppRoute.PdfViewer(docId))
                                            }
                                        )
                                    }

                                    composable<AppRoute.ImageTools> {
                                        ImageToolsScreen(
                                            onBack = { navController.popBackStack() },
                                            onOpenDocument = { docId ->
                                                mainVm.refreshStorageStats()
                                                navController.navigate(AppRoute.PdfViewer(docId))
                                            }
                                        )
                                    }

                                    composable<AppRoute.QrTools> { entry ->
                                        val route = entry.toRoute<AppRoute.QrTools>()
                                        QrToolsScreen(
                                            startTab = route.startTab,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable<AppRoute.CloudBackup> {
                                        CloudBackupScreen(
                                            settings = settings,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable<AppRoute.SecureVault> {
                                        SecureVaultScreen(
                                            vm = mainVm,
                                            onBack = { navController.popBackStack() },
                                            onOpenDocument = { doc -> openDocumentSmart(doc) }
                                        )
                                    }
                                }

                                if (isBusy) {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .align(androidx.compose.ui.Alignment.TopCenter)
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
