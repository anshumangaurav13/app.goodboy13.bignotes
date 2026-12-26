package app.goodboy13.bignotes.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Explicit state model for bidirectional swipe-to-reveal items.
 */
sealed class SwipeRevealState {
    object Closed : SwipeRevealState()
    object ActionRevealed : SwipeRevealState()
    object DeleteRevealed : SwipeRevealState()
}

/**
 * Bidirectional swipe-to-reveal container aligned with Alabaster & Charcoal v1.0:
 * - Swiping left reveals a 450ms hold-to-sweep Delete control (zero confirmation modal, zero blinking pulse).
 * - Swiping right reveals a custom action (e.g. Export) on the left.
 */
@Composable
fun SwipeToRevealItem(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onActionRight: (() -> Unit)? = null,
    actionRightIcon: ImageVector = Icons.Default.Share,
    actionRightColor: Color = AcTheme.palette.accent,
    revealWidthDp: Int = 56,
    shape: Shape = AcTokens.ShapeInner,
    foregroundColor: Color = AcTheme.palette.surface2,
    content: @Composable () -> Unit
) {
    val palette = AcTheme.palette
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val revealWidthPx = with(density) { revealWidthDp.dp.toPx() }
    val offsetX = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    var revealState by remember { mutableStateOf<SwipeRevealState>(SwipeRevealState.Closed) }
    val isDeleteRevealed = revealState is SwipeRevealState.DeleteRevealed
    val isActionRevealed = revealState is SwipeRevealState.ActionRevealed
    val isRevealed = revealState !is SwipeRevealState.Closed

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
    ) {
        // Right-side Hold-to-Sweep Delete (revealed by swiping left)
        if (isDeleteRevealed) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(palette.surface3),
                contentAlignment = Alignment.CenterEnd
            ) {
                AcHoldToConfirmButton(
                    label = "Hold to delete",
                    onConfirm = {
                        revealState = SwipeRevealState.Closed
                        coroutineScope.launch {
                            offsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)
                            )
                            onDelete()
                        }
                    },
                    icon = Icons.Default.Delete,
                    compact = true,
                    sweepColor = palette.dangerSoft,
                    contentColor = palette.danger,
                    backgroundColor = palette.surface3,
                    modifier = Modifier
                        .width(revealWidthDp.dp)
                        .fillMaxHeight()
                )
            }
        }

        // Left-side Custom Action (revealed by swiping right)
        if (isActionRevealed && onActionRight != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(actionRightColor)
                    .clickable {
                        coroutineScope.launch {
                            offsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)
                            )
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
                        contentDescription = "Export",
                        tint = palette.onAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Foreground row content (zero drop shadow, pure tonal surface)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .background(foregroundColor, shape)
                .pointerInput(onActionRight) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, dragAmount ->
                            val minOffset = -revealWidthPx
                            val maxOffset = if (onActionRight != null) revealWidthPx else 0f
                            val newOffset = (offsetX.value + dragAmount).coerceIn(minOffset, maxOffset)
                            coroutineScope.launch {
                                offsetX.snapTo(newOffset)
                            }
                        },
                        onDragEnd = {
                            coroutineScope.launch {
                                when {
                                    offsetX.value < -revealWidthPx / 2f -> {
                                        offsetX.animateTo(
                                            targetValue = -revealWidthPx,
                                            animationSpec = BigNotesMotion.baseTween(reducedMotion = reducedMotion)
                                        )
                                        revealState = SwipeRevealState.DeleteRevealed
                                    }
                                    onActionRight != null && offsetX.value > revealWidthPx / 2f -> {
                                        offsetX.animateTo(
                                            targetValue = revealWidthPx,
                                            animationSpec = BigNotesMotion.baseTween(reducedMotion = reducedMotion)
                                        )
                                        revealState = SwipeRevealState.ActionRevealed
                                    }
                                    else -> {
                                        offsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)
                                        )
                                        revealState = SwipeRevealState.Closed
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            revealState = SwipeRevealState.Closed
                            coroutineScope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)
                                )
                            }
                        }
                    )
                }
        ) {
            content()
            if (isRevealed) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable {
                            revealState = SwipeRevealState.Closed
                            coroutineScope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)
                                )
                            }
                        }
                )
            }
        }
    }
}
