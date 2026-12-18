package app.goodboy13.bignotes.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Explicit state model for bidirectional swipe-to-reveal items.
 */
sealed class SwipeRevealState {
    object Closed : SwipeRevealState()
    object ActionRevealed : SwipeRevealState()
    object DeleteRevealed : SwipeRevealState()
    data class ConfirmingDelete(val expiresAtMs: Long) : SwipeRevealState()
}

/**
 * Bidirectional swipe-to-reveal container governed by an explicit [SwipeRevealState] machine:
 * - Swiping left reveals the red Delete button with 3-second blinking confirmation.
 * - Swiping right reveals a custom action (e.g. PDF / Markdown Export) on the left.
 */
@Composable
fun SwipeToRevealItem(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onActionRight: (() -> Unit)? = null,
    actionRightIcon: ImageVector = Icons.Default.Share,
    actionRightColor: Color = Color(0xFF007AFF),
    revealWidthDp: Int = 48,
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
    foregroundColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val revealWidthPx = with(density) { revealWidthDp.dp.toPx() }
    val offsetX = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    var revealState by remember { mutableStateOf<SwipeRevealState>(SwipeRevealState.Closed) }

    val isDeleteRevealed = revealState is SwipeRevealState.DeleteRevealed || revealState is SwipeRevealState.ConfirmingDelete
    val isActionRevealed = revealState is SwipeRevealState.ActionRevealed
    val isRevealed = revealState !is SwipeRevealState.Closed
    val isConfirmingDelete = revealState is SwipeRevealState.ConfirmingDelete

    // 3-second auto-expiration countdown for delete confirmation
    LaunchedEffect(revealState) {
        val current = revealState
        if (current is SwipeRevealState.ConfirmingDelete) {
            val remaining = (current.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
            delay(remaining)
            if (revealState is SwipeRevealState.ConfirmingDelete) {
                coroutineScope.launch {
                    offsetX.animateTo(
                        targetValue = 0f,
                        animationSpec = BigNotesMotion.tactileSpring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                            reducedMotion = reducedMotion
                        )
                    )
                    revealState = SwipeRevealState.Closed
                }
            }
        }
    }

    // Calm slow-in/slow-out breathing pulse for delete confirmation (respects reduced motion)
    val pulseAlpha = if (isConfirmingDelete && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "deletePulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 0.76f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = BigNotesMotion.CALM_PULSE_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
        animated
    } else {
        1.0f
    }

    val confirmIconScale by animateFloatAsState(
        targetValue = if (isConfirmingDelete) 1.14f else 1.0f,
        animationSpec = BigNotesMotion.tactileSpring(
            dampingRatio = 0.55f,
            stiffness = Spring.StiffnessMedium,
            reducedMotion = reducedMotion
        ),
        label = "confirmIconScale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
    ) {
        // Red Delete button behind (revealed by swiping left)
        if (isDeleteRevealed) {
            val bgAlpha = if (isConfirmingDelete) pulseAlpha else 1.0f
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color(0xFFFF3B30).copy(alpha = bgAlpha))
                    .clickable {
                        if (revealState !is SwipeRevealState.ConfirmingDelete) {
                            // First tap: start calm breathing pulse for 3 seconds to await confirmation
                            revealState = SwipeRevealState.ConfirmingDelete(System.currentTimeMillis() + 3000L)
                        } else {
                            // Second tap within 3 seconds: animate closed cleanly then delete
                            revealState = SwipeRevealState.Closed
                            coroutineScope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)
                                )
                                onDelete()
                            }
                        }
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .width(revealWidthDp.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isConfirmingDelete) Icons.Default.DeleteForever else Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = Color.White,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = confirmIconScale
                                scaleY = confirmIconScale
                            }
                    )
                }
            }
        }

        // Custom Action button behind (e.g. PDF Export revealed by swiping right)
        if (isActionRevealed && onActionRight != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(actionRightColor)
                    .clickable {
                        coroutineScope.launch {
                            offsetX.animateTo(0f)
                            revealState = SwipeRevealState.Closed
                            onActionRight()
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .width(revealWidthDp.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = actionRightIcon,
                        contentDescription = "Action",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Foreground content with clean surface background
        Surface(
            shape = shape,
            color = foregroundColor,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(onActionRight) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, dragAmount ->
                            if (revealState is SwipeRevealState.ConfirmingDelete) {
                                revealState = SwipeRevealState.DeleteRevealed
                            }
                            val minOffset = -revealWidthPx
                            val maxOffset = if (onActionRight != null) revealWidthPx else 0f
                            val newOffset = (offsetX.value + dragAmount).coerceIn(minOffset, maxOffset)
                            coroutineScope.launch {
                                offsetX.snapTo(newOffset)
                            }
                        },
                        onDragEnd = {
                            coroutineScope.launch {
                                if (offsetX.value < -revealWidthPx / 2) {
                                    // Snap open delete on right
                                    offsetX.animateTo(
                                        targetValue = -revealWidthPx,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow
                                        )
                                    )
                                    revealState = SwipeRevealState.DeleteRevealed
                                } else if (onActionRight != null && offsetX.value > revealWidthPx / 2) {
                                    // Snap open action on left
                                    offsetX.animateTo(
                                        targetValue = revealWidthPx,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow
                                        )
                                    )
                                    revealState = SwipeRevealState.ActionRevealed
                                } else {
                                    // Snap closed
                                    offsetX.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )
                                    revealState = SwipeRevealState.Closed
                                }
                            }
                        },
                        onDragCancel = {
                            revealState = SwipeRevealState.Closed
                            coroutineScope.launch {
                                offsetX.animateTo(0f)
                            }
                        }
                    )
                }
        ) {
            Box {
                content()
                // If open in either direction, tapping on content closes without triggering note/folder selection
                if (isRevealed) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable {
                                revealState = SwipeRevealState.Closed
                                coroutineScope.launch {
                                    offsetX.animateTo(0f)
                                }
                            }
                    )
                }
            }
        }
    }
}
