package app.goodboy13.bignotes.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.BorderStroke
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.model.HoverCursorOrientation
import app.goodboy13.bignotes.core.model.GridConfig
import app.goodboy13.bignotes.core.model.GridStyle
import app.goodboy13.bignotes.core.model.InkBleedConfig
import app.goodboy13.bignotes.core.model.PaperColor
import app.goodboy13.bignotes.core.model.PressureCurveDefaults
import app.goodboy13.bignotes.core.model.VelocityCurveDefaults
import app.goodboy13.bignotes.ui.components.BezierCurveGraph
import app.goodboy13.bignotes.ui.theme.InkPalette
import app.goodboy13.bignotes.ui.theme.ThemeConfig
import java.util.Locale
import kotlin.math.roundToInt

private data class TestStrokePoint(val x: Float, val y: Float, val width: Float)

enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconBg: Color
) {
    PEN_STYLUS(
        "Pen & Stylus",
        "Palm rejection, stabilization, curves & snapping",
        Icons.Default.Edit,
        Color(0xFF6366F1)
    ),
    INK_PARAMS(
        "Ink & Bleed",
        "Pigment dilution, capillary bleed, paper grain & presets",
        Icons.Default.WaterDrop,
        Color(0xFF0EA5E9)
    ),
    CANVAS_GRID(
        "Canvas & Grid",
        "Grid background, spacing & page separators",
        Icons.Default.GridOn,
        Color(0xFF0284C7)
    ),
    GESTURES(
        "Gestures",
        "Multi-finger tap gestures (2-finger undo, 3-finger redo)",
        Icons.Default.TouchApp,
        Color(0xFFF59E0B)
    ),
    HANDWRITING(
        "Handwriting & Search",
        "Offline recognition model, search index",
        Icons.Default.Search,
        Color(0xFF8B5CF6)
    ),
    BACKUP(
        "Backup & Storage",
        "Auto-snapshot, backup folder, timeline",
        Icons.Default.Folder,
        Color(0xFF10B981)
    ),
    HELP(
        "Help & Guide",
        "Gestures, lasso, math solver & export",
        Icons.AutoMirrored.Outlined.HelpOutline,
        Color(0xFF3B82F6)
    )
}

