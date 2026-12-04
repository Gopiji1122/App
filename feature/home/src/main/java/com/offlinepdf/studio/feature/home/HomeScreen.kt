package com.offlinepdf.studio.feature.home

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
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
import androidx.compose.material3.AlertDialog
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
import com.offlinepdf.studio.core.pdf.BlankPageStyle
import kotlinx.coroutines.launch

private val AuraRed = Color(0xFFD92B2B)
private val ActiveTabTint = Color(0xFF3A3549)

private enum class LibraryFilterTab { RECENT, STARRED }

@Composable
fun HomeScreen(
    onOpenDocument: (String) -> Unit,
    onOpenEditor: (String) -> Unit = {},
    onNavigateToScanner: () -> Unit,
    onNavigateToTools: (String?) -> Unit,
    onNavigateToSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(LibraryFilterTab.RECENT) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var headerToolsMenuExpanded by remember { mutableStateOf(false) }
    var fabMenuExpanded by remember { mutableStateOf(false) }

    // Blank Page dialog state
    var showBlankPdfDialog by remember { mutableStateOf(false) }
    var blankStyle by remember { mutableStateOf(BlankPageStyle.BLANK) }
    var blankPages by remember { mutableIntStateOf(1) }

    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.onDocumentPicked(uri, onOpenDocument)
    }

    val createBlankPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            viewModel.createBlankPdfToUri(uri, blankPages, blankStyle, onOpenDocument)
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

    val themeLabel = when (state.themeMode) {
        "LIGHT" -> "Theme: Light"
        "DARK" -> "Theme: Dark Slate"
        "SYSTEM" -> "Theme: System"
        else -> "Theme: AMOLED Black"
    }

    val fabRotation by animateFloatAsState(
        targetValue = if (fabMenuExpanded) 45f else 0f,
        label = "fabRotate"
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.width(300.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AuraRed,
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
                                text = "Acrobat-Style Offline Suite",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    DrawerActionRow(
                        icon = Icons.Outlined.FolderOpen,
                        iconTint = Color(0xFF3B82F6),
                        boxBg = Color(0xFF132238),
                        label = "Storage",
                        onClick = {
                            scope.launch { drawerState.close() }
                            openPdfLauncher.launch(arrayOf("application/pdf"))
                        }
                    )
                    DrawerActionRow(
                        icon = Icons.Outlined.DocumentScanner,
                        iconTint = Color(0xFFEF4444),
                        boxBg = Color(0xFF2D1215),
                        label = "Scan",
                        onClick = {
                            scope.launch { drawerState.close() }
                            onNavigateToScanner()
                        }
                    )
                    DrawerActionRow(
                        icon = Icons.Outlined.NoteAdd,
                        iconTint = Color(0xFFEC4899),
                        boxBg = Color(0xFF2F1224),
                        label = "Blank page",
                        onClick = {
                            scope.launch { drawerState.close() }
                            showBlankPdfDialog = true
                        }
                    )
                    DrawerActionRow(
                        icon = Icons.Outlined.Collections,
                        iconTint = Color(0xFF22C55E),
                        boxBg = Color(0xFF102819),
                        label = "IMG to pdf",
                        onClick = {
                            scope.launch { drawerState.close() }
                            onNavigateToTools("IMAGES_TO_PDF")
                        }
                    )
                    DrawerActionRow(
                        icon = Icons.Outlined.Layers,
                        iconTint = Color(0xFF14B8A6),
                        boxBg = Color(0xFF0E2926),
                        label = "Merge PDFs",
                        onClick = {
                            scope.launch { drawerState.close() }
                            onNavigateToTools("MERGE")
                        }
                    )
                    DrawerActionRow(
                        icon = Icons.Outlined.Build,
                        iconTint = Color(0xFFF59E0B),
                        boxBg = Color(0xFF2C200B),
                        label = "All PDF Tools",
                        onClick = {
                            scope.launch { drawerState.close() }
                            onNavigateToTools(null)
                        }
                    )

                    Spacer(Modifier.weight(1f))

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.cycleThemeMode() }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF231942),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.DarkMode,
                                        contentDescription = null,
                                        tint = Color(0xFFA78BFA),
                                        modifier = Modifier.size(20.dp)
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
                        IconButton(onClick = {
                            scope.launch { drawerState.close() }
                            onNavigateToSettings()
                        }) {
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
                    // Header: [☰] | [Aura PDF Editz OR Inline Expanded Search] | [🔍] [⋮ Non-Duplicate Tools]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 6.dp),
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
                            // Professional inline search bar expanding ONLY inside the header
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .padding(horizontal = 4.dp)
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
                                                "Search PDFs...",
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
                                            cursorBrush = SolidColor(AuraRed),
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
                                    contentDescription = "Search PDFs",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }

                        // Three-dot Header Menu: ALL tools NOT already on the floating '+' icon (zero duplicates!)
                        Box {
                            IconButton(onClick = { headerToolsMenuExpanded = true }) {
                                Icon(
                                    Icons.Outlined.MoreVert,
                                    contentDescription = "PDF Tools Menu",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            DropdownMenu(
                                expanded = headerToolsMenuExpanded,
                                onDismissRequest = { headerToolsMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Merge PDFs") },
                                    leadingIcon = { Icon(Icons.Outlined.Layers, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("MERGE") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Split & Extract") },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCut, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("SPLIT") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Page Organizer") },
                                    leadingIcon = { Icon(Icons.Outlined.GridView, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("ORGANIZE") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Compress PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.Compress, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("COMPRESS") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Protect PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("PROTECT") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Unlock PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.LockOpen, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("UNLOCK") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Watermark") },
                                    leadingIcon = { Icon(Icons.Outlined.BrandingWatermark, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("WATERMARK") }
                                )
                                DropdownMenuItem(
                                    text = { Text("PDF to Images") },
                                    leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("PDF_TO_IMAGES") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Offline OCR (EN + HI)") },
                                    leadingIcon = { Icon(Icons.Outlined.TextFields, contentDescription = null) },
                                    onClick = { headerToolsMenuExpanded = false; onNavigateToTools("OCR_PDF") }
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
                                    text = if (activeTab == LibraryFilterTab.STARRED) "No starred PDFs yet" else "No recent PDFs yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Tap + to Scan, open Storage, create a Blank page, or convert IMG to pdf.",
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
                                    onEdit = { onOpenEditor(doc.uriString) },
                                    onToggleStar = { viewModel.toggleFavorite(doc) },
                                    onRemove = { viewModel.removeFromLibrary(doc) }
                                )
                            }
                        }
                    }
                }
            }

            // Scrim when floating '+' speed-dial menu is open
            AnimatedVisibility(
                visible = fabMenuExpanded,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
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

            // Floating '+' Speed-Dial Menu (EXACTLY: Scan, Storage, Blank page, IMG to pdf)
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
                        FloatingMenuPill(
                            label = "Scan",
                            icon = Icons.Outlined.DocumentScanner,
                            tint = Color(0xFFEF4444),
                            boxBg = Color(0xFF2D1215),
                            onClick = {
                                fabMenuExpanded = false
                                onNavigateToScanner()
                            }
                        )
                        FloatingMenuPill(
                            label = "Storage",
                            icon = Icons.Outlined.FolderOpen,
                            tint = Color(0xFF3B82F6),
                            boxBg = Color(0xFF132238),
                            onClick = {
                                fabMenuExpanded = false
                                openPdfLauncher.launch(arrayOf("application/pdf"))
                            }
                        )
                        FloatingMenuPill(
                            label = "Blank page",
                            icon = Icons.Outlined.NoteAdd,
                            tint = Color(0xFFEC4899),
                            boxBg = Color(0xFF2F1224),
                            onClick = {
                                fabMenuExpanded = false
                                showBlankPdfDialog = true
                            }
                        )
                        FloatingMenuPill(
                            label = "IMG to pdf",
                            icon = Icons.Outlined.Collections,
                            tint = Color(0xFF22C55E),
                            boxBg = Color(0xFF102819),
                            onClick = {
                                fabMenuExpanded = false
                                onNavigateToTools("IMAGES_TO_PDF")
                            }
                        )
                    }
                }

                FloatingActionButton(
                    onClick = { fabMenuExpanded = !fabMenuExpanded },
                    shape = CircleShape,
                    containerColor = AuraRed,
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

    // Create Blank Page PDF Dialog
    if (showBlankPdfDialog) {
        AlertDialog(
            onDismissRequest = { showBlankPdfDialog = false },
            title = { Text("Create Blank PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Page Style", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        createBlankPdfLauncher.launch("Blank_Document_${System.currentTimeMillis() % 1000}.pdf")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraRed)
                ) {
                    Text("Create PDF", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBlankPdfDialog = false }) { Text("Cancel") }
            }
        )
    }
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
private fun FilterTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) ActiveTabTint else Color.Transparent,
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
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = boxBg,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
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
    onToggleStar: () -> Unit,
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
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.PictureAsPdf,
                            contentDescription = null,
                            tint = AuraRed,
                            modifier = Modifier.size(24.dp)
                        )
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
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Open in Reader") },
                        leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                        onClick = { menuExpanded = false; onOpen() }
                    )
                    DropdownMenuItem(
                        text = { Text("Annotate & Sign") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = { menuExpanded = false; onEdit() }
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
