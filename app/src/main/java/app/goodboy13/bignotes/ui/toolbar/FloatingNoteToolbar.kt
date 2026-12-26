package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.model.ActiveTool
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.core.model.InkBleedConfig
import app.goodboy13.bignotes.core.model.PressureCurveDefaults
import app.goodboy13.bignotes.core.model.VelocityCurveDefaults
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcHairlineVertical
import app.goodboy13.bignotes.ui.components.AcKeycap
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.CustomIcons
import app.goodboy13.bignotes.ui.theme.InkColorItem
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactilePress
import kotlin.math.roundToInt

enum class DockEdge {
    TOP, BOTTOM, LEFT, RIGHT;

    val isHorizontal: Boolean get() = this == TOP || this == BOTTOM
    val isVertical: Boolean get() = this == LEFT || this == RIGHT
}

/**
 * Floating draggable edge-snapping toolbar styled strictly in Alabaster & Charcoal (v1.0):
 * - Crisp 1dp hairline border + low-alpha micro-lift shadow (`AcOverlaySurface`), ZERO backdrop blur.
 * - Concentric geometry: 6dp outer / 4dp padding / 2dp inner controls.
 * - Stacked CAD labels (icon over uppercase micro-label) + hover-only shortcut keycaps.
 * - Drag handle lets users reposition freely and snap cleanly to TOP, BOTTOM, LEFT, or RIGHT.
 * - Hold any writing pen tool (or tap TUNE) for the non-modal Ink & Feel popover.
 */
