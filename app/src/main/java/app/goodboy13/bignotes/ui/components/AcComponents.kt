package app.goodboy13.bignotes.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.acControlHeight
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import app.goodboy13.bignotes.ui.theme.tactilePress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 1px/1dp structural hairline dividers — used ONLY for pane, rail, header, and table boundaries.
 */
@Composable
fun AcHairlineHorizontal(
    modifier: Modifier = Modifier,
    color: Color = AcTheme.palette.hairline
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AcTokens.HairlineWidth)
            .background(color)
    )
}

@Composable
fun AcHairlineVertical(
    modifier: Modifier = Modifier,
    color: Color = AcTheme.palette.hairline
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(AcTokens.HairlineWidth)
            .background(color)
    )
}

/**
 * Tonal surface container (zero borders, zero drop shadows).
 * Respects concentric geometry: 6dp outer / 4dp pad / 2dp inner.
 */
@Composable
fun AcSurface(
    modifier: Modifier = Modifier,
    color: Color = AcTheme.palette.surface2,
    shape: Shape = AcTokens.ShapeOuter,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(color, shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Overlay / popover / menu / palette surface:
 * Crisp 1dp hairline border + low-alpha micro-lift shadow, ZERO backdrop blur.
 */
@Composable
fun AcOverlaySurface(
    modifier: Modifier = Modifier,
    shape: Shape = AcTokens.ShapeOuter,
    color: Color = AcTheme.palette.surface1,
    elevation: Dp = AcTokens.OverlayElevation,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = AcTheme.palette
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = palette.shadowLift,
                spotColor = palette.shadowLift
            )
            .clip(shape)
            .background(color, shape)
            .border(AcTokens.HairlineWidth, palette.hairline, shape),
        content = content
    )
}

/**
 * Section / inspector label: 12sp uppercase, 0.06em tracking.
 */
