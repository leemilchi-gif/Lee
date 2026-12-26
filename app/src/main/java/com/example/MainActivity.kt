package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.AnswerKeyEntity
import com.example.data.ExamEntity
import com.example.omr.SheetTemplateType
import com.example.ui.MainViewModel
import com.example.ui.screens.AnswerKeyEditorScreen
import com.example.ui.screens.ExamDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ScanDetailScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TemplateScreen
import com.example.ui.theme.LmcMarkerTheme

private object Routes {
    const val HOME = "home"
    const val TEMPLATE = "template"
    const val SETTINGS = "settings"
    const val EXAM_DETAIL = "exam/{examId}"
    const val KEY_EDITOR = "key_editor/{examId}?keyId={keyId}&fromScan={fromScan}"
    const val SCANNER = "scanner/{examId}?keyMode={keyMode}"
    const val SCAN_DETAIL = "scan/{scanId}"

    fun examDetail(examId: Long) = "exam/$examId"
    fun keyEditor(examId: Long, keyId: Long = 0L, fromScan: Boolean = false) =
        "key_editor/$examId?keyId=$keyId&fromScan=$fromScan"
    fun scanner(examId: Long, keyMode: Boolean = false) = "scanner/$examId?keyMode=$keyMode"
    fun scanDetail(scanId: Long) = "scan/$scanId"
}

private data class TopTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val TOP_TABS = listOf(
    TopTab(Routes.HOME, "Bài thi", Icons.Filled.Assignment, Icons.Outlined.Assignment, "tab_home"),
    TopTab(Routes.TEMPLATE, "Mẫu phiếu", Icons.Filled.Description, Icons.Outlined.Description, "tab_template"),
    TopTab(Routes.SETTINGS, "Cài đặt", Icons.Filled.Settings, Icons.Outlined.Settings, "tab_settings")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LmcMarkerTheme {
                LmcMarkerApp()
            }
        }
    }
}

