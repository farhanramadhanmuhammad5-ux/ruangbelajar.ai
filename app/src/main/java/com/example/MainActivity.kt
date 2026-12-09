package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ai.cloud.configureAppCheck
import com.example.data.local.entity.AttachmentEntity
import com.example.service.RecordingPhase
import com.example.ui.components.formatDurationMs
import com.example.ui.navigation.*
import com.example.ui.screens.*
import com.example.ui.theme.RuangKuliahTheme
import com.example.ui.viewmodel.*

private data class TopNavItem(
    val label: String,
    val icon: ImageVector,
    val route: Any,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check MUST run synchronously before UI or ViewModel triggers Firebase AI Logic
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val coursesViewModel: CoursesViewModel = viewModel()
            val recordViewModel: RecordViewModel = viewModel()
            val workspaceViewModel: LectureWorkspaceViewModel = viewModel()
            val searchStudyViewModel: SearchAndStudyViewModel = viewModel()

            val settings by mainViewModel.settings.collectAsStateWithLifecycle()
            val courses by mainViewModel.courses.collectAsStateWithLifecycle()
            val recentSessions by mainViewModel.recentSessions.collectAsStateWithLifecycle()
            val recentAttachments by mainViewModel.recentAttachments.collectAsStateWithLifecycle()
            val processingJobs by mainViewModel.processingJobs.collectAsStateWithLifecycle()
            val recordingLiveState by mainViewModel.recordingLiveState.collectAsStateWithLifecycle()
            val recoveredNotice by mainViewModel.recoveredNotice.collectAsStateWithLifecycle()

            RuangKuliahTheme(themeMode = settings.themeMode) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = backStackEntry?.destination

                var previewAttachment by remember { mutableStateOf<AttachmentEntity?>(null) }

                val navItems = remember {
                    listOf(
                        TopNavItem("Beranda", Icons.Filled.Home, RouteHome, "nav_home"),
                        TopNavItem("Mata Kuliah", Icons.Filled.FolderCopy, RouteCourses, "nav_courses"),
                        TopNavItem("Rekam", Icons.Filled.Mic, RouteRecord, "nav_record"),
                        TopNavItem("Materi", Icons.Filled.Description, RouteMaterials, "nav_materials"),
                        TopNavItem("Pengaturan", Icons.Filled.Settings, RouteSettings, "nav_settings")
                    )
                }

                val isTopLevel = currentDestination?.let { dest ->
                    dest.hasRoute<RouteHome>() ||
                        dest.hasRoute<RouteCourses>() ||
                        dest.hasRoute<RouteRecord>() ||
                        dest.hasRoute<RouteMaterials>() ||
                        dest.hasRoute<RouteSettings>()
                } ?: true

                fun navigateTopTab(route: Any) {
                    navController.navigate(route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 720.dp

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (useRail && isTopLevel) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Spacer(Modifier.height(12.dp))
                                navItems.forEach { item ->
                                    val selected = isRouteSelected(currentDestination, item.route)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTopTab(item.route) },
                                        icon = { Icon(item.icon, contentDescription = item.label) },
                                        label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }

                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            bottomBar = {
                                if (!useRail && isTopLevel) {
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ) {
                                        navItems.forEach { item ->
                                            val selected = isRouteSelected(currentDestination, item.route)
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { navigateTopTab(item.route) },
                                                icon = { Icon(item.icon, contentDescription = item.label) },
                                                label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                modifier = Modifier.testTag(item.testTag)
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { innerPadding ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(if (isTopLevel) innerPadding else PaddingValues(0.dp))
                            ) {
                                // Live ongoing recording banner when navigating away from Record tab
                                val onRecordScreen = currentDestination?.hasRoute<RouteRecord>() == true
                                if (recordingLiveState.phase != RecordingPhase.IDLE && !onRecordScreen && isTopLevel) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { navigateTopTab(RouteRecord) }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.FiberManualRecord,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "Sedang merekam: ${recordingLiveState.lectureTitle} (${formatDurationMs(recordingLiveState.elapsedMs)})",
                                                style = MaterialTheme.typography.labelLarge,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text("Buka", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 960.dp)
                                ) {
                                    NavHost(
                                        navController = navController,
                                        startDestination = RouteHome
                                    ) {
                                        composable<RouteHome> {
                                            HomeScreen(
                                                courses = courses,
                                                recentSessions = recentSessions,
                                                recentAttachments = recentAttachments,
                                                processingJobs = processingJobs,
                                                recordingLiveState = recordingLiveState,
                                                recoveredNotice = recoveredNotice,
                                                onDismissRecovered = { mainViewModel.dismissRecoveredNotice() },
                                                onQuickRecord = { navigateTopTab(RouteRecord) },
                                                onOpenSearch = { navController.navigate(RouteSearchAssistant) },
                                                onOpenDictionary = { navController.navigate(RouteDictionary) },
                                                onOpenStudyTools = { navController.navigate(RouteStudyTools) },
                                                onOpenModelManager = { navController.navigate(RouteModelManager) },
                                                onOpenCourse = { courseId ->
                                                    navController.navigate(RouteCourseDetail(courseId))
                                                },
                                                onOpenSession = { sessionId ->
                                                    navController.navigate(RouteLectureWorkspace(sessionId))
                                                }
                                            )
                                        }

                                        composable<RouteCourses> {
                                            CoursesScreen(
                                                viewModel = coursesViewModel,
                                                onOpenCourseDetail = { courseId ->
                                                    navController.navigate(RouteCourseDetail(courseId))
                                                }
                                            )
                                        }

                                        composable<RouteRecord> {
                                            RecordScreen(
                                                viewModel = recordViewModel,
                                                onRecordingFinished = { sessionId ->
                                                    navController.navigate(RouteSpeakerSelection(sessionId))
                                                },
                                                onGoToCourses = { navigateTopTab(RouteCourses) }
                                            )
                                        }

                                        composable<RouteMaterials> {
                                            MaterialsScreen(
                                                coursesViewModel = coursesViewModel,
                                                attachments = recentAttachments,
                                                onOpenAttachmentPreview = { previewAttachment = it }
                                            )
                                        }

                                        composable<RouteSettings> {
                                            SettingsScreen(
                                                viewModel = mainViewModel,
                                                onOpenModelManager = { navController.navigate(RouteModelManager) },
                                                onOpenDictionary = { navController.navigate(RouteDictionary) },
                                                onOpenStudyTools = { navController.navigate(RouteStudyTools) }
                                            )
                                        }

                                        composable<RouteCourseDetail> { entry ->
                                            val route = entry.toRoute<RouteCourseDetail>()
                                            CourseDetailScreen(
                                                courseId = route.courseId,
                                                viewModel = coursesViewModel,
                                                onBack = { navController.popBackStack() },
                                                onOpenSession = { sessionId ->
                                                    navController.navigate(RouteLectureWorkspace(sessionId))
                                                },
                                                onRecordInCourse = { cid ->
                                                    recordViewModel.selectCourse(cid)
                                                    navigateTopTab(RouteRecord)
                                                },
                                                onOpenAttachmentPreview = { previewAttachment = it }
                                            )
                                        }

                                        composable<RouteSpeakerSelection> { entry ->
                                            val route = entry.toRoute<RouteSpeakerSelection>()
                                            SpeakerSelectionScreen(
                                                sessionId = route.sessionId,
                                                whisperTierId = settings.selectedWhisperTier,
                                                viewModel = workspaceViewModel,
                                                onBack = { navController.popBackStack() },
                                                onOpenWorkspace = { sid ->
                                                    navController.navigate(RouteLectureWorkspace(sid)) {
                                                        launchSingleTop = true
                                                    }
                                                },
                                                onOpenModelManager = { navController.navigate(RouteModelManager) }
                                            )
                                        }

                                        composable<RouteLectureWorkspace> { entry ->
                                            val route = entry.toRoute<RouteLectureWorkspace>()
                                            LectureWorkspaceScreen(
                                                sessionId = route.sessionId,
                                                cloudAiConsentGranted = settings.cloudAiConsentGranted,
                                                whisperTierId = settings.selectedWhisperTier,
                                                viewModel = workspaceViewModel,
                                                onGrantCloudAiConsent = { mainViewModel.setCloudAiConsent(true) },
                                                onOpenSpeakerSelection = { sid ->
                                                    navController.navigate(RouteSpeakerSelection(sid))
                                                },
                                                onOpenAttachmentPreview = { previewAttachment = it },
                                                onBack = { navController.popBackStack() }
                                            )
                                        }

                                        composable<RouteSearchAssistant> {
                                            SearchAndAssistantScreen(
                                                viewModel = searchStudyViewModel,
                                                cloudAiConsentGranted = settings.cloudAiConsentGranted,
                                                onGrantCloudAiConsent = { mainViewModel.setCloudAiConsent(true) },
                                                onOpenCourse = { cid ->
                                                    navController.navigate(RouteCourseDetail(cid))
                                                },
                                                onOpenSession = { sid ->
                                                    navController.navigate(RouteLectureWorkspace(sid))
                                                },
                                                onBack = { navController.popBackStack() }
                                            )
                                        }

                                        composable<RouteModelManager> {
                                            ModelManagerScreen(
                                                viewModel = mainViewModel,
                                                onBack = { navController.popBackStack() }
                                            )
                                        }

                                        composable<RouteDictionary> {
                                            DictionaryScreen(
                                                viewModel = searchStudyViewModel,
                                                onBack = { navController.popBackStack() }
                                            )
                                        }

                                        composable<RouteStudyTools> {
                                            StudyToolsScreen(
                                                viewModel = searchStudyViewModel,
                                                cloudAiConsentGranted = settings.cloudAiConsentGranted,
                                                onGrantCloudAiConsent = { mainViewModel.setCloudAiConsent(true) },
                                                onBack = { navController.popBackStack() }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!settings.onboardingCompleted) {
                    InitialSetupWizardDialog(
                        onComplete = { semester, year, initialCourses ->
                            mainViewModel.completeInitialSetup(semester, year, initialCourses)
                        },
                        onSkip = { mainViewModel.skipOnboarding() }
                    )
                }

                previewAttachment?.let { att ->
                    AttachmentPreviewDialog(
                        attachment = att,
                        onOpenExternally = {
                            coursesViewModel.openAttachmentExternally(it)
                            previewAttachment = null
                        },
                        onDismiss = { previewAttachment = null }
                    )
                }
            }
        }
    }
}

private fun isRouteSelected(
    destination: androidx.navigation.NavDestination?,
    route: Any
): Boolean {
    if (destination == null) return false
    return when (route) {
        is RouteHome -> destination.hasRoute<RouteHome>()
        is RouteCourses -> destination.hasRoute<RouteCourses>()
        is RouteRecord -> destination.hasRoute<RouteRecord>()
        is RouteMaterials -> destination.hasRoute<RouteMaterials>()
        is RouteSettings -> destination.hasRoute<RouteSettings>()
        else -> false
    }
}