@Composable
fun AcSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AcTheme.palette.inkMuted
) {
    Text(
        text = text.uppercase(),
        style = AcType.sectionLabel,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Subtle warm dot-matrix background derived from the active surface ramp.
 */
fun Modifier.acDotMatrix(
    background: Color,
    dotColor: Color,
    spacingDp: Dp = 16.dp,
    dotRadiusDp: Dp = 1.dp
): Modifier = drawBehind {
    drawRect(color = background)
    val step = spacingDp.toPx().coerceAtLeast(8f)
    val r = dotRadiusDp.toPx()
    var y = step * 0.5f
    while (y < size.height) {
        var x = step * 0.5f
        while (x < size.width) {
            drawCircle(color = dotColor, radius = r, center = Offset(x, y))
            x += step
        }
        y += step
    }
}

/**
 * Hover-only shortcut keycap (`⌘K`, `R`, `1`, etc.).
 * Hidden at rest (alpha = 0), reveals cleanly on hover or focus-visible.
 */
@Composable
fun AcKeycap(
    keys: String,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val alphaAnim = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible, reducedMotion) {
        if (reducedMotion) {
            alphaAnim.snapTo(if (visible) 1f else 0f)
        } else {
            alphaAnim.animateTo(
                targetValue = if (visible) 1f else 0f,
                animationSpec = BigNotesMotion.fastTween(BigNotesMotion.FAST_MS, false)
            )
        }
    }
    if (alphaAnim.value > 0.01f) {
        Box(
            modifier = modifier
                .alpha(alphaAnim.value)
                .clip(AcTokens.ShapeInner)
                .background(palette.surface4)
                .padding(horizontal = 5.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = keys,
                style = AcType.keycap,
                color = palette.inkMuted,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Async button opacity pulse (used instead of blocking spinners during save/export/sync).
 */
@Composable
fun Modifier.acSavePulse(isSaving: Boolean): Modifier {
    if (!isSaving) return this
    val reducedMotion = rememberReducedMotion()
    if (reducedMotion) return this.graphicsLayer { alpha = 0.72f }
    val transition = rememberInfiniteTransition(label = "acSavePulse")
    val pulseState = transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.62f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = BigNotesMotion.SAVE_PULSE_MS / 2, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "acSavePulseAlpha"
    )
    // Read animated state in graphicsLayer so pulses execute on RenderThread without recomposition
    return this.graphicsLayer { alpha = pulseState.value }
}

enum class AcButtonVariant {
    PRIMARY,
    SECONDARY,
    GHOST,
    DANGER
}

/**
 * Core tactile button conforming to Alabaster & Charcoal v1.0:
 * - 2dp inner radius
 * - 36dp desktop / >=44dp touch height
 * - 80ms press scale (0.985) + tonal hover shift
 * - In-flight async work indicated via opacity pulse (zero spinners)
 */
@Composable
fun AcButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AcButtonVariant = AcButtonVariant.SECONDARY,
    icon: ImageVector? = null,
    shortcut: String? = null,
    enabled: Boolean = true,
    isBusy: Boolean = false,
    height: Dp = acControlHeight(),
    horizontalPadding: Dp = 12.dp
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val baseBg = when (variant) {
        AcButtonVariant.PRIMARY -> if (isHovered && enabled) palette.accentHover else palette.accent
        AcButtonVariant.SECONDARY -> if (isHovered && enabled) palette.surface4 else palette.surface3
        AcButtonVariant.GHOST -> if (isHovered && enabled) palette.surface3 else Color.Transparent
        AcButtonVariant.DANGER -> if (isHovered && enabled) palette.dangerSoft else palette.surface3
    }
    val bgColor by animateColorAsState(
        targetValue = if (!enabled && variant == AcButtonVariant.PRIMARY) palette.surface4 else baseBg,
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "acBtnBg"
    )
    val contentColor = when {
        !enabled -> palette.inkSubtle
        variant == AcButtonVariant.PRIMARY -> palette.onAccent
        variant == AcButtonVariant.DANGER -> palette.danger
        else -> palette.ink
    }

    Row(
        modifier = modifier
            .height(height)
            .tactilePress(isPressed = isPressed && enabled && !isBusy, reducedMotion = reducedMotion)
            .acSavePulse(isBusy)
            .clip(AcTokens.ShapeInner)
            .background(bgColor)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .then(
                if (enabled && !isBusy) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else Modifier
            )
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontFamily = androidx.compose.material3.MaterialTheme.typography.labelLarge.fontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (shortcut != null && (isHovered || isFocused)) {
            Spacer(modifier = Modifier.width(8.dp))
            AcKeycap(keys = shortcut, visible = true)
        }
    }
}

/**
 * Compact square/rectangular icon button (2dp radius, hover tonal shift, 0.985 press detent).
 */
@Composable
fun AcIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    activeTint: Color = AcTheme.palette.accent,
    activeBg: Color = AcTheme.palette.accent.copy(alpha = 0.14f)
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()

    val targetBg = when {
        isSelected -> activeBg
        isHovered && enabled -> palette.surface3
        else -> Color.Transparent
    }
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "acIconBtnBg"
    )
    val iconColor = when {
        !enabled -> palette.inkSubtle.copy(alpha = 0.45f)
        isSelected -> activeTint
        tint != null -> tint
        else -> palette.inkMuted
    }

    Box(
        modifier = modifier
            .size(size)
            .tactilePress(isPressed = isPressed && enabled, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeInner)
            .background(bgColor)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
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

/**
 * Compact 2dp close ('×') button matching concentric geometry.
 */
@Composable
fun AcCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Close",
    enabled: Boolean = true,
    size: Dp = 32.dp
) {
    val palette = AcTheme.palette
    AcIconButton(
        icon = Icons.Default.Close,
        contentDescription = contentDescription,
        onClick = onClick,
        enabled = enabled,
        size = size,
        iconSize = 16.dp,
        tint = palette.inkMuted,
        modifier = modifier.background(palette.surface3, AcTokens.ShapeInner)
    )
}

/**
 * Concentric tonal toggle switch (6dp outer / 2dp pad / 2dp inner flat block, zero shadow).
 */
@Composable
fun AcToggleControl(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val trackWidth = 44.dp
    val trackHeight = 24.dp
    val pad = 3.dp
    val thumbW = 18.dp
    val thumbH = 18.dp

    val thumbOffset by animateDpAsState(
        targetValue = if (checked) trackWidth - pad - thumbW else pad,
        animationSpec = BigNotesMotion.baseTween(reducedMotion = reducedMotion),
        label = "acToggleOffset"
    )
    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> palette.surface3
            checked -> palette.accent
            else -> palette.surface3
        },
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "acToggleTrack"
    )
    val thumbColor = when {
        !enabled -> palette.surface4
        checked -> palette.onAccent
        else -> palette.inkSubtle
    }

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .tactilePress(isPressed = isPressed && enabled, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeOuter)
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
                .offset(x = thumbOffset)
                .size(width = thumbW, height = thumbH)
                .clip(AcTokens.ShapeInner)
                .background(thumbColor)
        )
    }
}

