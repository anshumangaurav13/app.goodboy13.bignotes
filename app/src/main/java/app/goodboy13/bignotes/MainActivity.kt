package app.goodboy13.bignotes

import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import app.goodboy13.bignotes.core.model.CanvasImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.content.FileProvider
import app.goodboy13.bignotes.core.storage.BackupManager
import app.goodboy13.bignotes.core.storage.AutoSaveCoordinator
import app.goodboy13.bignotes.ui.settings.BackupTimelineDialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.goodboy13.bignotes.core.export.PdfExporter
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.export.PdfRenderMode
import app.goodboy13.bignotes.core.gl.SketchCanvasView
import app.goodboy13.bignotes.core.storage.NoteStorageManager
import app.goodboy13.bignotes.core.model.InkBleedConfig
import app.goodboy13.bignotes.ui.dialogs.ExportPdfDialog
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import app.goodboy13.bignotes.core.model.ActiveTool
import app.goodboy13.bignotes.core.model.PaperColor
import app.goodboy13.bignotes.core.model.PencilTone
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.core.model.HoverCursorOrientation
import app.goodboy13.bignotes.core.model.PressureCurveDefaults
import app.goodboy13.bignotes.core.model.PressureCurveType
import app.goodboy13.bignotes.core.model.VelocityCurveDefaults
import app.goodboy13.bignotes.core.model.Stroke
import app.goodboy13.bignotes.core.model.GridConfig
import app.goodboy13.bignotes.core.model.GridStyle
import app.goodboy13.bignotes.ui.canvas.BigNotesCanvasView
import app.goodboy13.bignotes.ui.model.CanvasSessionState
import app.goodboy13.bignotes.ui.model.FolderItem
import app.goodboy13.bignotes.ui.model.MockData
import app.goodboy13.bignotes.ui.model.NoteItem
import app.goodboy13.bignotes.ui.model.NoteSortOrder
import app.goodboy13.bignotes.ui.model.WorkspaceSessionResolver
import app.goodboy13.bignotes.ui.model.sortedWithOrder
import app.goodboy13.bignotes.ui.settings.SettingsDialog
import app.goodboy13.bignotes.ui.settings.SettingsCategory
import app.goodboy13.bignotes.core.search.HandwritingSearchManager
import app.goodboy13.bignotes.core.search.model.SearchHit
import app.goodboy13.bignotes.core.search.model.ModelDownloadStatus
import app.goodboy13.bignotes.ui.sidebar.DualSidebarContainer
import app.goodboy13.bignotes.ui.sidebar.SidebarLayoutDefaults
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.bignotes.ui.components.AcToastHost
import app.goodboy13.bignotes.ui.components.CommandPaletteItem
import app.goodboy13.bignotes.ui.components.CommandPaletteOverlay
import app.goodboy13.bignotes.ui.components.rememberAcToastController
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.BigNotesTheme
import app.goodboy13.bignotes.ui.theme.CustomIcons
import app.goodboy13.bignotes.ui.theme.InkPalette
import app.goodboy13.bignotes.ui.theme.ThemeConfig
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.toolbar.DockEdge
import app.goodboy13.bignotes.ui.toolbar.DockedStatusBar
import app.goodboy13.bignotes.ui.toolbar.FloatingNoteHeader
import app.goodboy13.bignotes.ui.toolbar.FloatingNoteToolbar
import kotlin.math.roundToInt
import app.goodboy13.bignotes.core.math.model.MathOverlayState
import app.goodboy13.bignotes.core.math.model.MathResult
import app.goodboy13.bignotes.core.math.normalizer.MathNormalizer
import app.goodboy13.bignotes.core.math.evaluator.MathEvaluator
import app.goodboy13.bignotes.core.math.font.VectorStrokeFont
import app.goodboy13.bignotes.core.math.spatial.SpatialMathParser

const val CANONICAL_PAGE_WIDTH = 1200f

private data class SaveSnapshot(
    val note: NoteItem,
    val strokes: List<Stroke>,
    val images: List<CanvasImage>,
    val zoom: Float,
    val scrollY: Float
)

private object AppBackgroundScope {
    val io: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val prefs = remember { context.getSharedPreferences("bignotes_prefs", android.content.Context.MODE_PRIVATE) }
            val systemIsDark = isSystemInDarkTheme()
            var hasExplicitTheme by remember { mutableStateOf(prefs.contains("is_dark_mode")) }
            var themeConfig by remember {
                val initialDark = if (prefs.contains("is_dark_mode")) prefs.getBoolean("is_dark_mode", false) else systemIsDark
                mutableStateOf(ThemeConfig(isDark = initialDark))
            }
            LaunchedEffect(systemIsDark, hasExplicitTheme) {
                if (!hasExplicitTheme) {
                    themeConfig = ThemeConfig(isDark = systemIsDark)
                }
            }

            val configuration = LocalConfiguration.current
            val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            val savedSidebarVisible = remember { prefs.getBoolean("is_sidebar_visible", !isPortrait) }
            var isSidebarVisible by remember { mutableStateOf(savedSidebarVisible) }

