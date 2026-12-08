package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.CameraScannerScreen
import com.example.ui.screens.CropStudioScreen
import com.example.ui.screens.DocumentStudioScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.PdfExportScreen
import com.example.ui.screens.SmudgeEraserScreen
import com.example.ui.theme.PdfScannerTheme
import com.example.viewmodel.ScannerViewModel
import com.example.viewmodel.StudioRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            PdfScannerTheme {
                PdfScannerStudioApp()
            }
        }
    }
}

@Composable
fun PdfScannerStudioApp(
    viewModel: ScannerViewModel = viewModel()
) {
    val route by viewModel.currentRoute.collectAsStateWithLifecycle()
    val globalState by viewModel.globalState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(globalState.toastMessage) {
        val msg = globalState.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val active = route) {
            is StudioRoute.Library -> LibraryScreen(viewModel = viewModel)
            is StudioRoute.Camera -> CameraScannerScreen(viewModel = viewModel)
            is StudioRoute.CropStudio -> CropStudioScreen(
                viewModel = viewModel,
                documentId = active.documentId,
                pageId = active.pageId,
                isCopyCrop = active.isCopyCrop
            )
            is StudioRoute.DocumentStudio -> DocumentStudioScreen(
                viewModel = viewModel,
                documentId = active.documentId,
                initialPageIndex = active.initialPageIndex
            )
            is StudioRoute.SmudgeEraser -> SmudgeEraserScreen(
                viewModel = viewModel,
                documentId = active.documentId,
                pageId = active.pageId
            )
            is StudioRoute.PdfExport -> PdfExportScreen(
                viewModel = viewModel,
                documentId = active.documentId
            )
        }

        // Studio Processing HUD Overlay
        AnimatedVisibility(
            visible = globalState.isProcessing,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    shadowElevation = 12.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(38.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = globalState.processingLabel.ifBlank { "Processing…" },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Floating Snackbar Feedback
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 84.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(12.dp)
            )
        }
    }
}