@Composable
fun SettingsDialog(
    pressureBezier: BezierControlPoints,
    onPressureBezierChange: (BezierControlPoints) -> Unit,
    velocityBezier: BezierControlPoints,
    onVelocityBezierChange: (BezierControlPoints) -> Unit,
    showPageSeparators: Boolean = true,
    onShowPageSeparatorsChange: (Boolean) -> Unit = {},
    selectedPageFormat: PageFormat = PageFormat.A4,
    onPageFormatChange: (PageFormat) -> Unit = {},
    selectedMargin: PdfMargin = PdfMargin.NONE,
    onMarginChange: (PdfMargin) -> Unit = {},
    gridConfig: GridConfig = GridConfig(),
    onGridConfigChange: (GridConfig) -> Unit = {},
    strictStylusMode: Boolean = true,
    onStrictStylusModeChange: (Boolean) -> Unit = {},
    strokeStabilizationEnabled: Boolean = true,
    onStrokeStabilizationEnabledChange: (Boolean) -> Unit = {},
    strokeStabilizationLevel: Float = 0.50f,
    onStrokeStabilizationLevelChange: (Float) -> Unit = {},
    motionPredictionEnabled: Boolean = true,
    onMotionPredictionEnabledChange: (Boolean) -> Unit = {},
    multiFingerGesturesEnabled: Boolean = true,
    onMultiFingerGesturesEnabledChange: (Boolean) -> Unit = {},
    shapeSnappingEnabled: Boolean = true,
    onShapeSnappingEnabledChange: (Boolean) -> Unit = {},
    shapeSnapDelayMs: Long = 400L,
    onShapeSnapDelayMsChange: (Long) -> Unit = {},
    holdToEraseEnabled: Boolean = true,
    onHoldToEraseEnabledChange: (Boolean) -> Unit = {},
    holdToEraseDelayMs: Long = 350L,
    onHoldToEraseDelayMsChange: (Long) -> Unit = {},
    hoverCursorEnabled: Boolean = true,
    onHoverCursorEnabledChange: (Boolean) -> Unit = {},
    hoverCursorOrientation: HoverCursorOrientation = HoverCursorOrientation.UP_RIGHT,
    onHoverCursorOrientationChange: (HoverCursorOrientation) -> Unit = {},
    inkBleedConfig: InkBleedConfig = InkBleedConfig.DEFAULT,
    onInkBleedConfigChange: (InkBleedConfig) -> Unit = {},
    backupFolderDisplayName: String = "",
    isBackupFolderConfigured: Boolean = false,
    onSelectBackupFolder: () -> Unit = {},
    lastBackupTimeFormatted: String = "",
    isBackupInProgress: Boolean = false,
    onBackupNow: () -> Unit = {},
    isRestoreInProgress: Boolean = false,
    onRestoreClicked: () -> Unit = {},
    autoBackupEnabled: Boolean = true,
    onAutoBackupEnabledChange: (Boolean) -> Unit = {},
    modelDownloadStatus: app.goodboy13.bignotes.core.search.model.ModelDownloadStatus = app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Ready,
    onDownloadModel: (() -> Unit)? = null,
    initialCategory: SettingsCategory? = null,
    onDismiss: () -> Unit
) {
    var currentCategory by remember(initialCategory) { mutableStateOf<SettingsCategory?>(initialCategory) }
    val reducedMotion = rememberReducedMotion()

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            modifier = Modifier
                .widthIn(min = 380.dp, max = 520.dp)
                .fillMaxHeight(0.80f)
                .padding(4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header (Directional iOS-style Navigation)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AnimatedContent(
                        targetState = currentCategory,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(BigNotesMotion.snappyTween(1, true)) togetherWith fadeOut(BigNotesMotion.snappyTween(1, true))
                            } else {
                                (fadeIn(BigNotesMotion.enterTween(180)) + slideInHorizontally(BigNotesMotion.enterTween(220)) { if (targetState != null) it / 6 else -it / 6 })
                                    .togetherWith(fadeOut(BigNotesMotion.exitTween(140)) + slideOutHorizontally(BigNotesMotion.exitTween(180)) { if (targetState != null) -it / 6 else it / 6 })
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = "SettingsHeaderTransition"
                    ) { headerCat ->
                        if (headerCat == null) {
                            Text(
                                text = "Settings",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { currentCategory = null }
                                    .padding(vertical = 2.dp, horizontal = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = headerCat.title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Body (Directional push/pop transition between Category List and Detail Page)
                AnimatedContent(
                    targetState = currentCategory,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(BigNotesMotion.snappyTween(1, true)) togetherWith fadeOut(BigNotesMotion.snappyTween(1, true))
                        } else if (targetState != null) {
                            (slideInHorizontally(BigNotesMotion.enterTween(240)) { it / 4 } + fadeIn(BigNotesMotion.enterTween(200)))
                                .togetherWith(slideOutHorizontally(BigNotesMotion.exitTween(180)) { -it / 6 } + fadeOut(BigNotesMotion.exitTween(140)))
                        } else {
                            (slideInHorizontally(BigNotesMotion.enterTween(240)) { -it / 4 } + fadeIn(BigNotesMotion.enterTween(200)))
                                .togetherWith(slideOutHorizontally(BigNotesMotion.exitTween(180)) { it / 6 } + fadeOut(BigNotesMotion.exitTween(140)))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    label = "SettingsNavigation"
                ) { targetCat ->
                    if (targetCat == null) {
                        // Root Category List
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            Spacer(modifier = Modifier.height(2.dp))

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsCategory.entries.forEachIndexed { index, cat ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { currentCategory = cat }
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Category Icon with colored background
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(cat.iconBg),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = cat.icon,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(12.dp))

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = cat.title,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 14.sp
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = cat.subtitle,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontSize = 11.sp
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }

                                        if (index < SettingsCategory.entries.size - 1) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 62.dp),
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = "BigNotes • 120Hz Hardware Accelerated Canvas",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                    } else {
                        // Category Detail View
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            when (targetCat) {
                                SettingsCategory.PEN_STYLUS -> PenStylusDetail(
                                    strictStylusMode = strictStylusMode,
                                    onStrictStylusModeChange = onStrictStylusModeChange,
                                    strokeStabilizationEnabled = strokeStabilizationEnabled,
                                    onStrokeStabilizationEnabledChange = onStrokeStabilizationEnabledChange,
                                    strokeStabilizationLevel = strokeStabilizationLevel,
                                    onStrokeStabilizationLevelChange = onStrokeStabilizationLevelChange,
                                    motionPredictionEnabled = motionPredictionEnabled,
                                    onMotionPredictionEnabledChange = onMotionPredictionEnabledChange,
                                    shapeSnappingEnabled = shapeSnappingEnabled,
                                    onShapeSnappingEnabledChange = onShapeSnappingEnabledChange,
                                    shapeSnapDelayMs = shapeSnapDelayMs,
                                    onShapeSnapDelayMsChange = onShapeSnapDelayMsChange,
                                    holdToEraseEnabled = holdToEraseEnabled,
                                    onHoldToEraseEnabledChange = onHoldToEraseEnabledChange,
                                    holdToEraseDelayMs = holdToEraseDelayMs,
                                    onHoldToEraseDelayMsChange = onHoldToEraseDelayMsChange,
                                    hoverCursorEnabled = hoverCursorEnabled,
                                    onHoverCursorEnabledChange = onHoverCursorEnabledChange,
                                    hoverCursorOrientation = hoverCursorOrientation,
                                    onHoverCursorOrientationChange = onHoverCursorOrientationChange,
                                    pressureBezier = pressureBezier,
                                    onPressureBezierChange = onPressureBezierChange,
                                    velocityBezier = velocityBezier,
                                    onVelocityBezierChange = onVelocityBezierChange
                                )

                                SettingsCategory.INK_PARAMS -> InkParamsDetail(
                                    config = inkBleedConfig,
                                    onConfigChange = onInkBleedConfigChange
                                )

                                SettingsCategory.CANVAS_GRID -> CanvasGridDetail(
                                    gridConfig = gridConfig,
                                    onGridConfigChange = onGridConfigChange,
                                    showPageSeparators = showPageSeparators,
                                    onShowPageSeparatorsChange = onShowPageSeparatorsChange,
                                    pageFormat = selectedPageFormat,
                                    onPageFormatChange = onPageFormatChange,
                                    margin = selectedMargin,
                                    onMarginChange = onMarginChange
                                )
                                SettingsCategory.GESTURES -> GesturesDetail(
                                    multiFingerGesturesEnabled = multiFingerGesturesEnabled,
                                    onMultiFingerGesturesEnabledChange = onMultiFingerGesturesEnabledChange
                                )
                                SettingsCategory.BACKUP -> BackupDetail(
                                    backupFolderDisplayName = backupFolderDisplayName,
                                    isBackupFolderConfigured = isBackupFolderConfigured,
                                    onSelectBackupFolder = onSelectBackupFolder,
                                    lastBackupTimeFormatted = lastBackupTimeFormatted,
                                    isBackupInProgress = isBackupInProgress,
                                    onBackupNow = onBackupNow,
                                    isRestoreInProgress = isRestoreInProgress,
                                    onRestoreClicked = onRestoreClicked,
                                    autoBackupEnabled = autoBackupEnabled,
                                    onAutoBackupEnabledChange = onAutoBackupEnabledChange
                                )
                                SettingsCategory.HANDWRITING -> HandwritingDetail(
                                    modelStatus = modelDownloadStatus,
                                    onDownloadModel = onDownloadModel
                                )
                                SettingsCategory.HELP -> HelpGuideDetail()
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom Done Button
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Done", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp))
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp)
    )
}

@Composable
private fun ExpandableSettingsSection(
    visible: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(BigNotesMotion.enterTween(210, reducedMotion)) +
            fadeIn(BigNotesMotion.enterTween(180, reducedMotion)),
        exit = shrinkVertically(BigNotesMotion.exitTween(170, reducedMotion)) +
            fadeOut(BigNotesMotion.exitTween(130, reducedMotion))
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            content = content
        )
    }
}

@Composable
private fun PenStylusDetail(
    strictStylusMode: Boolean,
    onStrictStylusModeChange: (Boolean) -> Unit,
    strokeStabilizationEnabled: Boolean,
    onStrokeStabilizationEnabledChange: (Boolean) -> Unit,
    strokeStabilizationLevel: Float,
    onStrokeStabilizationLevelChange: (Float) -> Unit,
    motionPredictionEnabled: Boolean,
    onMotionPredictionEnabledChange: (Boolean) -> Unit,
    shapeSnappingEnabled: Boolean,
    onShapeSnappingEnabledChange: (Boolean) -> Unit,
    shapeSnapDelayMs: Long,
    onShapeSnapDelayMsChange: (Long) -> Unit,
    holdToEraseEnabled: Boolean,
    onHoldToEraseEnabledChange: (Boolean) -> Unit,
    holdToEraseDelayMs: Long,
    onHoldToEraseDelayMsChange: (Long) -> Unit,
    hoverCursorEnabled: Boolean,
    onHoverCursorEnabledChange: (Boolean) -> Unit,
    hoverCursorOrientation: HoverCursorOrientation,
    onHoverCursorOrientationChange: (HoverCursorOrientation) -> Unit,
    pressureBezier: BezierControlPoints,
    onPressureBezierChange: (BezierControlPoints) -> Unit,
    velocityBezier: BezierControlPoints,
    onVelocityBezierChange: (BezierControlPoints) -> Unit
) {
    var testStrokes by remember { mutableStateOf(listOf<List<TestStrokePoint>>()) }
    var currentTestStroke by remember { mutableStateOf<List<TestStrokePoint>>(emptyList()) }
    var testLastX by remember { mutableFloatStateOf(0f) }
    var testLastY by remember { mutableFloatStateOf(0f) }
    var testLastTime by remember { mutableLongStateOf(0L) }
    var testSpeed by remember { mutableFloatStateOf(0f) }

    SectionHeader("PALM REJECTION")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Strict Stylus Mode",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Hardware palm rejection: fingers strictly navigate (pan/zoom), never draw ink",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = strictStylusMode,
                onCheckedChange = onStrictStylusModeChange,
                modifier = Modifier.scale(0.8f)
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    SectionHeader("STROKE STABILIZATION")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Stroke Stabilization",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Real-time physical spring-mass filtering with nanosecond integration to eliminate stylus wobble and digitizer jitter",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = strokeStabilizationEnabled,
                onCheckedChange = onStrokeStabilizationEnabledChange,
                modifier = Modifier.scale(0.8f)
            )
        }

        ExpandableSettingsSection(visible = strokeStabilizationEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Stabilization Strength",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Text(
                    text = "${(strokeStabilizationLevel * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = strokeStabilizationLevel,
                onValueChange = onStrokeStabilizationLevelChange,
                valueRange = 0.05f..1.0f,
                steps = 18,
                modifier = Modifier.fillMaxWidth().height(24.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Motion Prediction",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Predicts upcoming stylus trajectory ahead of display scanout using AndroidX MotionEventPredictor",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = motionPredictionEnabled,
                onCheckedChange = onMotionPredictionEnabledChange,
                modifier = Modifier.scale(0.8f)
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    SectionHeader("SHAPE SNAPPING (QUICKSHAPE)")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Shape Snapping",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Hold stylus stationary at stroke end to snap into lines, circles, boxes, arrows & triangles",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = shapeSnappingEnabled,
                onCheckedChange = onShapeSnappingEnabledChange,
                modifier = Modifier.scale(0.8f)
            )
        }

        ExpandableSettingsSection(visible = shapeSnappingEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Hold Delay", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Text("${shapeSnapDelayMs}ms", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = shapeSnapDelayMs.toFloat(),
                onValueChange = { onShapeSnapDelayMsChange(it.roundToInt().toLong()) },
                valueRange = 200f..1000f,
                steps = 15,
                modifier = Modifier.fillMaxWidth().height(24.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    SectionHeader("HOLD TO ERASE")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Hold to Erase", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    text = "Hold stylus stationary on contact to temporarily erase, lifting stylus returns to active tool",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = holdToEraseEnabled,
                onCheckedChange = onHoldToEraseEnabledChange,
                modifier = Modifier.scale(0.8f)
            )
        }

        ExpandableSettingsSection(visible = holdToEraseEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Hold Delay", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Text("${holdToEraseDelayMs}ms", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = holdToEraseDelayMs.toFloat(),
                onValueChange = { onHoldToEraseDelayMsChange(it.roundToInt().toLong()) },
                valueRange = 200f..1000f,
                steps = 15,
                modifier = Modifier.fillMaxWidth().height(24.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    SectionHeader("HOVER TOOL CURSOR")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Hover Tool Cursor", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    text = "Display stylized tool logo pointing at stylus tip when hovering over canvas",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = hoverCursorEnabled,
                onCheckedChange = onHoverCursorEnabledChange,
                modifier = Modifier.scale(0.8f)
            )
        }

        ExpandableSettingsSection(visible = hoverCursorEnabled) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Diagonal Orientation",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HoverCursorOrientation.entries.forEach { orientation ->
                    val isSelected = hoverCursorOrientation == orientation
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onHoverCursorOrientationChange(orientation) }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            Text(
                                text = orientation.arrow,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = orientation.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    SectionHeader("PRESSURE & VELOCITY RESPONSE")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Pressure Curve",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(4.dp))
            BezierCurveGraph(
                config = pressureBezier,
                onConfigChange = onPressureBezierChange,
                presets = listOf(
                    "Standard" to PressureCurveDefaults.STANDARD,
                    "Soft" to PressureCurveDefaults.SOFT,
                    "Firm" to PressureCurveDefaults.FIRM,
                    "Linear" to PressureCurveDefaults.LINEAR
                ),
                handle1Color = Color(0xFF1D4ED8),
                handle2Color = Color(0xFFF97316)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Velocity Thinning",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(4.dp))
            BezierCurveGraph(
                config = velocityBezier,
                onConfigChange = onVelocityBezierChange,
                presets = listOf(
                    "Calligraphy" to VelocityCurveDefaults.CALLIGRAPHIC,
                    "Subtle" to VelocityCurveDefaults.SUBTLE,
                    "Linear" to VelocityCurveDefaults.LINEAR,
                    "Off" to VelocityCurveDefaults.OFF
                ),
                handle1Color = Color(0xFF0284C7),
                handle2Color = Color(0xFFE11D48)
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        SectionHeader("INTERACTIVE TEST PAD")
        if (testStrokes.isNotEmpty() || currentTestStroke.isNotEmpty()) {
            Text(
                text = "Clear",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .clickable {
                        testStrokes = emptyList()
                        currentTestStroke = emptyList()
                    }
                    .padding(horizontal = 6.dp)
            )
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .pointerInput(pressureBezier, velocityBezier, strokeStabilizationEnabled, strokeStabilizationLevel) {
                val padStabilizer = app.goodboy13.bignotes.core.geometry.StrokeStabilizer(
                    app.goodboy13.bignotes.core.model.StrokeStabilizationConfig(
                        enabled = strokeStabilizationEnabled,
                        level = strokeStabilizationLevel
                    )
                )
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: continue
                        down.consume()
                        testLastX = down.position.x
                        testLastY = down.position.y
                        testLastTime = down.uptimeMillis
                        testSpeed = 0f
                        val rawP = if (down.pressure > 0f) down.pressure else 0.5f
                        val effP = pressureBezier.solveY(rawP)
                        val w = (effP * 12f + 2f).coerceIn(2f, 16f)
                        val downNanos = down.uptimeMillis * 1_000_000L
                        val startPt = if (strokeStabilizationEnabled) {
                            padStabilizer.start(down.position.x, down.position.y, effP, downNanos)
                        } else {
                            app.goodboy13.bignotes.core.model.StrokePoint(down.position.x, down.position.y, effP, down.uptimeMillis, downNanos)
                        }
                        currentTestStroke = listOf(TestStrokePoint(startPt.x, startPt.y, w))

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                if (currentTestStroke.isNotEmpty()) {
                                    if (strokeStabilizationEnabled) {
                                        val changeNanos = change.uptimeMillis * 1_000_000L
                                        val catchUps = padStabilizer.finish(change.position.x, change.position.y, 0.5f, changeNanos)
                                        val lastWidth = currentTestStroke.lastOrNull()?.width ?: w
                                        currentTestStroke = currentTestStroke + catchUps.map { TestStrokePoint(it.x, it.y, lastWidth) }
                                    }
                                    testStrokes = testStrokes + listOf(currentTestStroke)
                                    currentTestStroke = emptyList()
                                }
                                break
                            }
                            change.consume()
                            val dt = (change.uptimeMillis - testLastTime).coerceAtLeast(1L).toFloat()
                            val dist = kotlin.math.hypot(
                                (change.position.x - testLastX).toDouble(),
                                (change.position.y - testLastY).toDouble()
                            ).toFloat()
                            val speed = dist / dt
                            testSpeed = testSpeed * 0.40f + speed * 0.60f
                            testLastX = change.position.x
                            testLastY = change.position.y
                            testLastTime = change.uptimeMillis

                            val speedFactor = (testSpeed / (testSpeed + 1.5f)).coerceIn(0.0f, 1.0f)
                            val reduction = velocityBezier.solveY(speedFactor)
                            val thinning = (1.0f - 0.88f * reduction).coerceIn(0.06f, 1.0f)

                            val rawPressure = if (change.pressure > 0f) change.pressure else 0.5f
                            val effectivePressure = (pressureBezier.solveY(rawPressure) * (thinning * thinning)).coerceIn(0.01f, 1.0f)
                            val width = (effectivePressure * 13f + 1.5f).coerceIn(1.5f, 16f)

                            val changeNanos = change.uptimeMillis * 1_000_000L
                            val pt = if (strokeStabilizationEnabled) {
                                padStabilizer.update(change.position.x, change.position.y, effectivePressure, changeNanos)
                            } else {
                                app.goodboy13.bignotes.core.model.StrokePoint(change.position.x, change.position.y, effectivePressure, change.uptimeMillis, changeNanos)
                            }
                            currentTestStroke = currentTestStroke + TestStrokePoint(pt.x, pt.y, width)
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val all = testStrokes + if (currentTestStroke.isNotEmpty()) listOf(currentTestStroke) else emptyList()
            all.forEach { stroke ->
                for (i in 0 until stroke.size - 1) {
                    val p1 = stroke[i]
                    val p2 = stroke[i + 1]
                    drawLine(
                        color = primaryColor,
                        start = Offset(p1.x, p1.y),
                        end = Offset(p2.x, p2.y),
                        strokeWidth = (p1.width + p2.width) * 0.5f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

@Composable
private fun InkParamsDetail(
    config: InkBleedConfig,
    onConfigChange: (InkBleedConfig) -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val isDefault = config == InkBleedConfig.DEFAULT

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionHeader("PRESETS")
        if (!isDefault) {
            Text(
                text = "Reset Default",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onConfigChange(InkBleedConfig.DEFAULT) }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        InkBleedConfig.PRESETS.forEach { (label, preset) ->
            val isSelected = config == preset
            val chipBg by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                animationSpec = BigNotesMotion.snappyTween(150, reducedMotion),
                label = "inkPresetBg"
            )
            val chipFg by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                animationSpec = BigNotesMotion.snappyTween(150, reducedMotion),
                label = "inkPresetFg"
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = chipBg,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onConfigChange(preset) }
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.5.sp
                    ),
                    color = chipFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    SectionHeader("PIGMENT & CORE")
    SettingsCard {
        InkParamSlider(
            label = "Pigment Dilution",
            description = "Single-stroke ink opacity before subtractive overlap",
            value = config.inkDilution,
            valueRange = 0.05f..1.00f,
            formattedValue = "${(config.inkDilution * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(inkDilution = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        val shiftPct = (config.coreShiftRatio * 100f).roundToInt()
        InkParamSlider(
            label = "Core Shift",
            description = "Expands or tightens solid ink core relative to nib radius",
            value = config.coreShiftRatio,
            valueRange = -0.50f..0.50f,
            formattedValue = if (shiftPct >= 0) "+$shiftPct%" else "$shiftPct%",
            onValueChange = { onConfigChange(config.copy(coreShiftRatio = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        InkParamSlider(
            label = "Edge Anti-Aliasing",
            description = "Screen-space sub-pixel smoothing band width",
            value = config.aaWidth,
            valueRange = 0.10f..2.50f,
            formattedValue = String.format(Locale.US, "%.2fpx", config.aaWidth),
            onValueChange = { onConfigChange(config.copy(aaWidth = it)) }
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    SectionHeader("CAPILLARY BLEED & OPTICS")
    SettingsCard {
        InkParamSlider(
            label = "Bleed Width",
            description = "Outward capillary halo extent relative to stroke radius",
            value = config.bleedRatio,
            valueRange = 0.00f..1.50f,
            formattedValue = "${(config.bleedRatio * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(bleedRatio = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        InkParamSlider(
            label = "Bleed Base Opacity",
            description = "Starting opacity where bleed meets the ink core",
            value = config.bleedBaseOpacity,
            valueRange = 0.00f..1.00f,
            formattedValue = "${(config.bleedBaseOpacity * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(bleedBaseOpacity = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        InkParamSlider(
            label = "Bleed Falloff",
            description = "Decay exponent from core edge to outer halo",
            value = config.bleedPower,
            valueRange = 0.50f..4.50f,
            formattedValue = String.format(Locale.US, "%.2f", config.bleedPower),
            onValueChange = { onConfigChange(config.copy(bleedPower = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        InkParamSlider(
            label = "Meniscus Rim",
            description = "Surface-tension coffee-ring darkening along core perimeter",
            value = config.meniscusRim,
            valueRange = 0.00f..1.00f,
            formattedValue = "${(config.meniscusRim * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(meniscusRim = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        InkParamSlider(
            label = "Chroma Halo",
            description = "Chromatographic dye separation tint at bleed fringe",
            value = config.chromaHalo,
            valueRange = 0.00f..1.00f,
            formattedValue = "${(config.chromaHalo * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(chromaHalo = it)) }
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    SectionHeader("PAPER & TESSELLATION")
    SettingsCard {
        InkParamSlider(
            label = "Fiber Feathering",
            description = "Capillary wicking along cellulose paper tooth",
            value = config.fiberFeathering,
            valueRange = 0.00f..1.00f,
            formattedValue = "${(config.fiberFeathering * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(fiberFeathering = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        InkParamSlider(
            label = "Paper Grain Mix",
            description = "Paper tooth modulation across the capillary bleed halo",
            value = config.paperGrainMix,
            valueRange = 0.00f..1.00f,
            formattedValue = "${(config.paperGrainMix * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(paperGrainMix = it)) }
        )
        Spacer(modifier = Modifier.height(6.dp))
        InkParamSlider(
            label = "Quad Margin",
            description = "Vertex polygon margin bounding maximum bleed & feather halo",
            value = config.quadMarginRatio,
            valueRange = 0.20f..1.60f,
            formattedValue = "${(config.quadMarginRatio * 100f).roundToInt()}%",
            onValueChange = { onConfigChange(config.copy(quadMarginRatio = it)) }
        )
    }
}

@Composable
private fun InkParamSlider(
    label: String,
    description: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    formattedValue: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = formattedValue,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth().height(24.dp)
        )
    }
}

@Composable
private fun CanvasGridDetail(
    gridConfig: GridConfig,
    onGridConfigChange: (GridConfig) -> Unit,
    showPageSeparators: Boolean,
    onShowPageSeparatorsChange: (Boolean) -> Unit,
    pageFormat: PageFormat = PageFormat.A4,
    onPageFormatChange: (PageFormat) -> Unit = {},
    margin: PdfMargin = PdfMargin.NONE,
    onMarginChange: (PdfMargin) -> Unit = {}
) {
    SectionHeader("GRID BACKGROUND")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Background Grid",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "High-performance procedural grid",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = gridConfig.enabled,
                onCheckedChange = { onGridConfigChange(gridConfig.copy(enabled = it)) },
                modifier = Modifier.scale(0.8f)
            )
        }

        ExpandableSettingsSection(visible = gridConfig.enabled) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GridStyle.entries.forEach { style ->
                    val isSelected = gridConfig.style == style
                    FilterChip(
                        selected = isSelected,
                        onClick = { onGridConfigChange(gridConfig.copy(style = style)) },
                        label = { Text(style.displayName, fontSize = 12.sp) },
                        modifier = Modifier.weight(1f).height(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Spacing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Text("${gridConfig.spacingPx.roundToInt()}px", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = gridConfig.spacingPx,
                onValueChange = { onGridConfigChange(gridConfig.copy(spacingPx = it)) },
                valueRange = 24f..96f,
                modifier = Modifier.fillMaxWidth().height(24.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Opacity", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Text("${(gridConfig.opacity * 100f).roundToInt()}%", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = gridConfig.opacity,
                onValueChange = { onGridConfigChange(gridConfig.copy(opacity = it)) },
                valueRange = 0.05f..0.60f,
                modifier = Modifier.fillMaxWidth().height(24.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    SectionHeader("PAGE LAYOUT")

    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Page Separators",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Show horizontal dotted page boundaries for notebook pages",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = showPageSeparators,
                onCheckedChange = onShowPageSeparatorsChange,
                modifier = Modifier.scale(0.8f)
            )
        }

        if (showPageSeparators) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Paper Size",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(PageFormat.A4, PageFormat.LETTER, PageFormat.LEGAL_14).forEach { format ->
                    val isSelected = pageFormat == format
                    FilterChip(
                        selected = isSelected,
                        onClick = { onPageFormatChange(format) },
                        label = {
                            Text(
                                when (format) {
                                    PageFormat.A4 -> "A4"
                                    PageFormat.LETTER -> "Letter"
                                    PageFormat.LEGAL_14 -> "Legal 14"
                                },
                                fontSize = 12.sp
                            )
                        },
                        modifier = Modifier.weight(1f).height(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Margins",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PdfMargin.entries.forEach { m ->
                    val isSelected = margin == m
                    FilterChip(
                        selected = isSelected,
                        onClick = { onMarginChange(m) },
                        label = { Text(m.shortName, fontSize = 11.sp) },
                        modifier = Modifier.weight(1f).height(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            val worldH = app.goodboy13.bignotes.core.export.PdfPagePaginator.getWorldPageHeight(pageFormat, margin.marginPt)
            Text(
                text = "Separator interval: ${String.format(java.util.Locale.US, "%.1f", worldH)} units (${margin.description})",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun GesturesDetail(
    multiFingerGesturesEnabled: Boolean,
    onMultiFingerGesturesEnabledChange: (Boolean) -> Unit
) {
    SectionHeader("MULTI-TOUCH GESTURES")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Tap Shortcuts",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Quick multi-finger tap actions on canvas",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = multiFingerGesturesEnabled,
                onCheckedChange = onMultiFingerGesturesEnabledChange,
                modifier = Modifier.scale(0.8f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
        Spacer(modifier = Modifier.height(10.dp))

        // Gesture guide rows
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("2F", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text("Two-Finger Tap", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                Text("Undo last stroke or action with haptic tick", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("3F", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text("Three-Finger Tap", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                Text("Redo last undone stroke or action with haptic tick", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun HelpGuideDetail() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionHeader("CANVAS & GESTURES")
        HelpItemCard(
            icon = Icons.Default.TouchApp,
            title = "Stylus & Fingers",
            description = "Use your stylus to write and draw with full palm rejection. Use fingers to pan the canvas and pinch-to-zoom."
        )
        HelpItemCard(
            icon = Icons.AutoMirrored.Filled.Undo,
            title = "Undo & Redo Taps",
            description = "Tap with 2 fingers to Undo. Tap with 3 fingers to Redo. Toggle this in Gestures settings."
        )
        HelpItemCard(
            icon = Icons.Default.ChangeHistory,
            title = "QuickShape Snapping",
            description = "Draw any line, circle, rectangle, or shape and pause at the end of the stroke to snap into clean geometry."
        )

        Spacer(modifier = Modifier.height(4.dp))

        SectionHeader("LASSO & MATH")
        HelpItemCard(
            icon = Icons.Default.Gesture,
            title = "Lasso Selection",
            description = "Circle strokes or images with the Lasso to move, duplicate, or delete them anywhere on the canvas."
        )
        HelpItemCard(
            icon = Icons.Default.Calculate,
            title = "Math Solver",
            description = "Write an equation ending with '=' or select handwritten math with Lasso and tap 'Solve Math' to calculate answers inline."
        )
        HelpItemCard(
            icon = Icons.Default.ContentCopy,
            title = "Copy as Text",
            description = "Select handwriting with the Lasso and tap 'Copy Text' to transcribe it directly to the clipboard using on-device ML."
        )

        Spacer(modifier = Modifier.height(4.dp))

        SectionHeader("SEARCH & EXPORT")
        HelpItemCard(
            icon = Icons.Default.Search,
            title = "Handwriting Search",
            description = "Type keywords into the sidebar to search notes offline and jump directly to highlighted matches on canvas."
        )
        HelpItemCard(
            icon = Icons.Default.Share,
            title = "PDF & Markdown Export",
            description = "Tap Share in the toolbar or swipe right on a note to export searchable paginated PDFs or formatted Markdown."
        )

        Spacer(modifier = Modifier.height(4.dp))

        SectionHeader("BACKUP & STORAGE")
        HelpItemCard(
            icon = Icons.Default.Folder,
            title = "Automatic Snapshots",
            description = "Select a backup folder in Backup & Storage to automatically save versioned revision history when leaving the app."
        )

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun HelpItemCard(
    icon: ImageVector,
    title: String,
    description: String
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun BackupDetail(
    backupFolderDisplayName: String,
    isBackupFolderConfigured: Boolean,
    onSelectBackupFolder: () -> Unit,
    lastBackupTimeFormatted: String,
    isBackupInProgress: Boolean,
    onBackupNow: () -> Unit,
    isRestoreInProgress: Boolean,
    onRestoreClicked: () -> Unit,
    autoBackupEnabled: Boolean,
    onAutoBackupEnabledChange: (Boolean) -> Unit
) {
    SectionHeader("BACKUP LOCATION")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = if (isBackupFolderConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Backup Folder",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isBackupFolderConfigured) backupFolderDisplayName else "No folder selected",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (isBackupFolderConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onSelectBackupFolder,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = if (isBackupFolderConfigured) "Change" else "Choose",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Auto-Snapshot",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Automatically create a timestamped snapshot when app is minimized",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Switch(
                checked = autoBackupEnabled && isBackupFolderConfigured,
                onCheckedChange = onAutoBackupEnabledChange,
                enabled = isBackupFolderConfigured,
                modifier = Modifier.scale(0.8f)
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    SectionHeader("ACTIONS")
    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onBackupNow,
                enabled = isBackupFolderConfigured && !isBackupInProgress && !isRestoreInProgress,
                modifier = Modifier.weight(1f).height(38.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (isBackupInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Saving...", style = MaterialTheme.typography.labelSmall)
                } else {
                    Icon(imageVector = Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backup Now", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                }
            }

            OutlinedButton(
                onClick = onRestoreClicked,
                enabled = isBackupFolderConfigured && !isBackupInProgress && !isRestoreInProgress,
                modifier = Modifier.weight(1f).height(38.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                Icon(imageVector = Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Timeline", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
            }
        }

        if (lastBackupTimeFormatted.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Last backup: $lastBackupTimeFormatted",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun HandwritingDetail(
    modelStatus: app.goodboy13.bignotes.core.search.model.ModelDownloadStatus,
    onDownloadModel: (() -> Unit)?
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Offline Handwriting Engine",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary
        )

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF8B5CF6)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "English Model (en-US)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = when (modelStatus) {
                                is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Ready -> "Ready • 100% Offline"
                                is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Downloading -> "Downloading model pack (~20MB)..."
                                is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.NotDownloaded -> "Not downloaded (~20MB)"
                                is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Failed -> "Download failed: ${(modelStatus as app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Failed).message}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when (modelStatus) {
                                is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Ready -> Color(0xFF10B981)
                                is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Downloading -> MaterialTheme.colorScheme.primary
                                is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Failed -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            }
                        )
                    }
                }

                Text(
                    text = "Enables full-text handwriting search directly from the Notes sidebar. Handwriting is indexed on-device with zero cloud dependencies or latency.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )

                when (modelStatus) {
                    is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.NotDownloaded,
                    is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Failed -> {
                        Button(
                            onClick = { onDownloadModel?.invoke() },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().height(36.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download Model (~20MB)", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Downloading -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Downloading language pack...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is app.goodboy13.bignotes.core.search.model.ModelDownloadStatus.Ready -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Model ready for handwriting search", style = MaterialTheme.typography.bodySmall, color = Color(0xFF10B981))
                        }
                    }
                }
            }
        }
    }
}