@Composable
fun FloatingNoteToolbar(
    activeTool: ActiveTool,
    onToolChange: (ActiveTool) -> Unit,
    strokeSize: Float,
    onStrokeSizeChange: (Float) -> Unit,
    eraserRadius: Float = 36f,
    onEraserRadiusChange: (Float) -> Unit = {},
    paletteColors: List<InkColorItem>,
    selectedColorIndex: Int,
    onColorSelect: (Int) -> Unit,
    zoomScale: Float,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onResetZoom: (() -> Unit)? = null,
    onInsertImage: (() -> Unit)? = null,
    initialDockEdge: DockEdge = DockEdge.TOP,
    initialPosFraction: Float = 0.5f,
    initialIsCollapsed: Boolean = false,
    onDockStateChanged: (edge: DockEdge, posFraction: Float, isCollapsed: Boolean) -> Unit = { _, _, _ -> },
    sidebarOffsetPx: Float = 0f,
    statusBarHeightPx: Float = 0f,
    headerReservedRightPx: Float = 0f,
    headerReservedBottomPx: Float = 0f,
    bottomBarHeightPx: Float = 0f,
    onRailThicknessChanged: ((DockEdge, Dp) -> Unit)? = null,
    inkBleedConfig: InkBleedConfig = InkBleedConfig.DEFAULT,
    onInkBleedConfigChange: ((InkBleedConfig) -> Unit)? = null,
    strokeStabilizationEnabled: Boolean = true,
    onStrokeStabilizationEnabledChange: ((Boolean) -> Unit)? = null,
    strokeStabilizationLevel: Float = 0.50f,
    onStrokeStabilizationLevelChange: ((Float) -> Unit)? = null,
    motionPredictionEnabled: Boolean = true,
    onMotionPredictionEnabledChange: ((Boolean) -> Unit)? = null,
    pressureBezier: BezierControlPoints = PressureCurveDefaults.STANDARD,
    onPressureBezierChange: ((BezierControlPoints) -> Unit)? = null,
    velocityBezier: BezierControlPoints = VelocityCurveDefaults.CALLIGRAPHIC,
    onVelocityBezierChange: ((BezierControlPoints) -> Unit)? = null,
    onOpenPenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    var dockEdge by remember { mutableStateOf(initialDockEdge) }
    var posFraction by remember { mutableFloatStateOf(initialPosFraction.coerceIn(0.10f, 0.90f)) }
    var isCollapsed by remember { mutableStateOf(initialIsCollapsed) }

    var isDragging by remember { mutableStateOf(false) }
    var liveDragOffset by remember { mutableStateOf(Offset.Zero) }
    var toolbarSizePx by remember { mutableStateOf(IntSize.Zero) }

    var isRadialOpen by remember { mutableStateOf(false) }
    var isTuningOpen by remember { mutableStateOf(false) }

    var fountainPenAnchor by remember { mutableStateOf(Offset.Zero) }
    var pencilAnchor by remember { mutableStateOf(Offset.Zero) }
    var highlighterAnchor by remember { mutableStateOf(Offset.Zero) }
    var eraserAnchor by remember { mutableStateOf(Offset.Zero) }
    var colorAnchor by remember { mutableStateOf(Offset.Zero) }
    var collapsedToolAnchor by remember { mutableStateOf(Offset.Zero) }

    val activeToolAnchor = if (isCollapsed) {
        collapsedToolAnchor
    } else {
        when (activeTool) {
            ActiveTool.PENCIL -> pencilAnchor
            ActiveTool.HIGHLIGHTER -> highlighterAnchor
            ActiveTool.PRECISION_ERASER, ActiveTool.WHOLE_STROKE_ERASER -> eraserAnchor
            else -> fountainPenAnchor
        }
    }

    var lastValidAnchor by remember { mutableStateOf(Offset.Zero) }
    if (activeToolAnchor != Offset.Zero) {
        lastValidAnchor = activeToolAnchor
    }

    var lastWritingTool by remember { mutableStateOf(ActiveTool.FOUNTAIN_PEN) }
    if (activeTool == ActiveTool.FOUNTAIN_PEN || activeTool == ActiveTool.PENCIL || activeTool == ActiveTool.HIGHLIGHTER) {
        lastWritingTool = activeTool
    }

    var lastEraserMode by remember { mutableStateOf(ActiveTool.PRECISION_ERASER) }
    if (activeTool == ActiveTool.PRECISION_ERASER || activeTool == ActiveTool.WHOLE_STROKE_ERASER) {
        lastEraserMode = activeTool
    }

    val topSafeY = maxOf(statusBarHeightPx, headerReservedBottomPx)
    val edgeGapPx = with(density) { 10.dp.toPx() }
    val snappedTargetOffset = remember(
        dockEdge, posFraction, toolbarSizePx, screenWidthPx, screenHeightPx,
        sidebarOffsetPx, topSafeY, bottomBarHeightPx
    ) {
        val tw = toolbarSizePx.width.toFloat()
        val th = toolbarSizePx.height.toFloat()
        val minX = sidebarOffsetPx + edgeGapPx
        val maxX = maxOf(minX, screenWidthPx - tw - edgeGapPx)
        val minY = topSafeY + edgeGapPx
        val maxY = maxOf(minY, screenHeightPx - bottomBarHeightPx - th - edgeGapPx)

        when (dockEdge) {
            DockEdge.TOP -> {
                val centerBias = sidebarOffsetPx + (screenWidthPx - sidebarOffsetPx - tw) * posFraction
                Offset(centerBias.coerceIn(minX, maxX), minY)
            }
            DockEdge.BOTTOM -> {
                val centerBias = sidebarOffsetPx + (screenWidthPx - sidebarOffsetPx - tw) * posFraction
                Offset(centerBias.coerceIn(minX, maxX), maxY)
            }
            DockEdge.LEFT -> {
                val centerY = topSafeY + (screenHeightPx - topSafeY - bottomBarHeightPx - th) * posFraction
                Offset(minX, centerY.coerceIn(minY, maxY))
            }
            DockEdge.RIGHT -> {
                val centerY = topSafeY + (screenHeightPx - topSafeY - bottomBarHeightPx - th) * posFraction
                Offset(maxX, centerY.coerceIn(minY, maxY))
            }
        }
    }

    val animatedOffset by animateOffsetAsState(
        targetValue = if (isDragging) liveDragOffset else snappedTargetOffset,
        animationSpec = if (isDragging || reducedMotion) snap() else tween(
            durationMillis = BigNotesMotion.BASE_MS,
            easing = BigNotesMotion.EaseSettle
        ),
        label = "floatingToolbarOffset"
    )

    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.02f else 1.0f,
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "floatingToolbarScale"
    )

    LaunchedEffect(dockEdge) {
        onRailThicknessChanged?.invoke(dockEdge, 0.dp)
    }

    val onDragStartHandler = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        isDragging = true
        liveDragOffset = animatedOffset
        isRadialOpen = false
        isTuningOpen = false
    }

    val onDragDeltaHandler: (Offset) -> Unit = { delta ->
        val tw = toolbarSizePx.width.toFloat()
        val th = toolbarSizePx.height.toFloat()
        val minX = sidebarOffsetPx + edgeGapPx
        val maxX = maxOf(minX, screenWidthPx - tw - edgeGapPx)
        val minY = topSafeY + edgeGapPx
        val maxY = maxOf(minY, screenHeightPx - bottomBarHeightPx - th - edgeGapPx)
        liveDragOffset = Offset(
            (liveDragOffset.x + delta.x).coerceIn(minX, maxX),
            (liveDragOffset.y + delta.y).coerceIn(minY, maxY)
        )
    }

    val onDragEndHandler = {
        isDragging = false
        val tw = toolbarSizePx.width.toFloat()
        val th = toolbarSizePx.height.toFloat()
        val usableW = (screenWidthPx - sidebarOffsetPx).coerceAtLeast(1f)
        val usableH = (screenHeightPx - topSafeY - bottomBarHeightPx).coerceAtLeast(1f)
        val relCenterX = (liveDragOffset.x + tw * 0.5f) - sidebarOffsetPx
        val relCenterY = (liveDragOffset.y + th * 0.5f) - topSafeY

        val distTop = relCenterY
        val distBottom = usableH - relCenterY
        val distLeft = relCenterX
        val distRight = usableW - relCenterX

        val newEdge = when (minOf(distTop, distBottom, distLeft, distRight)) {
            distTop -> DockEdge.TOP
            distBottom -> DockEdge.BOTTOM
            distLeft -> DockEdge.LEFT
            else -> DockEdge.RIGHT
        }
        dockEdge = newEdge
        posFraction = if (newEdge.isHorizontal) {
            ((relCenterX - tw * 0.5f) / (usableW - tw).coerceAtLeast(1f)).coerceIn(0.0f, 1.0f)
        } else {
            ((relCenterY - th * 0.5f) / (usableH - th).coerceAtLeast(1f)).coerceIn(0.0f, 1.0f)
        }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onDockStateChanged(dockEdge, posFraction, isCollapsed)
    }

    val isHorizontal = dockEdge.isHorizontal
    val maxToolbarWidthDp = with(density) { (screenWidthPx - sidebarOffsetPx - 20.dp.toPx()).coerceAtLeast(120f).toDp() }
    val maxToolbarHeightDp = with(density) { (screenHeightPx - topSafeY - bottomBarHeightPx - 20.dp.toPx()).coerceAtLeast(120f).toDp() }

    Box(modifier = modifier.fillMaxSize()) {
        // Transparent outside tap target (ZERO dim backdrop)
        if (isRadialOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Transparent)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { isRadialOpen = false })
                    }
            )
        }

        // Floating Crisp Hairline + Micro-Lift Toolbar (ZERO backdrop blur)
        AcOverlaySurface(
            shape = AcTokens.ShapeOuter,
            color = palette.surface1,
            elevation = if (isDragging) 10.dp else AcTokens.OverlayElevation,
            modifier = Modifier
                .offset { IntOffset(animatedOffset.x.roundToInt(), animatedOffset.y.roundToInt()) }
                .graphicsLayer {
                    scaleX = dragScale
                    scaleY = dragScale
                }
                .onSizeChanged { toolbarSizePx = it }
        ) {
            Box(
                modifier = Modifier.animateContentSize(
                    animationSpec = if (reducedMotion) snap() else tween(
                        durationMillis = BigNotesMotion.BASE_MS,
                        easing = BigNotesMotion.EaseSettle
                    )
                )
            ) {
                val contentBlock: @Composable () -> Unit = {
                    FloatingDragHandle(
                        isHorizontal = isHorizontal,
                        onDragStart = onDragStartHandler,
                        onDragDelta = onDragDeltaHandler,
                        onDragEnd = onDragEndHandler
                    )

                    if (isHorizontal) {
                        AcHairlineVertical(modifier = Modifier.height(26.dp).padding(horizontal = 2.dp))
                    } else {
                        AcHairlineHorizontal(modifier = Modifier.width(34.dp).padding(vertical = 2.dp))
                    }

                    ToolRailContent(
                        isHorizontal = isHorizontal,
                        isCollapsed = isCollapsed,
                        activeTool = activeTool,
                        lastWritingTool = lastWritingTool,
                        lastEraserMode = lastEraserMode,
                        paletteColors = paletteColors,
                        selectedColorIndex = selectedColorIndex,
                        canUndo = canUndo,
                        canRedo = canRedo,
                        isTuningOpen = isTuningOpen,
                        onToolChange = { tool ->
                            isRadialOpen = false
                            onToolChange(tool)
                        },
                        onSelectOrToggleRadial = { tool ->
                            isTuningOpen = false
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (activeTool != tool) onToolChange(tool)
                            else isRadialOpen = !isRadialOpen
                        },
                        onEraserModeSwitch = { next ->
                            lastEraserMode = next
                            isTuningOpen = false
                            onToolChange(next)
                        },
                        onToggleRadial = {
                            isTuningOpen = false
                            isRadialOpen = !isRadialOpen
                        },
                        onLongClickTool = { tool ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            isRadialOpen = false
                            if (activeTool != tool) onToolChange(tool)
                            if (onInkBleedConfigChange != null) isTuningOpen = true
                            else onOpenPenSettings?.invoke()
                        },
                        onToggleTuning = {
                            isRadialOpen = false
                            isTuningOpen = !isTuningOpen
                        },
                        onCollapsedAnchor = { collapsedToolAnchor = it },
                        onFountainAnchor = { fountainPenAnchor = it },
                        onPencilAnchor = { pencilAnchor = it },
                        onHighlighterAnchor = { highlighterAnchor = it },
                        onEraserAnchor = { eraserAnchor = it },
                        onColorAnchor = { colorAnchor = it },
                        onUndo = onUndo,
                        onRedo = onRedo,
                        onInsertImage = onInsertImage,
                        onSetCollapsed = { nextCollapsed ->
                            isCollapsed = nextCollapsed
                            isRadialOpen = false
                            if (nextCollapsed) isTuningOpen = false
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDockStateChanged(dockEdge, posFraction, nextCollapsed)
                        }
                    )
                }

                if (isHorizontal) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .widthIn(max = maxToolbarWidthDp)
                            .horizontalScroll(rememberScrollState())
                            .padding(AcTokens.PadContainer)
                    ) {
                        contentBlock()
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .heightIn(max = maxToolbarHeightDp)
                            .verticalScroll(rememberScrollState())
                            .padding(AcTokens.PadContainer)
                    ) {
                        contentBlock()
                    }
                }
            }
        }

        // Non-modal live Ink & Feel tuning popover
        if (onInkBleedConfigChange != null && toolbarSizePx != IntSize.Zero) {
            InkPenTuningPopover(
                visible = isTuningOpen && !isRadialOpen,
                toolbarOffsetPx = animatedOffset,
                toolbarSizePx = toolbarSizePx,
                dockEdge = dockEdge,
                inkBleedConfig = inkBleedConfig,
                onInkBleedConfigChange = onInkBleedConfigChange,
                strokeStabilizationEnabled = strokeStabilizationEnabled,
                onStrokeStabilizationEnabledChange = { onStrokeStabilizationEnabledChange?.invoke(it) },
                strokeStabilizationLevel = strokeStabilizationLevel,
                onStrokeStabilizationLevelChange = { onStrokeStabilizationLevelChange?.invoke(it) },
                motionPredictionEnabled = motionPredictionEnabled,
                onMotionPredictionEnabledChange = { onMotionPredictionEnabledChange?.invoke(it) },
                pressureBezier = pressureBezier,
                onPressureBezierChange = { onPressureBezierChange?.invoke(it) },
                velocityBezier = velocityBezier,
                onVelocityBezierChange = { onVelocityBezierChange?.invoke(it) },
                onOpenAdvancedSettings = {
                    isTuningOpen = false
                    onOpenPenSettings?.invoke()
                },
                onDismiss = { isTuningOpen = false }
            )
        }

        // Crisp hairline color + size + bottom-bar scrubber popover
        val effectiveAnchor = if (isRadialOpen && colorAnchor != Offset.Zero && activeTool == ActiveTool.LASSO) {
            colorAnchor
        } else lastValidAnchor
        if (effectiveAnchor != Offset.Zero) {
            RadialColorSizeFlyout(
                visible = isRadialOpen && activeToolAnchor != Offset.Zero,
                anchorCenterPx = effectiveAnchor,
                dockEdge = dockEdge,
                paletteColors = paletteColors,
                selectedColorIndex = selectedColorIndex,
                onColorSelect = onColorSelect,
                strokeSize = strokeSize,
                onStrokeSizeChange = onStrokeSizeChange,
                isEraser = activeTool == ActiveTool.PRECISION_ERASER || activeTool == ActiveTool.WHOLE_STROKE_ERASER,
                eraserRadius = eraserRadius,
                onEraserRadiusChange = onEraserRadiusChange,
                onDismiss = { isRadialOpen = false }
            )
        }
    }
}

