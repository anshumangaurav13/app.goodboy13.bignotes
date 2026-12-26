package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goodboy13.bignotes.core.model.BezierControlPoints
import app.goodboy13.bignotes.core.model.InkBleedConfig
import app.goodboy13.bignotes.core.model.PressureCurveDefaults
import app.goodboy13.bignotes.core.model.VelocityCurveDefaults
import app.goodboy13.bignotes.ui.components.AcCloseButton
import app.goodboy13.bignotes.ui.components.AcFilledBarScrubber
import app.goodboy13.bignotes.ui.components.AcHairlineHorizontal
import app.goodboy13.bignotes.ui.components.AcIconButton
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.components.AcSectionLabel
import app.goodboy13.bignotes.ui.components.AcSegmentedControl
import app.goodboy13.bignotes.ui.components.AcToggleControl
import app.goodboy13.bignotes.ui.components.acThinScrollbar
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import java.util.Locale
import kotlin.math.roundToInt

private enum class TuningTab(val label: String) {
    INK("Ink & Bleed"),
    FEEL("Pen & Feel")
}

/**
 * Non-modal live Ink & Feel tuning popover anchored beside the docked tool rail (v1.0).
 * Crisp 1dp hairline + micro-lift shadow, zero backdrop blur, filled-bar scrubbers.
 */
