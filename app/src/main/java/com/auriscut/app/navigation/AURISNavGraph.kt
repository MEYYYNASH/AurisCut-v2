package com.auriscut.app.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.auriscut.app.data.repository.ProjectRepository
import com.auriscut.app.data.repository.SettingsRepository
import com.auriscut.app.engine.AppUpdateManager
import com.auriscut.app.engine.VersionComparison
import com.auriscut.app.ui.components.AURISBottomNavBar
import com.auriscut.app.ui.components.AmbientGlowBackground
import com.auriscut.app.ui.screens.ai.AIStudioScreen
import com.auriscut.app.ui.screens.editor.EditorScreen
import com.auriscut.app.ui.screens.export.ExportScreen
import com.auriscut.app.ui.screens.home.HomeScreen
import com.auriscut.app.ui.screens.media.MediaLibraryScreen
import com.auriscut.app.ui.screens.projects.ProjectsScreen
import com.auriscut.app.ui.screens.settings.SettingsScreen
import com.auriscut.app.ui.screens.templates.TemplatesScreen
import com.auriscut.app.ui.screens.updates.UpdateScreen
import com.auriscut.app.ui.theme.AURIScutTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val EDITOR = "editor/{projectId}"
    const val TEMPLATES = "templates"
    const val MEDIA_LIBRARY = "media_library"
    const val AI_STUDIO = "ai_studio"
    const val SETTINGS = "settings"
    const val UPDATES = "updates"
    const val EXPORT = "export/{projectId}?filePath={filePath}"

    fun editor(projectId: String) = "editor/$projectId"
    fun export(projectId: String) = "export/$projectId"
    fun exportComplete(projectId: String, filePath: String) =
        "export/$projectId?filePath=${android.net.Uri.encode(filePath)}"
}

private val TopLevelNavOrder = listOf(
    Routes.HOME,
    Routes.PROJECTS,
    Routes.TEMPLATES,
    Routes.SETTINGS
)

