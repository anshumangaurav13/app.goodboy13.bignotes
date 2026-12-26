package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.model.ActiveTool
import app.goodboy13.bignotes.core.model.GridConfig
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.acSavePulse
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Strictly docked bottom status bar HUD (v1.0):
 * Compact JetBrains Mono tabular telemetry strip separated by a 1dp top hairline.
 */
@Composable
fun DockedStatusBar(
    activeTool: ActiveTool,
    strokeSize: Float,
    eraserRadius: Float,
    gridConfig: GridConfig,
    zoomScale: Float,
    pageCount: Int,
    isDarkMode: Boolean,
    isSaving: Boolean,
    isCanvasEnabled: Boolean,
    onResetZoom: (() -> Unit)?,
    onToggleGrid: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val toolLabel = when (activeTool) {
        ActiveTool.FOUNTAIN_PEN -> "FOUNTAIN PEN"
        ActiveTool.PENCIL -> "PENCIL"
        ActiveTool.HIGHLIGHTER -> "HIGHLIGHTER"
        ActiveTool.PRECISION_ERASER -> "ERASER · PART"
        ActiveTool.WHOLE_STROKE_ERASER -> "ERASER · STRK"
        ActiveTool.LASSO -> "LASSO"
        ActiveTool.COLOR_PICKER -> "PICKER"
    }
    val sizeText = when (activeTool) {
        ActiveTool.PRECISION_ERASER, ActiveTool.WHOLE_STROKE_ERASER ->
            String.format(Locale.US, "Ø%.0fPX", eraserRadius * 2f)
        else -> String.format(Locale.US, "%.1fPX", strokeSize)
    }
    val gridText = if (gridConfig.enabled) gridConfig.style.displayName.uppercase() else "OFF"
    val modeText = if (isDarkMode) "CHARCOAL" else "ALABASTER"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface2)
    ) {
        AcHairlineHorizontal()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(AcTokens.StatusBarHeight)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatusToken(label = "TOOL", value = toolLabel)
                StatusToken(label = "SIZE", value = sizeText)
                StatusToken(
                    label = "GRID",
                    value = gridText,
                    modifier = Modifier
                        .clip(AcTokens.ShapeInner)
                        .clickable(onClick = onToggleGrid)
                        .padding(horizontal = 3.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isCanvasEnabled) {
                    StatusToken(label = "PG", value = String.format(Locale.US, "%02d", pageCount.coerceAtLeast(1)))
                    StatusToken(
                        label = "ZOOM",
                        value = "${(zoomScale * 100f).roundToInt()}%",
                        valueColor = palette.accent,
                        modifier = if (onResetZoom != null) {
                            Modifier
                                .clip(AcTokens.ShapeInner)
                                .clickable(onClick = onResetZoom)
                                .padding(horizontal = 3.dp)
                        } else Modifier
                    )
                }
                StatusToken(label = "MODE", value = modeText)
                Text(
                    text = if (isSaving) "SYNCING" else "READY",
                    style = AcType.monoTelemetry.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (isSaving) palette.accent else palette.pigment2,
                    modifier = Modifier.acSavePulse(isSaving),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StatusToken(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = AcTheme.palette.inkMuted
) {
    val palette = AcTheme.palette
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = AcType.monoTelemetry.copy(fontSize = 10.sp),
            color = palette.inkSubtle,
            maxLines = 1
        )
        Text(
            text = value,
            style = AcType.monoTelemetry.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
            color = valueColor,
            maxLines = 1
        )
    }
}
