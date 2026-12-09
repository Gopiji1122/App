package com.offlinepdf.studio.navigation

import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.offlinepdf.studio.feature.home.HomeScreen
import com.offlinepdf.studio.feature.reader.PdfReaderScreen
import com.offlinepdf.studio.feature.scanner.ScannerScreen
import com.offlinepdf.studio.feature.settings.SettingsScreen
import java.nio.charset.StandardCharsets

private const val HOME_ROUTE = "home"
private const val SCAN_ROUTE = "scan"
private const val SETTINGS_ROUTE = "settings"
private const val EXTERNAL_READER_ROUTE = "external_reader"
private const val READER_ROUTE = "reader/{uriB64}"
private const val EDITOR_ROUTE = "editor/{uriB64}?action={action}"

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
    val initialLaunchUri = remember { initialDocumentUri }
    var lastHandledExternalUri by remember { mutableStateOf(initialLaunchUri) }
    val isExternalLaunch = !initialLaunchUri.isNullOrBlank()
    val startDestination = if (isExternalLaunch) EXTERNAL_READER_ROUTE else HOME_ROUTE

    fun openReaderInApp(uriString: String) {
        navController.navigate("reader/${encodeUriB64(uriString)}")
    }

    fun openExportedScanInReader(uriString: String) {
        navController.navigate("reader/${encodeUriB64(uriString)}") {
            popUpTo(HOME_ROUTE) { inclusive = false }
        }
    }

    // Handle subsequent incoming ACTION_VIEW intents without destroying active NavHost/Editor state
    LaunchedEffect(initialDocumentUri) {
        val incoming = initialDocumentUri
        if (!incoming.isNullOrBlank() && incoming != lastHandledExternalUri) {
            lastHandledExternalUri = incoming
            navController.navigate("reader/${encodeUriB64(incoming)}") {
                launchSingleTop = true
            }
        }
    }

    fun openEditor(uriString: String, action: String? = null) {
        val base = "editor/${encodeUriB64(uriString)}"
        val route = if (action.isNullOrBlank()) base else "$base?action=$action"
        navController.navigate(route)
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(animationSpec = tween(160)) },
        exitTransition = { fadeOut(animationSpec = tween(140)) }
    ) {
        composable(EXTERNAL_READER_ROUTE) {
            BackHandler { onExitExternalViewer() }
            PdfReaderScreen(
                uriString = initialLaunchUri.orEmpty(),
                onBack = onExitExternalViewer
            )
        }
        composable(HOME_ROUTE) {
            HomeScreen(
                onOpenDocument = ::openReaderInApp,
                onOpenEditor = ::openEditor,
                onNavigateToScanner = { navController.navigate(SCAN_ROUTE) },
                onNavigateToSettings = { navController.navigate(SETTINGS_ROUTE) }
            )
        }
        composable(SCAN_ROUTE) {
            ScannerScreen(
                onOpenExportedPdf = ::openExportedScanInReader,
                onNavigateHome = { navController.popBackStack(HOME_ROUTE, inclusive = false) }
            )
        }
        composable(SETTINGS_ROUTE) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = READER_ROUTE,
            arguments = listOf(navArgument("uriB64") { type = NavType.StringType }),
            enterTransition = { fadeIn(tween(160)) },
            exitTransition = { fadeOut(tween(140)) }
        ) { entry ->
            val encoded = entry.arguments?.getString("uriB64").orEmpty()
            val decodedUri = runCatching { decodeUriB64(encoded) }.getOrDefault("")
            PdfReaderScreen(
                uriString = decodedUri,
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            route = EDITOR_ROUTE,
            arguments = listOf(
                navArgument("uriB64") { type = NavType.StringType },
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
            val actionArg = entry.arguments?.getString("action")
            val decodedUri = runCatching { decodeUriB64(encoded) }.getOrDefault("")
            PdfReaderScreen(
                uriString = decodedUri,
                onBack = { navController.popBackStack() },
                initialEditOpen = true,
                initialAction = actionArg
            )
        }
    }
}
