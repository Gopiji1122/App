package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.ui.StudioViewModel
import com.example.ui.components.OperationProgressDialog
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.OrganizerScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.PdfStudioTheme

private object StudioRoutes {
    const val HOME = "home"
    const val FILES = "files"
    const val SCANNER = "scanner"
    const val TOOLS = "tools"
    const val READER = "reader"
    const val ORGANIZER = "organizer"
}

private data class TopDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val PrimaryDestinations = listOf(
    TopDestination(StudioRoutes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    TopDestination(StudioRoutes.FILES, "Files", Icons.Filled.Folder, Icons.Outlined.Folder),
    TopDestination(StudioRoutes.SCANNER, "Scanner", Icons.Filled.DocumentScanner, Icons.Outlined.DocumentScanner),
    TopDestination(StudioRoutes.TOOLS, "Tools", Icons.Filled.Build, Icons.Outlined.Build)
)

class MainActivity : ComponentActivity() {

    private var pendingIncomingUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            pendingIncomingUri = intent.data
        }

        setContent {
            val viewModel: StudioViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            PdfStudioTheme(themeMode = settings.themeMode) {
                PdfStudioApp(
                    viewModel = viewModel,
                    initialExternalUri = pendingIncomingUri,
                    onConsumedExternalUri = { pendingIncomingUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            pendingIncomingUri = intent.data
        }
    }
}

@Composable
private fun PdfStudioApp(
    viewModel: StudioViewModel,
    initialExternalUri: Uri?,
    onConsumedExternalUri: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: StudioRoutes.HOME

    val progress by viewModel.operationProgress.collectAsStateWithLifecycle()
    val uiMessage by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg.text)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(initialExternalUri) {
        if (initialExternalUri != null) {
            viewModel.importPdfFromUri(initialExternalUri) {
                navController.navigate(StudioRoutes.READER)
            }
            onConsumedExternalUri()
        }
    }

    val showChrome = currentRoute in PrimaryDestinations.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showChrome && !useNavRail) {
                    NavigationBar {
                        PrimaryDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(dest.route) {
                                            popUpTo(StudioRoutes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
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
                    .padding(if (showChrome) innerPadding else androidx.compose.foundation.layout.PaddingValues(0.dp))
            ) {
                if (showChrome && useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        PrimaryDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(dest.route) {
                                            popUpTo(StudioRoutes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = StudioRoutes.HOME
                    ) {
                        composable(StudioRoutes.HOME) {
                            HomeScreen(
                                viewModel = viewModel,
                                onOpenReader = { navController.navigate(StudioRoutes.READER) },
                                onOpenScanner = {
                                    navController.navigate(StudioRoutes.SCANNER) {
                                        popUpTo(StudioRoutes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onOpenOrganizer = {
                                    navController.navigate(StudioRoutes.ORGANIZER)
                                }
                            )
                        }
                        composable(StudioRoutes.FILES) {
                            FilesScreen(
                                viewModel = viewModel,
                                onOpenReader = { navController.navigate(StudioRoutes.READER) }
                            )
                        }
                        composable(StudioRoutes.SCANNER) {
                            ScannerScreen(
                                viewModel = viewModel,
                                onSavedPdfOpenReader = { navController.navigate(StudioRoutes.READER) }
                            )
                        }
                        composable(StudioRoutes.TOOLS) {
                            ToolsScreen(
                                viewModel = viewModel,
                                onOpenReader = { navController.navigate(StudioRoutes.READER) }
                            )
                        }
                        composable(StudioRoutes.READER) {
                            ReaderScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenOrganizer = { navController.navigate(StudioRoutes.ORGANIZER) }
                            )
                        }
                        composable(StudioRoutes.ORGANIZER) {
                            OrganizerScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }

    progress?.let { op ->
        OperationProgressDialog(
            progress = op,
            onCancel = { viewModel.cancelActiveOperation() }
        )
    }
}
