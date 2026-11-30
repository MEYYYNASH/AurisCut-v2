package com.auriscut.app.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    const val EXPORT = "export/{projectId}"

    fun editor(projectId: String) = "editor/$projectId"
    fun export(projectId: String) = "export/$projectId"
}

private val TopLevelNavRoutes = setOf(
    Routes.HOME,
    Routes.PROJECTS,
    Routes.TEMPLATES,
    Routes.SETTINGS
)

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

    // Smooth ~0.9s hue-shift transition whenever the user switches tabs or destinations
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

    val smoothEasing = remember { androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val slideDuration = if (reducedMotion) 0 else 240
    val fadeDuration = if (reducedMotion) 0 else 190
    val tabFadeDuration = if (reducedMotion) 0 else 150
    val offsetSpec = tween<androidx.compose.ui.unit.IntOffset>(durationMillis = slideDuration, easing = smoothEasing)
    val fadeSpec = tween<Float>(durationMillis = fadeDuration, easing = smoothEasing)
    val tabFadeSpec = tween<Float>(durationMillis = tabFadeDuration, easing = smoothEasing)

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            enterTransition = {
                if (targetState.destination.route in TopLevelNavRoutes && initialState.destination.route in TopLevelNavRoutes) {
                    fadeIn(tabFadeSpec)
                } else {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = offsetSpec,
                        initialOffset = { (it * 0.14f).toInt() }
                    ) + fadeIn(fadeSpec) + androidx.compose.animation.scaleIn(
                        initialScale = 0.98f,
                        animationSpec = fadeSpec
                    )
                }
            },
            exitTransition = {
                if (targetState.destination.route in TopLevelNavRoutes && initialState.destination.route in TopLevelNavRoutes) {
                    fadeOut(tabFadeSpec)
                } else {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = offsetSpec,
                        targetOffset = { (it * 0.08f).toInt() }
                    ) + fadeOut(fadeSpec) + androidx.compose.animation.scaleOut(
                        targetScale = 0.97f,
                        animationSpec = fadeSpec
                    )
                }
            },
            popEnterTransition = {
                slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = offsetSpec,
                    initialOffset = { (it * 0.08f).toInt() }
                ) + fadeIn(fadeSpec) + androidx.compose.animation.scaleIn(
                    initialScale = 0.98f,
                    animationSpec = fadeSpec
                )
            },
            popExitTransition = {
                slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = offsetSpec,
                    targetOffset = { (it * 0.14f).toInt() }
                ) + fadeOut(fadeSpec) + androidx.compose.animation.scaleOut(
                    targetScale = 0.98f,
                    animationSpec = fadeSpec
                )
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
                    onNavigateToProjects = {
                        navController.navigate(Routes.PROJECTS)
                    },
                    onNavigateToTemplates = {
                        navController.navigate(Routes.TEMPLATES)
                    },
                    onNavigateToMediaLibrary = {
                        navController.navigate(Routes.MEDIA_LIBRARY)
                    },
                    onNavigateToAIStudio = {
                        navController.navigate(Routes.AI_STUDIO)
                    },
                    onNavigateToSettings = {
                        navController.navigate(Routes.SETTINGS)
                    },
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
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) { backStackEntry ->
                val projectId = backStackEntry.arguments?.getString("projectId") ?: ""
                ExportScreen(
                    projectId = projectId,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        if (currentRoute in TopLevelNavRoutes) {
            AURISBottomNavBar(
                currentRoute = currentRoute ?: Routes.HOME,
                onNavigate = { route ->
                    if (route != currentRoute) {
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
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
                hasUpdateBadge = hasUpdateBadge,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}