/**
 * Filled Bar Scrubber (v1.0):
 * Range/numeric input rendered as a flat bar filled proportionally with translucent accent.
 * Supports pointer drag, tap-to-jump, and keyboard Left/Right/Up/Down arrow stepping.
 */
@Composable
fun AcFilledBarScrubber(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    formattedValue: String? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    height: Dp = 36.dp
) {
    val palette = AcTheme.palette
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)

    var isFocused by remember { mutableStateOf(false) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentRange by rememberUpdatedState(valueRange)
    val currentSteps by rememberUpdatedState(steps)

    fun emitFraction(rawFrac: Float) {
        val f = rawFrac.coerceIn(0f, 1f)
        val snapped = if (currentSteps > 0) {
            val stepCount = currentSteps + 1
            kotlin.math.round(f * stepCount) / stepCount
        } else f
        val mapped = currentRange.start + snapped * (currentRange.endInclusive - currentRange.start)
        currentOnValueChange(mapped.coerceIn(currentRange.start, currentRange.endInclusive))
    }

    val stepDelta = if (steps > 0) 1f / (steps + 1) else 0.02f
    val haloModifier = if (isFocused) {
        Modifier.border(2.dp, palette.accentHalo, AcTokens.ShapeInner)
    } else Modifier

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(AcTokens.ShapeInner)
            .background(palette.surface3)
            .then(haloModifier)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionRight, Key.DirectionUp -> {
                            emitFraction(fraction + stepDelta)
                            true
                        }
                        Key.DirectionLeft, Key.DirectionDown -> {
                            emitFraction(fraction - stepDelta)
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .pointerInput(valueRange, steps) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    emitFraction(offset.x / w)
                }
            }
            .pointerInput(valueRange, steps) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        emitFraction(offset.x / w)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        emitFraction(change.position.x / w)
                    }
                )
            }
    ) {
        // Proportional filled bar (accent @ 0.14/0.22 alpha + crisp 2dp bottom rule — never slices through label text)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val fillW = (size.width * fraction).coerceIn(0f, size.width)
            if (fillW > 0f) {
                drawRect(
                    color = palette.accent.copy(alpha = if (palette.isDark) 0.24f else 0.14f),
                    topLeft = Offset.Zero,
                    size = Size(fillW, size.height)
                )
                val barH = 2.dp.toPx()
                drawRect(
                    color = palette.accent,
                    topLeft = Offset(0f, size.height - barH),
                    size = Size(fillW, barH)
                )
            }
        }

        if (label != null || formattedValue != null) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (label != null) {
                    Text(
                        text = label,
                        fontFamily = androidx.compose.material3.MaterialTheme.typography.bodySmall.fontFamily,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (formattedValue != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formattedValue,
                        style = AcType.monoReadout,
                        color = palette.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Concentric Segmented Control (6dp outer surface3 / 4dp pad / 2dp active inner tile).
 */
@Composable
fun <T> AcSegmentedControl(
    items: List<T>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp
) {
    if (items.isEmpty()) return
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(AcTokens.ShapeOuter)
            .background(palette.surface3)
            .padding(AcTokens.PadContainer)
    ) {
        val segmentWidth = maxWidth / items.size
        val thumbOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = BigNotesMotion.baseTween(reducedMotion = reducedMotion),
            label = "acSegOffset"
        )

        // Sliding flat tonal thumb (zero drop shadow)
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(AcTokens.ShapeInner)
                .background(palette.surface0)
        )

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
                        .tactilePress(isPressed = isPressed, reducedMotion = reducedMotion)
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
                        fontFamily = androidx.compose.material3.MaterialTheme.typography.labelMedium.fontFamily,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) palette.ink else palette.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

/**
 * Recessed Tonal Well Input (v1.0):
 * Sits one tonal step recessed (surface3) with no border;
 * Focus steps to surface0 with a translucent accent halo ring.
 */
@Composable
fun AcWellInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    height: Dp = 36.dp,
    focusRequester: FocusRequester? = null,
    imeAction: ImeAction = ImeAction.Search,
    onImeAction: (() -> Unit)? = null,
    monospace: Boolean = false
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val bgColor by animateColorAsState(
        targetValue = if (isFocused) palette.surface0 else palette.surface3,
        animationSpec = BigNotesMotion.baseTween(reducedMotion = reducedMotion),
        label = "acWellBg"
    )
    val haloColor by animateColorAsState(
        targetValue = if (isFocused) palette.accentHalo else Color.Transparent,
        animationSpec = BigNotesMotion.baseTween(reducedMotion = reducedMotion),
        label = "acWellHalo"
    )

    Box(
        modifier = modifier
            .height(height)
            .drawBehind {
                if (haloColor.alpha > 0.01f) {
                    val spread = 3.dp.toPx()
                    drawRoundRect(
                        color = haloColor,
                        topLeft = Offset(-spread, -spread),
                        size = Size(size.width + spread * 2f, size.height + spread * 2f),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
            }
            .clip(AcTokens.ShapeInner)
            .background(bgColor)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (isFocused) palette.accent else palette.inkMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    interactionSource = interactionSource,
                    textStyle = if (monospace) {
                        AcType.monoReadout.copy(color = palette.ink, fontSize = 13.sp)
                    } else {
                        androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                            color = palette.ink,
                            fontSize = 14.sp
                        )
                    },
                    cursorBrush = SolidColor(palette.accent),
                    keyboardOptions = KeyboardOptions(imeAction = imeAction),
                    keyboardActions = KeyboardActions(
                        onSearch = { onImeAction?.invoke() },
                        onDone = { onImeAction?.invoke() },
                        onGo = { onImeAction?.invoke() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                    decorationBox = { innerTextField ->
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(
                                text = placeholder,
                                style = if (monospace) {
                                    AcType.monoReadout.copy(color = palette.inkSubtle, fontSize = 12.5.sp)
                                } else {
                                    androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                                        color = palette.inkSubtle,
                                        fontSize = 13.5.sp
                                    )
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                )
            }
            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(6.dp))
                trailingContent()
            }
        }
    }
}