private val TopLevelNavRoutes = TopLevelNavOrder.toSet()

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@Composable
fun AURISNavGraph() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val accentController = AURIScutTheme.accentController
    val reducedMotion = AURIScutTheme.reducedMotion

    var hasUpdateBadge by remember { mutableStateOf(false) }

    // Draw-phase ambient glow hue shift (~0.85s, zero recompositions!)
    LaunchedEffect(currentRoute, reducedMotion) {
        val targetHue = when (currentRoute) {
            Routes.HOME          -> 0f
            Routes.PROJECTS      -> 20f
            Routes.UPDATES       -> -24f
            Routes.SETTINGS      -> 34f
            Routes.AI_STUDIO     -> -18f
            Routes.TEMPLATES     -> 28f
            Routes.MEDIA_LIBRARY -> -12f
            Routes.EXPORT        -> -30f
            else                 -> 0f
        }
        accentController.shiftTo(targetHue, reducedMotion)
    }

    LaunchedEffect(Unit) {
        runCatching {
            val installed = AppUpdateManager.getInstalledAppInfo(context)
            val releases = AppUpdateManager.fetchReleases()
            val latest = releases.firstOrNull { !it.isPrerelease } ?: releases.firstOrNull()
            if (latest != null) {
                hasUpdateBadge = AppUpdateManager.compareVersions(latest.versionName, installed.versionName) ==
                    VersionComparison.UPDATE_AVAILABLE
            }
        }
    }

    val navigateTopLevel: (String) -> Unit = remember(navController) {
        { route ->
            if (navController.currentDestination?.route != route) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    // Track direction of travel (+1 when moving right across tabs, -1 when moving left)
    var previousTabIndex by remember { mutableIntStateOf(0) }
    val currentTabIndex = remember(currentRoute) {
        TopLevelNavOrder.indexOf(currentRoute).let { if (it >= 0) it else 0 }
    }
    val travelDirection = remember(currentTabIndex) {
        val dir = if (currentTabIndex >= previousTabIndex) 1 else -1
        previousTabIndex = currentTabIndex
        dir
    }

    // Page title slides in from direction of travel with a short blur-fade (~420ms)
    val pageTitleAnim = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(currentTabIndex, reducedMotion) {
        if (reducedMotion) {
            pageTitleAnim.snapTo(1f)
        } else {
            pageTitleAnim.snapTo(0f)
            pageTitleAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = EmphasizedDecelerate)
            )
        }
    }

    val tabSlideSpec = remember(reducedMotion) {
        tween<IntOffset>(durationMillis = if (reducedMotion) 0 else 420, easing = EmphasizedDecelerate)
    }
    val tabFadeInSpec = remember(reducedMotion) {
        tween<Float>(durationMillis = if (reducedMotion) 0 else 420, easing = EmphasizedDecelerate)
    }
    val tabFadeOutSpec = remember(reducedMotion) {
        tween<Float>(durationMillis = if (reducedMotion) 0 else 220, easing = EmphasizedAccelerate)
    }
    val pushSlideSpec = remember(reducedMotion) {
        tween<IntOffset>(durationMillis = if (reducedMotion) 0 else 270, easing = EmphasizedDecelerate)
    }
    val pushFadeInSpec = remember(reducedMotion) {
        tween<Float>(durationMillis = if (reducedMotion) 0 else 230, easing = EmphasizedDecelerate)
    }
    val pushFadeOutSpec = remember(reducedMotion) {
        tween<Float>(durationMillis = if (reducedMotion) 0 else 180, easing = EmphasizedAccelerate)
    }

    val showBottomBar = currentRoute in TopLevelNavRoutes

    Box(modifier = Modifier.fillMaxSize()) {
        // Single unified GPU ambient glow canvas shared across all top-level tabs (zero overdraw!)
        AmbientGlowBackground()

        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.let { baseMod ->
                if (showBottomBar && !reducedMotion && pageTitleAnim.value < 0.99f) {
                    val progress = pageTitleAnim.value.coerceIn(0f, 1f)
                    val blurPx = ((1f - progress) * 14f).coerceAtLeast(0f)
                    baseMod.graphicsLayer {
                        translationX = (1f - progress) * travelDirection * 24f
                        renderEffect = if (blurPx > 0.5f) {
                            androidx.compose.ui.graphics.BlurEffect(blurPx, blurPx)
                        } else {
                            null
                        }
                    }
                } else {
                    baseMod
                }
            },
            enterTransition = {
                val fromIdx = TopLevelNavOrder.indexOf(initialState.destination.route)
                val toIdx = TopLevelNavOrder.indexOf(targetState.destination.route)
                if (fromIdx >= 0 && toIdx >= 0) {
                    val dir = if (toIdx >= fromIdx) {
                        AnimatedContentTransitionScope.SlideDirection.Left
                    } else {
                        AnimatedContentTransitionScope.SlideDirection.Right
                    }
                    slideIntoContainer(
                        towards = dir,
                        animationSpec = tabSlideSpec,
                        initialOffset = { (it * 0.10f).toInt() }
                    ) + fadeIn(tabFadeInSpec)
                } else {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = pushSlideSpec,
                        initialOffset = { (it * 0.14f).toInt() }
                    ) + fadeIn(pushFadeInSpec)
                }
            },
            exitTransition = {
                val fromIdx = TopLevelNavOrder.indexOf(initialState.destination.route)
                val toIdx = TopLevelNavOrder.indexOf(targetState.destination.route)
                if (fromIdx >= 0 && toIdx >= 0) {
                    val dir = if (toIdx >= fromIdx) {
                        AnimatedContentTransitionScope.SlideDirection.Left
                    } else {
                        AnimatedContentTransitionScope.SlideDirection.Right
                    }
                    slideOutOfContainer(
                        towards = dir,
                        animationSpec = tabSlideSpec,
                        targetOffset = { (it * 0.04f).toInt() }
                    ) + fadeOut(tabFadeOutSpec)
                } else {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = pushSlideSpec,
                        targetOffset = { (it * 0.06f).toInt() }
                    ) + fadeOut(pushFadeOutSpec)
                }
            },
            popEnterTransition = {
                val fromIdx = TopLevelNavOrder.indexOf(initialState.destination.route)
                val toIdx = TopLevelNavOrder.indexOf(targetState.destination.route)
                if (fromIdx >= 0 && toIdx >= 0) {
                    val dir = if (toIdx >= fromIdx) {
                        AnimatedContentTransitionScope.SlideDirection.Left
                    } else {
                        AnimatedContentTransitionScope.SlideDirection.Right
                    }
                    slideIntoContainer(
                        towards = dir,
                        animationSpec = tabSlideSpec,
                        initialOffset = { (it * 0.06f).toInt() }
                    ) + fadeIn(tabFadeInSpec)
                } else {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = pushSlideSpec,
                        initialOffset = { (it * 0.08f).toInt() }
                    ) + fadeIn(pushFadeInSpec)
                }
            },
            popExitTransition = {
                val fromIdx = TopLevelNavOrder.indexOf(initialState.destination.route)
                val toIdx = TopLevelNavOrder.indexOf(targetState.destination.route)
                if (fromIdx >= 0 && toIdx >= 0) {
                    val dir = if (toIdx >= fromIdx) {
                        AnimatedContentTransitionScope.SlideDirection.Left
                    } else {
                        AnimatedContentTransitionScope.SlideDirection.Right
                    }
                    slideOutOfContainer(
                        towards = dir,
                        animationSpec = tabSlideSpec,
                        targetOffset = { (it * 0.04f).toInt() }
                    ) + fadeOut(tabFadeOutSpec)
                } else {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = pushSlideSpec,
                        targetOffset = { (it * 0.14f).toInt() }
                    ) + fadeOut(pushFadeOutSpec)
                }
            }
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onNewProject = { projectId ->
                        navController.navigate(Routes.editor(projectId))
                    },
                    onOpenProject = { projectId ->
                        navController.navigate(Routes.editor(projectId))
                    },
                    onNavigateToProjects = { navigateTopLevel(Routes.PROJECTS) },
                    onNavigateToTemplates = { navigateTopLevel(Routes.TEMPLATES) },
                    onNavigateToMediaLibrary = {
                        navController.navigate(Routes.MEDIA_LIBRARY)
                    },
                    onNavigateToAIStudio = {
                        navController.navigate(Routes.AI_STUDIO)
                    },
                    onNavigateToSettings = { navigateTopLevel(Routes.SETTINGS) },
                    onNavigateToUpdates = {
                        navController.navigate(Routes.UPDATES)
                    }
                )
            }

            composable(Routes.PROJECTS) {
                ProjectsScreen(
                    onOpenProject = { projectId ->
                        navController.navigate(Routes.editor(projectId))
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.EDITOR,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) { backStackEntry ->
                val projectId = backStackEntry.arguments?.getString("projectId") ?: ""
                EditorScreen(
                    projectId = projectId,
                    onNavigateToExport = {
                        navController.navigate(Routes.export(projectId))
                    },
                    onExportCompleted = { filePath ->
                        navController.navigate(Routes.exportComplete(projectId, filePath))
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.TEMPLATES) {
                TemplatesScreen(
                    onOpenCreatedProject = { projectId ->
                        navController.navigate(Routes.editor(projectId))
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.MEDIA_LIBRARY) {
                MediaLibraryScreen(
                    onCreateProjectWithMedia = { projectId ->
                        navController.navigate(Routes.editor(projectId))
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.AI_STUDIO) {
                AIStudioScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onNavigateToUpdates = {
                        navController.navigate(Routes.UPDATES)
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.UPDATES) {
                UpdateScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.EXPORT,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType },
                    navArgument("filePath") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                val projectId = backStackEntry.arguments?.getString("projectId") ?: ""
                val filePath = backStackEntry.arguments?.getString("filePath")?.let { android.net.Uri.decode(it) }
                ExportScreen(
                    projectId = projectId,
                    initialExportedFilePath = filePath,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(
                animationSpec = tween(if (reducedMotion) 0 else 240, easing = EmphasizedDecelerate),
                initialOffsetY = { it / 2 }
            ) + fadeIn(tween(if (reducedMotion) 0 else 200)),
            exit = slideOutVertically(
                animationSpec = tween(if (reducedMotion) 0 else 180, easing = EmphasizedAccelerate),
                targetOffsetY = { it / 2 }
            ) + fadeOut(tween(if (reducedMotion) 0 else 150)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            AURISBottomNavBar(
                currentRoute = currentRoute ?: Routes.HOME,
                onNavigate = navigateTopLevel,
                onNewProject = {
                    scope.launch {
                        val settings = SettingsRepository(context).settings.first()
                        val repo = ProjectRepository(context)
                        val project = repo.createProject(
                            name = "Untitled Project",
                            aspectRatio = settings.defaultAspectRatio,
                            resolution = settings.defaultResolution,
                            frameRate = settings.defaultFrameRate
                        )
                        navController.navigate(Routes.editor(project.id))
                    }
                },
                onImportVideo = {
                    navController.navigate(Routes.MEDIA_LIBRARY)
                },
                onRecord = {
                    scope.launch {
                        val settings = SettingsRepository(context).settings.first()
                        val repo = ProjectRepository(context)
                        val project = repo.createProject(
                            name = "Camera Capture",
                            aspectRatio = settings.defaultAspectRatio,
                            resolution = settings.defaultResolution,
                            frameRate = settings.defaultFrameRate
                        )
                        navController.navigate(Routes.editor(project.id))
                    }
                },
                hasUpdateBadge = hasUpdateBadge
            )
        }
    }
}
