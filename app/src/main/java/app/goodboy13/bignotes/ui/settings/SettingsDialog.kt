package app.goodboy13.bignotes.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.goodboy13.bignotes.core.export.PageFormat
import app.goodboy13.bignotes.core.export.PdfMargin
import app.goodboy13.bignotes.core.export.PdfPagePaginator
import app.goodboy13.bignotes.core.geometry.StrokeStabilizer
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.core.model.GridConfig
import app.goodboy13.bignotes.core.model.GridStyle
import app.goodboy13.bignotes.core.model.HoverCursorOrientation
import app.goodboy13.bignotes.core.model.InkBleedConfig
import app.goodboy13.bignotes.core.model.PressureCurveDefaults
import app.goodboy13.bignotes.core.model.StrokePoint
import app.goodboy13.bignotes.core.model.StrokeStabilizationConfig
import app.goodboy13.bignotes.core.model.VelocityCurveDefaults
import app.goodboy13.bignotes.core.search.model.ModelDownloadStatus
import app.goodboy13.bignotes.ui.components.AcButton
import app.goodboy13.bignotes.ui.components.AcButtonVariant
import app.goodboy13.bignotes.ui.components.AcCloseButton
import app.goodboy13.bignotes.ui.components.AcFilledBarScrubber
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcHoldToConfirmButton
import app.goodboy13.bignotes.ui.components.AcIconButton
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.components.AcSectionLabel
import app.goodboy13.bignotes.ui.components.AcSegmentedControl
import app.goodboy13.bignotes.ui.components.AcToggleControl
import app.goodboy13.bignotes.ui.components.BezierCurveGraph
import app.goodboy13.bignotes.ui.components.acDotMatrix
import app.goodboy13.bignotes.ui.components.acSavePulse
import app.goodboy13.bignotes.ui.components.acThinScrollbar
import app.goodboy13.bignotes.ui.theme.AcPalette
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import java.util.Locale
import kotlin.math.roundToInt

private data class TestStrokePoint(val x: Float, val y: Float, val width: Float)

enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val pigmentIndex: Int
) {
    PEN_STYLUS("Pen & Stylus", "Palm rejection, stabilization, curves & snapping", Icons.Default.Edit, 0),
    INK_PARAMS("Ink & Bleed", "Pigment dilution, capillary bleed & presets", Icons.Default.WaterDrop, 0),
    CANVAS_GRID("Canvas & Grid", "Dot-matrix grid, spacing & page guides", Icons.Default.GridOn, 1),
    GESTURES("Gestures", "Multi-finger undo/redo shortcuts", Icons.Default.TouchApp, 2),
    HANDWRITING("Handwriting & Search", "Offline ML recognition model", Icons.Default.Search, 3),
    BACKUP("Backup & Storage", "Auto-snapshot, folder & timeline", Icons.Default.Folder, 1),
    HELP("Help & Guide", "Shortcuts, lasso, math solver & export", Icons.AutoMirrored.Outlined.HelpOutline, 2)
}

