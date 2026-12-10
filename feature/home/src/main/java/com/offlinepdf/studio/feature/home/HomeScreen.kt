package com.offlinepdf.studio.feature.home

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinepdf.studio.core.database.DocumentEntity
import com.offlinepdf.studio.core.pdf.BlankPageSize
import com.offlinepdf.studio.core.pdf.BlankPageStyle
import kotlinx.coroutines.launch

private val PdfBadgeRed = Color(0xFFD92B2B)

private enum class LibraryFilterTab { RECENT, STARRED }

@Composable
fun HomeScreen(
    onOpenDocument: (String) -> Unit,
    onOpenEditor: (String, String?) -> Unit = { _, _ -> },
    onNavigateToScanner: () -> Unit,
    onNavigateToSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val compareState by viewModel.compareState.collectAsStateWithLifecycle()
    var renamingDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(LibraryFilterTab.RECENT) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var fabMenuExpanded by remember { mutableStateOf(false) }

    // Blank PDF Setup Dialog state
    var showBlankPdfDialog by remember { mutableStateOf(false) }
    var blankStyle by remember { mutableStateOf(BlankPageStyle.BLANK) }
    var blankSize by remember { mutableStateOf(BlankPageSize.A4) }
    var blankLandscape by remember { mutableStateOf(false) }
    var blankPages by remember { mutableIntStateOf(1) }

    var pendingWorkspaceAction by remember { mutableStateOf<String?>(null) }

    val comparePdfALauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.loadComparePdf(isLeft = true, uri = uri)
    }
    val comparePdfBLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.loadComparePdf(isLeft = false, uri = uri)
    }
    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.onDocumentPicked(uri, onOpenDocument)
    }

    val openPdfForActionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val action = pendingWorkspaceAction
        pendingWorkspaceAction = null
        if (uri != null) {
            viewModel.onDocumentPicked(uri) { importedUri ->
                onOpenEditor(importedUri, action)
            }
        }
    }

    val pickImagesDirectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.createImagesPdfDraft(uris) { draftUri ->
                onOpenEditor(draftUri, null)
            }
        }
    }

    fun launchWorkspaceWithAction(action: String) {
        pendingWorkspaceAction = action
        openPdfForActionLauncher.launch(arrayOf("application/pdf"))
    }

    val createBlankPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            viewModel.createBlankPdfToUri(uri, blankPages, blankStyle, blankSize, blankLandscape, onOpenDocument)
        }
    }

    BackHandler(enabled = fabMenuExpanded || searchExpanded) {
        when {
            fabMenuExpanded -> fabMenuExpanded = false
            searchExpanded -> {
                searchExpanded = false
                searchQuery = ""
            }
        }
    }

    val baseList = when (activeTab) {
        LibraryFilterTab.RECENT -> state.recentDocuments
        LibraryFilterTab.STARRED -> state.favoriteDocuments
    }
    val displayedDocs = remember(baseList, searchQuery) {
        if (searchQuery.isBlank()) baseList
        else baseList.filter { it.displayName.contains(searchQuery.trim(), ignoreCase = true) }
    }

    val themeLabel = when (state.themeMode.uppercase()) {
        "LIGHT" -> "Theme: Light"
        "DARK" -> "Theme: Dark Slate"
        "SYSTEM" -> "Theme: System"
        else -> "Theme: AMOLED Black"
    }

    val fabRotation by animateFloatAsState(
        targetValue = if (fabMenuExpanded) 45f else 0f,
        label = "fabRotate"
    )

    fun closeDrawerAnd(action: () -> Unit) {
        scope.launch { drawerState.close() }
        action()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.width(308.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    // Drawer Brand Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.PictureAsPdf,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Aura PDF Editz",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "Offline PDF Workspace",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Scrollable Categorized Tool Directory (100% real features only)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        DrawerCategoryLabel("CREATE")
                        DrawerActionRow(Icons.Outlined.DocumentScanner, Color(0xFFEF4444), Color(0xFF2D1215), "Scan Document") {
                            closeDrawerAnd { onNavigateToScanner() }
                        }
                        DrawerActionRow(Icons.Outlined.FolderOpen, Color(0xFF3B82F6), Color(0xFF132238), "From Storage") {
                            closeDrawerAnd { openPdfLauncher.launch(arrayOf("application/pdf")) }
                        }
                        DrawerActionRow(Icons.Outlined.Collections, Color(0xFF22C55E), Color(0xFF102819), "JPG to PDF") {
                            closeDrawerAnd { pickImagesDirectLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        }
                        DrawerActionRow(Icons.Outlined.NoteAdd, Color(0xFFEC4899), Color(0xFF2F1224), "Blank PDF") {
                            closeDrawerAnd { showBlankPdfDialog = true }
                        }

                        DrawerCategoryLabel("ORGANIZE PDF")
                        DrawerActionRow(Icons.Outlined.GridView, Color(0xFF3B82F6), Color(0xFF132238), "Organize Pages") {
                            closeDrawerAnd { launchWorkspaceWithAction("ORGANIZE") }
                        }
                        DrawerActionRow(Icons.Outlined.Layers, Color(0xFF14B8A6), Color(0xFF0E2926), "Merge PDFs") {
                            closeDrawerAnd { launchWorkspaceWithAction("MERGE") }
                        }
                        DrawerActionRow(Icons.Outlined.ContentCut, Color(0xFF60A5FA), Color(0xFF12233B), "Split & Extract Pages") {
                            closeDrawerAnd { launchWorkspaceWithAction("SPLIT") }
                        }
                        DrawerActionRow(Icons.Outlined.FormatListNumbered, Color(0xFF818CF8), Color(0xFF1B1F3A), "Page Numbers & Header/Footer") {
                            closeDrawerAnd { launchWorkspaceWithAction("PAGE_NUMBERS") }
                        }

                        DrawerCategoryLabel("CONVERT & OPTIMIZE")
                        DrawerActionRow(Icons.Outlined.Image, Color(0xFFF59E0B), Color(0xFF2C200B), "PDF to Images") {
                            closeDrawerAnd { launchWorkspaceWithAction("PDF_TO_IMAGES") }
                        }
                        DrawerActionRow(Icons.Outlined.Description, Color(0xFFFB923C), Color(0xFF2E1B0E), "PDF to Text (.TXT)") {
                            closeDrawerAnd { launchWorkspaceWithAction("PDF_TO_TEXT") }
                        }
                        DrawerActionRow(Icons.Outlined.Compress, Color(0xFF10B981), Color(0xFF0D281E), "Compress / Optimize PDF") {
                            closeDrawerAnd { launchWorkspaceWithAction("COMPRESS") }
                        }

                        DrawerCategoryLabel("SECURITY & SIGNATURES")
                        DrawerActionRow(Icons.Outlined.VerifiedUser, Color(0xFF22C55E), Color(0xFF102819), "Verify Digital Signature") {
                            closeDrawerAnd { launchWorkspaceWithAction("VERIFY_SIGNATURE") }
                        }
                        DrawerActionRow(Icons.Outlined.Lock, Color(0xFFEF4444), Color(0xFF2D1215), "Protect PDF (AES-256)") {
                            closeDrawerAnd { launchWorkspaceWithAction("PROTECT") }
                        }
                        DrawerActionRow(Icons.Outlined.LockOpen, Color(0xFFF87171), Color(0xFF2D1618), "Unlock PDF") {
                            closeDrawerAnd { launchWorkspaceWithAction("UNLOCK") }
                        }
                        DrawerActionRow(Icons.Outlined.BrandingWatermark, Color(0xFFEC4899), Color(0xFF2F1224), "Add Watermark") {
                            closeDrawerAnd { launchWorkspaceWithAction("WATERMARK") }
                        }
                        DrawerActionRow(Icons.Outlined.LayersClear, Color(0xFFF43F5E), Color(0xFF2E1019), "Remove Watermark") {
                            closeDrawerAnd { launchWorkspaceWithAction("REMOVE_WATERMARK") }
                        }
                        DrawerActionRow(Icons.Outlined.LinkOff, Color(0xFF06B6D4), Color(0xFF0B2730), "Remove Links") {
                            closeDrawerAnd { launchWorkspaceWithAction("REMOVE_LINKS") }
                        }
                        DrawerActionRow(Icons.Outlined.Info, Color(0xFF94A3B8), Color(0xFF1E242E), "Edit / Remove Metadata") {
                            closeDrawerAnd { launchWorkspaceWithAction("METADATA") }
                        }

                        DrawerCategoryLabel("OCR & COMPARE")
                        DrawerActionRow(Icons.Outlined.TextFields, Color(0xFFA855F7), Color(0xFF251438), "Offline OCR & Extract Text") {
                            closeDrawerAnd { launchWorkspaceWithAction("OCR_PDF") }
                        }
                        DrawerActionRow(Icons.Outlined.CompareArrows, Color(0xFF38BDF8), Color(0xFF0E2538), "Compare Two PDFs") {
                            closeDrawerAnd { viewModel.openCompareDialog() }
                        }

                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Bottom Theme Switcher + Settings Gear
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.cycleThemeMode() }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.DarkMode,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Text(
                                text = themeLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { closeDrawerAnd { onNavigateToSettings() } }) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .statusBarsPadding()
                ) {
                    // Simple Mandatory Home Header: [☰] | [Aura PDF Editz OR Inline Search] | [🔍] (No right-side 3-dot menu)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            if (searchExpanded) {
                                searchExpanded = false
                                searchQuery = ""
                            } else {
                                scope.launch { drawerState.open() }
                            }
                        }) {
                            Icon(
                                imageVector = if (searchExpanded) Icons.Outlined.Close else Icons.Outlined.Menu,
                                contentDescription = if (searchExpanded) "Close Search" else "Open Menu",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        if (searchExpanded) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .padding(end = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                "Search recent PDFs...",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 14.sp,
                                                maxLines = 1
                                            )
                                        }
                                        BasicTextField(
                                            value = searchQuery,
                                            onValueChange = { searchQuery = it },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = MaterialTheme.colorScheme.onBackground,
                                                fontSize = 14.sp
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "Clear",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Aura PDF Editz",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f).padding(start = 6.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { searchExpanded = true }) {
                                Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = "Search Recent PDFs",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }

                    // Filter Pills: Recent (N) | Starred
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilterTabPill(
                            label = "Recent (${state.recentDocuments.size})",
                            selected = activeTab == LibraryFilterTab.RECENT,
                            onClick = { activeTab = LibraryFilterTab.RECENT }
                        )
                        FilterTabPill(
                            label = if (state.favoriteDocuments.isEmpty()) "Starred" else "Starred (${state.favoriteDocuments.size})",
                            selected = activeTab == LibraryFilterTab.STARRED,
                            onClick = { activeTab = LibraryFilterTab.STARRED }
                        )
                    }

                    // Document List
                    if (displayedDocs.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.PictureAsPdf,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.size(52.dp)
                                )
                                Text(
                                    text = when {
                                        searchQuery.isNotBlank() -> "No recent PDFs found"
                                        activeTab == LibraryFilterTab.STARRED -> "No starred PDFs yet"
                                        else -> "No recent PDFs"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Tap + to scan a document or open a PDF from storage.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(displayedDocs, key = { it.uriString }) { doc ->
                                LaunchedEffect(doc.uriString) {
                                    viewModel.ensureThumbnail(doc)
                                }
                                AuraPdfDocumentCard(
                                    doc = doc,
                                    thumbnail = state.thumbnails[doc.uriString],
                                    onOpen = { onOpenDocument(doc.uriString) },
                                    onEdit = { onOpenEditor(doc.uriString, null) },
                                    onVerifySig = { onOpenEditor(doc.uriString, "VERIFY_SIGNATURE") },
                                    onToggleStar = { viewModel.toggleFavorite(doc) },
                                    onRename = { renamingDoc = doc; renameInput = doc.displayName },
                                    onRemove = { viewModel.removeFromLibrary(doc) }
                                )
                            }
                        }
                    }
                }
            }

            // Scrim when floating '+' speed-dial menu is open
            AnimatedVisibility(visible = fabMenuExpanded, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { fabMenuExpanded = false }
                )
            }

            // Floating '+' Speed-Dial Menu (EXACTLY: Scan document, From storage, JPG to PDF, Blank PDF)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 22.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AnimatedVisibility(
                    visible = fabMenuExpanded,
                    enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                    exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom)
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FloatingMenuPill("Scan document", Icons.Outlined.DocumentScanner, Color(0xFFEF4444), Color(0xFF2D1215)) {
                            fabMenuExpanded = false; onNavigateToScanner()
                        }
                        FloatingMenuPill("From storage", Icons.Outlined.FolderOpen, Color(0xFF3B82F6), Color(0xFF132238)) {
                            fabMenuExpanded = false; openPdfLauncher.launch(arrayOf("application/pdf"))
                        }
                        FloatingMenuPill("JPG to PDF", Icons.Outlined.Collections, Color(0xFF22C55E), Color(0xFF102819)) {
                            fabMenuExpanded = false; pickImagesDirectLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        FloatingMenuPill("Blank PDF", Icons.Outlined.NoteAdd, Color(0xFFEC4899), Color(0xFF2F1224)) {
                            fabMenuExpanded = false; showBlankPdfDialog = true
                        }
                    }
                }

                FloatingActionButton(
                    onClick = { fabMenuExpanded = !fabMenuExpanded },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                ) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = if (fabMenuExpanded) "Close Menu" else "Create or Open",
                        modifier = Modifier.size(26.dp).rotate(fabRotation)
                    )
                }
            }
        }
    }

    // Blank PDF Setup Dialog (A4/A3/Letter/Legal, Portrait/Landscape, Blank/Ruled/Grid, Pages)
    if (compareState.isOpen) {
        ComparePdfsDialog(
            state = compareState,
            onDismiss = { viewModel.closeCompareDialog() },
            onPickPdfA = { comparePdfALauncher.launch(arrayOf("application/pdf")) },
            onPickPdfB = { comparePdfBLauncher.launch(arrayOf("application/pdf")) },
            onToggleSync = { viewModel.setCompareSync(it) },
            onStepPage = { isLeft, delta -> viewModel.stepComparePage(isLeft, delta) }
        )
    }

    if (showBlankPdfDialog) {
        AlertDialog(
            onDismissRequest = { showBlankPdfDialog = false },
            title = { Text("Create Blank PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Page Size", style = MaterialTheme.typography.labelLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        BlankPageSize.entries.forEach { sz ->
                            FilterChip(
                                selected = blankSize == sz,
                                onClick = { blankSize = sz },
                                label = { Text(sz.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    Text("Orientation", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !blankLandscape, onClick = { blankLandscape = false }, label = { Text("Portrait", maxLines = 1, softWrap = false) })
                        FilterChip(selected = blankLandscape, onClick = { blankLandscape = true }, label = { Text("Landscape", maxLines = 1, softWrap = false) })
                    }
                    Text("Background Style", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BlankPageStyle.entries.forEach { st ->
                            FilterChip(
                                selected = blankStyle == st,
                                onClick = { blankStyle = st },
                                label = { Text(st.label.substringBefore(" "), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Pages: $blankPages", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { blankPages = (blankPages - 1).coerceAtLeast(1) }) { Text("-1") }
                            TextButton(onClick = { blankPages = (blankPages + 1).coerceAtMost(50) }) { Text("+1") }
                            TextButton(onClick = { blankPages = (blankPages + 5).coerceAtMost(50) }) { Text("+5") }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBlankPdfDialog = false
                        viewModel.createBlankPdfDraft(blankPages, blankStyle, blankSize, blankLandscape) { draftUri ->
                            onOpenEditor(draftUri, null)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Create & Edit", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlankPdfDialog = false }) { Text("Cancel") }
            }
        )
    }

    renamingDoc?.let { targetDoc ->
        AlertDialog(
            onDismissRequest = { renamingDoc = null },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("Display Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameInLibrary(targetDoc, renameInput)
                        renamingDoc = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingDoc = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DrawerCategoryLabel(title: String) {
    Text(
        text = title,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun FloatingMenuPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    boxBg: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = boxBg,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun FilterTabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun DrawerActionRow(
    icon: ImageVector,
    iconTint: Color,
    boxBg: Color,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = boxBg,
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AuraPdfDocumentCard(
    doc: DocumentEntity,
    thumbnail: Bitmap?,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onVerifySig: () -> Unit,
    onToggleStar: () -> Unit,
    onRename: () -> Unit = {},
    onRemove: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sizeKb = (doc.sizeBytes / 1024L).coerceAtLeast(1L)
    val metaLine = if (doc.pageCount > 0) "PDF • ${doc.pageCount}p • $sizeKb KB" else "PDF • $sizeKb KB"

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.White,
                modifier = Modifier.size(width = 46.dp, height = 60.dp)
            ) {
                if (thumbnail != null && !thumbnail.isRecycled) {
                    val thumbImg = remember(thumbnail) { thumbnail.asImageBitmap() }
                    Image(
                        bitmap = thumbImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, tint = PdfBadgeRed, modifier = Modifier.size(24.dp))
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            IconButton(onClick = onToggleStar, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (doc.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Star",
                    tint = if (doc.isFavorite) Color(0xFFFACC15) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Outlined.MoreVert,
                        contentDescription = "More Options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Open in Reader") },
                        leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                        onClick = { menuExpanded = false; onOpen() }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit & Annotate") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = { menuExpanded = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("Verify Digital Signature") },
                        leadingIcon = { Icon(Icons.Outlined.VerifiedUser, contentDescription = null) },
                        onClick = { menuExpanded = false; onVerifySig() }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Remove from Recent") },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
                        onClick = { menuExpanded = false; onRemove() }
                    )
                }
            }
        }
    }
}


private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ComparePdfsDialog(
    state: ComparePdfState,
    onDismiss: () -> Unit,
    onPickPdfA: () -> Unit,
    onPickPdfB: () -> Unit,
    onToggleSync: (Boolean) -> Unit,
    onStepPage: (isLeft: Boolean?, delta: Int) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    // 0 = Horizontal (True 90° Landscape 50/50 Full Display), 1 = Vertical (Top/Bottom), 2 = Text Diff
    var layoutMode by remember { mutableIntStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }

    // Rotate device to full Landscape when Horizontal mode is active; restore when leaving or switching mode
    DisposableEffect(layoutMode, activity) {
        activity?.requestedOrientation = if (layoutMode == 0) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF070B12))
        ) {
            // 1. FULL-DISPLAY PDF CONTENT (uses 100% of screen; controls float over top/bottom!)
            when (layoutMode) {
                0 -> {
                    // Horizontal (Landscape): Left 50% = PDF A, Right 50% = PDF B
                    Row(modifier = Modifier.fillMaxSize()) {
                        ComparePdfPane(
                            label = "PDF A",
                            fileName = state.pdfAName,
                            bitmap = state.pdfABitmap,
                            onPick = onPickPdfA,
                            onTapCanvas = { controlsVisible = !controlsVisible },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(Color(0xFF334155))
                        )
                        ComparePdfPane(
                            label = "PDF B",
                            fileName = state.pdfBName,
                            bitmap = state.pdfBBitmap,
                            onPick = onPickPdfB,
                            onTapCanvas = { controlsVisible = !controlsVisible },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
                1 -> {
                    // Vertical (Portrait): Top 50% = PDF A, Bottom 50% = PDF B
                    Column(modifier = Modifier.fillMaxSize()) {
                        ComparePdfPane(
                            label = "PDF A",
                            fileName = state.pdfAName,
                            bitmap = state.pdfABitmap,
                            onPick = onPickPdfA,
                            onTapCanvas = { controlsVisible = !controlsVisible },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color(0xFF334155))
                        )
                        ComparePdfPane(
                            label = "PDF B",
                            fileName = state.pdfBName,
                            bitmap = state.pdfBBitmap,
                            onPick = onPickPdfB,
                            onTapCanvas = { controlsVisible = !controlsVisible },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
                else -> {
                    // Full-screen Text Diff
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(top = 64.dp, bottom = 68.dp, start = 12.dp, end = 12.dp)
                    ) {
                        Surface(
                            color = Color(0xFF111827),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (state.pdfAPath == null || state.pdfBPath == null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        "Pick both PDF A and PDF B to inspect line-by-line text differences.",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else if (state.diffLines.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        "No selectable text differences found between Page ${state.pdfAPageIndex + 1} (A) and Page ${state.pdfBPageIndex + 1} (B).",
                                        color = Color(0xFF86EFAC),
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize().padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(
                                        state.diffLines.size,
                                        key = { idx -> "$idx:${state.diffLines[idx].first}:${state.diffLines[idx].second.hashCode()}" }
                                    ) { idx ->
                                        val (sign, line) = state.diffLines[idx]
                                        val bg = if (sign == "+") Color(0xFF14532D) else Color(0xFF7F1D1D)
                                        val fg = if (sign == "+") Color(0xFFBBF7D0) else Color(0xFFFECACA)
                                        Surface(color = bg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = "$sign $line",
                                                color = fg,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. FLOATING TOP CONTROLS BAR (Translucent pill bar over top edge — zero wasted screen space!)
            AnimatedVisibility(
                visible = controlsVisible || layoutMode == 2,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, Color(0x4494A3B8)),
                    shadowElevation = 6.dp
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                            FilterChip(
                                selected = layoutMode == 0,
                                onClick = { layoutMode = 0 },
                                label = { Text("Horizontal", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = layoutMode == 1,
                                onClick = { layoutMode = 1 },
                                label = { Text("Vertical", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = layoutMode == 2,
                                onClick = { layoutMode = 2 },
                                label = { Text("Diff (${state.diffLines.size})", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = state.syncPages,
                                onClick = { onToggleSync(!state.syncPages) },
                                label = { Text(if (state.syncPages) "Sync ON" else "Sync OFF", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = state.pdfAPath != null,
                                onClick = onPickPdfA,
                                label = {
                                    Text(
                                        text = if (state.pdfAName.isBlank()) "Pick A" else "A: ${state.pdfAName.take(10)}",
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            )
                            FilterChip(
                                selected = state.pdfBPath != null,
                                onClick = onPickPdfB,
                                label = {
                                    Text(
                                        text = if (state.pdfBName.isBlank()) "Pick B" else "B: ${state.pdfBName.take(10)}",
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                        if (state.isBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                        }
                        state.error?.let { err ->
                            Text(
                                text = err,
                                color = Color(0xFFFCA5A5),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // 3. FLOATING BOTTOM PAGE NAVIGATION BAR (Translucent pill over bottom edge)
            AnimatedVisibility(
                visible = (controlsVisible || layoutMode == 2) && (state.pdfAPages > 0 || state.pdfBPages > 0),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0x4494A3B8)),
                    shadowElevation = 6.dp
                ) {
                    if (state.syncPages) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = { onStepPage(null, -1) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Outlined.ChevronLeft, contentDescription = "Prev Both", tint = Color.White)
                            }
                            Text(
                                text = "A ${if (state.pdfAPages > 0) state.pdfAPageIndex + 1 else 0}/${state.pdfAPages}  •  B ${if (state.pdfBPages > 0) state.pdfBPageIndex + 1 else 0}/${state.pdfBPages}",
                                color = Color(0xFF93C5FD),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                onClick = { onStepPage(null, 1) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Outlined.ChevronRight, contentDescription = "Next Both", tint = Color.White)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onStepPage(true, -1) },
                                    enabled = state.pdfAPages > 0 && state.pdfAPageIndex > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Prev A", tint = Color.White)
                                }
                                Text(
                                    text = "A ${if (state.pdfAPages > 0) state.pdfAPageIndex + 1 else 0}/${state.pdfAPages}",
                                    color = Color(0xFF93C5FD),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IconButton(
                                    onClick = { onStepPage(true, 1) },
                                    enabled = state.pdfAPages > 0 && state.pdfAPageIndex < state.pdfAPages - 1,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Next A", tint = Color.White)
                                }
                            }
                            Box(modifier = Modifier.width(1.dp).height(18.dp).background(Color(0xFF334155)))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onStepPage(false, -1) },
                                    enabled = state.pdfBPages > 0 && state.pdfBPageIndex > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Prev B", tint = Color.White)
                                }
                                Text(
                                    text = "B ${if (state.pdfBPages > 0) state.pdfBPageIndex + 1 else 0}/${state.pdfBPages}",
                                    color = Color(0xFF93C5FD),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IconButton(
                                    onClick = { onStepPage(false, 1) },
                                    enabled = state.pdfBPages > 0 && state.pdfBPageIndex < state.pdfBPages - 1,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Next B", tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparePdfPane(
    label: String,
    fileName: String,
    bitmap: Bitmap?,
    onPick: () -> Unit,
    onTapCanvas: () -> Unit,
    modifier: Modifier = Modifier
) {
    var zoomScale by remember(bitmap) { mutableFloatStateOf(1f) }
    var panOffset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier = modifier
            .background(Color(0xFF0A0F1A))
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        if (bitmap != null && !bitmap.isRecycled) {
            val img = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = label,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap) {
                        detectTapGestures(
                            onTap = { onTapCanvas() },
                            onDoubleTap = {
                                if (zoomScale > 1.05f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    zoomScale = 2.5f
                                    panOffset = Offset.Zero
                                }
                            }
                        )
                    }
                    .pointerInput(bitmap, containerW, containerH) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (zoomScale * zoom).coerceIn(1f, 4f)
                            if (nextScale <= 1.01f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                val maxX = (containerW * (nextScale - 1f)) / 2f
                                val maxY = (containerH * (nextScale - 1f)) / 2f
                                zoomScale = nextScale
                                panOffset = Offset(
                                    x = (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                    y = (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                )
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = if (fileName.isBlank()) label else "$label: $fileName",
                    color = Color(0xFF94A3B8),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                OutlinedButton(onClick = onPick) {
                    Text("Select $label", color = Color(0xFF93C5FD))
                }
            }
        }
    }
}
