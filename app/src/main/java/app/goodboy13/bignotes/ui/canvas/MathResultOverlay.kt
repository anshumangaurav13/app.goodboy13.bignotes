package app.goodboy13.bignotes.ui.canvas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.gl.SketchCanvasView
import app.goodboy13.bignotes.core.math.model.MathOverlayState
import app.goodboy13.bignotes.core.math.model.MathResult
import app.goodboy13.bignotes.ui.components.AcIconButton
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion

/**
 * Anchored Math Result card (v1.0):
 * Crisp 1dp hairline + low-alpha micro-lift shadow, zero backdrop blur,
 * JetBrains Mono expression & tabular result.
 */
@Composable
fun MathResultOverlay(
    overlayState: MathOverlayState?,
    canvasView: SketchCanvasView?,
    viewportTickProvider: () -> Int,
    onInsertAnswer: () -> Unit,
    onCopyAnswer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    var lastOverlayState by remember { mutableStateOf<MathOverlayState?>(null) }
    if (overlayState != null) {
        lastOverlayState = overlayState
    }

    val activeState = overlayState ?: lastOverlayState
    val isVisible = overlayState != null && canvasView != null
    if (activeState == null || canvasView == null) return

    @Suppress("UNUSED_VARIABLE")
    val tick = viewportTickProvider()
    val density = LocalDensity.current
    val screenConfig = LocalConfiguration.current

    val (sLeft, sTop) = canvasView.worldToScreen(activeState.worldBounds.left, activeState.worldBounds.top)
    val (sRight, sBottom) = canvasView.worldToScreen(activeState.worldBounds.right, activeState.worldBounds.bottom)

    val left = minOf(sLeft, sRight)
    val right = maxOf(sLeft, sRight)
    val top = minOf(sTop, sBottom)
    val bottom = maxOf(sTop, sBottom)

    val cardHeightDp = 68.dp
    val cardHeightPx = with(density) { cardHeightDp.toPx() }
    val targetY = if (top > cardHeightPx + 16f) top - cardHeightPx - 10f else bottom + 10f

    val centerX = (left + right) * 0.5f
    val cardWidthDp = 296.dp
    val targetX = centerX - with(density) { (cardWidthDp / 2).toPx() }

    val minXDp = 12.dp
    val maxXDp = (screenConfig.screenWidthDp.dp - cardWidthDp - 12.dp).coerceAtLeast(12.dp)
    val clampedXDp = with(density) { targetX.toDp() }.coerceIn(minXDp, maxXDp)
    val clampedYDp = with(density) { targetY.toDp() }.coerceAtLeast(12.dp)

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion)) +
            scaleIn(initialScale = 0.97f, animationSpec = BigNotesMotion.enterTween(reducedMotion = reducedMotion)),
        exit = fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)) +
            scaleOut(targetScale = 0.98f, animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)),
        modifier = modifier.offset(x = clampedXDp, y = clampedYDp)
    ) {
        AcOverlaySurface(
            shape = AcTokens.ShapeOuter,
            color = palette.surface1,
            elevation = AcTokens.OverlayElevation,
            modifier = Modifier
                .width(cardWidthDp)
                .height(cardHeightDp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    when (val result = activeState.result) {
                        is MathResult.Success -> {
                            Text(
                                text = activeState.expression,
                                style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                                color = palette.inkSubtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "= ${result.formattedResult}",
                                style = AcType.monoReadout.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        is MathResult.Error -> {
                            Text(
                                text = activeState.expression.ifEmpty { "MATH ERROR" },
                                style = AcType.monoTelemetry.copy(fontSize = 11.sp),
                                color = palette.danger.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = result.message,
                                fontSize = 12.5.sp,
                                color = palette.danger,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (activeState.result is MathResult.Success) {
                        AcIconButton(
                            icon = Icons.Default.Draw,
                            contentDescription = "Insert as Ink",
                            onClick = onInsertAnswer,
                            size = 34.dp,
                            iconSize = 16.dp,
                            tint = palette.accent,
                            modifier = Modifier.background(palette.surface3, AcTokens.ShapeInner)
                        )
                        AcIconButton(
                            icon = Icons.Default.ContentCopy,
                            contentDescription = "Copy Result",
                            onClick = onCopyAnswer,
                            size = 34.dp,
                            iconSize = 16.dp,
                            tint = palette.inkMuted
                        )
                    }
                    AcIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Dismiss",
                        onClick = onDismiss,
                        size = 34.dp,
                        iconSize = 16.dp,
                        tint = palette.inkSubtle
                    )
                }
            }
        }
    }
}