/**
 * 450ms Hold-to-Sweep Destructive Button (v1.0):
 * Replaces confirmation modals for delete/reset/clear/prune/overwrite actions.
 * Holding pointer-down or Space/Enter sweeps a tonal fill across the control over 450ms;
 * releasing early cancels and resets in 80ms; completing fires [onConfirm] once.
 */
@Composable
fun AcHoldToConfirmButton(
    label: String,
    holdingLabel: String = "Keep holding…",
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = acControlHeight(),
    sweepColor: Color = AcTheme.palette.dangerSoft,
    contentColor: Color = AcTheme.palette.danger,
    backgroundColor: Color = AcTheme.palette.surface3,
    holdDurationMs: Int = AcTokens.HoldSweepMs,
    compact: Boolean = false
) {
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var isHolding by remember { mutableStateOf(false) }
    var firedForHold by remember { mutableStateOf(false) }
    val currentOnConfirm by rememberUpdatedState(onConfirm)

    fun cancelHold() {
        isHolding = false
        firedForHold = false
        scope.launch {
            progress.stop()
            progress.animateTo(
                targetValue = 0f,
                animationSpec = if (reducedMotion) snap() else tween(BigNotesMotion.FAST_MS, easing = LinearEasing)
            )
        }
    }

    fun startHold() {
        if (!enabled || isHolding) return
        isHolding = true
        firedForHold = false
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            progress.stop()
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = holdDurationMs, easing = LinearEasing)
            )
            if (isHolding && !firedForHold && progress.value >= 0.99f) {
                firedForHold = true
                isHolding = false
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnConfirm()
                progress.snapTo(0f)
            }
        }
    }

    Box(
        modifier = modifier
            .height(height)
            .tactilePress(isPressed = isHolding && enabled, reducedMotion = reducedMotion)
            .clip(AcTokens.ShapeInner)
            .background(backgroundColor)
            .onPreviewKeyEvent { event ->
                if (!enabled) return@onPreviewKeyEvent false
                if (event.key == Key.Spacebar || event.key == Key.Enter) {
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            if (!isHolding) startHold()
                            true
                        }
                        KeyEventType.KeyUp -> {
                            if (isHolding) cancelHold()
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .pointerInput(enabled, holdDurationMs) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    startHold()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            break
                        }
                        change.consume()
                    }
                    if (!firedForHold) {
                        cancelHold()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Linear left-to-right sweep fill
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = (size.width * progress.value).coerceIn(0f, size.width)
            if (w > 0f) {
                drawRect(
                    color = sweepColor,
                    topLeft = Offset.Zero,
                    size = Size(w, size.height)
                )
            }
        }

        val activeTint = if (enabled) contentColor else AcTheme.palette.inkSubtle
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (compact) 6.dp else 12.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = activeTint,
                    modifier = Modifier.size(if (compact) 16.dp else 15.dp)
                )
                if (!compact) {
                    Spacer(modifier = Modifier.width(6.dp))
                }
            }
            if (!compact) {
                Text(
                    text = if (isHolding) holdingLabel else label,
                    fontFamily = androidx.compose.material3.MaterialTheme.typography.labelLarge.fontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = activeTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Mono Telemetry Empty State (v1.0):
 * Compact technical JetBrains Mono status line with optional inline action.
 * Zero decorative illustrations or filler prose.
 */
@Composable
fun AcTelemetryEmptyState(
    statusLine: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionEnabled: Boolean = true
) {
    val palette = AcTheme.palette
    Column(
        modifier = modifier.padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = statusLine.uppercase(),
            style = AcType.monoTelemetry,
            color = palette.inkSubtle,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(12.dp))
            AcButton(
                text = actionLabel,
                onClick = onAction,
                enabled = actionEnabled,
                variant = AcButtonVariant.PRIMARY
            )
        }
    }
}

