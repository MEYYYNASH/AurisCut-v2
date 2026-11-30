package com.auriscut.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.auriscut.app.ui.screens.ai.AIStudioScreen
import com.auriscut.app.ui.screens.editor.EditorScreen
import com.auriscut.app.ui.screens.export.ExportScreen
import com.auriscut.app.ui.screens.home.HomeScreen
import com.auriscut.app.ui.screens.media.MediaLibraryScreen
import com.auriscut.app.ui.screens.projects.ProjectsScreen
import com.auriscut.app.ui.screens.settings.SettingsScreen
import com.auriscut.app.ui.screens.templates.TemplatesScreen

object Routes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val EDITOR = "editor/{projectId}"
    const val TEMPLATES = "templates"
    const val MEDIA_LIBRARY = "media_library"
    const val AI_STUDIO = "ai_studio"
    const val SETTINGS = "settings"
    const val EXPORT = "export/{projectId}"

    fun editor(projectId: String) = "editor/$projectId"
    fun export(projectId: String) = "export/$projectId"
}

@Composable
fun AURISNavGraph() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.HOME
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
}
