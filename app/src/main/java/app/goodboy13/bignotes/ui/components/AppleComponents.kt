package app.goodboy13.bignotes.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactileScale

/**
 * Pure Apple frosted vibrancy glass container with vertical specular rim and layered ambient shadow.
 */
@Composable
fun AppleGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    elevation: Dp = 10.dp,
    alpha: Float = 0.90f,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val glassGradient = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF2C2C2E).copy(alpha = (alpha + 0.04f).coerceAtMost(0.97f)),
                Color(0xFF1C1C1E).copy(alpha = alpha)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = (alpha + 0.06f).coerceAtMost(0.98f)),
                Color(0xFFF6F6FA).copy(alpha = alpha)
            )
        )
    }

    val specularRim = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.16f),
                Color.White.copy(alpha = 0.05f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.85f),
                Color(0xFF3C3C43).copy(alpha = 0.12f)
            )
        )
    }

    val shadowColor = if (isDark) Color.Black.copy(alpha = 0.55f) else Color(0xFF1C1C1E).copy(alpha = 0.16f)

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = shadowColor,
                spotColor = shadowColor
            )
            .clip(shape)
            .background(brush = glassGradient, shape = shape)
            .border(
                width = 0.75.dp,
                brush = specularRim,
                shape = shape
            ),
        content = content
    )
}

/**
 * Pure iOS UISwitch with authentic System Green track, spring-sliding circular thumb,
 * and Squash & Stretch thumb elongation while pressed.
 */
@Composable
fun AppleToggleSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val trackWidth = 48.dp
    val trackHeight = 28.dp
    val thumbSize = 24.dp
    val thumbPad = 2.dp
    val thumbStretch = if (isPressed && enabled) 4.dp else 0.dp

    val animatedThumbWidth by animateDpAsState(
        targetValue = thumbSize + thumbStretch,
        animationSpec = BigNotesMotion.iosBouncySpring(reducedMotion = reducedMotion),
        label = "appleSwitchThumbW"
    )
    val targetOffset = if (checked) {
        trackWidth - thumbPad - thumbSize - thumbStretch
    } else {
        thumbPad
    }
    val animatedThumbOffset by animateDpAsState(
        targetValue = targetOffset,
        animationSpec = BigNotesMotion.iosSpring(dampingRatio = 0.74f, stiffness = 460f, reducedMotion = reducedMotion),
        label = "appleSwitchOffset"
    )
    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> AppleColors.fillTertiary(isDark)
            checked -> AppleColors.systemGreen(isDark)
            else -> if (isDark) Color(0xFF39393D) else Color(0xFFE5E5EA)
        },
        animationSpec = BigNotesMotion.snappyTween(160, reducedMotion),
        label = "appleSwitchTrack"
    )

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(CircleShape)
            .background(trackColor)
            .then(
                if (enabled && onCheckedChange != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCheckedChange(!checked)
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = animatedThumbOffset)
                .size(width = animatedThumbWidth, height = thumbSize)
                .shadow(
                    elevation = if (enabled) 2.5.dp else 0.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.22f),
                    spotColor = Color.Black.copy(alpha = 0.22f)
                )
                .clip(CircleShape)
                .background(if (enabled) Color.White else Color.White.copy(alpha = 0.6f))
        )
    }
}

/**
 * Pure iOS UISlider with thin rounded track, System Blue fill, and elevated circular white knob
 * that scales responsively on touch.
 */
@Composable
fun AppleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)

    var isDragging by remember { mutableStateOf(false) }
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.16f else 1.0f,
        animationSpec = BigNotesMotion.iosBouncySpring(reducedMotion = reducedMotion),
        label = "appleSliderThumbScale"
    )

    val activeColor = AppleColors.systemBlue(isDark)
    val trackColor = if (isDark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6)

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)

    fun snapAndEmit(rawFrac: Float) {
        val f = rawFrac.coerceIn(0f, 1f)
        val snappedFrac = if (currentSteps > 0) {
            val stepCount = currentSteps + 1
            kotlin.math.round(f * stepCount) / stepCount
        } else f
        val mapped = currentRange.start + snappedFrac * (currentRange.endInclusive - currentRange.start)
        currentOnValueChange(mapped.coerceIn(currentRange.start, currentRange.endInclusive))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(valueRange, steps) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    snapAndEmit(offset.x / w)
                }
            }
            .pointerInput(valueRange, steps) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        snapAndEmit(offset.x / w)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        snapAndEmit(change.position.x / w)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val thumbDiameter = 20.dp
        val thumbDiameterPx = with(density) { thumbDiameter.toPx() }
        val usablePx = (totalWidthPx - thumbDiameterPx).coerceAtLeast(1f)
        val thumbX = with(density) { (fraction * usablePx).toDp() }

        // Track
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
        ) {
            val r = size.height / 2f
            drawRoundRect(
                color = trackColor,
                cornerRadius = CornerRadius(r, r)
            )
            val fillW = (thumbDiameterPx * 0.5f + fraction * usablePx).coerceIn(0f, size.width)
            drawRoundRect(
                color = activeColor,
                size = Size(fillW, size.height),
                cornerRadius = CornerRadius(r, r)
            )
        }

        // Elevated White Thumb
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .size(thumbDiameter)
                .graphicsLayer {
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .shadow(
                    elevation = if (isDragging) 5.dp else 3.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.25f)
                )
                .clip(CircleShape)
                .background(Color.White)
                .border(0.5.dp, Color.Black.copy(alpha = 0.06f), CircleShape)
        )
    }
}

/**
 * Pure iOS UISegmentedControl with sliding elevated thumb using spring physics.
 */
@Composable
fun <T> AppleSegmentedControl(
    items: List<T>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp
) {
    if (items.isEmpty()) return
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)

    val trackBg = AppleColors.fillTertiary(isDark)
    val thumbBg = if (isDark) Color(0xFF636366) else Color.White

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(9.dp))
            .background(trackBg)
            .padding(2.dp)
    ) {
        val segmentWidth = maxWidth / items.size
        val thumbOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = BigNotesMotion.iosSpring(dampingRatio = 0.78f, stiffness = 460f, reducedMotion = reducedMotion),
            label = "segmentedThumbOffset"
        )

        // Sliding Elevated Pill Thumb
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = if (isDark) 2.dp else 2.5.dp,
                    shape = RoundedCornerShape(7.dp),
                    ambientColor = Color.Black.copy(alpha = 0.16f),
                    spotColor = Color.Black.copy(alpha = 0.16f)
                )
                .clip(RoundedCornerShape(7.dp))
                .background(thumbBg)
        )

        // Labels + Subtle iOS Vertical Dividers
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selectedIndex
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .tactileScale(
                            isPressed = isPressed,
                            isSelected = false,
                            pressedScale = 0.95f,
                            reducedMotion = reducedMotion
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (!isSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onItemSelected(item)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelProvider(item),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                if (index < items.lastIndex && index != selectedIndex && index + 1 != selectedIndex) {
                    Box(
                        modifier = Modifier
                            .width(0.75.dp)
                            .height(height * 0.45f)
                            .background(AppleColors.separator(isDark))
                    )
                }
            }
        }
    }
}

/**
 * Iconic iOS circular filled close ('×') button.
 */
@Composable
fun AppleCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Close",
    enabled: Boolean = true
) {
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .size(28.dp)
            .tactileScale(
                isPressed = isPressed,
                pressedScale = 0.86f,
                reducedMotion = reducedMotion
            )
            .clip(CircleShape)
            .background(AppleColors.fillTertiary(isDark))
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.65f else 0.3f),
            modifier = Modifier.size(15.dp)
        )
    }
}
