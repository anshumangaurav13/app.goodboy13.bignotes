package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.goodboy13.bignotes.ui.components.AppleGlassSurface
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.InkColorItem
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactileScale
import kotlin.math.roundToInt

private val FLYOUT_STROKE_SIZES = listOf(2f, 3f, 5f, 7f, 9f, 17f)
val ERASER_SIZES = listOf(16f, 24f, 36f, 48f, 64f, 80f)

/**
 * Compact pure Apple frosted popover box for tool colors and stroke/eraser sizes.
 * Automatically aligns horizontally when docked TOP/BOTTOM and vertically when docked LEFT/RIGHT.
 */
@Composable
fun RadialColorSizeFlyout(
    visible: Boolean,
    anchorCenterPx: Offset,
    dockEdge: DockEdge,
    paletteColors: List<InkColorItem>,
    selectedColorIndex: Int,
    onColorSelect: (Int) -> Unit,
    strokeSize: Float,
    onStrokeSizeChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isEraser: Boolean = false,
    eraserRadius: Float = 36f,
    onEraserRadiusChange: (Float) -> Unit = {}
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val accent = AppleColors.systemBlue(isDark)

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val edgePadPx = with(density) { 10.dp.toPx() }
    val anchorGapPx = with(density) { 26.dp.toPx() }

    var boxSizePx by remember { mutableStateOf(IntSize.Zero) }
    val isHorizontalLayout = dockEdge.isHorizontal

    val fallbackWidthPx = with(density) { (if (isHorizontalLayout) 196.dp else if (isEraser) 40.dp else 72.dp).toPx() }
    val fallbackHeightPx = with(density) { (if (isHorizontalLayout) if (isEraser) 40.dp else 72.dp else 196.dp).toPx() }
    val bw = if (boxSizePx.width > 0) boxSizePx.width.toFloat() else fallbackWidthPx
    val bh = if (boxSizePx.height > 0) boxSizePx.height.toFloat() else fallbackHeightPx

    val targetX = when (dockEdge) {
        DockEdge.LEFT -> anchorCenterPx.x + anchorGapPx
        DockEdge.RIGHT -> anchorCenterPx.x - bw - anchorGapPx
        DockEdge.TOP, DockEdge.BOTTOM -> anchorCenterPx.x - bw * 0.5f
    }.coerceIn(edgePadPx, maxOf(edgePadPx, screenWidthPx - bw - edgePadPx))

    val targetY = when (dockEdge) {
        DockEdge.TOP -> anchorCenterPx.y + anchorGapPx
        DockEdge.BOTTOM -> anchorCenterPx.y - bh - anchorGapPx
        DockEdge.LEFT, DockEdge.RIGHT -> anchorCenterPx.y - bh * 0.5f
    }.coerceIn(edgePadPx, maxOf(edgePadPx, screenHeightPx - bh - edgePadPx))

    val transformOrigin = when (dockEdge) {
        DockEdge.TOP -> TransformOrigin(0.5f, 0f)
        DockEdge.BOTTOM -> TransformOrigin(0.5f, 1f)
        DockEdge.LEFT -> TransformOrigin(0f, 0.5f)
        DockEdge.RIGHT -> TransformOrigin(1f, 0.5f)
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(BigNotesMotion.enterTween(150, reducedMotion)) +
                scaleIn(
                    initialScale = 0.88f,
                    transformOrigin = transformOrigin,
                    animationSpec = BigNotesMotion.iosSpring(dampingRatio = 0.76f, stiffness = 460f, reducedMotion = reducedMotion)
                ),
            exit = fadeOut(BigNotesMotion.exitTween(110, reducedMotion)) +
                scaleOut(
                    targetScale = 0.92f,
                    transformOrigin = transformOrigin,
                    animationSpec = BigNotesMotion.exitTween(110, reducedMotion)
                ),
            modifier = Modifier
                .offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
                .onSizeChanged { boxSizePx = it }
        ) {
            AppleGlassSurface(
                shape = RoundedCornerShape(15.dp),
                elevation = 10.dp,
                alpha = 0.95f
            ) {
                if (isEraser) {
                    if (isHorizontalLayout) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ERASER_SIZES.forEachIndexed { index, sizeVal ->
                                EraserSizeButton(
                                    index = index,
                                    isSelected = kotlin.math.abs(eraserRadius - sizeVal) < 2f,
                                    accent = accent,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onEraserRadiusChange(sizeVal)
                                    }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ERASER_SIZES.forEachIndexed { index, sizeVal ->
                                EraserSizeButton(
                                    index = index,
                                    isSelected = kotlin.math.abs(eraserRadius - sizeVal) < 2f,
                                    accent = accent,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onEraserRadiusChange(sizeVal)
                                    }
                                )
                            }
                        }
                    }
                } else if (isHorizontalLayout) {
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Colors Row
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            paletteColors.forEachIndexed { index, colorItem ->
                                ColorSwatchItem(
                                    color = colorItem.color,
                                    isSelected = index == selectedColorIndex,
                                    accent = accent,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onColorSelect(index)
                                    }
                                )
                            }
                        }

                        // Hairline Divider (bounded by IntrinsicSize.Max)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.75.dp)
                                .background(AppleColors.separator(isDark))
                        )

                        // Sizes Row
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FLYOUT_STROKE_SIZES.forEach { sizeVal ->
                                StrokeSizeButton(
                                    sizeVal = sizeVal,
                                    isSelected = kotlin.math.abs(strokeSize - sizeVal) < 0.1f,
                                    accent = accent,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onStrokeSizeChange(sizeVal)
                                    }
                                )
                            }
                        }
                    }
                } else {
                    // Vertical Layout (for LEFT / RIGHT toolbar docking)
                    Row(
                        modifier = Modifier
                            .height(IntrinsicSize.Max)
                            .padding(horizontal = 7.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Colors Column
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            paletteColors.forEachIndexed { index, colorItem ->
                                ColorSwatchItem(
                                    color = colorItem.color,
                                    isSelected = index == selectedColorIndex,
                                    accent = accent,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onColorSelect(index)
                                    }
                                )
                            }
                        }

                        // Vertical Hairline Divider (bounded by IntrinsicSize.Max)
                        Box(
                            modifier = Modifier
                                .width(0.75.dp)
                                .fillMaxHeight()
                                .background(AppleColors.separator(isDark))
                        )

                        // Sizes Column
                        Column(
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            FLYOUT_STROKE_SIZES.forEach { sizeVal ->
                                StrokeSizeButton(
                                    sizeVal = sizeVal,
                                    isSelected = kotlin.math.abs(strokeSize - sizeVal) < 0.1f,
                                    accent = accent,
                                    reducedMotion = reducedMotion,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onStrokeSizeChange(sizeVal)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchItem(
    color: Color,
    isSelected: Boolean,
    accent: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = Modifier
            .size(24.dp)
            .tactileScale(
                isPressed = isPressed,
                isSelected = isSelected,
                selectedScale = 1.10f,
                reducedMotion = reducedMotion
            )
            .shadow(if (isSelected) 3.dp else 1.dp, CircleShape)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (isSelected) 2.dp else 0.75.dp,
                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.65f),
                shape = CircleShape
            )
            .then(
                if (isSelected) Modifier.border(1.25.dp, accent, CircleShape) else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(5.5.dp)
                    .clip(CircleShape)
                    .background(if (color.luminance() > 0.5f) Color.Black else Color.White)
            )
        }
    }
}

