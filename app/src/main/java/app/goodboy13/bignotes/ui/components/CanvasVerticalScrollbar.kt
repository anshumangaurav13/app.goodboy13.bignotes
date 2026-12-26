package app.goodboy13.bignotes.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Thin auto-hiding vertical scrollbar (4dp resting -> 6dp active scrub)
 * with flat crisp JetBrains Mono page badge (`PAGE 01`).
 */
@Composable
fun CanvasVerticalScrollbar(
    isScrolling: Boolean,
    scrollFraction: Float,
    thumbRatio: Float,
    currentScrollWorldY: Float,
    worldPageHeight: Float = 1698.15f,
    onScrollToFraction: (Float) -> Unit,
    onScrubbingFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    var isScrubbing by remember { mutableStateOf(false) }
    var isVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isScrolling, isScrubbing) {
        if (isScrolling || isScrubbing) {
            isVisible = true
        } else {
            delay(900L)
            isVisible = false
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (isVisible) BigNotesMotion.FAST_MS else 260),
        label = "scrollbarAlpha"
    )

    if (alpha <= 0.005f && !isScrubbing) return

    val density = LocalDensity.current
    val minThumbHeightPx = with(density) { 48.dp.toPx() }
    val barWidth by animateDpAsState(
        targetValue = if (isScrubbing) 6.dp else 4.dp,
        animationSpec = BigNotesMotion.fastTween(reducedMotion = reducedMotion),
        label = "scrollbarWidth"
    )

    var trackHeightPx by remember { mutableFloatStateOf(0f) }

    val thumbHeightPx = (trackHeightPx * thumbRatio).coerceIn(minThumbHeightPx, maxOf(minThumbHeightPx, trackHeightPx))
    val maxThumbOffset = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
    val thumbOffsetY = (scrollFraction * maxThumbOffset).coerceIn(0f, maxThumbOffset)

    val pageNumber = (currentScrollWorldY / worldPageHeight.coerceAtLeast(100f)).toInt().coerceAtLeast(0) + 1

    val currentMaxThumbOffset by rememberUpdatedState(maxThumbOffset)
    val currentThumbHeightPx by rememberUpdatedState(thumbHeightPx)
    val currentOnScrollToFraction by rememberUpdatedState(onScrollToFraction)
    val currentOnScrubbingFinished by rememberUpdatedState(onScrubbingFinished)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(40.dp)
            .alpha(alpha)
            .onGloballyPositioned { coordinates ->
                trackHeightPx = coordinates.size.height.toFloat()
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type == PointerType.Touch) {
                        down.consume()
                        isScrubbing = true
                        val maxOffset = currentMaxThumbOffset
                        val thumbH = currentThumbHeightPx
                        val initialFraction = if (maxOffset > 0f) {
                            ((down.position.y - thumbH * 0.5f) / maxOffset).coerceIn(0f, 1f)
                        } else 0f
                        currentOnScrollToFraction(initialFraction)

                        while (true) {
                            val event = awaitPointerEvent()
                            val drag = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!drag.pressed) break
                            drag.consume()
                            val curMax = currentMaxThumbOffset
                            val curH = currentThumbHeightPx
                            val fraction = if (curMax > 0f) {
                                ((drag.position.y - curH * 0.5f) / curMax).coerceIn(0f, 1f)
                            } else 0f
                            currentOnScrollToFraction(fraction)
                        }
                        isScrubbing = false
                        currentOnScrubbingFinished()
                    }
                }
            }
    ) {
        // Minimal flat thumb (no shadow)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 3.dp)
                .offset { IntOffset(0, thumbOffsetY.roundToInt()) }
                .height(with(density) { thumbHeightPx.toDp() })
                .width(barWidth)
                .background(
                    color = if (isScrubbing) palette.accent else palette.surface4,
                    shape = CircleShape
                )
        )

        // Mono page indicator while scrubbing (zero blur, hairline chrome)
        AnimatedVisibility(
            visible = isScrubbing,
            enter = fadeIn(BigNotesMotion.fastTween(reducedMotion = reducedMotion)),
            exit = fadeOut(BigNotesMotion.fastTween(reducedMotion = reducedMotion)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 16.dp)
                .offset {
                    val badgeCenterY = (thumbOffsetY + thumbHeightPx * 0.5f - with(density) { 13.dp.toPx() }).roundToInt()
                    IntOffset(0, badgeCenterY.coerceAtLeast(0))
                }
        ) {
            AcOverlaySurface(
                shape = AcTokens.ShapeInner,
                elevation = 4.dp,
                color = palette.surface1
            ) {
                Text(
                    text = String.format(java.util.Locale.US, "PG %02d", pageNumber),
                    style = AcType.monoReadout.copy(fontSize = 11.sp),
                    color = palette.ink,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