@Composable
private fun LmcMarkerApp(vm: MainViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val summaries by vm.examSummaries.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scanState by vm.scanState.collectAsStateWithLifecycle()
    val toastMsg by vm.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMsg) {
        val msg = toastMsg
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearToast()
        }
    }

    val defaultTemplate = SheetTemplateType.fromId(settings.defaultTemplateId)
    val isTopLevel = currentRoute in setOf(Routes.HOME, Routes.TEMPLATE, Routes.SETTINGS)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = if (currentRoute?.startsWith("scanner/") == true) {
                WindowInsets(0, 0, 0, 0)
            } else {
                WindowInsets.safeDrawing
            },
            bottomBar = {
                if (isTopLevel && !useRail) {
                    NavigationBar {
                        TOP_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevel && useRail) {
                    NavigationRail {
                        TOP_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME
                    ) {
                        composable(Routes.HOME) {
                            HomeScreen(
                                summaries = summaries,
                                defaultTemplate = defaultTemplate,
                                onOpenExam = { id -> navController.navigate(Routes.examDetail(id)) },
                                onQuickScan = { id ->
                                    vm.resetScanState()
                                    navController.navigate(Routes.scanner(id, keyMode = false))
                                },
                                onOpenTemplate = {
                                    navController.navigate(Routes.TEMPLATE) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onCreateExam = { name, subject, p1C, p1P, p2C, p2M, p2Prog, p3C, p3P, tpl ->
                                    vm.createExam(
                                        name, subject, p1C, p1P, p2C, p2M, p2Prog, p3C, p3P, tpl
                                    ) { newId ->
                                        navController.navigate(Routes.examDetail(newId))
                                    }
                                }
                            )
                        }

                        composable(Routes.TEMPLATE) {
                            TemplateScreen(
                                defaultTemplate = defaultTemplate,
                                onSetDefaultTemplate = vm::setDefaultTemplate,
                                onShareTemplate = vm::shareTemplateFile
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                onAutoCaptureChange = vm::setAutoCapture,
                                onVibrationChange = vm::setVibrationEnabled,
                                onSoundChange = vm::setSoundEnabled,
                                onDefaultTemplateChange = vm::setDefaultTemplate
                            )
                        }

                        composable(
                            route = Routes.EXAM_DETAIL,
                            arguments = listOf(navArgument("examId") { type = NavType.LongType })
                        ) { entry ->
                            val examId = entry.arguments?.getLong("examId") ?: return@composable
                            val exam by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)
                            val keys by vm.observeKeys(examId).collectAsStateWithLifecycle(initialValue = emptyList())
                            val scans by vm.observeScans(examId).collectAsStateWithLifecycle(initialValue = emptyList())

                            val currentExam = exam ?: return@composable
                            ExamDetailScreen(
                                exam = currentExam,
                                keys = keys,
                                scans = scans,
                                onBack = { navController.popBackStack() },
                                onAddKey = { navController.navigate(Routes.keyEditor(examId, 0L, false)) },
                                onEditKey = { keyId -> navController.navigate(Routes.keyEditor(examId, keyId, false)) },
                                onScanKey = {
                                    vm.resetScanState()
                                    navController.navigate(Routes.scanner(examId, keyMode = true))
                                },
                                onDeleteKey = vm::deleteAnswerKey,
                                onStartGrading = {
                                    vm.resetScanState()
                                    navController.navigate(Routes.scanner(examId, keyMode = false))
                                },
                                onOpenScan = { scanId -> navController.navigate(Routes.scanDetail(scanId)) },
                                onExportCsv = { vm.exportCsv(currentExam, scans) },
                                onUpdateExam = vm::updateExam,
                                onDeleteExam = {
                                    vm.deleteExam(currentExam) {
                                        navController.popBackStack(Routes.HOME, false)
                                    }
                                }
                            )
                        }

                        composable(
                            route = Routes.KEY_EDITOR,
                            arguments = listOf(
                                navArgument("examId") { type = NavType.LongType },
                                navArgument("keyId") { type = NavType.LongType; defaultValue = 0L },
                                navArgument("fromScan") { type = NavType.BoolType; defaultValue = false }
                            )
                        ) { entry ->
                            val examId = entry.arguments?.getLong("examId") ?: return@composable
                            val keyId = entry.arguments?.getLong("keyId") ?: 0L
                            val fromScan = entry.arguments?.getBoolean("fromScan") ?: false

                            var exam by remember { mutableStateOf<ExamEntity?>(null) }
                            var existingKey by remember { mutableStateOf<AnswerKeyEntity?>(null) }
                            val scannedPrefill = remember(fromScan) {
                                if (fromScan) vm.consumePendingScannedKey() else null
                            }

                            LaunchedEffect(examId, keyId) {
                                exam = vm.getExam(examId)
                                if (keyId != 0L) existingKey = vm.getKeyById(keyId)
                            }

                            val currentExam = exam ?: return@composable
                            AnswerKeyEditorScreen(
                                exam = currentExam,
                                existingKey = existingKey,
                                prefillFromScan = scannedPrefill,
                                onBack = { navController.popBackStack() },
                                onSave = { code, p1, p2, p3 ->
                                    vm.saveAnswerKey(
                                        examId = examId,
                                        examCode = code,
                                        p1 = p1,
                                        p2 = p2,
                                        p3 = p3,
                                        existingId = keyId
                                    ) {
                                        navController.popBackStack()
                                    }
                                }
                            )
                        }

                        composable(
                            route = Routes.SCANNER,
                            arguments = listOf(
                                navArgument("examId") { type = NavType.LongType },
                                navArgument("keyMode") { type = NavType.BoolType; defaultValue = false }
                            )
                        ) { entry ->
                            val examId = entry.arguments?.getLong("examId") ?: return@composable
                            val keyMode = entry.arguments?.getBoolean("keyMode") ?: false
                            val exam by vm.observeExam(examId).collectAsStateWithLifecycle(initialValue = null)

                            ScannerScreen(
                                examId = examId,
                                examName = exam?.name ?: "Bài thi",
                                isKeyMode = keyMode,
                                initialTemplate = exam?.getTemplateType() ?: defaultTemplate,
                                settings = settings,
                                scanState = scanState,
                                onTemplateChange = { tpl ->
                                    val current = exam
                                    if (current != null && current.templateId != tpl.id) {
                                        vm.updateExam(current.copy(templateId = tpl.id))
                                    }
                                },
                                onBitmapCaptured = { bmp, tpl ->
                                    vm.processBitmapForScan(examId, bmp, isKeyMode = keyMode, templateType = tpl)
                                },
                                onPhotoPicked = { uri, tpl ->
                                    vm.processImageUri(examId, uri, isKeyMode = keyMode, templateType = tpl)
                                },
                                onOpenScanDetail = { scanId ->
                                    vm.resetScanState()
                                    navController.navigate(Routes.scanDetail(scanId))
                                },
                                onKeyScanned = {
                                    vm.resetScanState()
                                    navController.popBackStack()
                                    navController.navigate(Routes.keyEditor(examId, keyId = 0L, fromScan = true))
                                },
                                onDismissResult = { vm.resetScanState() },
                                onAutoCaptureToggle = vm::setAutoCapture,
                                onBack = {
                                    vm.resetScanState()
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(
                            route = Routes.SCAN_DETAIL,
                            arguments = listOf(navArgument("scanId") { type = NavType.LongType })
                        ) { entry ->
                            val scanId = entry.arguments?.getLong("scanId") ?: return@composable
                            val scan by vm.observeScan(scanId).collectAsStateWithLifecycle(initialValue = null)
                            val currentScan = scan ?: return@composable
                            val exam by vm.observeExam(currentScan.examId).collectAsStateWithLifecycle(initialValue = null)
                            val currentExam = exam ?: return@composable

                            var matchedKey by remember { mutableStateOf<AnswerKeyEntity?>(null) }
                            LaunchedEffect(currentScan.examId, currentScan.examCode) {
                                matchedKey = vm.getKeyByCode(currentScan.examId, currentScan.examCode)
                            }

                            ScanDetailScreen(
                                exam = currentExam,
                                scan = currentScan,
                                matchedKey = matchedKey,
                                onBack = { navController.popBackStack() },
                                onSaveChanges = { sbd, code, p1, p2, p3, note ->
                                    vm.updateScanManually(
                                        scan = currentScan,
                                        newStudentCode = sbd,
                                        newExamCode = code,
                                        newP1 = p1,
                                        newP2 = p2,
                                        newP3 = p3,
                                        newNote = note
                                    ) {
                                        navController.popBackStack()
                                    }
                                },
                                onDelete = {
                                    vm.deleteScan(currentScan) {
                                        navController.popBackStack()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