@Composable
private fun StrokeSizeButton(
    sizeVal: Float,
    isSelected: Boolean,
    accent: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val dotDiameterDp = when (sizeVal.roundToInt()) {
        2 -> 3.dp
        3 -> 4.5.dp
        5 -> 6.5.dp
        7 -> 9.dp
        9 -> 11.dp
        17 -> 14.dp
        else -> ((sizeVal / 17.0f) * 11f + 3f).dp.coerceIn(3.dp, 14.dp)
    }

    val containerBg by animateColorAsState(
        targetValue = if (isSelected) accent.copy(alpha = if (isDark) 0.28f else 0.14f) else AppleColors.fillTertiary(isDark),
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "strokeSizeBg"
    )

    Box(
        modifier = Modifier
            .size(26.dp)
            .tactileScale(
                isPressed = isPressed,
                isSelected = isSelected,
                selectedScale = 1.07f,
                reducedMotion = reducedMotion
            )
            .clip(CircleShape)
            .background(containerBg)
            .then(
                if (isSelected) Modifier.border(1.25.dp, accent, CircleShape) else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(dotDiameterDp)
                .clip(CircleShape)
                .background(
                    if (isSelected) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                )
        )
    }
}

@Composable
private fun EraserSizeButton(
    index: Int,
    isSelected: Boolean,
    accent: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val previewDotDp = when (index) {
        0 -> 3.5.dp
        1 -> 5.5.dp
        2 -> 8.dp
        3 -> 10.5.dp
        4 -> 13.dp
        else -> 15.dp
    }

    val containerBg by animateColorAsState(
        targetValue = if (isSelected) accent.copy(alpha = if (isDark) 0.28f else 0.14f) else AppleColors.fillTertiary(isDark),
        animationSpec = BigNotesMotion.snappyTween(reducedMotion = reducedMotion),
        label = "eraserSizeBg"
    )

    Box(
        modifier = Modifier
            .size(26.dp)
            .tactileScale(
                isPressed = isPressed,
                isSelected = isSelected,
                selectedScale = 1.07f,
                reducedMotion = reducedMotion
            )
            .clip(CircleShape)
            .background(containerBg)
            .then(
                if (isSelected) Modifier.border(1.25.dp, accent, CircleShape) else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(previewDotDp)
                .clip(CircleShape)
                .background(
                    if (isSelected) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                )
        )
    }
}
