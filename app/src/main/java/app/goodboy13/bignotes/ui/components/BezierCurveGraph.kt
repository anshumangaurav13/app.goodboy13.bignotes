package app.goodboy13.bignotes.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.round

/**
 * Interactive cubic Bézier response curve using Alabaster & Charcoal 4-Tone Studio Pigments,
 * JetBrains Mono tabular coordinate readouts, and concentric 6/4/2dp geometry.
 */
@Composable
fun BezierCurveGraph(
    config: BezierControlPoints,
    onConfigChange: (BezierControlPoints) -> Unit,
    modifier: Modifier = Modifier,
    presets: List<Pair<String, BezierControlPoints>> = emptyList(),
    curveColor: Color = AcTheme.palette.pigment1,
    handle1Color: Color = AcTheme.palette.pigment2,
    handle2Color: Color = AcTheme.palette.pigment3
) {
    val palette = AcTheme.palette
    var activeHandle by remember { mutableIntStateOf(0) }
    val currentConfig by rememberUpdatedState(config)
    val currentOnConfigChange by rememberUpdatedState(onConfigChange)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Coordinate readout header (JetBrains Mono tabular-nums)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(handle1Color, CircleShape)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = String.format(Locale.US, "P1 %.2f,%.2f", config.cp1x, config.cp1y),
                    style = AcType.monoReadout.copy(fontSize = 10.sp),
                    color = palette.inkMuted
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(handle2Color, CircleShape)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = String.format(Locale.US, "P2 %.2f,%.2f", config.cp2x, config.cp2y),
                    style = AcType.monoReadout.copy(fontSize = 10.sp),
                    color = palette.inkMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Recessed tonal graph viewport (6dp outer / 4dp pad / 2dp inner grid)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.0f)
                .clip(AcTokens.ShapeOuter)
                .background(palette.surface3)
                .padding(AcTokens.PadContainer),
            contentAlignment = Alignment.Center
        ) {
            val canvasW = constraints.maxWidth.toFloat()
            val canvasH = constraints.maxHeight.toFloat()
            val pad = 8f
            val graphLeft = pad
            val graphRight = canvasW - pad
            val graphTop = pad
            val graphBottom = canvasH - pad
            val graphW = (graphRight - graphLeft).coerceAtLeast(1f)
            val graphH = (graphBottom - graphTop).coerceAtLeast(1f)

            fun toScreen(nx: Float, ny: Float): Offset = Offset(
                graphLeft + nx.coerceIn(0f, 1f) * graphW,
                graphBottom - ny.coerceIn(0f, 1f) * graphH
            )

            fun toNormalized(sx: Float, sy: Float): Pair<Float, Float> {
                val nx = ((sx - graphLeft) / graphW).coerceIn(0f, 1f)
                val ny = ((graphBottom - sy) / graphH).coerceIn(0f, 1f)
                return Pair(round(nx * 100f) / 100f, round(ny * 100f) / 100f)
            }

            val gridColor = palette.hairline
            val diagonalColor = palette.inkSubtle.copy(alpha = 0.35f)
            val anchorColor = palette.inkMuted

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(AcTokens.ShapeInner)
                    .background(palette.surface0)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val cfg = currentConfig
                                val p1Screen = toScreen(cfg.cp1x, cfg.cp1y)
                                val p2Screen = toScreen(cfg.cp2x, cfg.cp2y)
                                val d1 = hypot((offset.x - p1Screen.x).toDouble(), (offset.y - p1Screen.y).toDouble()).toFloat()
                                val d2 = hypot((offset.x - p2Screen.x).toDouble(), (offset.y - p2Screen.y).toDouble()).toFloat()
                                activeHandle = if (d1 <= d2) 1 else 2
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val (nx, ny) = toNormalized(change.position.x, change.position.y)
                                val cfg = currentConfig
                                if (activeHandle == 1) {
                                    currentOnConfigChange(cfg.copy(cp1x = nx, cp1y = ny))
                                } else if (activeHandle == 2) {
                                    currentOnConfigChange(cfg.copy(cp2x = nx, cp2y = ny))
                                }
                            },
                            onDragEnd = { activeHandle = 0 },
                            onDragCancel = { activeHandle = 0 }
                        )
                    }
            ) {
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                for (i in 0..4) {
                    val t = i / 4.0f
                    val y = graphBottom - t * graphH
                    val x = graphLeft + t * graphW
                    drawLine(
                        color = gridColor,
                        start = Offset(graphLeft, y),
                        end = Offset(graphRight, y),
                        strokeWidth = 1f,
                        pathEffect = if (i == 0 || i == 4) null else dashEffect
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(x, graphTop),
                        end = Offset(x, graphBottom),
                        strokeWidth = 1f,
                        pathEffect = if (i == 0 || i == 4) null else dashEffect
                    )
                }

                drawLine(
                    color = diagonalColor,
                    start = Offset(graphLeft, graphBottom),
                    end = Offset(graphRight, graphTop),
                    strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                )

                val startPos = Offset(graphLeft, graphBottom)
                val endPos = Offset(graphRight, graphTop)
                val cp1Pos = toScreen(config.cp1x, config.cp1y)
                val cp2Pos = toScreen(config.cp2x, config.cp2y)

                drawLine(
                    color = handle1Color.copy(alpha = 0.65f),
                    start = startPos,
                    end = cp1Pos,
                    strokeWidth = 1.6.dp.toPx()
                )
                drawLine(
                    color = handle2Color.copy(alpha = 0.65f),
                    start = endPos,
                    end = cp2Pos,
                    strokeWidth = 1.6.dp.toPx()
                )

                val curvePath = Path().apply {
                    moveTo(startPos.x, startPos.y)
                    cubicTo(cp1Pos.x, cp1Pos.y, cp2Pos.x, cp2Pos.y, endPos.x, endPos.y)
                }
                drawPath(
                    path = curvePath,
                    color = curveColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )

                drawCircle(color = anchorColor, radius = 3.dp.toPx(), center = startPos)
                drawCircle(color = anchorColor, radius = 3.dp.toPx(), center = endPos)

                drawCircle(
                    color = handle1Color,
                    radius = if (activeHandle == 1) 8.dp.toPx() else 6.dp.toPx(),
                    center = cp1Pos
                )
                drawCircle(color = palette.surface0, radius = 2.dp.toPx(), center = cp1Pos)

                drawCircle(
                    color = handle2Color,
                    radius = if (activeHandle == 2) 8.dp.toPx() else 6.dp.toPx(),
                    center = cp2Pos
                )
                drawCircle(color = palette.surface0, radius = 2.dp.toPx(), center = cp2Pos)
            }
        }

        if (presets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AcTokens.ShapeOuter)
                    .background(palette.surface3)
                    .padding(AcTokens.PadContainer),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (chunk in presets.chunked(2)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for ((label, presetConfig) in chunk) {
                            val isSelected = kotlin.math.abs(config.cp1x - presetConfig.cp1x) < 0.03f &&
                                kotlin.math.abs(config.cp1y - presetConfig.cp1y) < 0.03f &&
                                kotlin.math.abs(config.cp2x - presetConfig.cp2x) < 0.03f &&
                                kotlin.math.abs(config.cp2y - presetConfig.cp2y) < 0.03f

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .clip(AcTokens.ShapeInner)
                                    .background(if (isSelected) palette.accent else palette.surface1)
                                    .clickable { onConfigChange(presetConfig) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = AcType.monoReadout.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 10.5.sp
                                    ),
                                    color = if (isSelected) palette.onAccent else palette.inkMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
