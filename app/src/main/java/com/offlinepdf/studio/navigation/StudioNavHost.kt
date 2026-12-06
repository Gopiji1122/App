package com.offlinepdf.studio.navigation

import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.offlinepdf.studio.feature.home.HomeScreen
import com.offlinepdf.studio.feature.reader.PdfEditorScreen
import com.offlinepdf.studio.feature.scanner.ScannerScreen
import com.offlinepdf.studio.feature.settings.SettingsScreen
import java.nio.charset.StandardCharsets

private const val HOME_ROUTE = "home"
private const val SCAN_ROUTE = "scan"
private const val SETTINGS_ROUTE = "settings"
private const val EXTERNAL_WORKSPACE_ROUTE = "external_workspace"
private const val WORKSPACE_ROUTE = "workspace/{uriB64}?edit={edit}&action={action}"

private fun encodeUriB64(uriString: String): String =
    Base64.encodeToString(
        uriString.toByteArray(StandardCharsets.UTF_8),
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    )

private fun decodeUriB64(encoded: String): String =
    String(
        Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
        StandardCharsets.UTF_8
    )

/**
 * Clean 3-section architecture:
 *  1. Home Screen
 *  2. Document Scanner
 *  3. Unified PDF Workspace (opens fast in Read Mode, switches to Edit Mode in-place with 0ms reload)
 */
@Composable
fun StudioNavHost(
    initialDocumentUri: String? = null,
    onExitExternalViewer: () -> Unit = {}
) {
    val navController = rememberNavController()
    val isExternalLaunch = !initialDocumentUri.isNullOrBlank()
    val startDestination = if (isExternalLaunch) EXTERNAL_WORKSPACE_ROUTE else HOME_ROUTE

    fun openWorkspaceReadMode(uriString: String) {
        navController.navigate("workspace/${encodeUriB64(uriString)}?edit=false")
    }

    fun openWorkspaceEditMode(uriString: String, action: String? = null) {
        val base = "workspace/${encodeUriB64(uriString)}?edit=true"
        val route = if (action.isNullOrBlank()) base else "$base&action=$action"
        navController.navigate(route)
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(animationSpec = tween(160)) },
        exitTransition = { fadeOut(animationSpec = tween(140)) }
    ) {
        composable(EXTERNAL_WORKSPACE_ROUTE) {
            BackHandler { onExitExternalViewer() }
            PdfEditorScreen(
                uriString = initialDocumentUri.orEmpty(),
                initialAction = null,
                startInReadMode = true,
                onBackToViewer = onExitExternalViewer
            )
        }
        composable(HOME_ROUTE) {
            HomeScreen(
                onOpenDocument = ::openWorkspaceReadMode,
                onOpenEditor = ::openWorkspaceEditMode,
                onNavigateToScanner = { navController.navigate(SCAN_ROUTE) },
                onNavigateToSettings = { navController.navigate(SETTINGS_ROUTE) }
            )
        }
        composable(SCAN_ROUTE) {
            ScannerScreen(
                onOpenExportedPdf = ::openWorkspaceReadMode,
                onNavigateHome = { navController.popBackStack(HOME_ROUTE, inclusive = false) }
            )
        }
        composable(SETTINGS_ROUTE) {
            SettingsScreen()
        }
        composable(
            route = WORKSPACE_ROUTE,
            arguments = listOf(
                navArgument("uriB64") { type = NavType.StringType },
                navArgument("edit") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("action") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            ),
            enterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(200))
            },
            exitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(160))
            }
        ) { entry ->
            val encoded = entry.arguments?.getString("uriB64").orEmpty()
            val startEdit = entry.arguments?.getBoolean("edit") ?: false
            val actionArg = entry.arguments?.getString("action")
            val decodedUri = runCatching { decodeUriB64(encoded) }.getOrDefault("")
            PdfEditorScreen(
                uriString = decodedUri,
                initialAction = actionArg,
                startInReadMode = !startEdit,
                onBackToViewer = { navController.popBackStack() }
            )
        }
    }
}