/**
 * Bottom-Center Floating Pill Toast Controller & Host (v1.0).
 * Replaces system Android Toast popups with themed floating pill chips.
 */
@Stable
class AcToastController {
    var message by mutableStateOf<String?>(null)
        private set
    var isError by mutableStateOf(false)
        private set
    var nonce by mutableStateOf(0)
        private set

    fun show(text: String, error: Boolean = false) {
        message = text
        isError = error
        nonce++
    }

    fun dismiss() {
        message = null
    }
}

@Composable
fun rememberAcToastController(): AcToastController = remember { AcToastController() }

@Composable
fun AcToastHost(
    controller: AcToastController,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 20.dp
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val currentMessage = controller.message
    val currentNonce = controller.nonce

    LaunchedEffect(currentNonce, currentMessage) {
        if (currentMessage != null) {
            delay(2600L)
            if (controller.nonce == currentNonce) {
                controller.dismiss()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = bottomPadding, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = currentMessage != null,
            enter = fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion)) +
                slideInVertically(BigNotesMotion.enterTween(reducedMotion = reducedMotion)) { it / 2 },
            exit = fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)) +
                slideOutVertically(BigNotesMotion.exitTween(reducedMotion = reducedMotion)) { it / 2 }
        ) {
            val text = currentMessage ?: ""
            AcOverlaySurface(
                shape = CircleShape,
                elevation = AcTokens.OverlayElevation,
                color = palette.surface1
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (controller.isError) palette.danger else palette.accent)
                    )
                    Text(
                        text = text,
                        style = AcType.toast,
                        color = palette.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Auto-hide thin scrollbar (4dp) for vertical LazyColumns.
 */
fun Modifier.acThinScrollbar(
    listState: LazyListState,
    thumbColor: Color,
    width: Dp = 4.dp
): Modifier = composed {
    val isScrolling = listState.isScrollInProgress
    val alphaAnim = remember { Animatable(0f) }
    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            alphaAnim.animateTo(1f, tween(BigNotesMotion.FAST_MS))
        } else {
            delay(750L)
            alphaAnim.animateTo(0f, tween(220))
        }
    }
    drawWithContent {
        drawContent()
        val totalItems = listState.layoutInfo.totalItemsCount
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        if (alphaAnim.value <= 0.01f || totalItems <= 0 || visibleItems.isEmpty()) return@drawWithContent
        if (visibleItems.size >= totalItems && !listState.canScrollForward && !listState.canScrollBackward) return@drawWithContent

        val firstIndex = listState.firstVisibleItemIndex.toFloat()
        val visibleFraction = (visibleItems.size.toFloat() / totalItems.toFloat()).coerceIn(0.08f, 1f)
        val thumbH = (size.height * visibleFraction).coerceAtLeast(24.dp.toPx())
        val maxScrollItems = (totalItems - visibleItems.size).coerceAtLeast(1).toFloat()
        val scrollFrac = (firstIndex / maxScrollItems).coerceIn(0f, 1f)
        val thumbY = scrollFrac * (size.height - thumbH).coerceAtLeast(0f)
        val w = width.toPx()

        drawRoundRect(
            color = thumbColor.copy(alpha = alphaAnim.value),
            topLeft = Offset(size.width - w - 2.dp.toPx(), thumbY),
            size = Size(w, thumbH),
            cornerRadius = CornerRadius(w / 2f, w / 2f)
        )
    }
}