            BigNotesTheme(themeConfig = themeConfig) {
                val palette = AcTheme.palette
                val toolbarColor = palette.surface1
                val view = LocalView.current

                // Fullscreen toggle & System bar styling matching Alabaster & Charcoal ramp
                DisposableEffect(isSidebarVisible, themeConfig) {
                    val componentActivity = view.context as? ComponentActivity
                    val window = componentActivity?.window
                    if (window != null && !view.isInEditMode) {
                        val barColorInt = toolbarColor.toArgb()
                        val style = if (themeConfig.isDark) {
                            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                        }
                        val navStyle = if (themeConfig.isDark) {
                            SystemBarStyle.dark(barColorInt)
                        } else {
                            SystemBarStyle.light(barColorInt, barColorInt)
                        }
                        componentActivity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = navStyle)

                        val insetsController = WindowCompat.getInsetsController(window, view)
                        insetsController.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        insetsController.isAppearanceLightStatusBars = !themeConfig.isDark
                        insetsController.isAppearanceLightNavigationBars = !themeConfig.isDark

                        insetsController.hide(WindowInsetsCompat.Type.navigationBars())

                        if (isSidebarVisible) {
                            insetsController.show(WindowInsetsCompat.Type.statusBars())
                        } else {
                            insetsController.hide(WindowInsetsCompat.Type.statusBars())
                        }
                    }
                    onDispose {}
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.surface0)
                ) {
                    BigNotesMainScreen(
                        themeConfig = themeConfig,
                        onThemeConfigChange = { newConfig ->
                            hasExplicitTheme = true
                            themeConfig = newConfig
                            prefs.edit()
                                .putBoolean("is_dark_mode", newConfig.isDark)
                                .apply()
                        },
                        isSidebarVisible = isSidebarVisible,
                        onToggleSidebar = {
                            val newVisible = !isSidebarVisible
                            isSidebarVisible = newVisible
                            prefs.edit().putBoolean("is_sidebar_visible", newVisible).apply()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun BigNotesMainScreen(
    themeConfig: ThemeConfig,
    onThemeConfigChange: (ThemeConfig) -> Unit,
    isSidebarVisible: Boolean,
    onToggleSidebar: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    val context = LocalContext.current
    val toastController = rememberAcToastController()
    var showCommandPalette by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("bignotes_prefs", android.content.Context.MODE_PRIVATE) }
    val coroutineScope = rememberCoroutineScope()
    val noteStorageManager = remember { NoteStorageManager(context) }
    val activity = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is Activity) break
            ctx = ctx.baseContext
        }
        ctx as? Activity
    }
    val initialOpenSettings = remember(activity) {
        activity?.intent?.getBooleanExtra("open_settings", false) ?: false
    }
    val initialSettingsCategoryName = remember(activity) {
        activity?.intent?.getStringExtra("settings_category")
    }
    val initialSettingsCategory = remember(initialSettingsCategoryName) {
        initialSettingsCategoryName?.let { name ->
            try {
                when (name.uppercase()) {
                    "CANVAS_STYLUS", "PEN_FEEL" -> SettingsCategory.PEN_STYLUS
                    "CANVAS_GRID" -> SettingsCategory.CANVAS_GRID
                    else -> SettingsCategory.valueOf(name.uppercase())
                }
            } catch (e: Exception) { null }
        }
    }
    var activeSettingsCategory by remember { mutableStateOf<SettingsCategory?>(initialSettingsCategory) }
    var showSettingsDialog by remember { mutableStateOf(initialOpenSettings) }
    var showExportDialog by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportTargetNote by remember { mutableStateOf<NoteItem?>(null) }
    var selectedPdfPageFormat by remember {
        val savedFormatName = prefs.getString("pdf_page_format", PageFormat.A4.name) ?: PageFormat.A4.name
        mutableStateOf(try { PageFormat.valueOf(savedFormatName) } catch (e: Exception) { PageFormat.A4 })
    }
    var selectedPdfMargin by remember {
        val savedMarginName = prefs.getString("pdf_margin", PdfMargin.NONE.name) ?: PdfMargin.NONE.name
        mutableStateOf(try { PdfMargin.valueOf(savedMarginName) } catch (e: Exception) { PdfMargin.NONE })
    }
    var selectedPdfRenderMode by remember {
        val savedModeName = prefs.getString("pdf_render_mode", PdfRenderMode.RASTER_300DPI.name) ?: PdfRenderMode.RASTER_300DPI.name
        mutableStateOf(try { PdfRenderMode.valueOf(savedModeName) } catch (e: Exception) { PdfRenderMode.RASTER_300DPI })
    }
    var includePdfPageNumbers by remember {
        mutableStateOf(prefs.getBoolean("pdf_include_page_numbers", true))
    }
    var showPageSeparators by remember {
        mutableStateOf(prefs.getBoolean("show_page_separators", true))
    }
    var gridConfig by remember {
        val enabled = prefs.getBoolean("grid_enabled", true)
        val styleStr = prefs.getString("grid_style", GridStyle.DOTS.name) ?: GridStyle.DOTS.name
        val style = try { GridStyle.valueOf(styleStr) } catch (e: Exception) { GridStyle.DOTS }
        val spacing = prefs.getFloat("grid_spacing", 48f)
        val opacity = prefs.getFloat("grid_opacity", 0.35f)
        mutableStateOf(GridConfig(enabled = enabled, style = style, spacingPx = spacing, opacity = opacity))
    }
    var strictStylusMode by remember {
        mutableStateOf(prefs.getBoolean("strict_stylus_mode", true))
    }
    var strokeStabilizationEnabled by remember {
        mutableStateOf(prefs.getBoolean("stroke_stabilization_enabled", true))
    }
    var strokeStabilizationLevel by remember {
        mutableFloatStateOf(prefs.getFloat("stroke_stabilization_level", 0.50f))
    }
    var motionPredictionEnabled by remember {
        mutableStateOf(prefs.getBoolean("motion_prediction_enabled", true))
    }
    var noteSortOrder by remember {
        val savedOrder = prefs.getString("note_sort_order", NoteSortOrder.MODIFIED_DESC.name) ?: NoteSortOrder.MODIFIED_DESC.name
        mutableStateOf(try { NoteSortOrder.valueOf(savedOrder) } catch (e: Exception) { NoteSortOrder.MODIFIED_DESC })
    }
    var isFoldersVisible by remember {
        mutableStateOf(prefs.getBoolean("is_folders_visible", true))
    }
    var multiFingerGesturesEnabled by remember {
        mutableStateOf(prefs.getBoolean("multi_finger_gestures", true))
    }
    var shapeSnappingEnabled by remember {
        mutableStateOf(prefs.getBoolean("shape_snapping_enabled", true))
    }
    var shapeSnapDelayMs by remember {
        mutableLongStateOf(prefs.getLong("shape_snap_delay_ms", 400L))
    }
    var holdToEraseEnabled by remember {
        mutableStateOf(prefs.getBoolean("hold_to_erase_enabled", true))
    }
    var holdToEraseDelayMs by remember {
        mutableLongStateOf(prefs.getLong("hold_to_erase_delay_ms", 350L))
    }
    var hoverCursorEnabled by remember {
        mutableStateOf(prefs.getBoolean("hover_cursor_enabled", true))
    }
    var hoverCursorOrientation by remember {
        mutableStateOf(
            HoverCursorOrientation.fromString(prefs.getString("hover_cursor_orientation", "UP_RIGHT"))
        )
    }
    var backupFolderUriString by remember { mutableStateOf(prefs.getString("backup_folder_uri", null)) }

    var autoBackupEnabled by remember { mutableStateOf(prefs.getBoolean("auto_backup_enabled", true)) }
    var lastBackupTimestamp by remember { mutableLongStateOf(prefs.getLong("last_backup_timestamp", 0L)) }
    var isBackupInProgress by remember { mutableStateOf(false) }
    var isRestoreInProgress by remember { mutableStateOf(false) }
    var showTimelineDialog by remember { mutableStateOf(false) }
    var hasUnsavedChangesSinceLastSnapshot by remember { mutableStateOf(false) }
    var inkBleedConfig by remember {
        mutableStateOf(InkBleedConfig.fromJsonString(prefs.getString("ink_bleed_config_json", null)))
    }

    val backupFolderDisplayName by produceState(initialValue = "", backupFolderUriString) {
        value = backupFolderUriString?.let { uriStr ->
            withContext(Dispatchers.IO) {
                try {
                    BackupManager.getFolderDisplayName(context, Uri.parse(uriStr))
                } catch (e: Exception) {
                    "Backup Folder"
                }
            }
        } ?: ""
    }

    val formattedLastBackup = remember(lastBackupTimestamp) {
        if (lastBackupTimestamp > 0L) {
            BackupManager.formatTimestamp(lastBackupTimestamp)
        } else ""
    }

    val openBackupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            val uriStr = uri.toString()
            backupFolderUriString = uriStr
            prefs.edit().putString("backup_folder_uri", uriStr).apply()
            coroutineScope.launch {
                val folderName = withContext(Dispatchers.IO) {
                    BackupManager.getFolderDisplayName(context, uri)
                }
                toastController.show("BACKUP FOLDER // $folderName")
            }
        }
    }

    val workspaceMutationVersion = remember { AtomicInteger(0) }
    var isWorkspaceLoaded by remember { mutableStateOf(false) }
    var folders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var allNotes by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var selectedNoteId by remember { mutableStateOf<String?>(null) }

    val persistFolders: (List<FolderItem>) -> Unit = { nextFolders ->
        workspaceMutationVersion.incrementAndGet()
        folders = nextFolders
        val snapshot = nextFolders.toList()
        AppBackgroundScope.io.launch {
            noteStorageManager.saveFolders(snapshot)
        }
    }

    val canvasSession = remember(folders, allNotes, selectedFolderId, selectedNoteId) {
        WorkspaceSessionResolver.resolve(
            folders = folders,
            notes = allNotes,
            requestedFolderId = selectedFolderId,
            requestedNoteId = selectedNoteId
        )
    }
    val isCanvasEnabled = canvasSession.isCanvasEnabled
    val activeCanvasFolder = canvasSession.activeFolder
    val activeCanvasNote = canvasSession.activeNote

    // Canvas Engine State
    var canvasView by remember { mutableStateOf<SketchCanvasView?>(null) }
    val initialToolName = remember(activity) {
        activity?.intent?.getStringExtra("initial_tool")
    }
    var activeTool by remember {
        mutableStateOf(
            when (initialToolName?.uppercase()) {
                "HIGHLIGHTER" -> ActiveTool.HIGHLIGHTER
                "PENCIL" -> ActiveTool.PENCIL
                else -> ActiveTool.FOUNTAIN_PEN
            }
        )
    }
    var strokeSize by remember {
        mutableFloatStateOf(prefs.getFloat("stroke_size", 5.0f).coerceIn(0.5f, 50f))
    }
    var eraserRadius by remember { mutableFloatStateOf(prefs.getFloat("eraser_radius", 36f)) }
    var zoomPercent by remember { mutableIntStateOf(100) }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    val initialColorIndex = remember { prefs.getInt("selected_color_idx", 0).coerceIn(0, 5) }
    var selectedColorIndex by remember { mutableIntStateOf(initialColorIndex) }
    val initialHlColorIndex = remember { prefs.getInt("selected_highlighter_color_idx", 0).coerceIn(0, 2) }
    var selectedHighlighterColorIndex by remember { mutableIntStateOf(initialHlColorIndex) }
    var prevIsDark by remember { mutableStateOf(themeConfig.isDark) }

    val savedPressureCp1x = remember { prefs.getFloat("pressure_cp1x", PressureCurveDefaults.STANDARD.cp1x) }
    val savedPressureCp1y = remember { prefs.getFloat("pressure_cp1y", PressureCurveDefaults.STANDARD.cp1y) }
    val savedPressureCp2x = remember { prefs.getFloat("pressure_cp2x", PressureCurveDefaults.STANDARD.cp2x) }
    val savedPressureCp2y = remember { prefs.getFloat("pressure_cp2y", PressureCurveDefaults.STANDARD.cp2y) }
    var pressureBezierConfig by remember {
        mutableStateOf(
            BezierControlPoints(
                cp1x = savedPressureCp1x,
                cp1y = savedPressureCp1y,
                cp2x = savedPressureCp2x,
                cp2y = savedPressureCp2y
            )
        )
    }

    val savedVelocityCp1x = remember { prefs.getFloat("velocity_cp1x", VelocityCurveDefaults.CALLIGRAPHIC.cp1x) }
    val savedVelocityCp1y = remember { prefs.getFloat("velocity_cp1y", VelocityCurveDefaults.CALLIGRAPHIC.cp1y) }
    val savedVelocityCp2x = remember { prefs.getFloat("velocity_cp2x", VelocityCurveDefaults.CALLIGRAPHIC.cp2x) }
    val savedVelocityCp2y = remember { prefs.getFloat("velocity_cp2y", VelocityCurveDefaults.CALLIGRAPHIC.cp2y) }
    var velocityBezierConfig by remember {
        mutableStateOf(
            BezierControlPoints(
                cp1x = savedVelocityCp1x,
                cp1y = savedVelocityCp1y,
                cp2x = savedVelocityCp2x,
                cp2y = savedVelocityCp2y
            )
        )
    }

    // Per-note stroke & image persistence in memory
    val noteStrokes = remember { mutableStateMapOf<String, List<Stroke>>() }
    val noteImages = remember { mutableStateMapOf<String, List<CanvasImage>>() }
    var selectedCanvasImage by remember { mutableStateOf<CanvasImage?>(null) }

    // Offline Handwriting Recognition & Search Manager (shares NoteStorageManager to prevent split caches/races)
    val handwritingSearchManager = remember(noteStorageManager) {
        HandwritingSearchManager(context, noteStorageManager = noteStorageManager)
    }
    DisposableEffect(Unit) {
        onDispose {
            handwritingSearchManager.close()
        }
    }
    val modelDownloadStatus by handwritingSearchManager.downloadStatus.collectAsState()
    var searchHits by remember { mutableStateOf<Map<String, List<SearchHit>>>(emptyMap()) }
    var activeSearchHit by remember { mutableStateOf<SearchHit?>(null) }
    var activeMathOverlayState by remember { mutableStateOf<MathOverlayState?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    val onSearchQueryChanged: (String) -> Unit = { query ->
        searchJob?.cancel()
        if (query.isBlank()) {
            searchHits = emptyMap()
            activeSearchHit = null
        } else {
            searchJob = coroutineScope.launch {
                delay(120L)
                val hits = handwritingSearchManager.search(query)
                searchHits = hits
                val currentHit = hits[selectedNoteId]?.firstOrNull()
                if (currentHit != null) {
                    activeSearchHit = currentHit
                }
            }
        }
    }

    // Auto-download language pack once model check confirms it is not cached locally
    var autoDownloadAttempted by remember { mutableStateOf(false) }
    LaunchedEffect(modelDownloadStatus) {
        if (!autoDownloadAttempted && modelDownloadStatus is ModelDownloadStatus.NotDownloaded) {
            autoDownloadAttempted = true
            handwritingSearchManager.downloadModel(allowCellular = false)
        }
    }

    // Synchronize handwriting search index once workspace metadata finishes loading on IO
    LaunchedEffect(isWorkspaceLoaded) {
        if (!isWorkspaceLoaded) return@LaunchedEffect
        val notesSnapshot = allNotes.toList()
        withContext(Dispatchers.IO) {
            val indexedTimestamps = handwritingSearchManager.getIndexedTimestamps()
            notesSnapshot.forEach { note ->
                val lastIndexed = indexedTimestamps[note.id]
                // Skip if Room index is already up to date with the note's last modification
                if (lastIndexed != null && lastIndexed >= note.updatedAt) {
                    return@forEach
                }

                // Check document for cached pre-recognized text blocks
                val doc = noteStorageManager.loadNote(note.id) ?: return@forEach
                if (doc.textBlocks.isNotEmpty()) {
                    handwritingSearchManager.indexFromDocumentIfCached(note.folderId, doc)
                } else if (doc.strokes.isNotEmpty()) {
                    handwritingSearchManager.indexNoteAsync(note.id, note.folderId, doc.strokes, debounceMs = 0L)
                }
            }
        }
    }

    val pendingSaveSnapshots = remember { java.util.concurrent.ConcurrentHashMap<String, SaveSnapshot>() }
    val dirtyNoteIds = remember { java.util.concurrent.ConcurrentHashMap.newKeySet<String>() }
    val restoreGeneration = remember { AtomicLong(0L) }
    val contentEditVersion = remember { AtomicLong(0L) }
    val autoBackupInFlight = remember { AtomicBoolean(false) }
    val restoreInFlight = remember { AtomicBoolean(false) }
    var canvasReloadNonce by remember { mutableIntStateOf(0) }
    var pendingPhotoNoteId by remember { mutableStateOf<String?>(null) }
    val currentAllNotes by rememberUpdatedState(allNotes)
    val currentActiveNoteId by rememberUpdatedState(activeCanvasNote?.id)
    val currentCanvasView by rememberUpdatedState(canvasView)
    val currentFolders by rememberUpdatedState(folders)
    val currentSelectedNoteId by rememberUpdatedState(selectedNoteId)
    val isScreenAlive = remember { AtomicBoolean(true) }
    DisposableEffect(Unit) {
        isScreenAlive.set(true)
        onDispose {
            isScreenAlive.set(false)
        }
    }

    val captureSaveSnapshot: (String) -> SaveSnapshot? = { targetId ->
        val note = currentAllNotes.find { it.id == targetId }
        if (note == null) {
            null
        } else {
            val isActive = currentActiveNoteId == targetId
            val v = if (isActive) currentCanvasView else null
            val strokes = v?.renderer?.getCommittedStrokes() ?: noteStrokes[targetId] ?: emptyList()
            val images = v?.getImages() ?: noteImages[targetId] ?: emptyList()
            val panY = v?.renderer?.panY ?: 0f
            val zoom = v?.renderer?.zoomScale ?: 1f
            if (v != null) {
                noteStrokes[targetId] = strokes
                noteImages[targetId] = images
            }
            SaveSnapshot(
                note = note.copy(updatedAt = System.currentTimeMillis()),
                strokes = strokes,
                images = images,
                zoom = zoom,
                scrollY = panY
            ).also { pendingSaveSnapshots[targetId] = it }
        }
    }

    val performSaveNote: suspend (String) -> Unit = { nId ->
        if (!noteStorageManager.isNoteDeleted(nId)) {
            val snapshot = pendingSaveSnapshots.remove(nId) ?: captureSaveSnapshot(nId)?.also {
                pendingSaveSnapshots.remove(nId)
            }
            dirtyNoteIds.remove(nId)
            if (snapshot != null) {
                val latestNote = currentAllNotes.find { it.id == nId }
                if (latestNote != null && !noteStorageManager.isNoteDeleted(nId)) {
                    val updatedNote = snapshot.note.copy(
                        title = latestNote.title,
                        folderId = latestNote.folderId
                    )
                    val savedFile = try {
                        withContext(Dispatchers.IO) {
                            noteStorageManager.saveNote(
                                updatedNote,
                                snapshot.strokes,
                                snapshot.zoom,
                                scrollY = snapshot.scrollY,
                                images = snapshot.images
                            )
                        }
                    } catch (e: Throwable) {
                        if (!noteStorageManager.isNoteDeleted(nId)) {
                            dirtyNoteIds.add(nId)
                            pendingSaveSnapshots.putIfAbsent(nId, snapshot)
                        }
                        throw e
                    }
                    if (savedFile != null && !noteStorageManager.isNoteDeleted(nId)) {
                        withContext(Dispatchers.Main.immediate) {
                            if (!noteStorageManager.isNoteDeleted(nId)) {
                                allNotes = currentAllNotes.map { if (it.id == nId) updatedNote else it }
                                hasUnsavedChangesSinceLastSnapshot = true
                            }
                        }
                        handwritingSearchManager.indexNoteAsync(nId, updatedNote.folderId, snapshot.strokes)
                    }
                }
            }
        }
    }

    val autoSaveCoordinator = remember {
        AutoSaveCoordinator(
            scope = coroutineScope,
            debounceDelayMs = 2500L,
            onPerformSave = { nId -> performSaveNote(nId) }
        )
    }

    val scheduleDebouncedSave: () -> Unit = {
        val currentId = activeCanvasNote?.id
        if (currentId != null && !noteStorageManager.isNoteDeleted(currentId)) {
            dirtyNoteIds.add(currentId)
            contentEditVersion.incrementAndGet()
            hasUnsavedChangesSinceLastSnapshot = true
            captureSaveSnapshot(currentId)
            autoSaveCoordinator.markDirty(currentId)
        }
    }

    val flushSaveNow: (String?) -> Job? = { targetId ->
        if (targetId != null) {
            if (!noteStorageManager.isNoteDeleted(targetId) &&
                (dirtyNoteIds.contains(targetId) || pendingSaveSnapshots.containsKey(targetId))
            ) {
                captureSaveSnapshot(targetId)
                autoSaveCoordinator.flushNow(targetId)
            } else {
                autoSaveCoordinator.flushNow(null)
            }
        } else {
            val activeDirtyIds = dirtyNoteIds.filter { !noteStorageManager.isNoteDeleted(it) }
            activeDirtyIds.forEach { captureSaveSnapshot(it) }
            autoSaveCoordinator.flushNow(null)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val noteId = pendingPhotoNoteId ?: currentActiveNoteId
        pendingPhotoNoteId = null
        if (noteId == null || noteStorageManager.isNoteDeleted(noteId)) {
            return@rememberLauncherForActivityResult
        }
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val mediaResult = noteStorageManager.saveImageMedia(uri)
                if (mediaResult != null) {
                    val (fileName, dimensions) = mediaResult
                    val (origW, origH) = dimensions
                    val aspectRatio = if (origH > 0) origW.toFloat() / origH.toFloat() else 1.0f

                    val displayWidth = 500f
                    val displayHeight = displayWidth / aspectRatio

                    withContext(Dispatchers.Main) {
                        val isStillActive = currentActiveNoteId == noteId && !noteStorageManager.isNoteDeleted(noteId)
                        val view = if (isStillActive) currentCanvasView else null
                        if (isStillActive && view != null) {
                            val screenCenterX = view.width.toFloat().takeIf { it > 0f }?.times(0.5f) ?: 600f
                            val screenCenterY = view.height.toFloat().takeIf { it > 0f }?.times(0.5f) ?: 400f
                            val (worldCenterX, worldCenterY) = view.screenToWorld(screenCenterX, screenCenterY)

                            val newImage = CanvasImage(
                                localFileName = fileName,
                                centerX = worldCenterX,
                                centerY = worldCenterY,
                                width = displayWidth,
                                height = displayHeight
                            )

                            view.addImage(newImage)
                            selectedCanvasImage = newImage
                            dirtyNoteIds.add(noteId)
                            contentEditVersion.incrementAndGet()
                            hasUnsavedChangesSinceLastSnapshot = true
                            captureSaveSnapshot(noteId)
                            autoSaveCoordinator.markDirty(noteId)
                        } else {
                            // User switched notes while decoding; attach image atomically under per-note lock
                            val fallbackImage = CanvasImage(
                                localFileName = fileName,
                                centerX = 600f,
                                centerY = 600f,
                                width = displayWidth,
                                height = displayHeight
                            )
                            val originatingNote = currentAllNotes.find { it.id == noteId }
                            if (originatingNote != null && !noteStorageManager.isNoteDeleted(noteId)) {
                                val baseImages = noteImages[noteId] ?: emptyList()
                                val fallbackStrokes = noteStrokes[noteId] ?: emptyList()
                                val saved = withContext(Dispatchers.IO) {
                                    noteStorageManager.appendImageToNote(
                                        note = originatingNote,
                                        image = fallbackImage,
                                        fallbackStrokes = fallbackStrokes,
                                        fallbackImages = baseImages
                                    )
                                }
                                if (saved) {
                                    noteImages[noteId] = baseImages + fallbackImage
                                    contentEditVersion.incrementAndGet()
                                    hasUnsavedChangesSinceLastSnapshot = true
                                } else {
                                    withContext(Dispatchers.IO) {
                                        noteStorageManager.deleteImageMedia(fileName)
                                    }
                                }
                            } else {
                                withContext(Dispatchers.IO) {
                                    noteStorageManager.deleteImageMedia(fileName)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val createNewFolder: () -> Unit = {
        flushSaveNow(selectedNoteId)
        selectedNoteId?.let { currentId ->
            canvasView?.let { v ->
                noteStrokes[currentId] = v.renderer.getCommittedStrokes()
                noteImages[currentId] = v.getImages()
            }
        }
        val newIndex = folders.size + 1
        val newFolder = FolderItem(
            id = "folder_${System.currentTimeMillis()}",
            name = "Folder $newIndex",
            noteCount = 0
        )
        persistFolders(folders + newFolder)
        selectedFolderId = newFolder.id
        selectedNoteId = null
        hasUnsavedChangesSinceLastSnapshot = true
    }

    val createNewNote: () -> Unit = {
        if (folders.isNotEmpty()) {
            workspaceMutationVersion.incrementAndGet()
            flushSaveNow(selectedNoteId)
            selectedNoteId?.let { currentId ->
                canvasView?.let { v ->
                    noteStrokes[currentId] = v.renderer.getCommittedStrokes()
                    noteImages[currentId] = v.getImages()
                }
            }
            val activeFolderId = selectedFolderId ?: folders.firstOrNull()?.id
            if (activeFolderId != null) {
                val countInFolder = allNotes.count { it.folderId == activeFolderId }
                val newNoteIndex = countInFolder + 1
                val newNote = NoteItem(
                    id = "note_${System.currentTimeMillis()}",
                    folderId = activeFolderId,
                    title = "Note $newNoteIndex",
                    previewText = "Empty note",
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
                allNotes = listOf(newNote) + allNotes
                noteStrokes[newNote.id] = emptyList()
                noteImages[newNote.id] = emptyList()
                selectedNoteId = newNote.id

                folders = folders.map { folder ->
                    if (folder.id == activeFolderId) {
                        folder.copy(noteCount = folder.noteCount + 1)
                    } else folder
                }
                hasUnsavedChangesSinceLastSnapshot = true
            }
        }
    }

    val triggerBackupNow: () -> Unit = {
        val uriStr = backupFolderUriString
        if (uriStr != null) {
            val treeUri = Uri.parse(uriStr)
            isBackupInProgress = true
            val currentId = selectedNoteId
            if (currentId != null && (dirtyNoteIds.contains(currentId) || pendingSaveSnapshots.containsKey(currentId))) {
                captureSaveSnapshot(currentId)
            }
            val foldersSnapshot = folders.toList()
            val notesSnapshot = allNotes.toList()
            val backupStartVersion = contentEditVersion.get()
            coroutineScope.launch {
                val flushTarget = currentId?.takeIf { dirtyNoteIds.contains(it) || pendingSaveSnapshots.containsKey(it) }
                autoSaveCoordinator.flushAndAwait(flushTarget)
                val result = withContext(Dispatchers.IO) {
                    BackupManager.createSnapshot(
                        context = context,
                        treeUri = treeUri,
                        folders = foldersSnapshot,
                        notes = notesSnapshot,
                        storageManager = noteStorageManager,
                        trigger = "Manual Backup"
                    )
                }
                isBackupInProgress = false
                if (result.success) {
                    if (contentEditVersion.get() == backupStartVersion) {
                        hasUnsavedChangesSinceLastSnapshot = false
                    }
                    val now = System.currentTimeMillis()
                    lastBackupTimestamp = now
                    prefs.edit().putLong("last_backup_timestamp", now).apply()
                }
                toastController.show(result.message, error = !result.success)
            }
        }
    }

    val executeRestoreSnapshot: (String) -> Unit = { snapshotId ->
        val uriStr = backupFolderUriString
        if (uriStr != null) {
            val treeUri = Uri.parse(uriStr)
            restoreGeneration.incrementAndGet()
            restoreInFlight.set(true)
            autoSaveCoordinator.cancel()
            pendingSaveSnapshots.clear()
            dirtyNoteIds.clear()
            isRestoreInProgress = true
            coroutineScope.launch(Dispatchers.IO) {
                val result = try {
                    BackupManager.restoreSnapshot(context, treeUri, snapshotId, noteStorageManager)
                } catch (e: Exception) {
                    restoreInFlight.set(false)
                    throw e
                }
                val loadedStrokes = HashMap<String, List<Stroke>>()
                val loadedImages = HashMap<String, List<CanvasImage>>()
                if (result.success) {
                    for (note in result.restoredNotes) {
                        val doc = noteStorageManager.loadNote(note.id)
                        if (doc != null) {
                            loadedStrokes[note.id] = doc.strokes
                            loadedImages[note.id] = doc.images
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    restoreInFlight.set(false)
                    isRestoreInProgress = false
                    showTimelineDialog = false
                    if (result.success) {
                        restoreGeneration.incrementAndGet()
                        workspaceMutationVersion.incrementAndGet()
                        contentEditVersion.incrementAndGet()
                        autoSaveCoordinator.cancel()
                        pendingSaveSnapshots.clear()
                        dirtyNoteIds.clear()
                        noteStrokes.clear()
                        noteImages.clear()
                        noteStrokes.putAll(loadedStrokes)
                        noteImages.putAll(loadedImages)
                        searchHits = emptyMap()
                        activeSearchHit = null
                        activeMathOverlayState = null
                        selectedCanvasImage = null
                        canvasView?.clearAllPageStates()
                        folders = result.restoredFolders
                        allNotes = result.restoredNotes
                        val target = selectedNoteId?.let { id -> result.restoredNotes.find { it.id == id } }
                            ?: result.restoredNotes.firstOrNull { n -> result.restoredFolders.any { it.id == n.folderId } }
                        if (target != null) {
                            selectedFolderId = target.folderId
                            selectedNoteId = target.id
                        } else {
                            selectedFolderId = result.restoredFolders.firstOrNull()?.id
                            selectedNoteId = null
                        }
                        canvasReloadNonce++
                    }
                    toastController.show(result.message, error = !result.success)
                }
            }
        }
    }

    val executeCherryPickNote: (String, String) -> Unit = { snapshotId, noteId ->
        val uriStr = backupFolderUriString
        if (uriStr != null) {
            val treeUri = Uri.parse(uriStr)
            autoSaveCoordinator.cancel(noteId)
            pendingSaveSnapshots.remove(noteId)
            dirtyNoteIds.remove(noteId)
            isRestoreInProgress = true
            coroutineScope.launch(Dispatchers.IO) {
                val result = BackupManager.cherryPickNote(context, treeUri, snapshotId, noteId, noteStorageManager)
                val restoredDoc = if (result.success && result.restoredNote != null) {
                    noteStorageManager.loadNote(result.restoredNote.id)
                } else null
                withContext(Dispatchers.Main) {
                    isRestoreInProgress = false
                    if (result.success && result.restoredNote != null) {
                        workspaceMutationVersion.incrementAndGet()
                        contentEditVersion.incrementAndGet()
                        val restored = result.restoredNote
                        if (restoredDoc != null) {
                            noteStrokes[restored.id] = restoredDoc.strokes
                            noteImages[restored.id] = restoredDoc.images
                        } else {
                            noteStrokes.remove(restored.id)
                            noteImages.remove(restored.id)
                        }
                        if (folders.none { it.id == restored.folderId } && result.restoredFolder != null) {
                            folders = folders + result.restoredFolder
                        }
                        val existingIndex = allNotes.indexOfFirst { it.id == restored.id }
                        allNotes = if (existingIndex >= 0) {
                            allNotes.map { if (it.id == restored.id) restored else it }
                        } else {
                            listOf(restored) + allNotes
                        }
                        val folderCounts = allNotes.groupingBy { it.folderId }.eachCount()
                        folders = folders.map { f -> f.copy(noteCount = folderCounts[f.id] ?: 0) }
                        searchHits = searchHits.filterKeys { it != restored.id }
                        if (activeSearchHit?.noteId == restored.id) {
                            activeSearchHit = null
                        }
                        activeMathOverlayState = null
                        selectedCanvasImage = null
                        canvasView?.removePageState(restored.id)
                        selectedFolderId = restored.folderId
                        selectedNoteId = restored.id
                        canvasReloadNonce++
                    }
                    toastController.show(result.message, error = !result.success)
                }
            }
        }
    }

    // Lifecycle observer: flush dirty saves on pause/stop, and auto-snapshot on focus loss (ON_STOP)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val appContext = context.applicationContext
        val observer = LifecycleEventObserver { _, event ->
            var flushJob: Job? = null
            var capturedSnapshots: List<SaveSnapshot> = emptyList()
            val stopRestoreGen = restoreGeneration.get()
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val activeId = currentSelectedNoteId
                if (activeId != null && !noteStorageManager.isNoteDeleted(activeId) &&
                    (dirtyNoteIds.contains(activeId) || pendingSaveSnapshots.containsKey(activeId))
                ) {
                    captureSaveSnapshot(activeId)
                    capturedSnapshots = pendingSaveSnapshots.values.toList()
                    flushJob = flushSaveNow(activeId)
                } else {
                    capturedSnapshots = pendingSaveSnapshots.values.toList()
                    flushJob = flushSaveNow(null)
                }
            }
            if (event == Lifecycle.Event.ON_STOP) {
                if (autoBackupEnabled && backupFolderUriString != null && hasUnsavedChangesSinceLastSnapshot) {
                    val uriStr = backupFolderUriString
                    if (uriStr != null && autoBackupInFlight.compareAndSet(false, true)) {
                        val treeUri = Uri.parse(uriStr)
                        val foldersSnapshot = currentFolders.toList()
                        val notesSnapshot = currentAllNotes.toList()
                        val snapshotsToFallback = capturedSnapshots
                        val activeFlushJob = flushJob
                        val backupStartVersion = contentEditVersion.get()
                        AppBackgroundScope.io.launch {
                            try {
                                activeFlushJob?.join()
                                // Abort fallback & backup if a restore started/completed while waiting on flush
                                if (restoreGeneration.get() != stopRestoreGen || restoreInFlight.get()) {
                                    return@launch
                                }
                                // If Activity destroyed mid-flush and cancelled the UI-scoped flush, persist captured snapshots directly
                                if (activeFlushJob != null && activeFlushJob.isCancelled) {
                                    for (snap in snapshotsToFallback) {
                                        if (noteStorageManager.isNoteDeleted(snap.note.id)) continue
                                        if (restoreGeneration.get() != stopRestoreGen || restoreInFlight.get()) return@launch
                                        runCatching {
                                            val latest = notesSnapshot.find { it.id == snap.note.id }
                                            val updated = snap.note.copy(
                                                title = latest?.title ?: snap.note.title,
                                                folderId = latest?.folderId ?: snap.note.folderId
                                            )
                                            noteStorageManager.saveNote(
                                                updated,
                                                snap.strokes,
                                                snap.zoom,
                                                scrollY = snap.scrollY,
                                                images = snap.images
                                            )
                                        }
                                    }
                                }
                                val res = BackupManager.createSnapshot(
                                    context = appContext,
                                    treeUri = treeUri,
                                    folders = foldersSnapshot,
                                    notes = notesSnapshot,
                                    storageManager = noteStorageManager,
                                    trigger = "Auto (App Minimized)"
                                )
                                if (res.success) {
                                    val now = System.currentTimeMillis()
                                    prefs.edit().putLong("last_backup_timestamp", now).apply()
                                    withContext(Dispatchers.Main) {
                                        if (isScreenAlive.get()) {
                                            if (contentEditVersion.get() == backupStartVersion) {
                                                hasUnsavedChangesSinceLastSnapshot = false
                                            }
                                            lastBackupTimestamp = now
                                        }
                                    }
                                }
                            } finally {
                                autoBackupInFlight.set(false)
                            }
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Asynchronous workspace initialization off the main thread; skips overwriting if user mutated state first
    LaunchedEffect(Unit) {
        val startVersion = workspaceMutationVersion.get()
        val lastOpenedNoteId = prefs.getString("last_opened_note_id", null)
        withContext(Dispatchers.IO) {
            val (loadedFolders, loadedNotes) = noteStorageManager.initializeDefaultWorkspaceIfEmpty()
            val candidate = loadedNotes.find { it.id == lastOpenedNoteId } ?: loadedNotes.firstOrNull()
            val initialSelected = if (candidate != null && loadedFolders.any { it.id == candidate.folderId }) {
                candidate
            } else null
            val countedFolders = loadedFolders.map { f ->
                f.copy(noteCount = loadedNotes.count { it.folderId == f.id })
            }
            withContext(Dispatchers.Main) {
                if (workspaceMutationVersion.get() == startVersion) {
                    folders = countedFolders
                    allNotes = loadedNotes
                    selectedFolderId = initialSelected?.folderId ?: countedFolders.firstOrNull()?.id
                    selectedNoteId = initialSelected?.id
                }
                isWorkspaceLoaded = true
            }
        }
    }

    LaunchedEffect(canvasSession.activeNote?.id) {
        val activeId = canvasSession.activeNote?.id
        if (activeId != null) {
            prefs.edit().putString("last_opened_note_id", activeId).apply()
        }
    }

    // Update stylus pressure curve, velocity curve, stroke stabilization, and motion prediction on canvas
    LaunchedEffect(pressureBezierConfig, velocityBezierConfig, strokeStabilizationEnabled, strokeStabilizationLevel, motionPredictionEnabled, canvasView) {
        val view = canvasView ?: return@LaunchedEffect
        view.bezierConfig = pressureBezierConfig
        view.velocityBezierConfig = velocityBezierConfig
        view.strokeStabilizationEnabled = strokeStabilizationEnabled
        view.strokeStabilizationLevel = strokeStabilizationLevel
        view.motionPredictionEnabled = motionPredictionEnabled
    }

    // Load active note strokes and images only when active note ID, canvas view, or explicit reload nonce changes
    LaunchedEffect(activeCanvasNote?.id, canvasView, canvasReloadNonce) {
        val view = canvasView ?: return@LaunchedEffect
        val noteId = activeCanvasNote?.id
        selectedCanvasImage = null
        activeMathOverlayState = null
        if (noteId == null) {
            view.loadPage("empty", emptyList(), images = emptyList())
        } else {
            val cached = noteStrokes[noteId]
            val cachedImages = noteImages[noteId]
            if (cached != null && cachedImages != null) {
                view.loadPage(noteId, cached, images = cachedImages)
            } else {
                withContext(Dispatchers.IO) {
                    val doc = noteStorageManager.loadNote(noteId)
                    val loadedStrokes = doc?.strokes ?: emptyList()
                    val loadedImages = doc?.images ?: emptyList()
                    withContext(Dispatchers.Main) {
                        noteStrokes[noteId] = loadedStrokes
                        noteImages[noteId] = loadedImages
                        if (activeCanvasNote?.id == noteId) {
                            view.loadPage(noteId, loadedStrokes, images = loadedImages)
                        }
                    }
                }
            }
        }
    }

    // Synchronize paper, dark mode, active tool, and current color reactively
    LaunchedEffect(
        themeConfig,
        activeTool,
        selectedColorIndex,
        selectedHighlighterColorIndex,
        canvasView
    ) {
        val view = canvasView ?: return@LaunchedEffect
        view.paperColor = PaperColor.forTheme(themeConfig.isDark)
        view.isDarkMode = themeConfig.isDark

        val isHl = activeTool == ActiveTool.HIGHLIGHTER
        val activePalette = if (isHl) {
            InkPalette.getHighlighterColors()
        } else {
            InkPalette.getColors()
        }
        val chosenIndex = if (isHl) selectedHighlighterColorIndex else selectedColorIndex
        val activeColor = activePalette.getOrElse(chosenIndex) { activePalette[0] }
        view.renderer.currentColorRgb = activeColor.colorRgb
        view.renderer.currentPaletteIndex = activeColor.slotIndex
        view.renderer.currentTone = when (activeTool) {
            ActiveTool.HIGHLIGHTER -> PencilTone.LIGHT
            ActiveTool.FOUNTAIN_PEN -> PencilTone.INK_BLACK
            ActiveTool.PENCIL -> PencilTone.SOFT
            else -> view.renderer.currentTone
        }

        view.requestRedraw()
    }

    // When sidebar is toggled, ensure canvas re-anchors to full or split view width
    LaunchedEffect(isSidebarVisible) {
        kotlinx.coroutines.delay(240)
        canvasView?.requestRedraw()
    }

    val currentNotes = remember(activeCanvasFolder?.id, allNotes, noteSortOrder) {
        val activeFId = activeCanvasFolder?.id
        if (activeFId == null) emptyList()
        else allNotes.filter { it.folderId == activeFId }.sortedWithOrder(noteSortOrder)
    }

    val currentFolder = activeCanvasFolder
    val currentNote = activeCanvasNote

    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val folderWidthDp = SidebarLayoutDefaults.folderWidth(configuration.screenWidthDp, isPortrait)
    val noteWidthDp = SidebarLayoutDefaults.noteWidth(configuration.screenWidthDp, isPortrait)
    val folderWidthPx = with(density) { (folderWidthDp + SidebarLayoutDefaults.dividerWidth).toPx() }
    val noteWidthPx = with(density) { noteWidthDp.toPx() }
    val pushCanvasChrome = SidebarLayoutDefaults.shouldPushCanvasChrome(
        screenWidthDp = configuration.screenWidthDp,
        isPortrait = isPortrait,
        isFoldersVisible = isFoldersVisible
    )

    val drawerProgressRaw by animateFloatAsState(
        targetValue = if (isSidebarVisible) 1f else 0f,
        animationSpec = if (reducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            tween(
                durationMillis = if (isSidebarVisible) BigNotesMotion.BASE_MS else BigNotesMotion.FAST_MS,
                easing = BigNotesMotion.EaseSettle
            )
        },
        label = "sidebarDrawerProgress"
    )
    val drawerProgress = drawerProgressRaw.coerceIn(0f, 1f)
    val foldersProgressRaw by animateFloatAsState(
        targetValue = if (isFoldersVisible) 1f else 0f,
        animationSpec = if (reducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            tween(durationMillis = BigNotesMotion.BASE_MS, easing = BigNotesMotion.EaseSettle)
        },
        label = "sidebarFoldersProgress"
    )
    val foldersProgress = foldersProgressRaw.coerceIn(0f, 1f)

    val currentTotalSidebarWidthPx = folderWidthPx * foldersProgress + noteWidthPx
    val animatedSidebarWidthPx = (currentTotalSidebarWidthPx * drawerProgress).coerceAtLeast(0f)
    val animatedSidebarWidthDp = with(density) { animatedSidebarWidthPx.toDp() }
    val effectiveChromeSidebarOffsetPx = if (pushCanvasChrome) animatedSidebarWidthPx else 0f
    val effectiveChromeSidebarOffsetDp = with(density) { effectiveChromeSidebarOffsetPx.toDp() }.coerceAtLeast(0.dp)
    var headerRightPx by remember { mutableFloatStateOf(0f) }
    var headerBottomPx by remember { mutableFloatStateOf(0f) }

    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    var lastKnownStatusBarHeightDp by remember { mutableStateOf(24.dp) }
    if (statusBarTopPx > 0) {
        lastKnownStatusBarHeightDp = with(density) { statusBarTopPx.toDp() }
    }
    val animatedStatusBarDpRaw by animateDpAsState(
        targetValue = if (isSidebarVisible) lastKnownStatusBarHeightDp else 0.dp,
        animationSpec = if (reducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            tween(
                durationMillis = if (isSidebarVisible) BigNotesMotion.BASE_MS else BigNotesMotion.FAST_MS,
                easing = BigNotesMotion.EaseSettle
            )
        },
        label = "statusBarHeight"
    )
    val animatedStatusBarDp = animatedStatusBarDpRaw.coerceAtLeast(0.dp)

    val animatedTopOffsetPx = with(density) { animatedStatusBarDp.toPx() }

    val savedDockEdgeName = remember(prefs) {
        prefs.getString("floating_toolbar_edge", DockEdge.TOP.name) ?: DockEdge.TOP.name
    }
    val savedDockEdge = remember(savedDockEdgeName) {
        try { DockEdge.valueOf(savedDockEdgeName) } catch (_: Exception) { DockEdge.TOP }
    }
    val savedPosFraction = remember(prefs) {
        prefs.getFloat("floating_toolbar_pos_fraction", 0.5f)
    }
    val savedIsCollapsed = remember(prefs) {
        prefs.getBoolean("floating_toolbar_collapsed", false)
    }
    var activeRailEdge by remember { mutableStateOf(savedDockEdge) }
    var activeRailThicknessDp by remember { mutableStateOf(50.dp) }
    val statusBarBottomPx = with(density) { AcTokens.StatusBarHeight.toPx() }
    // Toolbar is floating (never attached), so canvas viewport offsets only account for docked sidebar + top header
    val canvasViewOffsetX = animatedSidebarWidthPx
    val canvasViewOffsetY = maxOf(animatedTopOffsetPx, headerBottomPx)
    val isActivelySaving by autoSaveCoordinator.isActivelySaving.collectAsState()
    val isSavingNow = isBackupInProgress || isActivelySaving

    val toggleGridShortcut: () -> Unit = {
        val next = gridConfig.copy(enabled = !gridConfig.enabled)
        gridConfig = next
        canvasView?.gridConfig = next
        prefs.edit().putBoolean("grid_enabled", next.enabled).apply()
        toastController.show(if (next.enabled) "GRID // ${next.style.displayName.uppercase()}" else "GRID // OFF")
    }

    val openExportForCurrent: () -> Unit = {
        if (currentNote != null) {
            exportTargetNote = currentNote
            showExportDialog = true
        } else {
            toastController.show("NO ACTIVE NOTE // EXPORT UNAVAILABLE", error = true)
        }
    }

    val commandItems = if (!showCommandPalette) {
        emptyList()
    } else {
        remember(
            folders, allNotes, activeTool, isSidebarVisible, isFoldersVisible,
            gridConfig, showPageSeparators, themeConfig.isDark, canUndo, canRedo, isCanvasEnabled
        ) {
            val list = mutableListOf<CommandPaletteItem>()
            list += CommandPaletteItem("act_new_note", "Actions", "New Note", "Create note in active folder", Icons.AutoMirrored.Filled.NoteAdd, "⌘N") { createNewNote() }
            list += CommandPaletteItem("act_new_folder", "Actions", "New Folder", "Create workspace folder", Icons.Default.CreateNewFolder) { createNewFolder() }
            if (isCanvasEnabled) {
                if (canUndo) {
                    list += CommandPaletteItem("act_undo", "Actions", "Undo", null, Icons.AutoMirrored.Filled.Undo, "⌘Z") { canvasView?.undo() }
                }
                if (canRedo) {
                    list += CommandPaletteItem("act_redo", "Actions", "Redo", null, Icons.AutoMirrored.Filled.Redo, "⇧⌘Z") { canvasView?.redo() }
                }
                list += CommandPaletteItem("act_img", "Actions", "Insert Image", "Attach photo to canvas", Icons.Default.AddPhotoAlternate) {
                    pendingPhotoNoteId = currentActiveNoteId
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                list += CommandPaletteItem("act_zoom_reset", "Actions", "Reset Zoom (100%)", null, Icons.Default.ZoomOutMap, "⌘0") { canvasView?.resetZoom() }
                list += CommandPaletteItem("act_export", "Actions", "Export Note (PDF / Markdown)", null, Icons.Default.IosShare, "⌘E") { openExportForCurrent() }
            }
            list += CommandPaletteItem("tool_ink", "Tools", "Fountain Pen", "Wet ink with capillary bleed", CustomIcons.FountainPen, "1") { activeTool = ActiveTool.FOUNTAIN_PEN; canvasView?.activeTool = ActiveTool.FOUNTAIN_PEN }
            list += CommandPaletteItem("tool_pencil", "Tools", "Pencil", "Textured graphite", CustomIcons.Pencil, "2") { activeTool = ActiveTool.PENCIL; canvasView?.activeTool = ActiveTool.PENCIL }
            list += CommandPaletteItem("tool_hl", "Tools", "Highlighter", "Broad chisel tint", CustomIcons.Highlighter, "3") { activeTool = ActiveTool.HIGHLIGHTER; canvasView?.activeTool = ActiveTool.HIGHLIGHTER }
            list += CommandPaletteItem("tool_eraser", "Tools", "Precision Eraser", "Partial stroke erase", Icons.Default.AutoFixNormal, "E") { activeTool = ActiveTool.PRECISION_ERASER; canvasView?.activeTool = ActiveTool.PRECISION_ERASER }
            list += CommandPaletteItem("tool_strk_eraser", "Tools", "Whole-Stroke Eraser", "Delete touched stroke", Icons.Default.DeleteSweep) { activeTool = ActiveTool.WHOLE_STROKE_ERASER; canvasView?.activeTool = ActiveTool.WHOLE_STROKE_ERASER }
            list += CommandPaletteItem("tool_lasso", "Tools", "Lasso Selection", "Move, copy text, solve math", Icons.Default.Gesture, "L") { activeTool = ActiveTool.LASSO; canvasView?.activeTool = ActiveTool.LASSO }
            list += CommandPaletteItem("view_sidebar", "View", if (isSidebarVisible) "Hide Sidebar" else "Show Sidebar", null, Icons.AutoMirrored.Filled.ViewSidebar, "⌘B") { onToggleSidebar() }
            list += CommandPaletteItem("view_folders", "View", if (isFoldersVisible) "Hide Folders Column" else "Show Folders Column", null, Icons.Default.FolderOpen) {
                val next = !isFoldersVisible
                isFoldersVisible = next
                prefs.edit().putBoolean("is_folders_visible", next).apply()
            }
            list += CommandPaletteItem("view_grid", "View", if (gridConfig.enabled) "Hide Dot Grid" else "Show Dot Grid", "Toggle warm dot-matrix background", Icons.Default.GridOn, "G") { toggleGridShortcut() }
            list += CommandPaletteItem("view_sep", "View", if (showPageSeparators) "Hide Page Separators" else "Show Page Separators", null, Icons.Default.HorizontalRule) {
                val next = !showPageSeparators
                showPageSeparators = next
                canvasView?.showPageSeparators = next
                prefs.edit().putBoolean("show_page_separators", next).apply()
            }
            list += CommandPaletteItem(
                "view_theme",
                "View",
                if (themeConfig.isDark) "Switch to Alabaster Stone (Light)" else "Switch to Warm Charcoal (Dark)",
                "Dual-mode tonal theme",
                if (themeConfig.isDark) Icons.Default.LightMode else Icons.Default.DarkMode
            ) {
                onThemeConfigChange(themeConfig.copy(isDark = !themeConfig.isDark))
            }
            list += CommandPaletteItem("cfg_settings", "Settings", "Open Settings", "Pen, ink, grid, gestures & backup", Icons.Default.Settings, "⌘,") {
                activeSettingsCategory = null
                showSettingsDialog = true
            }
            if (backupFolderUriString != null) {
                list += CommandPaletteItem("cfg_timeline", "Settings", "Backup Timeline", "Inspect & restore snapshots", Icons.Default.Restore) {
                    showTimelineDialog = true
                }
            }
            allNotes.take(40).forEach { note ->
                val fName = folders.find { it.id == note.folderId }?.name ?: "Folder"
                list += CommandPaletteItem(
                    id = "note_${note.id}",
                    group = "Notes",
                    title = note.title,
                    subtitle = fName.uppercase(),
                    icon = Icons.Default.Description,
                    keywords = "open jump note $fName"
                ) {
                    if (folders.any { it.id == note.folderId }) {
                        flushSaveNow(activeCanvasNote?.id)
                        activeCanvasNote?.id?.let { cid ->
                            canvasView?.let { v ->
                                noteStrokes[cid] = v.renderer.getCommittedStrokes()
                                noteImages[cid] = v.getImages()
                            }
                        }
                        selectedFolderId = note.folderId
                        selectedNoteId = note.id
                    }
                }
            }
            list
        }
    }

    val activeNotePageCount = remember(
        currentNote?.id, currentNote?.strokeCount, currentNote?.maxY,
        selectedPdfPageFormat, selectedPdfMargin, noteStrokes.size
    ) {
        val note = currentNote ?: return@remember 1
        val inMem = noteStrokes[note.id]
        if (inMem != null && inMem.isNotEmpty()) {
            app.goodboy13.bignotes.core.export.PdfPagePaginator.paginate(inMem, selectedPdfPageFormat, marginPt = selectedPdfMargin.marginPt).size
        } else {
            val worldH = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(selectedPdfPageFormat, selectedPdfMargin.marginPt)
            if (note.maxY <= 0f || note.strokeCount == 0) 1 else kotlin.math.max(1, kotlin.math.ceil(note.maxY / worldH).toInt())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val mod = event.isCtrlPressed || event.isMetaPressed
                if (event.key == Key.Escape && showCommandPalette) {
                    showCommandPalette = false
                    return@onPreviewKeyEvent true
                }
                if (mod) {
                    when (event.key) {
                        Key.K -> { showCommandPalette = !showCommandPalette; true }
                        Key.B -> { onToggleSidebar(); true }
                        Key.Z -> {
                            if (isCanvasEnabled) {
                                if (event.isShiftPressed) canvasView?.redo() else canvasView?.undo()
                            }
                            true
                        }
                        Key.Y -> { if (isCanvasEnabled) canvasView?.redo(); true }
                        Key.N -> { createNewNote(); true }
                        Key.Comma -> { activeSettingsCategory = null; showSettingsDialog = true; true }
                        Key.E -> { openExportForCurrent(); true }
                        Key.Zero -> { if (isCanvasEnabled) canvasView?.resetZoom(); true }
                        else -> false
                    }
                } else false
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || showCommandPalette || showSettingsDialog || showExportDialog || showTimelineDialog) {
                    return@onKeyEvent false
                }
                when (event.key) {
                    Key.One -> { activeTool = ActiveTool.FOUNTAIN_PEN; canvasView?.activeTool = ActiveTool.FOUNTAIN_PEN; true }
                    Key.Two -> { activeTool = ActiveTool.PENCIL; canvasView?.activeTool = ActiveTool.PENCIL; true }
                    Key.Three -> { activeTool = ActiveTool.HIGHLIGHTER; canvasView?.activeTool = ActiveTool.HIGHLIGHTER; true }
                    Key.E -> { activeTool = ActiveTool.PRECISION_ERASER; canvasView?.activeTool = ActiveTool.PRECISION_ERASER; true }
                    Key.L -> { activeTool = ActiveTool.LASSO; canvasView?.activeTool = ActiveTool.LASSO; true }
                    Key.G -> { toggleGridShortcut(); true }
                    else -> false
                }
            }
    ) {
        // 1. Permanent Full-Screen Canvas Engine (SurfaceView NEVER resizes, NEVER reallocates -> ZERO flicker!)
        BigNotesCanvasView(
            activeTool = activeTool,
            strokeSize = strokeSize,
            eraserRadius = eraserRadius,
            holdToEraseEnabled = holdToEraseEnabled,
            holdToEraseDelayMs = holdToEraseDelayMs,
            hoverCursorEnabled = hoverCursorEnabled,
            hoverCursorOrientation = hoverCursorOrientation,
            basePageWidth = CANONICAL_PAGE_WIDTH,
            viewOffsetX = canvasViewOffsetX,
            viewOffsetY = canvasViewOffsetY,
            bezierConfig = pressureBezierConfig,
            velocityBezierConfig = velocityBezierConfig,
            strokeStabilizationEnabled = strokeStabilizationEnabled,
            strokeStabilizationLevel = strokeStabilizationLevel,
            motionPredictionEnabled = motionPredictionEnabled,
            pageFormat = selectedPdfPageFormat,
            margin = selectedPdfMargin,
            showPageSeparators = showPageSeparators,
            inkBleedConfig = inkBleedConfig,
            isCanvasEnabled = isCanvasEnabled,
            hasFolders = canvasSession !is CanvasSessionState.NoFolders,
            onAddNote = createNewNote,
            onAddFolder = createNewFolder,
            onUndoRedoStateChanged = { undo, redo ->
                canUndo = undo
                canRedo = redo
            },
            onZoomChanged = { zoom ->
                val pct = (zoom * 100f).roundToInt()
                if (zoomPercent != pct) {
                    zoomPercent = pct
                }
            },
            onCanvasBound = { boundView ->
                canvasView = boundView
                boundView.renderer.currentTone = when (activeTool) {
                    ActiveTool.FOUNTAIN_PEN -> PencilTone.INK_BLACK
                    ActiveTool.HIGHLIGHTER -> PencilTone.LIGHT
                    else -> PencilTone.SOFT
                }
                boundView.paperColor = PaperColor.forTheme(themeConfig.isDark)
                boundView.isDarkMode = themeConfig.isDark
                val activePalette = if (activeTool == ActiveTool.HIGHLIGHTER) {
                    InkPalette.getHighlighterColors()
                } else {
                    InkPalette.getColors()
                }
                val chosenIndex = if (activeTool == ActiveTool.HIGHLIGHTER) selectedHighlighterColorIndex else selectedColorIndex
                val activeColor = activePalette.getOrElse(chosenIndex) { activePalette[0] }
                boundView.renderer.currentColorRgb = activeColor.colorRgb
                boundView.renderer.currentPaletteIndex = activeColor.slotIndex
                boundView.renderer.currentBaseWidth = strokeSize
                boundView.renderer.basePageWidth = CANONICAL_PAGE_WIDTH
                boundView.renderer.viewOffsetX = canvasViewOffsetX
                boundView.renderer.viewOffsetY = canvasViewOffsetY
                boundView.renderer.showPageSeparators = showPageSeparators
                boundView.gridConfig = gridConfig
                boundView.strictStylusMode = strictStylusMode
                boundView.multiFingerGesturesEnabled = multiFingerGesturesEnabled
                boundView.shapeSnappingEnabled = shapeSnappingEnabled
                boundView.shapeSnapDelayMs = shapeSnapDelayMs
                boundView.holdToEraseEnabled = holdToEraseEnabled
                boundView.holdToEraseDelayMs = holdToEraseDelayMs
                boundView.eraserRadius = eraserRadius
                boundView.renderer.inkBleedConfig = inkBleedConfig

                boundView.worldPageHeight = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(selectedPdfPageFormat, selectedPdfMargin.marginPt)
            },
            onStrokesChanged = { strokes ->
                val activeId = currentActiveNoteId ?: return@BigNotesCanvasView
                if (noteStorageManager.isNoteDeleted(activeId)) return@BigNotesCanvasView
                noteStrokes[activeId] = strokes
                dirtyNoteIds.add(activeId)
                contentEditVersion.incrementAndGet()
                hasUnsavedChangesSinceLastSnapshot = true
                autoSaveCoordinator.markDirty(activeId)
            },
            onImagesChanged = { imgs ->
                val activeId = currentActiveNoteId ?: return@BigNotesCanvasView
                if (noteStorageManager.isNoteDeleted(activeId)) return@BigNotesCanvasView
                if (noteImages[activeId] == imgs) return@BigNotesCanvasView
                noteImages[activeId] = imgs
                dirtyNoteIds.add(activeId)
                contentEditVersion.incrementAndGet()
                hasUnsavedChangesSinceLastSnapshot = true
                captureSaveSnapshot(activeId)
                autoSaveCoordinator.markDirty(activeId)
            },
            onPenContactChanged = { down ->
                val activeId = (canvasSession as? CanvasSessionState.ActiveNote)?.note?.id ?: return@BigNotesCanvasView
                autoSaveCoordinator.onPenContactChanged(down, activeId)
            },
            selectedImage = selectedCanvasImage,
            onSelectedImageChange = { selectedCanvasImage = it },
            activeSearchHit = activeSearchHit,
            onDismissSearchHit = { activeSearchHit = null },
            onCopySelectedStrokesAsText = { strokes ->
                val noteId = (canvasSession as? CanvasSessionState.ActiveNote)?.note?.id
                if (noteId != null && strokes.isNotEmpty()) {
                    coroutineScope.launch {
                        val text = handwritingSearchManager.getTextForStrokes(noteId, strokes)
                        if (text.isNotBlank()) {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("Handwritten Note", text)
                            clipboard.setPrimaryClip(clip)
                            toastController.show("COPIED // \"$text\"")
                        } else {
                            toastController.show("NO TEXT RECOGNIZED")
                        }
                    }
                }
            },
            onSolveMathSelectedStrokes = { strokes ->
                val noteId = (canvasSession as? CanvasSessionState.ActiveNote)?.note?.id
                if (noteId != null && strokes.isNotEmpty()) {
                    coroutineScope.launch {
                        val rawText = SpatialMathParser.parseAndRecognize(strokes) { subStrokes ->
                            handwritingSearchManager.recognizeStrokesDirect(subStrokes)
                                .ifBlank {
                                    if (noteId != null) handwritingSearchManager.getTextForStrokes(noteId, subStrokes) else ""
                                }
                        }

                        if (rawText.isBlank()) {
                            toastController.show("NO HANDWRITING RECOGNIZED")
                            return@launch
                        }

                        val normalized = MathNormalizer.normalize(rawText)
                        if (normalized.isBlank()) {
                            toastController.show("NO MATH IN \"$rawText\"")
                            return@launch
                        }

                        val mathResult = MathEvaluator.evaluate(normalized)

                        var minX = Float.MAX_VALUE
                        var minY = Float.MAX_VALUE
                        var maxX = -Float.MAX_VALUE
                        var maxY = -Float.MAX_VALUE
                        for (s in strokes) {
                            minX = minOf(minX, s.minX)
                            minY = minOf(minY, s.minY)
                            maxX = maxOf(maxX, s.maxX)
                            maxY = maxOf(maxY, s.maxY)
                        }
                        val worldBounds = android.graphics.RectF(minX, minY, maxX, maxY)

                        activeMathOverlayState = if (currentActiveNoteId == noteId) {
                            MathOverlayState(
                                noteId = noteId,
                                expression = normalized,
                                result = mathResult,
                                worldBounds = worldBounds,
                                sourceStrokes = strokes
                            )
                        } else {
                            activeMathOverlayState
                        }
                    }
                }
            },
            mathOverlayState = activeMathOverlayState,
            onInsertMathAnswer = {
                val activeNoteId = (canvasSession as? CanvasSessionState.ActiveNote)?.note?.id ?: return@BigNotesCanvasView
                val overlay = activeMathOverlayState
                if (overlay != null && overlay.noteId == activeNoteId && overlay.result is MathResult.Success && overlay.sourceStrokes.isNotEmpty()) {
                    val sampleStroke = overlay.sourceStrokes.first()
                    val tone = sampleStroke.tone
                    val colorRgb = sampleStroke.colorRgb
                    val isInk = sampleStroke.isInk
                    val baseWidth = sampleStroke.baseWidth

                    val bounds = overlay.worldBounds
                    val height = (bounds.bottom - bounds.top).coerceIn(24f, 120f)
                    val centerY = (bounds.top + bounds.bottom) * 0.5f

                    val insertText = if (overlay.expression.endsWith("=")) " ${overlay.result.formattedResult}" else " = ${overlay.result.formattedResult}"
                    val startX = bounds.right + height * 0.25f

                    val generatedStrokes = VectorStrokeFont.generateStrokesForText(
                        text = insertText,
                        startX = startX,
                        centerY = centerY,
                        targetHeight = height,
                        baseWidth = baseWidth,
                        tone = tone,
                        colorRgb = colorRgb,
                        isInk = isInk
                    )

                    canvasView?.insertStrokes(generatedStrokes, selectAfterAdd = false)
                    activeMathOverlayState = null
                    toastController.show("INSERTED // $insertText")
                }
            },
            onCopyMathAnswer = {
                val overlay = activeMathOverlayState
                if (overlay != null && overlay.result is MathResult.Success) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText("Math Result", overlay.result.formattedResult)
                    clipboard.setPrimaryClip(clip)
                    toastController.show("COPIED // ${overlay.result.formattedResult}")
                }
            },
            onDismissMathOverlay = {
                activeMathOverlayState = null
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Strictly Docked Top Header Chrome Bar (full-span, 1dp bottom hairline)
        FloatingNoteHeader(
            isSidebarVisible = isSidebarVisible,
            onToggleSidebar = onToggleSidebar,
            folderTitle = currentFolder?.name ?: "No Folders",
            noteTitle = currentNote?.title ?: if (canvasSession is CanvasSessionState.NoFolders) "Create folder first" else "No Note",
            onRenameCurrentNote = if (currentNote != null) {
                { newTitle ->
                    val targetId = currentNote.id
                    if (!noteStorageManager.isNoteDeleted(targetId)) {
                        workspaceMutationVersion.incrementAndGet()
                        contentEditVersion.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val updated = currentNote.copy(title = newTitle, updatedAt = now)
                        pendingSaveSnapshots.computeIfPresent(targetId) { _, snap ->
                            snap.copy(note = snap.note.copy(title = newTitle, updatedAt = now))
                        }
                        allNotes = allNotes.map { note ->
                            if (note.id == targetId) updated else note
                        }
                        AppBackgroundScope.io.launch {
                            noteStorageManager.renameNoteMetadata(targetId, newTitle, now)
                        }
                        hasUnsavedChangesSinceLastSnapshot = true
                    }
                }
            } else null,
            isDarkMode = themeConfig.isDark,
            onToggleDarkMode = {
                onThemeConfigChange(themeConfig.copy(isDark = !themeConfig.isDark))
            },
            onOpenCommandPalette = { showCommandPalette = true },
            onOpenExport = if (currentNote != null) openExportForCurrent else null,
            onOpenSettings = {
                activeSettingsCategory = null
                showSettingsDialog = true
            },
            isSaving = isSavingNow,
            sidebarOffsetDp = effectiveChromeSidebarOffsetDp,
            statusBarHeightDp = animatedStatusBarDp,
            onBoundsMeasured = { right, bottom ->
                headerRightPx = right
                headerBottomPx = bottom
            }
        )

        // 3. Strictly Docked Edge Tool Rail with Stacked CAD Labels & Live Tuning Popover
        val isHighlighterActive = activeTool == ActiveTool.HIGHLIGHTER
        val rawPalette = if (isHighlighterActive) {
            InkPalette.getHighlighterColors()
        } else {
            InkPalette.getColors()
        }
        val displayPalette = remember(rawPalette, themeConfig.isDark) {
            if (themeConfig.isDark) {
                rawPalette.map { item ->
                    val c = item.color
                    item.copy(color = Color(1f - c.red, 1f - c.green, 1f - c.blue, c.alpha))
                }
            } else {
                rawPalette
            }
        }
        val currentColorIndex = if (isHighlighterActive) selectedHighlighterColorIndex else selectedColorIndex

        FloatingNoteToolbar(
            activeTool = activeTool,
            onToolChange = { tool ->
                activeTool = tool
                canvasView?.let { view ->
                    view.activeTool = tool
                    if (tool == ActiveTool.HIGHLIGHTER) {
                        view.renderer.currentTone = PencilTone.LIGHT
                        val hlPalette = InkPalette.getHighlighterColors()
                        val chosen = hlPalette.getOrElse(selectedHighlighterColorIndex) { hlPalette[0] }
                        view.renderer.currentColorRgb = chosen.colorRgb
                        view.renderer.currentPaletteIndex = chosen.slotIndex
                    } else if (tool == ActiveTool.FOUNTAIN_PEN) {
                        view.renderer.currentTone = PencilTone.INK_BLACK
                        val inkPalette = InkPalette.getColors()
                        val chosen = inkPalette.getOrElse(selectedColorIndex) { inkPalette[0] }
                        view.renderer.currentColorRgb = chosen.colorRgb
                        view.renderer.currentPaletteIndex = chosen.slotIndex
                    } else if (tool == ActiveTool.PENCIL) {
                        view.renderer.currentTone = PencilTone.SOFT
                        val inkPalette = InkPalette.getColors()
                        val chosen = inkPalette.getOrElse(selectedColorIndex) { inkPalette[0] }
                        view.renderer.currentColorRgb = chosen.colorRgb
                        view.renderer.currentPaletteIndex = chosen.slotIndex
                    }
                }
            },
            strokeSize = strokeSize,
            onStrokeSizeChange = { newSize ->
                strokeSize = newSize
                canvasView?.renderer?.currentBaseWidth = newSize
                prefs.edit().putFloat("stroke_size", newSize).apply()
            },
            eraserRadius = eraserRadius,
            onEraserRadiusChange = { newRadius ->
                eraserRadius = newRadius
                canvasView?.eraserRadius = newRadius
                prefs.edit().putFloat("eraser_radius", newRadius).apply()
            },
            paletteColors = displayPalette,
            selectedColorIndex = currentColorIndex,
            onColorSelect = { idx ->
                if (activeTool == ActiveTool.HIGHLIGHTER) {
                    val safeIdx = idx.coerceIn(0, 2)
                    selectedHighlighterColorIndex = safeIdx
                    prefs.edit().putInt("selected_highlighter_color_idx", safeIdx).apply()
                    val hlPalette = InkPalette.getHighlighterColors()
                    val chosen = hlPalette.getOrElse(safeIdx) { hlPalette[0] }
                    canvasView?.let { view ->
                        view.renderer.currentColorRgb = chosen.colorRgb
                        view.renderer.currentPaletteIndex = chosen.slotIndex
                    }
                } else {
                    val safeIdx = idx.coerceIn(0, 5)
                    selectedColorIndex = safeIdx
                    prefs.edit().putInt("selected_color_idx", safeIdx).apply()
                    val inkPalette = InkPalette.getColors()
                    val chosen = inkPalette.getOrElse(safeIdx) { inkPalette[0] }
                    canvasView?.let { view ->
                        view.renderer.currentColorRgb = chosen.colorRgb
                        view.renderer.currentPaletteIndex = chosen.slotIndex
                    }
                }
            },
            canUndo = isCanvasEnabled && canUndo,
            canRedo = isCanvasEnabled && canRedo,
            onUndo = { if (isCanvasEnabled) canvasView?.undo() },
            onRedo = { if (isCanvasEnabled) canvasView?.redo() },
            onResetZoom = if (isCanvasEnabled) { { canvasView?.resetZoom() } } else null,
            onInsertImage = if (isCanvasEnabled) {
                {
                    pendingPhotoNoteId = currentActiveNoteId
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            } else null,
            initialDockEdge = savedDockEdge,
            initialPosFraction = savedPosFraction,
            initialIsCollapsed = savedIsCollapsed,
            onDockStateChanged = { edge, fraction, collapsed ->
                prefs.edit()
                    .putString("floating_toolbar_edge", edge.name)
                    .putFloat("floating_toolbar_pos_fraction", fraction)
                    .putBoolean("floating_toolbar_collapsed", collapsed)
                    .apply()
            },
            sidebarOffsetPx = effectiveChromeSidebarOffsetPx,
            statusBarHeightPx = animatedTopOffsetPx,
            headerReservedRightPx = headerRightPx,
            headerReservedBottomPx = headerBottomPx,
            bottomBarHeightPx = statusBarBottomPx,
            onRailThicknessChanged = { edge, thickness ->
                activeRailEdge = edge
                activeRailThicknessDp = thickness
            },
            inkBleedConfig = inkBleedConfig,
            onInkBleedConfigChange = { newConfig ->
                val clamped = newConfig.clamped()
                inkBleedConfig = clamped
                canvasView?.inkBleedConfig = clamped
                prefs.edit().putString("ink_bleed_config_json", clamped.toJsonString()).apply()
            },
            strokeStabilizationEnabled = strokeStabilizationEnabled,
            onStrokeStabilizationEnabledChange = { enabled ->
                strokeStabilizationEnabled = enabled
                canvasView?.strokeStabilizationEnabled = enabled
                prefs.edit().putBoolean("stroke_stabilization_enabled", enabled).apply()
            },
            strokeStabilizationLevel = strokeStabilizationLevel,
            onStrokeStabilizationLevelChange = { level ->
                strokeStabilizationLevel = level
                canvasView?.strokeStabilizationLevel = level
                prefs.edit().putFloat("stroke_stabilization_level", level).apply()
            },
            motionPredictionEnabled = motionPredictionEnabled,
            onMotionPredictionEnabledChange = { enabled ->
                motionPredictionEnabled = enabled
                canvasView?.motionPredictionEnabled = enabled
                prefs.edit().putBoolean("motion_prediction_enabled", enabled).apply()
            },
            pressureBezier = pressureBezierConfig,
            onPressureBezierChange = { newCurve ->
                pressureBezierConfig = newCurve
                prefs.edit()
                    .putFloat("pressure_cp1x", newCurve.cp1x)
                    .putFloat("pressure_cp1y", newCurve.cp1y)
                    .putFloat("pressure_cp2x", newCurve.cp2x)
                    .putFloat("pressure_cp2y", newCurve.cp2y)
                    .apply()
            },
            velocityBezier = velocityBezierConfig,
            onVelocityBezierChange = { newCurve ->
                velocityBezierConfig = newCurve
                prefs.edit()
                    .putFloat("velocity_cp1x", newCurve.cp1x)
                    .putFloat("velocity_cp1y", newCurve.cp1y)
                    .putFloat("velocity_cp2x", newCurve.cp2x)
                    .putFloat("velocity_cp2y", newCurve.cp2y)
                    .apply()
            },
            onOpenPenSettings = {
                activeSettingsCategory = SettingsCategory.PEN_STYLUS
                showSettingsDialog = true
            }
        )

        // 3.5. Strictly Docked Bottom Telemetry Status Bar HUD
        DockedStatusBar(
            activeTool = activeTool,
            strokeSize = strokeSize,
            eraserRadius = eraserRadius,
            gridConfig = gridConfig,
            zoomScale = zoomPercent / 100f,
            pageCount = activeNotePageCount,
            isDarkMode = themeConfig.isDark,
            isSaving = isSavingNow,
            isCanvasEnabled = isCanvasEnabled,
            onResetZoom = if (isCanvasEnabled) { { canvasView?.resetZoom() } } else null,
            onToggleGrid = toggleGridShortcut,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = effectiveChromeSidebarOffsetDp.coerceAtLeast(0.dp))
        )

        // Dual Sidebar Docked Panel (zero floating corners, 1dp hairline boundary)
        if (!pushCanvasChrome && isSidebarVisible) {
            BackHandler(
                enabled = !showSettingsDialog && !showTimelineDialog && !showExportDialog && !showCommandPalette
            ) {
                onToggleSidebar()
            }
        }
        if (drawerProgress > 0.001f) {
            if (!pushCanvasChrome) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (isSidebarVisible) onToggleSidebar()
                        }
                )
            }
            DualSidebarContainer(
                isVisible = true,
                folders = folders,
                selectedFolderId = activeCanvasFolder?.id,
                notes = currentNotes,
                selectedNoteId = activeCanvasNote?.id,
                sortOrder = noteSortOrder,
                onSortOrderChange = { newOrder ->
                    noteSortOrder = newOrder
                    prefs.edit().putString("note_sort_order", newOrder.name).apply()
                },
                onFolderSelect = { folderId ->
                    if (folders.any { it.id == folderId }) {
                        flushSaveNow(activeCanvasNote?.id)
                        activeCanvasNote?.id?.let { currentId ->
                            canvasView?.let { v ->
                                noteStrokes[currentId] = v.renderer.getCommittedStrokes()
                                noteImages[currentId] = v.getImages()
                            }
                        }
                        selectedFolderId = folderId
                        val topmostNote = allNotes.filter { it.folderId == folderId }.sortedWithOrder(noteSortOrder).firstOrNull()
                        selectedNoteId = topmostNote?.id
                    }
                },
                onFolderDelete = { folderId ->
                    val notesToDelete = allNotes.filter { it.folderId == folderId }
                    val deletedIds = notesToDelete.map { it.id }.toSet()
                    notesToDelete.forEach {
                        noteStorageManager.markNoteDeleted(it.id)
                        autoSaveCoordinator.cancel(it.id)
                        dirtyNoteIds.remove(it.id)
                        pendingSaveSnapshots.remove(it.id)
                        noteStrokes.remove(it.id)
                        noteImages.remove(it.id)
                    }
                    contentEditVersion.incrementAndGet()
                    if (deletedIds.isNotEmpty()) {
                        searchHits = searchHits.filterKeys { !deletedIds.contains(it) }
                        if (activeSearchHit?.noteId in deletedIds) {
                            activeSearchHit = null
                        }
                        if (activeMathOverlayState?.noteId in deletedIds) {
                            activeMathOverlayState = null
                        }
                    }
                    AppBackgroundScope.io.launch {
                        deletedIds.forEach { noteStorageManager.deleteNote(it) }
                        handwritingSearchManager.deleteFolder(folderId, deletedIds)
                    }
                    val remainingFolders = folders.filter { it.id != folderId }
                    val remainingNotes = allNotes.filter { it.folderId != folderId }
                    persistFolders(remainingFolders)
                    allNotes = remainingNotes
                    if (selectedFolderId == folderId || remainingFolders.none { it.id == selectedFolderId }) {
                        val nextFolderId = remainingFolders.firstOrNull()?.id
                        selectedFolderId = nextFolderId
                        selectedNoteId = if (nextFolderId != null) {
                            remainingNotes.filter { it.folderId == nextFolderId }.sortedWithOrder(noteSortOrder).firstOrNull()?.id
                        } else null
                    }
                    hasUnsavedChangesSinceLastSnapshot = true
                },
                onFolderRename = { folderId, newName ->
                    persistFolders(
                        folders.map { folder ->
                            if (folder.id == folderId) folder.copy(name = newName) else folder
                        }
                    )
                    hasUnsavedChangesSinceLastSnapshot = true
                },
                onNoteSelect = { noteId ->
                    val targetNote = allNotes.find { it.id == noteId }
                    if (targetNote != null && folders.any { it.id == targetNote.folderId }) {
                        flushSaveNow(activeCanvasNote?.id)
                        activeCanvasNote?.id?.let { currentId ->
                            canvasView?.let { v ->
                                val currentStrokes = v.renderer.getCommittedStrokes()
                                noteStrokes[currentId] = currentStrokes
                                noteImages[currentId] = v.getImages()
                            }
                        }
                        selectedFolderId = targetNote.folderId
                        selectedNoteId = targetNote.id
                        val hit = searchHits[noteId]?.firstOrNull()
                        activeSearchHit = hit
                    }
                },
                onNoteDelete = { noteId ->
                    workspaceMutationVersion.incrementAndGet()
                    contentEditVersion.incrementAndGet()
                    noteStorageManager.markNoteDeleted(noteId)
                    autoSaveCoordinator.cancel(noteId)
                    dirtyNoteIds.remove(noteId)
                    pendingSaveSnapshots.remove(noteId)
                    noteStrokes.remove(noteId)
                    noteImages.remove(noteId)
                    searchHits = searchHits.filterKeys { it != noteId }
                    if (activeSearchHit?.noteId == noteId) {
                        activeSearchHit = null
                    }
                    if (activeMathOverlayState?.noteId == noteId) {
                        activeMathOverlayState = null
                    }
                    AppBackgroundScope.io.launch {
                        noteStorageManager.deleteNote(noteId)
                        handwritingSearchManager.deleteNote(noteId)
                    }
                    val deletedNote = allNotes.find { it.id == noteId }
                    allNotes = allNotes.filter { it.id != noteId }
                    if (selectedNoteId == noteId) {
                        val remainingInFolder = allNotes.filter { it.folderId == selectedFolderId }.sortedWithOrder(noteSortOrder)
                        selectedNoteId = remainingInFolder.firstOrNull()?.id
                    }
                    if (deletedNote != null) {
                        folders = folders.map { folder ->
                            if (folder.id == deletedNote.folderId && folder.noteCount > 0) {
                                folder.copy(noteCount = folder.noteCount - 1)
                            } else folder
                        }
                    }
                    hasUnsavedChangesSinceLastSnapshot = true
                },
                onNoteRename = { noteId, newTitle ->
                    if (!noteStorageManager.isNoteDeleted(noteId)) {
                        workspaceMutationVersion.incrementAndGet()
                        contentEditVersion.incrementAndGet()
                        val now = System.currentTimeMillis()
                        pendingSaveSnapshots.computeIfPresent(noteId) { _, snap ->
                            snap.copy(note = snap.note.copy(title = newTitle, updatedAt = now))
                        }
                        allNotes = allNotes.map { note ->
                            if (note.id == noteId) note.copy(title = newTitle, updatedAt = now) else note
                        }
                        AppBackgroundScope.io.launch {
                            noteStorageManager.renameNoteMetadata(noteId, newTitle, now)
                        }
                        hasUnsavedChangesSinceLastSnapshot = true
                    }
                },
                onNoteExportPdf = { note ->
                    exportTargetNote = note
                    showExportDialog = true
                },
                onAddFolder = createNewFolder,
                onAddNote = createNewNote,
                isFoldersVisible = isFoldersVisible,
                onToggleFoldersVisible = {
                    val next = !isFoldersVisible
                    isFoldersVisible = next
                    prefs.edit().putBoolean("is_folders_visible", next).apply()
                },
                onCloseSidebar = if (!pushCanvasChrome) onToggleSidebar else null,
                onOpenSettings = {
                    activeSettingsCategory = null
                    showSettingsDialog = true
                },
                isDarkMode = themeConfig.isDark,
                onToggleDarkMode = {
                    onThemeConfigChange(themeConfig.copy(isDark = !themeConfig.isDark))
                },
                searchHits = searchHits,
                onSearchQueryChanged = onSearchQueryChanged,
                onSearchHitSelected = { hit ->
                    activeSearchHit = hit
                },
                pageFormat = selectedPdfPageFormat,
                margin = selectedPdfMargin,
                getPageCount = { note ->
                    val inMemStrokes = noteStrokes[note.id]
                    if (inMemStrokes != null && inMemStrokes.isNotEmpty()) {
                        app.goodboy13.bignotes.core.export.PdfPagePaginator.paginate(inMemStrokes, selectedPdfPageFormat, marginPt = selectedPdfMargin.marginPt).size
                    } else {
                        val worldH = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(selectedPdfPageFormat, selectedPdfMargin.marginPt)
                        if (note.maxY <= 0f || note.strokeCount == 0) 1 else kotlin.math.max(1, kotlin.math.ceil(note.maxY / worldH).toInt())
                    }
                },
                totalNotesCount = allNotes.size,
                topOffset = animatedStatusBarDp,
                foldersProgress = foldersProgress,
                modifier = Modifier
                    .fillMaxHeight()
                    .offset {
                        IntOffset(
                            x = (-(1f - drawerProgress) * currentTotalSidebarWidthPx).roundToInt(),
                            y = 0
                        )
                    }
            )
        }

        // 4. No-Dim ⌘K Command Palette (transparent backdrop, zero blur)
        CommandPaletteOverlay(
            visible = showCommandPalette,
            items = commandItems,
            onDismiss = { showCommandPalette = false }
        )

        // 5. Bottom-Center Floating Pill Toast Host
        AcToastHost(
            controller = toastController,
            bottomPadding = AcTokens.StatusBarHeight + 14.dp
        )
    }

    // Settings & Appearance Dialog
    if (showSettingsDialog) {
        SettingsDialog(
            pressureBezier = pressureBezierConfig,
            onPressureBezierChange = { newCurve ->
                pressureBezierConfig = newCurve
                prefs.edit()
                    .putFloat("pressure_cp1x", newCurve.cp1x)
                    .putFloat("pressure_cp1y", newCurve.cp1y)
                    .putFloat("pressure_cp2x", newCurve.cp2x)
                    .putFloat("pressure_cp2y", newCurve.cp2y)
                    .apply()
            },
            velocityBezier = velocityBezierConfig,
            onVelocityBezierChange = { newCurve ->
                velocityBezierConfig = newCurve
                prefs.edit()
                    .putFloat("velocity_cp1x", newCurve.cp1x)
                    .putFloat("velocity_cp1y", newCurve.cp1y)
                    .putFloat("velocity_cp2x", newCurve.cp2x)
                    .putFloat("velocity_cp2y", newCurve.cp2y)
                    .apply()
            },
            backupFolderDisplayName = backupFolderDisplayName,
            isBackupFolderConfigured = backupFolderUriString != null,
            onSelectBackupFolder = { openBackupFolderLauncher.launch(null) },
            lastBackupTimeFormatted = formattedLastBackup,
            isBackupInProgress = isBackupInProgress,
            onBackupNow = triggerBackupNow,
            isRestoreInProgress = isRestoreInProgress,
            onRestoreClicked = { showTimelineDialog = true },
            autoBackupEnabled = autoBackupEnabled,
            onAutoBackupEnabledChange = { enabled ->
                autoBackupEnabled = enabled
                prefs.edit().putBoolean("auto_backup_enabled", enabled).apply()
            },
            showPageSeparators = showPageSeparators,
            onShowPageSeparatorsChange = { show ->
                showPageSeparators = show
                canvasView?.showPageSeparators = show
                prefs.edit().putBoolean("show_page_separators", show).apply()
            },
            selectedPageFormat = selectedPdfPageFormat,
            onPageFormatChange = { format ->
                selectedPdfPageFormat = format
                prefs.edit().putString("pdf_page_format", format.name).apply()
                canvasView?.worldPageHeight = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(format, selectedPdfMargin.marginPt)
            },
            selectedMargin = selectedPdfMargin,
            onMarginChange = { margin ->
                selectedPdfMargin = margin
                prefs.edit().putString("pdf_margin", margin.name).apply()
                canvasView?.worldPageHeight = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(selectedPdfPageFormat, margin.marginPt)
            },
            gridConfig = gridConfig,
            onGridConfigChange = { newGrid ->
                gridConfig = newGrid
                canvasView?.gridConfig = newGrid
                prefs.edit()
                    .putBoolean("grid_enabled", newGrid.enabled)
                    .putString("grid_style", newGrid.style.name)
                    .putFloat("grid_spacing", newGrid.spacingPx)
                    .putFloat("grid_opacity", newGrid.opacity)
                    .apply()
            },
            strictStylusMode = strictStylusMode,
            onStrictStylusModeChange = { mode ->
                strictStylusMode = mode
                canvasView?.strictStylusMode = mode
                prefs.edit().putBoolean("strict_stylus_mode", mode).apply()
            },
            strokeStabilizationEnabled = strokeStabilizationEnabled,
            onStrokeStabilizationEnabledChange = { enabled ->
                strokeStabilizationEnabled = enabled
                canvasView?.strokeStabilizationEnabled = enabled
                prefs.edit().putBoolean("stroke_stabilization_enabled", enabled).apply()
            },
            strokeStabilizationLevel = strokeStabilizationLevel,
            onStrokeStabilizationLevelChange = { level ->
                strokeStabilizationLevel = level
                canvasView?.strokeStabilizationLevel = level
                prefs.edit().putFloat("stroke_stabilization_level", level).apply()
            },
            motionPredictionEnabled = motionPredictionEnabled,
            onMotionPredictionEnabledChange = { enabled ->
                motionPredictionEnabled = enabled
                canvasView?.motionPredictionEnabled = enabled
                prefs.edit().putBoolean("motion_prediction_enabled", enabled).apply()
            },
            multiFingerGesturesEnabled = multiFingerGesturesEnabled,
            onMultiFingerGesturesEnabledChange = { enabled ->
                multiFingerGesturesEnabled = enabled
                canvasView?.multiFingerGesturesEnabled = enabled
                prefs.edit().putBoolean("multi_finger_gestures", enabled).apply()
            },
            shapeSnappingEnabled = shapeSnappingEnabled,
            onShapeSnappingEnabledChange = { enabled ->
                shapeSnappingEnabled = enabled
                canvasView?.shapeSnappingEnabled = enabled
                prefs.edit().putBoolean("shape_snapping_enabled", enabled).apply()
            },
            shapeSnapDelayMs = shapeSnapDelayMs,
            onShapeSnapDelayMsChange = { delay ->
                shapeSnapDelayMs = delay
                canvasView?.shapeSnapDelayMs = delay
                prefs.edit().putLong("shape_snap_delay_ms", delay).apply()
            },
            holdToEraseEnabled = holdToEraseEnabled,
            onHoldToEraseEnabledChange = { enabled ->
                holdToEraseEnabled = enabled
                canvasView?.holdToEraseEnabled = enabled
                prefs.edit().putBoolean("hold_to_erase_enabled", enabled).apply()
            },
            holdToEraseDelayMs = holdToEraseDelayMs,
            onHoldToEraseDelayMsChange = { delay ->
                holdToEraseDelayMs = delay
                canvasView?.holdToEraseDelayMs = delay
                prefs.edit().putLong("hold_to_erase_delay_ms", delay).apply()
            },
            hoverCursorEnabled = hoverCursorEnabled,
            onHoverCursorEnabledChange = { enabled ->
                hoverCursorEnabled = enabled
                prefs.edit().putBoolean("hover_cursor_enabled", enabled).apply()
            },
            hoverCursorOrientation = hoverCursorOrientation,
            onHoverCursorOrientationChange = { orientation ->
                hoverCursorOrientation = orientation
                prefs.edit().putString("hover_cursor_orientation", orientation.name).apply()
            },
            inkBleedConfig = inkBleedConfig,
            onInkBleedConfigChange = { newConfig ->
                val clamped = newConfig.clamped()
                inkBleedConfig = clamped
                canvasView?.inkBleedConfig = clamped
                prefs.edit().putString("ink_bleed_config_json", clamped.toJsonString()).apply()
            },
            modelDownloadStatus = modelDownloadStatus,
            onDownloadModel = { handwritingSearchManager.downloadModel() },
            initialCategory = activeSettingsCategory,
            onDismiss = {
                showSettingsDialog = false
                activeSettingsCategory = null
            }

        )
    }

    // Backup Timeline Dialog
    if (showTimelineDialog && backupFolderUriString != null) {
        BackupTimelineDialog(
            treeUri = Uri.parse(backupFolderUriString!!),
            onRestoreSnapshot = executeRestoreSnapshot,
            onCherryPickNote = executeCherryPickNote,
            isRestoring = isRestoreInProgress,
            onDismiss = { showTimelineDialog = false }
        )
    }

    // Export PDF Dialog
    if (showExportDialog) {
        val targetNote = exportTargetNote ?: currentNote
        val targetNoteId = targetNote?.id
        val loadedDocState by produceState<Pair<List<Stroke>, List<CanvasImage>>>(
            initialValue = Pair(
                targetNoteId?.let { noteStrokes[it] } ?: emptyList(),
                targetNoteId?.let { noteImages[it] } ?: emptyList()
            ),
            targetNoteId
        ) {
            if (targetNoteId == null) {
                value = emptyList<Stroke>() to emptyList()
            } else if (targetNoteId == selectedNoteId) {
                val strokes = canvasView?.renderer?.getCommittedStrokes()?.also {
                    noteStrokes[targetNoteId] = it
                } ?: noteStrokes[targetNoteId] ?: emptyList()
                val images = canvasView?.getImages()?.also {
                    noteImages[targetNoteId] = it
                } ?: noteImages[targetNoteId] ?: emptyList()
                value = strokes to images
            } else {
                val memStrokes = noteStrokes[targetNoteId]
                val memImages = noteImages[targetNoteId]
                if (memStrokes != null && memImages != null) {
                    value = memStrokes to memImages
                } else {
                    val doc = withContext(Dispatchers.IO) {
                        noteStorageManager.loadNote(targetNoteId)
                    }
                    val s = doc?.strokes ?: memStrokes ?: emptyList()
                    val imgs = doc?.images ?: memImages ?: emptyList()
                    noteStrokes[targetNoteId] = s
                    noteImages[targetNoteId] = imgs
                    value = s to imgs
                }
            }
        }
        val targetStrokes = loadedDocState.first

        ExportPdfDialog(
            noteTitle = targetNote?.title ?: "Note",
            strokeCount = targetStrokes.size,
            isExporting = isExporting,
            initialFormat = selectedPdfPageFormat,
            initialMargin = selectedPdfMargin,
            initialMode = selectedPdfRenderMode,
            initialIncludePageNumbers = includePdfPageNumbers,
            onFormatChanged = { format ->
                selectedPdfPageFormat = format
                prefs.edit().putString("pdf_page_format", format.name).apply()
                canvasView?.worldPageHeight = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(format, selectedPdfMargin.marginPt)
            },
            onMarginChanged = { margin ->
                selectedPdfMargin = margin
                prefs.edit().putString("pdf_margin", margin.name).apply()
                canvasView?.worldPageHeight = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(selectedPdfPageFormat, margin.marginPt)
            },
            onModeChanged = { mode ->
                selectedPdfRenderMode = mode
                prefs.edit().putString("pdf_render_mode", mode.name).apply()
            },
            onIncludePageNumbersChanged = { include ->
                includePdfPageNumbers = include
                prefs.edit().putBoolean("pdf_include_page_numbers", include).apply()
            },
            onExport = { exportOptions ->
                selectedPdfPageFormat = exportOptions.pageFormat
                selectedPdfMargin = exportOptions.margin
                selectedPdfRenderMode = exportOptions.renderMode
                includePdfPageNumbers = exportOptions.includePageNumbers
                prefs.edit()
                    .putString("pdf_page_format", exportOptions.pageFormat.name)
                    .putString("pdf_margin", exportOptions.margin.name)
                    .putString("pdf_render_mode", exportOptions.renderMode.name)
                    .putBoolean("pdf_include_page_numbers", exportOptions.includePageNumbers)
                    .apply()
                canvasView?.worldPageHeight = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(exportOptions.pageFormat, exportOptions.margin.marginPt)
                coroutineScope.launch {
                    try {
                        isExporting = true
                        val (exportStrokes, exportImages) = when {
                            targetNoteId == null -> emptyList<Stroke>() to emptyList()
                            targetNoteId == selectedNoteId -> {
                                val s = canvasView?.renderer?.getCommittedStrokes() ?: noteStrokes[targetNoteId] ?: emptyList()
                                val imgs = canvasView?.getImages() ?: noteImages[targetNoteId] ?: emptyList()
                                s to imgs
                            }
                            else -> {
                                val memS = noteStrokes[targetNoteId]
                                val memI = noteImages[targetNoteId]
                                if (memS != null && memI != null) {
                                    memS to memI
                                } else {
                                    val doc = withContext(Dispatchers.IO) {
                                        noteStorageManager.loadNote(targetNoteId)
                                    }
                                    (doc?.strokes ?: memS ?: emptyList()) to (doc?.images ?: memI ?: emptyList())
                                }
                            }
                        }
                        val targetTextBlocks = targetNoteId?.let {
                            handwritingSearchManager.getTextBlocks(it)
                        } ?: emptyList()
                        val pdfFile = PdfExporter.exportNoteToPdf(
                            context = context,
                            noteTitle = targetNote?.title ?: "Note",
                            strokes = exportStrokes,
                            options = exportOptions,
                            images = exportImages,
                            textBlocks = targetTextBlocks,
                            inkBleedConfig = inkBleedConfig
                        )
                        isExporting = false
                        showExportDialog = false
                        exportTargetNote = null

                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            pdfFile
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share PDF Note"))
                    } catch (e: Exception) {
                        e.printStackTrace()
                        isExporting = false
                        toastController.show(
                            "PDF EXPORT FAILED // ${e.localizedMessage ?: "UNKNOWN"}",
                            error = true
                        )
                    }
                }
            },
            onExportMarkdown = {
                coroutineScope.launch {
                    try {
                        isExporting = true
                        val targetTextBlocks = targetNoteId?.let {
                            handwritingSearchManager.getTextBlocks(it)
                        } ?: emptyList()
                        val mdFile = app.goodboy13.bignotes.core.export.MarkdownExporter.exportNoteToMarkdown(
                            context = context,
                            noteTitle = targetNote?.title ?: "Note",
                            textBlocks = targetTextBlocks
                        )
                        isExporting = false
                        showExportDialog = false
                        exportTargetNote = null

                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            mdFile
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/markdown"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Markdown Note"))
                    } catch (e: Exception) {
                        e.printStackTrace()
                        isExporting = false
                        toastController.show(
                            "MARKDOWN EXPORT FAILED // ${e.localizedMessage ?: "UNKNOWN"}",
                            error = true
                        )
                    }
                }
            },
            onDismiss = {
                showExportDialog = false
                exportTargetNote = null
            }
        )
    }
}

