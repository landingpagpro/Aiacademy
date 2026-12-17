package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.CourseRepository
import com.example.firebase.configureAppCheck
import com.example.ui.MainViewModel
import com.example.ui.screens.CourseScreen
import com.example.ui.screens.GlossaryScreen
import com.example.ui.screens.LessonDetailScreen
import com.example.ui.screens.ResearchScreen
import com.example.ui.screens.TutorScreen
import com.example.ui.screens.VideosScreen
import com.example.ui.theme.AetherAiTheme

const val ROUTE_COURSE = "course"
const val ROUTE_VIDEOS = "videos"
const val ROUTE_RESEARCH = "research"
const val ROUTE_GLOSSARY = "glossary"
const val ROUTE_TUTOR = "tutor"
const val ROUTE_LESSON_BASE = "lesson"
const val ROUTE_LESSON_PATTERN = "lesson/{lessonId}"

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val topLevelDestinations = listOf(
    TopLevelDestination(
        route = ROUTE_COURSE,
        labelRes = R.string.nav_course,
        selectedIcon = Icons.Filled.School,
        unselectedIcon = Icons.Outlined.School
    ),
    TopLevelDestination(
        route = ROUTE_VIDEOS,
        labelRes = R.string.nav_videos,
        selectedIcon = Icons.Filled.OndemandVideo,
        unselectedIcon = Icons.Outlined.OndemandVideo
    ),
    TopLevelDestination(
        route = ROUTE_RESEARCH,
        labelRes = R.string.nav_research,
        selectedIcon = Icons.Filled.Science,
        unselectedIcon = Icons.Outlined.Science
    ),
    TopLevelDestination(
        route = ROUTE_GLOSSARY,
        labelRes = R.string.nav_glossary,
        selectedIcon = Icons.Filled.MenuBook,
        unselectedIcon = Icons.Outlined.MenuBook
    ),
    TopLevelDestination(
        route = ROUTE_TUTOR,
        labelRes = R.string.nav_tutor,
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check before Compose UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                AetherAiTheme {
                    AetherAiApp()
                }
            }
        }
    }
}

@Composable
fun AetherAiApp(viewModel: MainViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isTopLevelRoute = topLevelDestinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }

    val completedLessonIds by viewModel.completedLessonIds.collectAsStateWithLifecycle()
    val bookmarkedResearchIds by viewModel.bookmarkedResearchIds.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isTutorGenerating by viewModel.isTutorGenerating.collectAsStateWithLifecycle()
    val pendingBitmap by viewModel.pendingBitmap.collectAsStateWithLifecycle()
    val tutorDraft by viewModel.tutorDraft.collectAsStateWithLifecycle()
    val researchAnalysisState by viewModel.researchAnalysisState.collectAsStateWithLifecycle()
    val deepDiveState by viewModel.deepDiveState.collectAsStateWithLifecycle()
    val lessonAiState by viewModel.lessonAiState.collectAsStateWithLifecycle()
    val customVideoState by viewModel.customVideoState.collectAsStateWithLifecycle()
    val selectedOratorVoice by viewModel.selectedOratorVoice.collectAsStateWithLifecycle()

    fun navigateToTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun sendToTutorAndNavigate(prompt: String) {
        navigateToTopLevel(ROUTE_TUTOR)
        viewModel.sendChatMessage(promptOverride = prompt)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail && isTopLevelRoute) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == dest.route
                            } == true
                            val label = stringResource(dest.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("nav_${dest.route}")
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
                if (useNavRail && isTopLevelRoute) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == dest.route
                            } == true
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_COURSE,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_COURSE) {
                        CourseScreen(
                            completedLessonIds = completedLessonIds,
                            onLessonClick = { lessonId ->
                                viewModel.resetLessonAiState()
                                navController.navigate("$ROUTE_LESSON_BASE/$lessonId")
                            },
                            onAskTutorClick = { navigateToTopLevel(ROUTE_TUTOR) }
                        )
                    }

                    composable(ROUTE_VIDEOS) {
                        VideosScreen(
                            customVideoState = customVideoState,
                            selectedOratorVoice = selectedOratorVoice,
                            onSelectOratorVoice = viewModel::selectOratorVoice,
                            onSynthesizeOratorAudio = viewModel::synthesizeOratorSpeech,
                            onPrefetchOratorAudio = viewModel::prefetchOratorSpeech,
                            onGenerateCustomVideo = { topic ->
                                viewModel.generateCustomVideo(topic)
                            },
                            onClearCustomVideo = { viewModel.clearCustomVideo() },
                            onAskTutorAboutVideo = { video ->
                                val prompt = "شاهدت للتو درس '${video.title}'. اشرح لي أهم 3 نقاط فيه بمثال عملي بسيط."
                                sendToTutorAndNavigate(prompt)
                            }
                        )
                    }

                    composable(
                        route = ROUTE_LESSON_PATTERN,
                        arguments = listOf(navArgument("lessonId") { type = NavType.StringType })
                    ) { entry ->
                        val lessonId = entry.arguments?.getString("lessonId").orEmpty()
                        val lesson = CourseRepository.getLessonById(lessonId)
                            ?: CourseRepository.allLessons.first()
                        LessonDetailScreen(
                            lesson = lesson,
                            isCompleted = lesson.id in completedLessonIds,
                            lessonAiState = lessonAiState,
                            onBack = { navController.popBackStack() },
                            onToggleCompleted = { completed ->
                                viewModel.setLessonCompleted(lesson.id, completed)
                            },
                            onSimplifyWithAi = {
                                viewModel.simplifyLessonWithAi(lesson)
                            },
                            onTryPromptInTutor = { prompt ->
                                sendToTutorAndNavigate(prompt)
                            }
                        )
                    }

                    composable(ROUTE_RESEARCH) {
                        ResearchScreen(
                            bookmarkedIds = bookmarkedResearchIds,
                            analysisState = researchAnalysisState,
                            deepDiveState = deepDiveState,
                            onAnalyzeTopic = { topic ->
                                viewModel.analyzeCustomResearchTopic(topic)
                            },
                            onClearAnalysis = { viewModel.clearResearchAnalysis() },
                            onToggleBookmark = { id ->
                                viewModel.toggleResearchBookmark(id)
                            },
                            onOpenDeepDive = { milestone ->
                                viewModel.openResearchDeepDive(milestone)
                            },
                            onCloseDeepDive = { viewModel.closeDeepDive() }
                        )
                    }

                    composable(ROUTE_GLOSSARY) {
                        GlossaryScreen(
                            onAskTutorAboutTerm = { term ->
                                val prompt = "اشرح لي مصطلح ${term.arabicName} (${term.englishTerm}) بمثال عملي بسيط من الحياة اليومية."
                                sendToTutorAndNavigate(prompt)
                            }
                        )
                    }

                    composable(ROUTE_TUTOR) {
                        TutorScreen(
                            messages = chatMessages,
                            draftText = tutorDraft,
                            pendingBitmap = pendingBitmap,
                            isGenerating = isTutorGenerating,
                            onDraftChange = viewModel::updateTutorDraft,
                            onSendClick = { viewModel.sendChatMessage() },
                            onQuickPromptClick = { prompt ->
                                viewModel.sendChatMessage(promptOverride = prompt)
                            },
                            onAttachImageUri = viewModel::attachImageFromUri,
                            onClearImage = viewModel::clearPendingImage,
                            onNewChat = viewModel::startNewChat
                        )
                    }
                }
            }
        }
    }
}
