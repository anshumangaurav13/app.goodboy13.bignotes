package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import app.goodboy13.bignotes.ui.components.AcFilledBarScrubber
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.components.AcSectionLabel
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.InkColorItem
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactilePress
import java.util.Locale
import kotlin.math.roundToInt

private val FLYOUT_STROKE_SIZES = listOf(2f, 3f, 5f, 7f, 9f, 17f)
val ERASER_SIZES = listOf(16f, 24f, 36f, 48f, 64f, 80f)

/**
 * Crisp Hairline + Micro-Lift color & size popover (v1.0):
 * - Zero backdrop blur, zero dim backdrop
 * - Concentric 6dp outer / 4dp pad / 2dp inner geometry
 * - Filled bar scrubber for continuous fine width/radius control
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
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val edgePadPx = with(density) { 8.dp.toPx() }
    val anchorGapPx = with(density) { 30.dp.toPx() }

    var boxSizePx by remember { mutableStateOf(IntSize.Zero) }
    val fallbackWidthPx = with(density) { 232.dp.toPx() }
    val fallbackHeightPx = with(density) { (if (isEraser) 118.dp else 172.dp).toPx() }
    val bw = if (boxSizePx.width > 0) boxSizePx.width.toFloat() else fallbackWidthPx
    val bh = if (boxSizePx.height > 0) boxSizePx.height.toFloat() else fallbackHeightPx

    val targetX = when (dockEdge) {
        DockEdge.LEFT -> anchorCenterPx.x + anchorGapPx
        DockEdge.RIGHT -> anchorCenterPx.x - bw - anchorGapPx
        DockEdge.TOP, DockEdge.BOTTOM -> anchorCenterPx.x - bw * 0.5f
    }.coerceIn(edgePadPx, maxOf(edgePadPx, screenWidthPx - bw - edgePadPx))

    val minSafeY = with(density) { (AcTokens.HeaderHeight + 32.dp).toPx() }
    val targetY = when (dockEdge) {
        DockEdge.TOP -> anchorCenterPx.y + anchorGapPx
        DockEdge.BOTTOM -> anchorCenterPx.y - bh - anchorGapPx
        DockEdge.LEFT, DockEdge.RIGHT -> anchorCenterPx.y - bh * 0.5f
    }.coerceIn(maxOf(edgePadPx, minSafeY), maxOf(minSafeY, screenHeightPx - bh - edgePadPx))

    val transformOrigin = when (dockEdge) {
        DockEdge.TOP -> TransformOrigin(0.5f, 0f)
        DockEdge.BOTTOM -> TransformOrigin(0.5f, 1f)
        DockEdge.LEFT -> TransformOrigin(0f, 0.5f)
        DockEdge.RIGHT -> TransformOrigin(1f, 0.5f)
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion)) +
                scaleIn(
                    initialScale = 0.96f,
                    transformOrigin = transformOrigin,
                    animationSpec = BigNotesMotion.enterTween(reducedMotion = reducedMotion)
                ),
            exit = fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)) +
                scaleOut(
                    targetScale = 0.97f,
                    transformOrigin = transformOrigin,
                    animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)
                ),
            modifier = Modifier
                .offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
                .onSizeChanged { boxSizePx = it }
        ) {
            AcOverlaySurface(
                shape = AcTokens.ShapeOuter,
                color = palette.surface1,
                elevation = AcTokens.OverlayElevation,
                modifier = Modifier.width(232.dp)
            ) {
                Column(
                    modifier = Modifier.padding(AcTokens.PadContainer + 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isEraser) {
                        AcSectionLabel(text = "Ink Swatch")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AcTokens.ShapeOuter)
                                .background(palette.surface2)
                                .padding(AcTokens.PadContainer),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            paletteColors.forEachIndexed { index, colorItem ->
                                ColorSwatchTile(
                                    color = colorItem.color,
                                    isSelected = index == selectedColorIndex,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onColorSelect(index)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        AcHairlineHorizontal()
                        AcSectionLabel(text = "Stroke Width")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AcTokens.ShapeOuter)
                                .background(palette.surface2)
                                .padding(AcTokens.PadContainer),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FLYOUT_STROKE_SIZES.forEach { sizeVal ->
                                SizePresetTile(
                                    dotDiameterDp = ((sizeVal / 17f) * 10f + 3f).coerceIn(3f, 13f),
                                    isSelected = kotlin.math.abs(strokeSize - sizeVal) < 0.25f,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onStrokeSizeChange(sizeVal)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        AcFilledBarScrubber(
                            label = "Fine Width",
                            formattedValue = String.format(Locale.US, "%.1fpx", strokeSize),
                            value = strokeSize,
                            valueRange = 1f..28f,
                            onValueChange = onStrokeSizeChange,
                            height = 36.dp
                        )
                    } else {
                        AcSectionLabel(text = "Eraser Diameter")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AcTokens.ShapeOuter)
                                .background(palette.surface2)
                                .padding(AcTokens.PadContainer),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ERASER_SIZES.forEachIndexed { index, sizeVal ->
                                SizePresetTile(
                                    dotDiameterDp = (4f + index * 2f).coerceAtMost(14f),
                                    isSelected = kotlin.math.abs(eraserRadius - sizeVal) < 2f,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onEraserRadiusChange(sizeVal)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        AcFilledBarScrubber(
                            label = "Radius",
                            formattedValue = String.format(Locale.US, "%.0fpx", eraserRadius),
                            value = eraserRadius,
                            valueRange = 10f..100f,
                            onValueChange = onEraserRadiusChange,
                            height = 36.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchTile(
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .height(28.dp)
            .tactilePress(isPressed = isPressed, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeInner)
            .background(color)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) palette.accent else palette.hairline.copy(alpha = 0.6f),
                shape = AcTokens.ShapeInner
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
                    .size(5.dp)
                    .clip(AcTokens.ShapeInner)
                    .background(if (color.luminance() > 0.5f) Color(0xFF1A1918) else Color(0xFFFAF9F6))
            )
        }
    }
}

@Composable
private fun SizePresetTile(
    dotDiameterDp: Float,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .height(28.dp)
            .tactilePress(isPressed = isPressed, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeInner)
            .background(if (isSelected) palette.surface0 else palette.surface3)
            .then(
                if (isSelected) Modifier.border(1.5.dp, palette.accent, AcTokens.ShapeInner) else Modifier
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
                .size(dotDiameterDp.dp)
                .clip(AcTokens.ShapeInner)
                .background(if (isSelected) palette.accent else palette.inkMuted)
        )
    }
}
