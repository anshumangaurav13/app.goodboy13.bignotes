package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.model.ActiveTool
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.core.model.InkBleedConfig
import app.goodboy13.bignotes.core.model.PressureCurveDefaults
import app.goodboy13.bignotes.core.model.VelocityCurveDefaults
import app.goodboy13.bignotes.ui.components.AppleGlassSurface
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.CustomIcons
import app.goodboy13.bignotes.ui.theme.InkColorItem
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactileScale
import kotlin.math.roundToInt

enum class DockEdge {
    TOP, BOTTOM, LEFT, RIGHT;

    val isHorizontal: Boolean get() = this == TOP || this == BOTTOM
    val isVertical: Boolean get() = this == LEFT || this == RIGHT
}

/**
 * Pure Apple PencilKit-inspired collapsible floating toolbar that morphs cleanly
 * between horizontal (TOP/BOTTOM) and vertical (LEFT/RIGHT) layouts.
 * Pen settings / live tuning is opened by holding any writing pen tool.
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
    onVelocityBezierChange: ((VelocityControlPointsAlias) -> Unit)? = null,
    onOpenPenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    var dockEdge by remember { mutableStateOf(initialDockEdge) }
    var posFraction by remember { mutableFloatStateOf(initialPosFraction.coerceIn(0.15f, 0.85f)) }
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
    var collapsedToolAnchor by remember { mutableStateOf(Offset.Zero) }

    val activeToolAnchor = if (isCollapsed) {
        collapsedToolAnchor
    } else {
        when (activeTool) {
            ActiveTool.PENCIL -> pencilAnchor
            ActiveTool.HIGHLIGHTER -> highlighterAnchor
            ActiveTool.PRECISION_ERASER -> eraserAnchor
            else -> fountainPenAnchor
        }
    }

    var lastWritingTool by remember { mutableStateOf(ActiveTool.FOUNTAIN_PEN) }
    if (activeTool == ActiveTool.FOUNTAIN_PEN || activeTool == ActiveTool.PENCIL || activeTool == ActiveTool.HIGHLIGHTER) {
        lastWritingTool = activeTool
    }

    var lastEraserMode by remember { mutableStateOf(ActiveTool.PRECISION_ERASER) }

    val snappedTargetOffset = remember(
        dockEdge, posFraction, toolbarSizePx, screenWidthPx, screenHeightPx,
        sidebarOffsetPx, statusBarHeightPx, headerReservedRightPx, headerReservedBottomPx
    ) {
        val tw = toolbarSizePx.width.toFloat()
        val th = toolbarSizePx.height.toFloat()
        val edgePad = with(density) { 8.dp.toPx() }
        val topBaseY = statusBarHeightPx + with(density) { 10.dp.toPx() }

        when (dockEdge) {
            DockEdge.TOP -> {
                val baseMinX = sidebarOffsetPx + edgePad
                val maxAvailableBesideHeader = screenWidthPx - edgePad - (maxOf(sidebarOffsetPx, headerReservedRightPx) + edgePad)
                val fitsBesideHeader = headerReservedRightPx <= 0f || maxAvailableBesideHeader >= tw
                val minX = if (fitsBesideHeader && headerReservedRightPx > 0f) {
                    maxOf(baseMinX, headerReservedRightPx + edgePad)
                } else {
                    baseMinX
                }
                val maxX = maxOf(minX, screenWidthPx - tw - edgePad)
                val clampedX = ((screenWidthPx - tw) * posFraction).coerceIn(minX, maxX)
                val targetY = if (fitsBesideHeader) {
                    topBaseY
                } else {
                    maxOf(topBaseY, headerReservedBottomPx + edgePad)
                }
                Offset(clampedX, targetY)
            }
            DockEdge.BOTTOM -> {
                val minX = sidebarOffsetPx + edgePad
                val maxX = maxOf(minX, screenWidthPx - tw - edgePad)
                val clampedX = ((screenWidthPx - tw) * posFraction).coerceIn(minX, maxX)
                Offset(clampedX, maxOf(edgePad, screenHeightPx - th - with(density) { 18.dp.toPx() }))
            }
            DockEdge.LEFT -> {
                val minY = maxOf(statusBarHeightPx, headerReservedBottomPx) + edgePad
                val maxY = maxOf(minY, screenHeightPx - th - edgePad)
                val clampedY = ((screenHeightPx - th) * posFraction).coerceIn(minY, maxY)
                Offset(sidebarOffsetPx + with(density) { 10.dp.toPx() }, clampedY)
            }
            DockEdge.RIGHT -> {
                val minY = statusBarHeightPx + edgePad
                val maxY = maxOf(minY, screenHeightPx - th - edgePad)
                val clampedY = ((screenHeightPx - th) * posFraction).coerceIn(minY, maxY)
                Offset(maxOf(edgePad, screenWidthPx - tw - with(density) { 10.dp.toPx() }), clampedY)
            }
        }
    }

    val animatedOffset by animateOffsetAsState(
        targetValue = if (isDragging) liveDragOffset else snappedTargetOffset,
        animationSpec = if (isDragging || reducedMotion) snap() else spring(
            stiffness = 440f,
            dampingRatio = 0.78f
        ),
        label = "FloatingToolbarPositionAnimation"
    )

    val toolbarDragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.03f else 1.0f,
        animationSpec = BigNotesMotion.iosBouncySpring(reducedMotion = reducedMotion),
        label = "FloatingToolbarDragScale"
    )

    var lastValidAnchor by remember { mutableStateOf(Offset.Zero) }
    if (activeToolAnchor != Offset.Zero) {
        lastValidAnchor = activeToolAnchor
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
        liveDragOffset = Offset(
            (liveDragOffset.x + delta.x).coerceIn(0f, maxOf(0f, screenWidthPx - tw)),
            (liveDragOffset.y + delta.y).coerceIn(0f, maxOf(0f, screenHeightPx - th))
        )
    }

    val onDragEndHandler = {
        isDragging = false
        val tw = toolbarSizePx.width.toFloat()
        val th = toolbarSizePx.height.toFloat()
        val centerX = liveDragOffset.x + tw / 2f
        val centerY = liveDragOffset.y + th / 2f

        val distTop = centerY
        val distBottom = screenHeightPx - centerY
        val distLeft = centerX
        val distRight = screenWidthPx - centerX

        val newEdge = when (minOf(distTop, distBottom, distLeft, distRight)) {
            distTop -> DockEdge.TOP
            distBottom -> DockEdge.BOTTOM
            distLeft -> DockEdge.LEFT
            else -> DockEdge.RIGHT
        }
        dockEdge = newEdge
        posFraction = if (newEdge.isHorizontal) {
            (centerX / screenWidthPx).coerceIn(0.15f, 0.85f)
        } else {
            (centerY / screenHeightPx).coerceIn(0.15f, 0.85f)
        }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onDockStateChanged(dockEdge, posFraction, isCollapsed)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Staging scrim backdrop ONLY for radial flyout (tuning popover stays non-modal so user can draw beside it!)
        AnimatedVisibility(
            visible = isRadialOpen,
            enter = fadeIn(animationSpec = BigNotesMotion.enterTween(160, reducedMotion)),
            exit = fadeOut(animationSpec = BigNotesMotion.exitTween(120, reducedMotion))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.14f))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { isRadialOpen = false })
                    }
            )
        }

        // Unified Pure Apple Frosted Glass Toolbar Pill
        AppleGlassSurface(
            shape = RoundedCornerShape(26.dp),
            elevation = if (isDragging) 16.dp else 10.dp,
            alpha = 0.92f,
            modifier = Modifier
                .offset {
                    IntOffset(
                        animatedOffset.x.roundToInt(),
                        animatedOffset.y.roundToInt()
                    )
                }
                .graphicsLayer {
                    scaleX = toolbarDragScale
                    scaleY = toolbarDragScale
                }
                .onSizeChanged { toolbarSizePx = it }
        ) {
            Box(
                modifier = Modifier.animateContentSize(
                    animationSpec = BigNotesMotion.iosSpring(
                        dampingRatio = 0.78f,
                        stiffness = 440f,
                        reducedMotion = reducedMotion
                    )
                )
            ) {
                val isHorizontal = dockEdge.isHorizontal
                val innerContent: @Composable () -> Unit = {
                    DragHandle(
                        isHorizontal = isHorizontal,
                        onDragStart = onDragStartHandler,
                        onDragDelta = onDragDeltaHandler,
                        onDragEnd = onDragEndHandler
                    )

                    if (isHorizontal) Spacer(modifier = Modifier.width(4.dp))
                    else Spacer(modifier = Modifier.height(4.dp))

                    ToolbarBody(
                        isHorizontal = isHorizontal,
                        isCollapsed = isCollapsed,
                        activeTool = activeTool,
                        lastWritingTool = lastWritingTool,
                        lastEraserMode = lastEraserMode,
                        paletteColors = paletteColors,
                        selectedColorIndex = selectedColorIndex,
                        canUndo = canUndo,
                        canRedo = canRedo,
                        zoomScale = zoomScale,
                        dockEdge = dockEdge,
                        onToolChange = { tool ->
                            isRadialOpen = false
                            onToolChange(tool)
                        },
                        onSelectOrToggleRadial = { tool ->
                            isTuningOpen = false
                            if (activeTool != tool) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToolChange(tool)
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isRadialOpen = !isRadialOpen
                            }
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
                            if (activeTool != tool) {
                                onToolChange(tool)
                            }
                            if (onInkBleedConfigChange != null) {
                                isTuningOpen = true
                            } else {
                                onOpenPenSettings?.invoke()
                            }
                        },
                        onCollapsedAnchor = { collapsedToolAnchor = it },
                        onFountainAnchor = { fountainPenAnchor = it },
                        onPencilAnchor = { pencilAnchor = it },
                        onHighlighterAnchor = { highlighterAnchor = it },
                        onEraserAnchor = { eraserAnchor = it },
                        onUndo = onUndo,
                        onRedo = onRedo,
                        onResetZoom = onResetZoom,
                        onInsertImage = onInsertImage,
                        onSetCollapsed = { collapsed ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isCollapsed = collapsed
                            isRadialOpen = false
                            if (collapsed) isTuningOpen = false
                            onDockStateChanged(dockEdge, posFraction, collapsed)
                        }
                    )
                }

                val maxToolbarWidthDp = with(density) {
                    maxOf(120f, screenWidthPx - sidebarOffsetPx - 16.dp.toPx()).toDp()
                }
                val maxToolbarHeightDp = with(density) {
                    maxOf(120f, screenHeightPx - statusBarHeightPx - 24.dp.toPx()).toDp()
                }
                if (isHorizontal) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .widthIn(max = maxToolbarWidthDp)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        innerContent()
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .heightIn(max = maxToolbarHeightDp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 5.dp, vertical = 8.dp)
                    ) {
                        innerContent()
                    }
                }
            }
        }

        // Anchored Non-Modal Live Canvas Tuning Popover (Opened by holding a pen tool)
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

        // Adaptive Apple Color & Size Box Popover
        if (lastValidAnchor != Offset.Zero) {
            RadialColorSizeFlyout(
                visible = isRadialOpen && activeToolAnchor != Offset.Zero,
                anchorCenterPx = lastValidAnchor,
                dockEdge = dockEdge,
                paletteColors = paletteColors,
                selectedColorIndex = selectedColorIndex,
                onColorSelect = onColorSelect,
                strokeSize = strokeSize,
                onStrokeSizeChange = onStrokeSizeChange,
                isEraser = activeTool == ActiveTool.PRECISION_ERASER,
                eraserRadius = eraserRadius,
                onEraserRadiusChange = onEraserRadiusChange,
                onDismiss = { isRadialOpen = false }
            )
        }
    }
}

private typealias VelocityControlPointsAlias = BezierControlPoints

@Composable
private fun ToolbarBody(
    isHorizontal: Boolean,
    isCollapsed: Boolean,
    activeTool: ActiveTool,
    lastWritingTool: ActiveTool,
    lastEraserMode: ActiveTool,
    paletteColors: List<InkColorItem>,
    selectedColorIndex: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    zoomScale: Float,
    dockEdge: DockEdge,
    onToolChange: (ActiveTool) -> Unit,
    onSelectOrToggleRadial: (ActiveTool) -> Unit,
    onEraserModeSwitch: (ActiveTool) -> Unit,
    onToggleRadial: () -> Unit,
    onLongClickTool: (ActiveTool) -> Unit,
    onCollapsedAnchor: (Offset) -> Unit,
    onFountainAnchor: (Offset) -> Unit,
    onPencilAnchor: (Offset) -> Unit,
    onHighlighterAnchor: (Offset) -> Unit,
    onEraserAnchor: (Offset) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onResetZoom: (() -> Unit)?,
    onInsertImage: (() -> Unit)?,
    onSetCollapsed: (Boolean) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val gapModifier = if (isHorizontal) Modifier.width(3.dp) else Modifier.height(3.dp)
    val smallGapModifier = if (isHorizontal) Modifier.width(2.dp) else Modifier.height(2.dp)

    if (isCollapsed) {
        WritingToolButton(
            tool = lastWritingTool,
            isActive = activeTool == lastWritingTool,
            currentColor = paletteColors.getOrNull(selectedColorIndex)?.color ?: Color.Black,
            dockEdge = dockEdge,
            onToolClick = { onSelectOrToggleRadial(lastWritingTool) },
            onPositioned = onCollapsedAnchor,
            onLongClick = { onLongClickTool(lastWritingTool) }
        )

        Spacer(modifier = gapModifier)

        EraserButton(
            activeTool = activeTool,
            lastEraserMode = lastEraserMode,
            dockEdge = dockEdge,
            onModeSwitch = onEraserModeSwitch,
            onPositioned = onEraserAnchor,
            onToggleRadial = onToggleRadial
        )

        Spacer(modifier = gapModifier)

        UndoRedoButtons(
            canUndo = canUndo,
            canRedo = canRedo,
            onUndo = onUndo,
            onRedo = onRedo,
            isHorizontal = isHorizontal
        )

        Spacer(modifier = gapModifier)

        AppleToolbarIconButton(
            icon = Icons.Default.UnfoldMore,
            contentDescription = "Expand Toolbar",
            onClick = { onSetCollapsed(false) },
            iconSize = 18.dp,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        )
    } else {
        WritingToolButton(
            tool = ActiveTool.FOUNTAIN_PEN,
            isActive = activeTool == ActiveTool.FOUNTAIN_PEN,
            currentColor = paletteColors.getOrNull(selectedColorIndex)?.color ?: Color.Black,
            dockEdge = dockEdge,
            onToolClick = { onSelectOrToggleRadial(ActiveTool.FOUNTAIN_PEN) },
            onPositioned = onFountainAnchor,
            onLongClick = { onLongClickTool(ActiveTool.FOUNTAIN_PEN) }
        )

        Spacer(modifier = smallGapModifier)

        WritingToolButton(
            tool = ActiveTool.PENCIL,
            isActive = activeTool == ActiveTool.PENCIL,
            currentColor = paletteColors.getOrNull(selectedColorIndex)?.color ?: Color.Black,
            dockEdge = dockEdge,
            onToolClick = { onSelectOrToggleRadial(ActiveTool.PENCIL) },
            onPositioned = onPencilAnchor,
            onLongClick = { onLongClickTool(ActiveTool.PENCIL) }
        )

        Spacer(modifier = smallGapModifier)

        WritingToolButton(
            tool = ActiveTool.HIGHLIGHTER,
            isActive = activeTool == ActiveTool.HIGHLIGHTER,
            currentColor = paletteColors.getOrNull(selectedColorIndex)?.color ?: Color.Yellow,
            dockEdge = dockEdge,
            onToolClick = { onSelectOrToggleRadial(ActiveTool.HIGHLIGHTER) },
            onPositioned = onHighlighterAnchor,
            onLongClick = { onLongClickTool(ActiveTool.HIGHLIGHTER) }
        )

        Spacer(modifier = smallGapModifier)

        EraserButton(
            activeTool = activeTool,
            lastEraserMode = lastEraserMode,
            dockEdge = dockEdge,
            onModeSwitch = onEraserModeSwitch,
            onPositioned = onEraserAnchor,
            onToggleRadial = onToggleRadial
        )

        Spacer(modifier = smallGapModifier)

        // Lasso
        val isLasso = activeTool == ActiveTool.LASSO
        AppleToolbarIconButton(
            icon = Icons.Default.Gesture,
            contentDescription = "Lasso Selection",
            isSelected = isLasso,
            onClick = { onToolChange(ActiveTool.LASSO) }
        )

        // Insert Image
        if (onInsertImage != null) {
            Spacer(modifier = smallGapModifier)
            AppleToolbarIconButton(
                icon = Icons.Default.AddPhotoAlternate,
                contentDescription = "Insert Image",
                onClick = onInsertImage
            )
        }

        if (isHorizontal) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .width(0.75.dp)
                    .height(20.dp)
                    .background(AppleColors.separator(isDark))
            )
        } else {
            Box(
                modifier = Modifier
                    .padding(vertical = 6.dp)
                    .height(0.75.dp)
                    .width(20.dp)
                    .background(AppleColors.separator(isDark))
            )
        }

        UndoRedoButtons(
            canUndo = canUndo,
            canRedo = canRedo,
            onUndo = onUndo,
            onRedo = onRedo,
            isHorizontal = isHorizontal
        )

        Spacer(modifier = smallGapModifier)
        ZoomIndicator(zoomScale = zoomScale, onResetZoom = onResetZoom)
        Spacer(modifier = smallGapModifier)

        AppleToolbarIconButton(
            icon = Icons.Default.UnfoldLess,
            contentDescription = "Collapse Toolbar",
            onClick = { onSetCollapsed(true) },
            iconSize = 18.dp,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
    }
}

@Composable
private fun DragHandle(
    isHorizontal: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val pillColor = if (isDark) Color.White.copy(alpha = 0.25f) else Color(0xFF3C3C43).copy(alpha = 0.25f)

    Box(
        modifier = Modifier
            .size(if (isHorizontal) 16.dp else 36.dp, if (isHorizontal) 36.dp else 16.dp)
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
        Box(
            modifier = Modifier
                .size(
                    width = if (isHorizontal) 4.dp else 20.dp,
                    height = if (isHorizontal) 20.dp else 4.dp
                )
                .clip(CircleShape)
                .background(pillColor)
        )
    }
}

@Composable
private fun AppleToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    iconSize: androidx.compose.ui.unit.Dp = 19.dp,
    tint: Color? = null
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val accent = AppleColors.systemBlue(isDark)
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) accent.copy(alpha = if (isDark) 0.24f else 0.14f) else Color.Transparent,
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "toolbarIconBg"
    )
    val iconColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
            isSelected -> accent
            tint != null -> tint
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
        },
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "toolbarIconTint"
    )

    Box(
        modifier = Modifier
            .size(34.dp)
            .tactileScale(
                isPressed = isPressed && enabled,
                isSelected = isSelected,
                pressedScale = 0.88f,
                selectedScale = 1.04f,
                reducedMotion = reducedMotion
            )
            .clip(CircleShape)
            .background(bgColor)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WritingToolButton(
    tool: ActiveTool,
    isActive: Boolean,
    currentColor: Color,
    dockEdge: DockEdge,
    onToolClick: () -> Unit,
    onPositioned: (Offset) -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val icon = when (tool) {
        ActiveTool.FOUNTAIN_PEN -> CustomIcons.FountainPen
        ActiveTool.PENCIL -> CustomIcons.Pencil
        ActiveTool.HIGHLIGHTER -> CustomIcons.Highlighter
        else -> CustomIcons.FountainPen
    }

    val accent = AppleColors.systemBlue(isDark)
    val containerBg by animateColorAsState(
        targetValue = if (isActive) accent.copy(alpha = if (isDark) 0.24f else 0.14f) else Color.Transparent,
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "writingToolBg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isActive) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "writingToolTint"
    )
    val pipScale by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = BigNotesMotion.iosBouncySpring(reducedMotion = reducedMotion),
        label = "writingToolPipScale"
    )
    val liftAmount by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = BigNotesMotion.iosBouncySpring(dampingRatio = 0.65f, stiffness = 460f, reducedMotion = reducedMotion),
        label = "writingToolLift"
    )

    val liftPx = with(LocalDensity.current) { 2.5.dp.toPx() } * liftAmount
    val liftOffsetX = when (dockEdge) {
        DockEdge.LEFT -> liftPx
        DockEdge.RIGHT -> -liftPx
        else -> 0f
    }
    val liftOffsetY = when (dockEdge) {
        DockEdge.TOP -> liftPx
        DockEdge.BOTTOM -> -liftPx
        else -> 0f
    }

    Box(
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer {
                translationX = liftOffsetX
                translationY = liftOffsetY
            }
            .tactileScale(
                isPressed = isPressed,
                isSelected = isActive,
                pressedScale = 0.87f,
                selectedScale = 1.07f,
                reducedMotion = reducedMotion
            )
            .clip(CircleShape)
            .background(containerBg)
            .then(
                if (isActive) {
                    Modifier.border(1.dp, accent.copy(alpha = 0.35f), CircleShape)
                } else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToolClick,
                onLongClick = onLongClick
            )
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                onPositioned(Offset(bounds.left + bounds.width / 2f, bounds.top + bounds.height / 2f))
            },
        contentAlignment = Alignment.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = tool.name,
                modifier = Modifier.size(19.dp),
                tint = iconTint
            )

            // Active Color Pip Dot (secondary action pop with crisp white halo)
            if (pipScale > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(7.5.dp)
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.5.dp, y = 2.5.dp)
                        .graphicsLayer {
                            scaleX = pipScale
                            scaleY = pipScale
                        }
                        .clip(CircleShape)
                        .background(currentColor)
                        .border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun EraserButton(
    activeTool: ActiveTool,
    lastEraserMode: ActiveTool,
    dockEdge: DockEdge,
    onModeSwitch: (ActiveTool) -> Unit,
    onPositioned: (Offset) -> Unit = {},
    onToggleRadial: () -> Unit = {}
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val isPrecision = activeTool == ActiveTool.PRECISION_ERASER
    val isStrokeEraser = activeTool == ActiveTool.WHOLE_STROKE_ERASER
    val isEraserActive = isPrecision || isStrokeEraser
    var isPressed by remember { mutableStateOf(false) }

    val accent = AppleColors.systemBlue(isDark)
    val containerBg by animateColorAsState(
        targetValue = if (isEraserActive) accent.copy(alpha = if (isDark) 0.24f else 0.14f) else Color.Transparent,
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "eraserBg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isEraserActive) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "eraserTint"
    )
    val liftAmount by animateFloatAsState(
        targetValue = if (isEraserActive) 1f else 0f,
        animationSpec = BigNotesMotion.iosBouncySpring(dampingRatio = 0.65f, stiffness = 460f, reducedMotion = reducedMotion),
        label = "eraserLift"
    )
    val liftPx = with(LocalDensity.current) { 2.5.dp.toPx() } * liftAmount
    val liftOffsetX = when (dockEdge) {
        DockEdge.LEFT -> liftPx
        DockEdge.RIGHT -> -liftPx
        else -> 0f
    }
    val liftOffsetY = when (dockEdge) {
        DockEdge.TOP -> liftPx
        DockEdge.BOTTOM -> -liftPx
        else -> 0f
    }

    Box(
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer {
                translationX = liftOffsetX
                translationY = liftOffsetY
            }
            .tactileScale(
                isPressed = isPressed,
                isSelected = isEraserActive,
                pressedScale = 0.87f,
                selectedScale = 1.07f,
                reducedMotion = reducedMotion
            )
            .clip(CircleShape)
            .background(containerBg)
            .then(
                if (isEraserActive) {
                    Modifier.border(1.dp, accent.copy(alpha = 0.35f), CircleShape)
                } else Modifier
            )
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                onPositioned(Offset(bounds.left + bounds.width / 2f, bounds.top + bounds.height / 2f))
            }
            .pointerInput(isEraserActive, isPrecision, lastEraserMode) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (!isEraserActive) {
                            onModeSwitch(lastEraserMode)
                        } else if (isPrecision) {
                            onToggleRadial()
                        } else {
                            onModeSwitch(ActiveTool.PRECISION_ERASER)
                        }
                    },
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val nextMode = if (isStrokeEraser) ActiveTool.PRECISION_ERASER else ActiveTool.WHOLE_STROKE_ERASER
                        onModeSwitch(nextMode)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isStrokeEraser) Icons.Default.DeleteSweep else Icons.Default.AutoFixNormal,
            contentDescription = if (isStrokeEraser) "Stroke Eraser (Long press to switch)" else "Partial Eraser (Tap for sizes, long press to switch)",
            modifier = Modifier.size(19.dp),
            tint = iconTint
        )
        if (isEraserActive) {
            Text(
                text = if (isStrokeEraser) "S" else "P",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                color = accent,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-3).dp, y = (-2).dp)
            )
        }
    }
}

@Composable
private fun UndoRedoButtons(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    isHorizontal: Boolean
) {
    if (isHorizontal) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppleToolbarIconButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                onClick = onUndo,
                enabled = canUndo,
                iconSize = 17.dp
            )
            AppleToolbarIconButton(
                icon = Icons.AutoMirrored.Filled.Redo,
                contentDescription = "Redo",
                onClick = onRedo,
                enabled = canRedo,
                iconSize = 17.dp
            )
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppleToolbarIconButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                onClick = onUndo,
                enabled = canUndo,
                iconSize = 17.dp
            )
            AppleToolbarIconButton(
                icon = Icons.AutoMirrored.Filled.Redo,
                contentDescription = "Redo",
                onClick = onRedo,
                enabled = canRedo,
                iconSize = 17.dp
            )
        }
    }
}

@Composable
private fun ZoomIndicator(
    zoomScale: Float,
    onResetZoom: (() -> Unit)?
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = Modifier
            .tactileScale(
                isPressed = isPressed && onResetZoom != null,
                pressedScale = 0.92f,
                reducedMotion = reducedMotion
            )
            .clip(CircleShape)
            .background(AppleColors.fillTertiary(isDark))
            .then(
                if (onResetZoom != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onResetZoom
                    )
                } else Modifier
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${(zoomScale * 100f).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)
        )
    }
}