@Composable
fun InkPenTuningPopover(
    visible: Boolean,
    toolbarOffsetPx: Offset,
    toolbarSizePx: IntSize,
    dockEdge: DockEdge,
    inkBleedConfig: InkBleedConfig,
    onInkBleedConfigChange: (InkBleedConfig) -> Unit,
    strokeStabilizationEnabled: Boolean,
    onStrokeStabilizationEnabledChange: (Boolean) -> Unit,
    strokeStabilizationLevel: Float,
    onStrokeStabilizationLevelChange: (Float) -> Unit,
    motionPredictionEnabled: Boolean = true,
    onMotionPredictionEnabledChange: ((Boolean) -> Unit)? = null,
    pressureBezier: BezierControlPoints,
    onPressureBezierChange: (BezierControlPoints) -> Unit,
    velocityBezier: BezierControlPoints,
    onVelocityBezierChange: (BezierControlPoints) -> Unit,
    onOpenAdvancedSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    var activeTab by remember { mutableStateOf(TuningTab.INK) }
    val scrollState = rememberScrollState()

    val cardWidthDp = 320.dp
    val maxCardHeightDp = 440.dp
    val cardWidthPx = with(density) { cardWidthDp.toPx() }
    val cardHeightPx = with(density) { maxCardHeightDp.toPx() }
    val gapPx = with(density) { 8.dp.toPx() }
    val edgePadPx = with(density) { 8.dp.toPx() }

    val targetX = when (dockEdge) {
        DockEdge.LEFT -> toolbarOffsetPx.x + toolbarSizePx.width + gapPx
        DockEdge.RIGHT -> toolbarOffsetPx.x - cardWidthPx - gapPx
        else -> toolbarOffsetPx.x + toolbarSizePx.width * 0.5f - cardWidthPx * 0.5f
    }.coerceIn(edgePadPx, maxOf(edgePadPx, screenWidthPx - cardWidthPx - edgePadPx))

    val targetY = when (dockEdge) {
        DockEdge.TOP -> toolbarOffsetPx.y + toolbarSizePx.height + gapPx
        DockEdge.BOTTOM -> toolbarOffsetPx.y - cardHeightPx - gapPx
        else -> toolbarOffsetPx.y + gapPx
    }.coerceIn(edgePadPx, maxOf(edgePadPx, screenHeightPx - cardHeightPx - edgePadPx))

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(BigNotesMotion.enterTween(reducedMotion = reducedMotion)) +
            scaleIn(initialScale = 0.97f, animationSpec = BigNotesMotion.enterTween(reducedMotion = reducedMotion)),
        exit = fadeOut(BigNotesMotion.exitTween(reducedMotion = reducedMotion)) +
            scaleOut(targetScale = 0.98f, animationSpec = BigNotesMotion.exitTween(reducedMotion = reducedMotion)),
        modifier = modifier.offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
    ) {
        AcOverlaySurface(
            shape = AcTokens.ShapeOuter,
            color = palette.surface1,
            elevation = AcTokens.OverlayElevation,
            modifier = Modifier
                .width(cardWidthDp)
                .heightIn(max = maxCardHeightDp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AcSegmentedControl(
                        items = TuningTab.entries,
                        selectedItem = activeTab,
                        onItemSelected = { activeTab = it },
                        labelProvider = { it.label },
                        height = 34.dp,
                        modifier = Modifier.weight(1f)
                    )
                    AcIconButton(
                        icon = Icons.Default.Tune,
                        contentDescription = "All Pen Settings",
                        onClick = onOpenAdvancedSettings,
                        size = 34.dp,
                        iconSize = 16.dp,
                        tint = palette.accent,
                        modifier = Modifier.background(palette.surface3, AcTokens.ShapeInner)
                    )
                    AcCloseButton(
                        onClick = onDismiss,
                        contentDescription = "Close Tuning Popover",
                        size = 34.dp
                    )
                }

                AcHairlineHorizontal()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .acThinScrollbar(scrollState, palette.surface4)
                        .verticalScroll(scrollState)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeTab == TuningTab.INK) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AcSectionLabel(text = "Presets")
                            if (inkBleedConfig != InkBleedConfig.DEFAULT) {
                                Text(
                                    text = "RESET",
                                    style = AcType.monoTelemetry.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                    color = palette.accent,
                                    modifier = Modifier
                                        .clip(AcTokens.ShapeInner)
                                        .clickable { onInkBleedConfigChange(InkBleedConfig.DEFAULT) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AcTokens.ShapeOuter)
                                .background(palette.surface2)
                                .horizontalScroll(rememberScrollState())
                                .padding(AcTokens.PadContainer),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            InkBleedConfig.PRESETS.forEach { (label, preset) ->
                                val selected = inkBleedConfig == preset
                                Box(
                                    modifier = Modifier
                                        .clip(AcTokens.ShapeInner)
                                        .background(if (selected) palette.accent else palette.surface3)
                                        .clickable { onInkBleedConfigChange(preset) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = AcType.monoReadout.copy(
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (selected) palette.onAccent else palette.inkMuted
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        TuningScrubber("Dilution", "${(inkBleedConfig.inkDilution * 100f).roundToInt()}%", inkBleedConfig.inkDilution, 0.05f..1.00f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(inkDilution = it))
                        }
                        TuningScrubber("Bleed Width", "${(inkBleedConfig.bleedRatio * 100f).roundToInt()}%", inkBleedConfig.bleedRatio, 0.00f..1.50f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(bleedRatio = it))
                        }
                        TuningScrubber("Bleed Opacity", "${(inkBleedConfig.bleedBaseOpacity * 100f).roundToInt()}%", inkBleedConfig.bleedBaseOpacity, 0.00f..1.00f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(bleedBaseOpacity = it))
                        }
                        TuningScrubber("Bleed Falloff", String.format(Locale.US, "%.2f", inkBleedConfig.bleedPower), inkBleedConfig.bleedPower, 0.50f..4.50f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(bleedPower = it))
                        }
                        val shiftPct = (inkBleedConfig.coreShiftRatio * 100f).roundToInt()
                        TuningScrubber("Core Shift", if (shiftPct >= 0) "+$shiftPct%" else "$shiftPct%", inkBleedConfig.coreShiftRatio, -0.50f..0.50f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(coreShiftRatio = it))
                        }
                        TuningScrubber("Meniscus Rim", "${(inkBleedConfig.meniscusRim * 100f).roundToInt()}%", inkBleedConfig.meniscusRim, 0.00f..1.00f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(meniscusRim = it))
                        }
                        TuningScrubber("Chroma Halo", "${(inkBleedConfig.chromaHalo * 100f).roundToInt()}%", inkBleedConfig.chromaHalo, 0.00f..1.00f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(chromaHalo = it))
                        }
                        TuningScrubber("Fiber Feathering", "${(inkBleedConfig.fiberFeathering * 100f).roundToInt()}%", inkBleedConfig.fiberFeathering, 0.00f..1.00f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(fiberFeathering = it))
                        }
                        TuningScrubber("Paper Grain Mix", "${(inkBleedConfig.paperGrainMix * 100f).roundToInt()}%", inkBleedConfig.paperGrainMix, 0.00f..1.00f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(paperGrainMix = it))
                        }
                        TuningScrubber("Edge AA", String.format(Locale.US, "%.2fpx", inkBleedConfig.aaWidth), inkBleedConfig.aaWidth, 0.10f..2.50f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(aaWidth = it))
                        }
                        TuningScrubber("Quad Margin", "${(inkBleedConfig.quadMarginRatio * 100f).roundToInt()}%", inkBleedConfig.quadMarginRatio, 0.20f..1.60f) {
                            onInkBleedConfigChange(inkBleedConfig.copy(quadMarginRatio = it))
                        }
                    } else {
                        // PEN & FEEL TAB
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AcTokens.ShapeOuter)
                                .background(palette.surface2)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Stroke Stabilization",
                                fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyMedium.fontFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.ink
                            )
                            AcToggleControl(
                                checked = strokeStabilizationEnabled,
                                onCheckedChange = onStrokeStabilizationEnabledChange
                            )
                        }
                        if (strokeStabilizationEnabled) {
                            AcFilledBarScrubber(
                                label = "Smoothing",
                                formattedValue = "${(strokeStabilizationLevel * 100f).roundToInt()}%",
                                value = strokeStabilizationLevel,
                                valueRange = 0.0f..1.0f,
                                onValueChange = onStrokeStabilizationLevelChange
                            )
                        }
                        if (onMotionPredictionEnabledChange != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AcTokens.ShapeOuter)
                                    .background(palette.surface2)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Motion Prediction",
                                    fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyMedium.fontFamily,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.ink
                                )
                                AcToggleControl(
                                    checked = motionPredictionEnabled,
                                    onCheckedChange = onMotionPredictionEnabledChange
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        AcSectionLabel(text = "Pressure Curve")
                        val pressurePresets = listOf(
                            "Std" to PressureCurveDefaults.STANDARD,
                            "Soft" to PressureCurveDefaults.SOFT,
                            "Firm" to PressureCurveDefaults.FIRM,
                            "Lin" to PressureCurveDefaults.LINEAR
                        )
                        AcSegmentedControl(
                            items = pressurePresets,
                            selectedItem = pressurePresets.firstOrNull { it.second == pressureBezier } ?: pressurePresets.first(),
                            onItemSelected = { onPressureBezierChange(it.second) },
                            labelProvider = { it.first },
                            height = 34.dp
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        AcSectionLabel(text = "Velocity Thinning")
                        val velocityPresets = listOf(
                            "Callig" to VelocityCurveDefaults.CALLIGRAPHIC,
                            "Subtle" to VelocityCurveDefaults.SUBTLE,
                            "Lin" to VelocityCurveDefaults.LINEAR,
                            "Off" to VelocityCurveDefaults.OFF
                        )
                        AcSegmentedControl(
                            items = velocityPresets,
                            selectedItem = velocityPresets.firstOrNull { it.second == velocityBezier } ?: velocityPresets.first(),
                            onItemSelected = { onVelocityBezierChange(it.second) },
                            labelProvider = { it.first },
                            height = 34.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TuningScrubber(
    label: String,
    formattedValue: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    AcFilledBarScrubber(
        value = value,
        onValueChange = onValueChange,
        label = label,
        formattedValue = formattedValue,
        valueRange = valueRange,
        height = 36.dp
    )
}