@Composable
private fun FloatingDragHandle(
    isHorizontal: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    val palette = AcTheme.palette
    Box(
        modifier = Modifier
            .size(
                width = if (isHorizontal) 18.dp else 48.dp,
                height = if (isHorizontal) 40.dp else 18.dp
            )
            .clip(AcTokens.ShapeInner)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Architectural 3-bar grip mark
        if (isHorizontal) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(16.dp)
                            .background(palette.inkSubtle.copy(alpha = 0.55f))
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .background(palette.inkSubtle.copy(alpha = 0.55f))
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolRailContent(
    isHorizontal: Boolean,
    isCollapsed: Boolean,
    activeTool: ActiveTool,
    lastWritingTool: ActiveTool,
    lastEraserMode: ActiveTool,
    paletteColors: List<InkColorItem>,
    selectedColorIndex: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    isTuningOpen: Boolean,
    onToolChange: (ActiveTool) -> Unit,
    onSelectOrToggleRadial: (ActiveTool) -> Unit,
    onEraserModeSwitch: (ActiveTool) -> Unit,
    onToggleRadial: () -> Unit,
    onLongClickTool: (ActiveTool) -> Unit,
    onToggleTuning: () -> Unit,
    onCollapsedAnchor: (Offset) -> Unit,
    onFountainAnchor: (Offset) -> Unit,
    onPencilAnchor: (Offset) -> Unit,
    onHighlighterAnchor: (Offset) -> Unit,
    onEraserAnchor: (Offset) -> Unit,
    onColorAnchor: (Offset) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onInsertImage: (() -> Unit)?,
    onSetCollapsed: (Boolean) -> Unit
) {
    val activeColor = paletteColors.getOrNull(selectedColorIndex)?.color ?: Color.Black
    val divider: @Composable () -> Unit = {
        if (isHorizontal) {
            AcHairlineVertical(modifier = Modifier.height(26.dp).padding(horizontal = 3.dp))
        } else {
            AcHairlineHorizontal(modifier = Modifier.width(34.dp).padding(vertical = 3.dp))
        }
    }

    if (isCollapsed) {
        CadToolButton(
            icon = toolIcon(lastWritingTool),
            label = toolShortLabel(lastWritingTool),
            isSelected = activeTool == lastWritingTool,
            colorPip = activeColor,
            onClick = { onSelectOrToggleRadial(lastWritingTool) },
            onLongClick = { onLongClickTool(lastWritingTool) },
            onPositioned = onCollapsedAnchor,
            isHorizontalRail = isHorizontal
        )
        EraserCadButton(
            activeTool = activeTool,
            lastEraserMode = lastEraserMode,
            isHorizontalRail = isHorizontal,
            onModeSwitch = onEraserModeSwitch,
            onToggleRadial = onToggleRadial,
            onPositioned = onEraserAnchor
        )
        divider()
        CadToolButton(
            icon = Icons.AutoMirrored.Filled.Undo,
            label = "UNDO",
            shortcut = "⌘Z",
            enabled = canUndo,
            onClick = onUndo,
            isHorizontalRail = isHorizontal
        )
        CadToolButton(
            icon = Icons.AutoMirrored.Filled.Redo,
            label = "REDO",
            shortcut = "⇧Z",
            enabled = canRedo,
            onClick = onRedo,
            isHorizontalRail = isHorizontal
        )
        CadToolButton(
            icon = Icons.Default.UnfoldMore,
            label = "MORE",
            onClick = { onSetCollapsed(false) },
            isHorizontalRail = isHorizontal
        )
    } else {
        CadToolButton(
            icon = CustomIcons.FountainPen,
            label = "INK",
            shortcut = "1",
            isSelected = activeTool == ActiveTool.FOUNTAIN_PEN,
            colorPip = if (activeTool == ActiveTool.FOUNTAIN_PEN) activeColor else null,
            onClick = { onSelectOrToggleRadial(ActiveTool.FOUNTAIN_PEN) },
            onLongClick = { onLongClickTool(ActiveTool.FOUNTAIN_PEN) },
            onPositioned = onFountainAnchor,
            isHorizontalRail = isHorizontal
        )
        CadToolButton(
            icon = CustomIcons.Pencil,
            label = "PENCIL",
            shortcut = "2",
            isSelected = activeTool == ActiveTool.PENCIL,
            colorPip = if (activeTool == ActiveTool.PENCIL) activeColor else null,
            onClick = { onSelectOrToggleRadial(ActiveTool.PENCIL) },
            onLongClick = { onLongClickTool(ActiveTool.PENCIL) },
            onPositioned = onPencilAnchor,
            isHorizontalRail = isHorizontal
        )
        CadToolButton(
            icon = CustomIcons.Highlighter,
            label = "HL",
            shortcut = "3",
            isSelected = activeTool == ActiveTool.HIGHLIGHTER,
            colorPip = if (activeTool == ActiveTool.HIGHLIGHTER) activeColor else null,
            onClick = { onSelectOrToggleRadial(ActiveTool.HIGHLIGHTER) },
            onLongClick = { onLongClickTool(ActiveTool.HIGHLIGHTER) },
            onPositioned = onHighlighterAnchor,
            isHorizontalRail = isHorizontal
        )
        EraserCadButton(
            activeTool = activeTool,
            lastEraserMode = lastEraserMode,
            isHorizontalRail = isHorizontal,
            onModeSwitch = onEraserModeSwitch,
            onToggleRadial = onToggleRadial,
            onPositioned = onEraserAnchor
        )
        CadToolButton(
            icon = Icons.Default.Gesture,
            label = "LASSO",
            shortcut = "L",
            isSelected = activeTool == ActiveTool.LASSO,
            onClick = { onToolChange(ActiveTool.LASSO) },
            isHorizontalRail = isHorizontal
        )
        if (onInsertImage != null) {
            CadToolButton(
                icon = Icons.Default.AddPhotoAlternate,
                label = "IMG",
                onClick = onInsertImage,
                isHorizontalRail = isHorizontal
            )
        }
        CadToolButton(
            icon = Icons.Default.Tune,
            label = "TUNE",
            isSelected = isTuningOpen,
            onClick = onToggleTuning,
            isHorizontalRail = isHorizontal
        )

        divider()

        CadToolButton(
            icon = Icons.AutoMirrored.Filled.Undo,
            label = "UNDO",
            shortcut = "⌘Z",
            enabled = canUndo,
            onClick = onUndo,
            isHorizontalRail = isHorizontal
        )
        CadToolButton(
            icon = Icons.AutoMirrored.Filled.Redo,
            label = "REDO",
            shortcut = "⇧Z",
            enabled = canRedo,
            onClick = onRedo,
            isHorizontalRail = isHorizontal
        )

        divider()

        val palette = AcTheme.palette
        Box(
            modifier = Modifier
                .width(if (isHorizontal) 46.dp else 48.dp)
                .height(40.dp)
                .clip(AcTokens.ShapeInner)
                .clickable(onClick = onToggleRadial)
                .onGloballyPositioned { coords ->
                    val b = coords.boundsInRoot()
                    onColorAnchor(Offset(b.left + b.width * 0.5f, b.top + b.height * 0.5f))
                }
                .padding(horizontal = 2.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(15.dp)
                        .clip(AcTokens.ShapeInner)
                        .background(activeColor)
                        .border(1.dp, palette.hairline, AcTokens.ShapeInner)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "COLOR",
                    style = AcType.railMicroLabel.copy(fontSize = 8.5.sp),
                    color = palette.inkMuted,
                    maxLines = 1
                )
            }
        }

        CadToolButton(
            icon = Icons.Default.UnfoldLess,
            label = "FOLD",
            onClick = { onSetCollapsed(true) },
            isHorizontalRail = isHorizontal
        )
    }
}

private fun toolIcon(tool: ActiveTool): ImageVector = when (tool) {
    ActiveTool.FOUNTAIN_PEN -> CustomIcons.FountainPen
    ActiveTool.PENCIL -> CustomIcons.Pencil
    ActiveTool.HIGHLIGHTER -> CustomIcons.Highlighter
    else -> CustomIcons.FountainPen
}

private fun toolShortLabel(tool: ActiveTool): String = when (tool) {
    ActiveTool.FOUNTAIN_PEN -> "INK"
    ActiveTool.PENCIL -> "PENCIL"
    ActiveTool.HIGHLIGHTER -> "HL"
    else -> "INK"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CadToolButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    isHorizontalRail: Boolean,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    shortcut: String? = null,
    colorPip: Color? = null,
    onLongClick: (() -> Unit)? = null,
    onPositioned: ((Offset) -> Unit)? = null
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()

    val targetBg = when {
        isSelected -> palette.surface3
        isHovered && enabled -> palette.surface3.copy(alpha = 0.65f)
        else -> Color.Transparent
    }
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "cadToolBg"
    )
    val contentTint = when {
        !enabled -> palette.inkSubtle.copy(alpha = 0.42f)
        isSelected -> palette.accent
        else -> palette.inkMuted
    }

    Box(
        modifier = modifier
            .width(if (isHorizontalRail) 46.dp else 48.dp)
            .height(40.dp)
            .tactilePress(isPressed = isPressed && enabled, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeInner)
            .background(bgColor)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .then(
                if (enabled) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                } else Modifier
            )
            .then(
                if (onPositioned != null) {
                    Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        onPositioned(Offset(b.left + b.width * 0.5f, b.top + b.height * 0.5f))
                    }
                } else Modifier
            )
    ) {
        if (isSelected) {
            Box(
                modifier = if (isHorizontalRail) {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(palette.accent)
                } else {
                    Modifier
                        .align(Alignment.CenterStart)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(palette.accent)
                }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentTint,
                    modifier = Modifier.size(16.dp)
                )
                if (colorPip != null) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .align(Alignment.BottomEnd)
                            .offset(x = 5.dp, y = 2.dp)
                            .clip(AcTokens.ShapeInner)
                            .background(colorPip)
                            .border(1.dp, palette.surface1, AcTokens.ShapeInner)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = AcType.railMicroLabel.copy(fontSize = 8.5.sp),
                color = if (isSelected) palette.ink else contentTint,
                maxLines = 1,
                softWrap = false
            )
        }

        if (shortcut != null && isHovered && enabled) {
            AcKeycap(
                keys = shortcut,
                visible = true,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(1.dp)
            )
        }
    }
}