/**
 * Auto-hide thin scrollbar (4dp) for vertical ScrollState containers.
 */
fun Modifier.acThinScrollbar(
    scrollState: ScrollState,
    thumbColor: Color,
    width: Dp = 4.dp
): Modifier = composed {
    val isScrolling = scrollState.isScrollInProgress
    val alphaAnim = remember { Animatable(0f) }
    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            alphaAnim.animateTo(1f, tween(BigNotesMotion.FAST_MS))
        } else {
            delay(750L)
            alphaAnim.animateTo(0f, tween(220))
        }
    }
    drawWithContent {
        drawContent()
        val maxScroll = scrollState.maxValue
        if (alphaAnim.value <= 0.01f || maxScroll <= 0) return@drawWithContent

        val viewportH = size.height
        val totalH = viewportH + maxScroll
        val thumbH = (viewportH * (viewportH / totalH)).coerceAtLeast(24.dp.toPx())
        val scrollFrac = (scrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
        val thumbY = scrollFrac * (viewportH - thumbH).coerceAtLeast(0f)
        val w = width.toPx()

        drawRoundRect(
            color = thumbColor.copy(alpha = alphaAnim.value),
            topLeft = Offset(size.width - w - 2.dp.toPx(), thumbY),
            size = Size(w, thumbH),
            cornerRadius = CornerRadius(w / 2f, w / 2f)
        )
    }
}
