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
import com.offlinepdf.studio.feature.reader.PdfReaderScreen
import com.offlinepdf.studio.feature.scanner.ScannerScreen
import com.offlinepdf.studio.feature.settings.SettingsScreen
import com.offlinepdf.studio.feature.tools.ToolsScreen
import java.nio.charset.StandardCharsets

private const val HOME_ROUTE = "home"
private const val SCAN_ROUTE = "scan"
private const val TOOLS_ROUTE = "tools?tool={tool}&uriB64={uriB64}"
private const val SETTINGS_ROUTE = "settings"
private const val EXTERNAL_READER_ROUTE = "external_reader"
private const val READER_ROUTE = "reader/{uriB64}"
private const val EDITOR_ROUTE = "editor/{uriB64}"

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

@Composable
fun StudioNavHost(
    initialDocumentUri: String? = null,
    onExitExternalViewer: () -> Unit = {}
) {
    val navController = rememberNavController()
    val isExternalLaunch = !initialDocumentUri.isNullOrBlank()
    val startDestination = if (isExternalLaunch) EXTERNAL_READER_ROUTE else HOME_ROUTE

    fun openReaderInApp(uriString: String) {
        navController.navigate("reader/${encodeUriB64(uriString)}")
    }

    fun openEditor(uriString: String) {
        navController.navigate("editor/${encodeUriB64(uriString)}")
    }

    fun openTools(initialTool: String?, pdfUri: String? = null) {
        val params = mutableListOf<String>()
        if (!initialTool.isNullOrBlank()) params.add("tool=$initialTool")
        if (!pdfUri.isNullOrBlank()) params.add("uriB64=${encodeUriB64(pdfUri)}")
        val route = if (params.isEmpty()) "tools" else "tools?${params.joinToString("&")}"
        navController.navigate(route)
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(animationSpec = tween(180)) },
        exitTransition = { fadeOut(animationSpec = tween(150)) }
    ) {
        composable(EXTERNAL_READER_ROUTE) {
            BackHandler { onExitExternalViewer() }
            PdfReaderScreen(
                uriString = initialDocumentUri.orEmpty(),
                onBack = onExitExternalViewer,
                onOpenEditor = ::openEditor,
                onOpenTool = { tool, uri -> openTools(tool, uri) }
            )
        }
        composable(HOME_ROUTE) {
            HomeScreen(
                onOpenDocument = ::openReaderInApp,
                onOpenEditor = ::openEditor,
                onNavigateToScanner = { navController.navigate(SCAN_ROUTE) },
                onNavigateToTools = ::openTools,
                onNavigateToSettings = { navController.navigate(SETTINGS_ROUTE) }
            )
        }
        composable(SCAN_ROUTE) {
            ScannerScreen(
                onOpenExportedPdf = ::openReaderInApp,
                onNavigateHome = { navController.popBackStack(HOME_ROUTE, inclusive = false) }
            )
        }
        composable(
            route = TOOLS_ROUTE,
            arguments = listOf(
                navArgument("tool") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("uriB64") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { entry ->
            val toolArg = entry.arguments?.getString("tool")
            val uriB64 = entry.arguments?.getString("uriB64")
            val decodedUri = uriB64?.let { runCatching { decodeUriB64(it) }.getOrNull() }
            ToolsScreen(
                onOpenDocument = ::openReaderInApp,
                onOpenEditor = ::openEditor,
                initialToolName = toolArg,
                initialPdfUri = decodedUri,
                onBack = { navController.popBackStack() }
            )
        }
        composable(SETTINGS_ROUTE) {
            SettingsScreen()
        }
        composable(
            route = READER_ROUTE,
            arguments = listOf(navArgument("uriB64") { type = NavType.StringType }),
            enterTransition = { fadeIn(tween(180)) },
            exitTransition = { fadeOut(tween(150)) }
        ) { entry ->
            val encoded = entry.arguments?.getString("uriB64").orEmpty()
            val decodedUri = runCatching { decodeUriB64(encoded) }.getOrDefault("")
            PdfReaderScreen(
                uriString = decodedUri,
                onBack = { navController.popBackStack() },
                onOpenEditor = ::openEditor,
                onOpenTool = { tool, uri -> openTools(tool, uri) }
            )
        }
        composable(
            route = EDITOR_ROUTE,
            arguments = listOf(navArgument("uriB64") { type = NavType.StringType }),
            enterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(220))
            },
            exitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(180))
            }
        ) { entry ->
            val encoded = entry.arguments?.getString("uriB64").orEmpty()
            val decodedUri = runCatching { decodeUriB64(encoded) }.getOrDefault("")
            PdfEditorScreen(
                uriString = decodedUri,
                onBackToViewer = { navController.popBackStack() },
                onOpenTool = { tool, uri -> openTools(tool, uri) }
            )
        }
    }
}