@Composable
private fun EraserCadButton(
    activeTool: ActiveTool,
    lastEraserMode: ActiveTool,
    isHorizontalRail: Boolean,
    onModeSwitch: (ActiveTool) -> Unit,
    onToggleRadial: () -> Unit,
    onPositioned: (Offset) -> Unit
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val isPrecision = activeTool == ActiveTool.PRECISION_ERASER
    val isStroke = activeTool == ActiveTool.WHOLE_STROKE_ERASER
    val isActive = isPrecision || isStroke
    var isPressed by remember { mutableStateOf(false) }

    val label = if (isStroke) "E·STRK" else "ERASE"
    val icon = if (isStroke) Icons.Default.DeleteSweep else Icons.Default.AutoFixNormal

    Box(
        modifier = Modifier
            .width(if (isHorizontalRail) 46.dp else 48.dp)
            .height(40.dp)
            .tactilePress(isPressed = isPressed, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeInner)
            .background(if (isActive) palette.surface3 else Color.Transparent)
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                onPositioned(Offset(b.left + b.width * 0.5f, b.top + b.height * 0.5f))
            }
            .pointerInput(isActive, isPrecision, lastEraserMode) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (!isActive) onModeSwitch(lastEraserMode)
                        else if (isPrecision) onToggleRadial()
                        else onModeSwitch(ActiveTool.PRECISION_ERASER)
                    },
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val next = if (isStroke) ActiveTool.PRECISION_ERASER else ActiveTool.WHOLE_STROKE_ERASER
                        onModeSwitch(next)
                    }
                )
            }
    ) {
        if (isActive) {
            Box(
                modifier = if (isHorizontalRail) {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(palette.accent)
                } else {
                    Modifier
                        .align(Alignment.CenterStart)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(palette.accent)
                }
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = if (isStroke) "Stroke Eraser" else "Precision Eraser",
                tint = if (isActive) palette.accent else palette.inkMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = AcType.railMicroLabel.copy(fontSize = 8.5.sp),
                color = if (isActive) palette.ink else palette.inkMuted,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