private fun AcPalette.pigmentAt(index: Int) = studioPigments[index.mod(studioPigments.size)]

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
    modelDownloadStatus: ModelDownloadStatus = ModelDownloadStatus.Ready,
    onDownloadModel: (() -> Unit)? = null,
    initialCategory: SettingsCategory? = null,
    onDismiss: () -> Unit
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    var currentCategory by remember(initialCategory) { mutableStateOf(initialCategory) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AcOverlaySurface(
            shape = AcTokens.ShapeOuter,
            color = palette.surface1,
            elevation = 8.dp,
            modifier = Modifier
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (currentCategory != null) {
                            AcIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                onClick = { currentCategory = null },
                                size = 34.dp,
                                iconSize = 18.dp,
                                tint = palette.accent
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = currentCategory?.title ?: "Settings",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AcCloseButton(onClick = onDismiss, size = 34.dp)
                }

                AcHairlineHorizontal()

                // Body
                AnimatedContent(
                    targetState = currentCategory,
                    transitionSpec = {
                        fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion))
                            .togetherWith(fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    label = "SettingsNav"
                ) { targetCat ->
                    val scrollState = rememberScrollState()
                    if (targetCat == null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .acThinScrollbar(scrollState, palette.surface4)
                                .verticalScroll(scrollState)
                        ) {
                            // Tonal zebra band category table (zero borders, studio pigments)
                            SettingsCategory.entries.forEachIndexed { index, cat ->
                                val zebraBg = if (index % 2 == 1) palette.surface2 else palette.surface1
                                val pigment = palette.pigmentAt(cat.pigmentIndex)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(zebraBg)
                                        .clickable { currentCategory = cat }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(AcTokens.ShapeInner)
                                            .background(pigment.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = cat.icon,
                                            contentDescription = null,
                                            tint = pigment,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cat.title,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.ink
                                        )
                                        Text(
                                            text = cat.subtitle,
                                            fontSize = 12.sp,
                                            color = palette.inkSubtle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                        contentDescription = null,
                                        tint = palette.inkSubtle,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "BIGNOTES // ALABASTER & CHARCOAL V1.0 // OFFLINE ENGINE",
                                style = AcType.monoTelemetry.copy(fontSize = 10.sp),
                                color = palette.inkSubtle,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .acThinScrollbar(scrollState, palette.surface4)
                                .verticalScroll(scrollState)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            when (targetCat) {
                                SettingsCategory.PEN_STYLUS -> PenStylusDetail(
                                    strictStylusMode, onStrictStylusModeChange,
                                    strokeStabilizationEnabled, onStrokeStabilizationEnabledChange,
                                    strokeStabilizationLevel, onStrokeStabilizationLevelChange,
                                    motionPredictionEnabled, onMotionPredictionEnabledChange,
                                    shapeSnappingEnabled, onShapeSnappingEnabledChange,
                                    shapeSnapDelayMs, onShapeSnapDelayMsChange,
                                    holdToEraseEnabled, onHoldToEraseEnabledChange,
                                    holdToEraseDelayMs, onHoldToEraseDelayMsChange,
                                    hoverCursorEnabled, onHoverCursorEnabledChange,
                                    hoverCursorOrientation, onHoverCursorOrientationChange,
                                    pressureBezier, onPressureBezierChange,
                                    velocityBezier, onVelocityBezierChange
                                )
                                SettingsCategory.INK_PARAMS -> InkParamsDetail(inkBleedConfig, onInkBleedConfigChange)
                                SettingsCategory.CANVAS_GRID -> CanvasGridDetail(
                                    gridConfig, onGridConfigChange,
                                    showPageSeparators, onShowPageSeparatorsChange,
                                    selectedPageFormat, onPageFormatChange,
                                    selectedMargin, onMarginChange
                                )
                                SettingsCategory.GESTURES -> GesturesDetail(multiFingerGesturesEnabled, onMultiFingerGesturesEnabledChange)
                                SettingsCategory.BACKUP -> BackupDetail(
                                    backupFolderDisplayName, isBackupFolderConfigured, onSelectBackupFolder,
                                    lastBackupTimeFormatted, isBackupInProgress, onBackupNow,
                                    isRestoreInProgress, onRestoreClicked, autoBackupEnabled, onAutoBackupEnabledChange
                                )
                                SettingsCategory.HANDWRITING -> HandwritingDetail(modelDownloadStatus, onDownloadModel)
                                SettingsCategory.HELP -> HelpGuideDetail()
                            }
                        }
                    }
                }

                AcHairlineHorizontal()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface2)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    AcButton(
                        text = "Done",
                        variant = AcButtonVariant.PRIMARY,
                        horizontalPadding = 18.dp,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = AcTheme.palette
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AcSectionLabel(text = title)
            trailing?.invoke()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AcTokens.ShapeOuter)
                .background(palette.surface2)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val palette = AcTheme.palette
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.ink)
            Text(description, fontSize = 12.sp, color = palette.inkSubtle)
        }
        AcToggleControl(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun ExpandableSection(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val reducedMotion = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(BigNotesMotion.enterTween(reducedMotion = reducedMotion)) + fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion)),
        exit = shrinkVertically(BigNotesMotion.exitTween(reducedMotion = reducedMotion)) + fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion))
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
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
    val palette = AcTheme.palette
    var testStrokes by remember { mutableStateOf(listOf<List<TestStrokePoint>>()) }
    var currentTestStroke by remember { mutableStateOf<List<TestStrokePoint>>(emptyList()) }
    var testLastX by remember { mutableFloatStateOf(0f) }
    var testLastY by remember { mutableFloatStateOf(0f) }
    var testLastTime by remember { mutableLongStateOf(0L) }
    var testSpeed by remember { mutableFloatStateOf(0f) }

    SettingsGroupCard("Palm Rejection") {
        SettingsToggleRow(
            "Strict Stylus Mode",
            "Fingers strictly pan and zoom; only stylus writes ink.",
            strictStylusMode,
            onStrictStylusModeChange
        )
    }

    SettingsGroupCard("Stroke Stabilization") {
        SettingsToggleRow(
            "Stabilization Filter",
            "Spring-mass smoothing eliminates digitizer jitter.",
            strokeStabilizationEnabled,
            onStrokeStabilizationEnabledChange
        )
        ExpandableSection(strokeStabilizationEnabled) {
            AcFilledBarScrubber(
                label = "Strength",
                formattedValue = "${(strokeStabilizationLevel * 100f).roundToInt()}%",
                value = strokeStabilizationLevel,
                valueRange = 0.05f..1.0f,
                steps = 18,
                onValueChange = onStrokeStabilizationLevelChange
            )
        }
        AcHairlineHorizontal()
        SettingsToggleRow(
            "Motion Prediction",
            "Predicts stylus trajectory ahead of display scanout.",
            motionPredictionEnabled,
            onMotionPredictionEnabledChange
        )
    }

    SettingsGroupCard("QuickShape & Hold-to-Erase") {
        SettingsToggleRow(
            "Shape Snapping",
            "Hold at stroke end to snap lines, circles, rectangles & triangles.",
            shapeSnappingEnabled,
            onShapeSnappingEnabledChange
        )
        ExpandableSection(shapeSnappingEnabled) {
            AcFilledBarScrubber(
                label = "Snap Delay",
                formattedValue = "${shapeSnapDelayMs}ms",
                value = shapeSnapDelayMs.toFloat(),
                valueRange = 200f..1000f,
                steps = 15,
                onValueChange = { onShapeSnapDelayMsChange(it.roundToInt().toLong()) }
            )
        }
        AcHairlineHorizontal()
        SettingsToggleRow(
            "Hold to Erase",
            "Hold stylus stationary on contact to temporarily erase.",
            holdToEraseEnabled,
            onHoldToEraseEnabledChange
        )
        ExpandableSection(holdToEraseEnabled) {
            AcFilledBarScrubber(
                label = "Erase Delay",
                formattedValue = "${holdToEraseDelayMs}ms",
                value = holdToEraseDelayMs.toFloat(),
                valueRange = 200f..1000f,
                steps = 15,
                onValueChange = { onHoldToEraseDelayMsChange(it.roundToInt().toLong()) }
            )
        }
    }

    SettingsGroupCard("Hover Cursor") {
        SettingsToggleRow(
            "Hover Tool Cursor",
            "Show active tool reticle when hovering above screen.",
            hoverCursorEnabled,
            onHoverCursorEnabledChange
        )
        ExpandableSection(hoverCursorEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AcTokens.ShapeOuter)
                    .background(palette.surface3)
                    .padding(AcTokens.PadContainer),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                HoverCursorOrientation.entries.forEach { orientation ->
                    val selected = hoverCursorOrientation == orientation
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(AcTokens.ShapeInner)
                            .background(if (selected) palette.surface0 else palette.surface3)
                            .then(
                                if (selected) Modifier.border(1.5.dp, palette.accent, AcTokens.ShapeInner) else Modifier
                            )
                            .clickable { onHoverCursorOrientationChange(orientation) }
                            .padding(vertical = 6.dp)
                    ) {
                        Text(orientation.arrow, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (selected) palette.accent else palette.ink)
                        Text(orientation.label, style = AcType.monoTelemetry.copy(fontSize = 9.5.sp), color = if (selected) palette.ink else palette.inkSubtle, maxLines = 1)
                    }
                }
            }
        }
    }

    SettingsGroupCard("Pressure & Velocity Curves") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("PRESSURE", style = AcType.monoTelemetry.copy(fontSize = 10.5.sp), color = palette.inkMuted)
                BezierCurveGraph(
                    config = pressureBezier,
                    onConfigChange = onPressureBezierChange,
                    presets = listOf(
                        "Standard" to PressureCurveDefaults.STANDARD,
                        "Soft" to PressureCurveDefaults.SOFT,
                        "Firm" to PressureCurveDefaults.FIRM,
                        "Linear" to PressureCurveDefaults.LINEAR
                    ),
                    curveColor = palette.pigment1,
                    handle1Color = palette.pigment2,
                    handle2Color = palette.pigment3
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("VELOCITY", style = AcType.monoTelemetry.copy(fontSize = 10.5.sp), color = palette.inkMuted)
                BezierCurveGraph(
                    config = velocityBezier,
                    onConfigChange = onVelocityBezierChange,
                    presets = listOf(
                        "Callig" to VelocityCurveDefaults.CALLIGRAPHIC,
                        "Subtle" to VelocityCurveDefaults.SUBTLE,
                        "Linear" to VelocityCurveDefaults.LINEAR,
                        "Off" to VelocityCurveDefaults.OFF
                    ),
                    curveColor = palette.pigment1,
                    handle1Color = palette.pigment2,
                    handle2Color = palette.pigment4
                )
            }
        }
    }

    SettingsGroupCard(
        title = "Test Pad",
        trailing = if (testStrokes.isNotEmpty() || currentTestStroke.isNotEmpty()) {
            {
                AcHoldToConfirmButton(
                    label = "Hold to clear",
                    holdingLabel = "Clearing…",
                    height = 30.dp,
                    onConfirm = {
                        testStrokes = emptyList()
                        currentTestStroke = emptyList()
                    }
                )
            }
        } else null
    ) {
        val inkColor = palette.ink
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(AcTokens.ShapeInner)
                .acDotMatrix(background = palette.surface0, dotColor = palette.dot)
                .pointerInput(pressureBezier, velocityBezier, strokeStabilizationEnabled, strokeStabilizationLevel) {
                    val padStabilizer = StrokeStabilizer(
                        StrokeStabilizationConfig(enabled = strokeStabilizationEnabled, level = strokeStabilizationLevel)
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
                                StrokePoint(down.position.x, down.position.y, effP, down.uptimeMillis, downNanos)
                            }
                            currentTestStroke = listOf(TestStrokePoint(startPt.x, startPt.y, w))

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    if (currentTestStroke.isNotEmpty()) {
                                        if (strokeStabilizationEnabled) {
                                            val catchUps = padStabilizer.finish(change.position.x, change.position.y, 0.5f, change.uptimeMillis * 1_000_000L)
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
                                val dist = kotlin.math.hypot((change.position.x - testLastX).toDouble(), (change.position.y - testLastY).toDouble()).toFloat()
                                testSpeed = testSpeed * 0.40f + (dist / dt) * 0.60f
                                testLastX = change.position.x
                                testLastY = change.position.y
                                testLastTime = change.uptimeMillis
                                val speedFactor = (testSpeed / (testSpeed + 1.5f)).coerceIn(0f, 1f)
                                val thinning = (1f - 0.88f * velocityBezier.solveY(speedFactor)).coerceIn(0.06f, 1f)
                                val rawPressure = if (change.pressure > 0f) change.pressure else 0.5f
                                val effectivePressure = (pressureBezier.solveY(rawPressure) * (thinning * thinning)).coerceIn(0.01f, 1f)
                                val width = (effectivePressure * 13f + 1.5f).coerceIn(1.5f, 16f)
                                val pt = if (strokeStabilizationEnabled) {
                                    padStabilizer.update(change.position.x, change.position.y, effectivePressure, change.uptimeMillis * 1_000_000L)
                                } else {
                                    StrokePoint(change.position.x, change.position.y, effectivePressure, change.uptimeMillis, change.uptimeMillis * 1_000_000L)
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
                        drawLine(
                            color = inkColor,
                            start = Offset(stroke[i].x, stroke[i].y),
                            end = Offset(stroke[i + 1].x, stroke[i + 1].y),
                            strokeWidth = (stroke[i].width + stroke[i + 1].width) * 0.5f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
            if (testStrokes.isEmpty() && currentTestStroke.isEmpty()) {
                Text(
                    text = "DRAW HERE TO TEST RESPONSE",
                    style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                    color = palette.inkSubtle,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
private fun InkParamsDetail(
    config: InkBleedConfig,
    onConfigChange: (InkBleedConfig) -> Unit
) {
    val palette = AcTheme.palette
    SettingsGroupCard(
        title = "Presets",
        trailing = if (config != InkBleedConfig.DEFAULT) {
            {
                AcButton(
                    text = "Reset Default",
                    variant = AcButtonVariant.GHOST,
                    height = 28.dp,
                    horizontalPadding = 8.dp,
                    onClick = { onConfigChange(InkBleedConfig.DEFAULT) }
                )
            }
        } else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AcTokens.ShapeOuter)
                .background(palette.surface3)
                .horizontalScroll(rememberScrollState())
                .padding(AcTokens.PadContainer),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            InkBleedConfig.PRESETS.forEach { (label, preset) ->
                val isSelected = config == preset
                Box(
                    modifier = Modifier
                        .clip(AcTokens.ShapeInner)
                        .background(if (isSelected) palette.accent else palette.surface1)
                        .clickable { onConfigChange(preset) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = label,
                        style = AcType.monoReadout.copy(
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isSelected) palette.onAccent else palette.inkMuted
                    )
                }
            }
        }
    }

    SettingsGroupCard("Pigment & Core") {
        val shiftPct = (config.coreShiftRatio * 100f).roundToInt()
        AcFilledBarScrubber(config.inkDilution, { onConfigChange(config.copy(inkDilution = it)) }, label = "Pigment Dilution", formattedValue = "${(config.inkDilution * 100f).roundToInt()}%", valueRange = 0.05f..1.00f)
        AcFilledBarScrubber(config.coreShiftRatio, { onConfigChange(config.copy(coreShiftRatio = it)) }, label = "Core Shift", formattedValue = if (shiftPct >= 0) "+$shiftPct%" else "$shiftPct%", valueRange = -0.50f..0.50f)
        AcFilledBarScrubber(config.aaWidth, { onConfigChange(config.copy(aaWidth = it)) }, label = "Edge Anti-Aliasing", formattedValue = String.format(Locale.US, "%.2fpx", config.aaWidth), valueRange = 0.10f..2.50f)
    }

    SettingsGroupCard("Capillary Bleed & Optics") {
        AcFilledBarScrubber(config.bleedRatio, { onConfigChange(config.copy(bleedRatio = it)) }, label = "Bleed Width", formattedValue = "${(config.bleedRatio * 100f).roundToInt()}%", valueRange = 0.00f..1.50f)
        AcFilledBarScrubber(config.bleedBaseOpacity, { onConfigChange(config.copy(bleedBaseOpacity = it)) }, label = "Bleed Base Opacity", formattedValue = "${(config.bleedBaseOpacity * 100f).roundToInt()}%", valueRange = 0.00f..1.00f)
        AcFilledBarScrubber(config.bleedPower, { onConfigChange(config.copy(bleedPower = it)) }, label = "Bleed Falloff", formattedValue = String.format(Locale.US, "%.2f", config.bleedPower), valueRange = 0.50f..4.50f)
        AcFilledBarScrubber(config.meniscusRim, { onConfigChange(config.copy(meniscusRim = it)) }, label = "Meniscus Rim", formattedValue = "${(config.meniscusRim * 100f).roundToInt()}%", valueRange = 0.00f..1.00f)
        AcFilledBarScrubber(config.chromaHalo, { onConfigChange(config.copy(chromaHalo = it)) }, label = "Chroma Halo", formattedValue = "${(config.chromaHalo * 100f).roundToInt()}%", valueRange = 0.00f..1.00f)
    }

    SettingsGroupCard("Paper & Tessellation") {
        AcFilledBarScrubber(config.fiberFeathering, { onConfigChange(config.copy(fiberFeathering = it)) }, label = "Fiber Feathering", formattedValue = "${(config.fiberFeathering * 100f).roundToInt()}%", valueRange = 0.00f..1.00f)
        AcFilledBarScrubber(config.paperGrainMix, { onConfigChange(config.copy(paperGrainMix = it)) }, label = "Paper Grain Mix", formattedValue = "${(config.paperGrainMix * 100f).roundToInt()}%", valueRange = 0.00f..1.00f)
        AcFilledBarScrubber(config.quadMarginRatio, { onConfigChange(config.copy(quadMarginRatio = it)) }, label = "Quad Margin", formattedValue = "${(config.quadMarginRatio * 100f).roundToInt()}%", valueRange = 0.20f..1.60f)
    }
}

@Composable
private fun CanvasGridDetail(
    gridConfig: GridConfig,
    onGridConfigChange: (GridConfig) -> Unit,
    showPageSeparators: Boolean,
    onShowPageSeparatorsChange: (Boolean) -> Unit,
    pageFormat: PageFormat,
    onPageFormatChange: (PageFormat) -> Unit,
    margin: PdfMargin,
    onMarginChange: (PdfMargin) -> Unit
) {
    val palette = AcTheme.palette
    SettingsGroupCard("Dot-Matrix Grid") {
        SettingsToggleRow(
            "Background Grid",
            "Warm procedural GL grid synced to paper theme.",
            gridConfig.enabled,
            { onGridConfigChange(gridConfig.copy(enabled = it)) }
        )
        ExpandableSection(gridConfig.enabled) {
            AcSegmentedControl(
                items = GridStyle.entries,
                selectedItem = gridConfig.style,
                onItemSelected = { onGridConfigChange(gridConfig.copy(style = it)) },
                labelProvider = { it.displayName }
            )
            AcFilledBarScrubber(
                value = gridConfig.spacingPx,
                onValueChange = { onGridConfigChange(gridConfig.copy(spacingPx = it)) },
                label = "Spacing",
                formattedValue = "${gridConfig.spacingPx.roundToInt()}px",
                valueRange = 24f..96f
            )
            AcFilledBarScrubber(
                value = gridConfig.opacity,
                onValueChange = { onGridConfigChange(gridConfig.copy(opacity = it)) },
                label = "Opacity",
                formattedValue = "${(gridConfig.opacity * 100f).roundToInt()}%",
                valueRange = 0.05f..0.60f
            )
        }
    }

    SettingsGroupCard("Page Layout") {
        SettingsToggleRow(
            "Page Separators",
            "Hairline horizontal page guides matching PDF export.",
            showPageSeparators,
            onShowPageSeparatorsChange
        )
        ExpandableSection(showPageSeparators) {
            AcHairlineHorizontal()
            AcSectionLabel(text = "Paper Size")
            AcSegmentedControl(
                items = listOf(PageFormat.A4, PageFormat.LETTER, PageFormat.LEGAL_14),
                selectedItem = pageFormat,
                onItemSelected = onPageFormatChange,
                labelProvider = {
                    when (it) {
                        PageFormat.A4 -> "A4"
                        PageFormat.LETTER -> "Letter"
                        PageFormat.LEGAL_14 -> "Legal 14"
                    }
                }
            )
            AcSectionLabel(text = "Margins")
            AcSegmentedControl(
                items = PdfMargin.entries,
                selectedItem = margin,
                onItemSelected = onMarginChange,
                labelProvider = { it.shortName }
            )
            val worldH = PdfPagePaginator.getWorldPageHeight(pageFormat, margin.marginPt)
            Text(
                text = String.format(Locale.US, "INTERVAL // %.1f UNITS  (%s)", worldH, margin.description.uppercase()),
                style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                color = palette.inkSubtle
            )
        }
    }
}

@Composable
private fun GesturesDetail(
    multiFingerGesturesEnabled: Boolean,
    onMultiFingerGesturesEnabledChange: (Boolean) -> Unit
) {
    val palette = AcTheme.palette
    SettingsGroupCard("Multi-Touch Shortcuts") {
        SettingsToggleRow(
            "Tap Shortcuts",
            "Quick multi-finger gestures directly on the canvas.",
            multiFingerGesturesEnabled,
            onMultiFingerGesturesEnabledChange
        )
        AcHairlineHorizontal()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(AcTokens.ShapeInner)
                    .background(palette.surface3),
                contentAlignment = Alignment.Center
            ) {
                Text("2F", style = AcType.monoReadout.copy(fontWeight = FontWeight.Bold), color = palette.accent)
            }
            Column {
                Text("Two-Finger Tap", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                Text("Undo last stroke or action", fontSize = 12.sp, color = palette.inkSubtle)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(AcTokens.ShapeInner)
                    .background(palette.surface3),
                contentAlignment = Alignment.Center
            ) {
                Text("3F", style = AcType.monoReadout.copy(fontWeight = FontWeight.Bold), color = palette.accent)
            }
            Column {
                Text("Three-Finger Tap", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                Text("Redo last undone stroke or action", fontSize = 12.sp, color = palette.inkSubtle)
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
    val palette = AcTheme.palette
    SettingsGroupCard("Backup Location") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text("Backup Folder", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                Text(
                    text = if (isBackupFolderConfigured) backupFolderDisplayName else "UNCONFIGURED // SELECT FOLDER",
                    style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                    color = if (isBackupFolderConfigured) palette.accent else palette.inkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AcButton(
                text = if (isBackupFolderConfigured) "Change" else "Choose",
                variant = AcButtonVariant.SECONDARY,
                onClick = onSelectBackupFolder
            )
        }
        AcHairlineHorizontal()
        SettingsToggleRow(
            "Auto-Snapshot",
            "Create incremental snapshot automatically when app moves to background.",
            autoBackupEnabled && isBackupFolderConfigured,
            onAutoBackupEnabledChange,
            enabled = isBackupFolderConfigured
        )
    }

    SettingsGroupCard("Snapshot Actions") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AcButton(
                text = if (isBackupInProgress) "Saving…" else "Backup Now",
                icon = Icons.Default.Save,
                variant = AcButtonVariant.PRIMARY,
                isBusy = isBackupInProgress,
                enabled = isBackupFolderConfigured && !isBackupInProgress && !isRestoreInProgress,
                onClick = onBackupNow,
                modifier = Modifier.weight(1f)
            )
            AcButton(
                text = "Timeline",
                icon = Icons.Default.Restore,
                variant = AcButtonVariant.SECONDARY,
                enabled = isBackupFolderConfigured && !isBackupInProgress && !isRestoreInProgress,
                onClick = onRestoreClicked,
                modifier = Modifier.weight(1f)
            )
        }
        if (lastBackupTimeFormatted.isNotBlank()) {
            Text(
                text = "LAST SNAPSHOT // ${lastBackupTimeFormatted.uppercase()}",
                style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                color = palette.inkSubtle,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun HandwritingDetail(
    modelStatus: ModelDownloadStatus,
    onDownloadModel: (() -> Unit)?
) {
    val palette = AcTheme.palette
    SettingsGroupCard("Offline Handwriting Engine") {
        val statusText = when (modelStatus) {
            is ModelDownloadStatus.Checking -> "CHECKING LOCAL CACHE…"
            is ModelDownloadStatus.Ready -> "READY // 100% OFFLINE"
            is ModelDownloadStatus.Downloading -> "DOWNLOADING (~20MB)…"
            is ModelDownloadStatus.NotDownloaded -> "NOT INSTALLED (~20MB)"
            is ModelDownloadStatus.Failed -> "FAILED // ${modelStatus.message.uppercase()}"
        }
        val statusColor = when (modelStatus) {
            is ModelDownloadStatus.Ready -> palette.pigment2
            is ModelDownloadStatus.Downloading, is ModelDownloadStatus.Checking -> palette.accent
            is ModelDownloadStatus.Failed -> palette.danger
            else -> palette.inkSubtle
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(AcTokens.ShapeInner)
                    .background(palette.pigment4.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = palette.pigment4, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("English Model (en-US)", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                Text(
                    text = statusText,
                    style = AcType.monoTelemetry.copy(fontSize = 10.5.sp),
                    color = statusColor,
                    modifier = Modifier.acSavePulse(modelStatus is ModelDownloadStatus.Downloading || modelStatus is ModelDownloadStatus.Checking)
                )
            }
        }
        Text(
            text = "Enables full-text handwriting search, lasso copy-as-text, and math solving on-device with zero network dependencies.",
            fontSize = 12.5.sp,
            color = palette.inkMuted
        )
        if (modelStatus is ModelDownloadStatus.NotDownloaded || modelStatus is ModelDownloadStatus.Failed) {
            AcButton(
                text = "Download Model (~20MB)",
                icon = Icons.Default.Download,
                variant = AcButtonVariant.PRIMARY,
                onClick = { onDownloadModel?.invoke() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HelpGuideDetail() {
    val palette = AcTheme.palette
    val entries = listOf(
        Triple("⌘K", "Command Palette", "Open quick actions, jump to notes, switch tools, toggle theme or grid."),
        Triple("1 / 2 / 3", "Writing Tools", "Switch between Fountain Pen (1), Pencil (2), and Highlighter (3)."),
        Triple("E / L", "Eraser & Lasso", "Press E for Eraser, L for Lasso. Hold any pen tool to tune ink physics."),
        Triple("⌘B", "Sidebar Toggle", "Collapse or expand the docked Folders & Notes panes."),
        Triple("2F / 3F", "Multi-Touch Undo/Redo", "Two-finger tap to undo, three-finger tap to redo on canvas."),
        Triple("HOLD", "Destructive Sweep", "Hold delete/clear/restore controls for 450ms — zero confirmation modals."),
        Triple("MATH", "Lasso Math Solver", "Circle an equation with Lasso and press Solve Math to insert ink answer."),
        Triple("SWIPE", "Sidebar Actions", "Swipe right on a note to export PDF/MD; swipe left to hold-delete.")
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AcTokens.ShapeOuter)
    ) {
        entries.forEachIndexed { index, (code, title, desc) ->
            val zebraBg = if (index % 2 == 1) palette.surface2 else palette.surface1
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(zebraBg)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .clip(AcTokens.ShapeInner)
                        .background(palette.surface3)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(code, style = AcType.keycap, color = palette.accent, maxLines = 1)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                    Text(desc, fontSize = 12.sp, color = palette.inkMuted)
                }
            }
        }
    }
}
