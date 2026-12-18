package app.goodboy13.bignotes.ui.toolbar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import app.goodboy13.bignotes.ui.components.AppleCloseButton
import app.goodboy13.bignotes.ui.components.AppleGlassSurface
import app.goodboy13.bignotes.ui.components.AppleSegmentedControl
import app.goodboy13.bignotes.ui.components.AppleSlider
import app.goodboy13.bignotes.ui.components.AppleToggleSwitch
import app.goodboy13.bignotes.ui.theme.AppleColors
import app.goodboy13.bignotes.ui.theme.BigNotesMotion
import app.goodboy13.bignotes.ui.theme.LocalIsDarkTheme
import app.goodboy13.bignotes.ui.theme.rememberReducedMotion
import java.util.Locale
import kotlin.math.roundToInt

private enum class TuningTab(val label: String) {
    INK("Ink & Bleed"),
    FEEL("Pen & Feel")
}

/**
 * Pure Apple non-modal floating tuning popover anchored next to [FloatingNoteToolbar],
 * revealed by holding any pen tool.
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
    val isDark = LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    var activeTab by remember { mutableStateOf(TuningTab.INK) }

    val cardWidthDp = 312.dp
    val maxCardHeightDp = 428.dp
    val cardWidthPx = with(density) { cardWidthDp.toPx() }
    val cardHeightPx = with(density) { maxCardHeightDp.toPx() }
    val gapPx = with(density) { 10.dp.toPx() }
    val edgePadPx = with(density) { 10.dp.toPx() }

    val targetX = when (dockEdge) {
        DockEdge.LEFT -> toolbarOffsetPx.x + toolbarSizePx.width + gapPx
        DockEdge.RIGHT -> toolbarOffsetPx.x - cardWidthPx - gapPx
        else -> toolbarOffsetPx.x + toolbarSizePx.width * 0.5f - cardWidthPx * 0.5f
    }.coerceIn(edgePadPx, maxOf(edgePadPx, screenWidthPx - cardWidthPx - edgePadPx))

    val targetY = when (dockEdge) {
        DockEdge.TOP -> toolbarOffsetPx.y + toolbarSizePx.height + gapPx
        DockEdge.BOTTOM -> (toolbarOffsetPx.y - cardHeightPx - gapPx)
        else -> toolbarOffsetPx.y
    }.coerceIn(edgePadPx, maxOf(edgePadPx, screenHeightPx - cardHeightPx - edgePadPx))

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(BigNotesMotion.enterTween(170, reducedMotion)) +
            scaleIn(initialScale = 0.93f, animationSpec = BigNotesMotion.iosSpring(reducedMotion = reducedMotion)),
        exit = fadeOut(BigNotesMotion.exitTween(120, reducedMotion)) +
            scaleOut(targetScale = 0.96f, animationSpec = BigNotesMotion.exitTween(120, reducedMotion)),
        modifier = modifier.offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
    ) {
        AppleGlassSurface(
            shape = RoundedCornerShape(22.dp),
            elevation = 14.dp,
            alpha = 0.95f,
            modifier = Modifier
                .width(cardWidthDp)
                .heightIn(max = maxCardHeightDp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                // Header: iOS Segmented Control + More Pen Settings + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppleSegmentedControl(
                        items = TuningTab.entries,
                        selectedItem = activeTab,
                        onItemSelected = { activeTab = it },
                        labelProvider = { it.label },
                        height = 30.dp,
                        modifier = Modifier.weight(1f)
                    )

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(AppleColors.fillTertiary(isDark))
                            .clickable(onClick = onOpenAdvancedSettings),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "All Pen Settings",
                            tint = AppleColors.systemBlue(isDark),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    AppleCloseButton(
                        onClick = onDismiss,
                        contentDescription = "Close Tuning Popover"
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(AppleColors.separator(isDark))
                )
                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeTab == TuningTab.INK) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PRESETS",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (inkBleedConfig != InkBleedConfig.DEFAULT) {
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = AppleColors.systemBlue(isDark),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onInkBleedConfigChange(InkBleedConfig.DEFAULT) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            InkBleedConfig.PRESETS.forEach { (label, preset) ->
                                val selected = inkBleedConfig == preset
                                val chipBg by animateColorAsState(
                                    targetValue = if (selected) AppleColors.systemBlue(isDark) else AppleColors.fillTertiary(isDark),
                                    animationSpec = BigNotesMotion.snappyTween(140, reducedMotion),
                                    label = "tuningPresetBg"
                                )
                                val chipFg by animateColorAsState(
                                    targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                    animationSpec = BigNotesMotion.snappyTween(140, reducedMotion),
                                    label = "tuningPresetFg"
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(chipBg)
                                        .clickable { onInkBleedConfigChange(preset) }
                                        .padding(horizontal = 11.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            fontSize = 11.5.sp
                                        ),
                                        color = chipFg
                                    )
                                }
                            }
                        }

                        PopoverSlider("Dilution", inkBleedConfig.inkDilution, 0.05f..1.00f, "${(inkBleedConfig.inkDilution * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(inkDilution = it))
                        }
                        PopoverSlider("Bleed Width", inkBleedConfig.bleedRatio, 0.00f..1.50f, "${(inkBleedConfig.bleedRatio * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(bleedRatio = it))
                        }
                        PopoverSlider("Bleed Opacity", inkBleedConfig.bleedBaseOpacity, 0.00f..1.00f, "${(inkBleedConfig.bleedBaseOpacity * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(bleedBaseOpacity = it))
                        }
                        PopoverSlider("Bleed Falloff", inkBleedConfig.bleedPower, 0.50f..4.50f, String.format(Locale.US, "%.2f", inkBleedConfig.bleedPower)) {
                            onInkBleedConfigChange(inkBleedConfig.copy(bleedPower = it))
                        }
                        val shiftPct = (inkBleedConfig.coreShiftRatio * 100f).roundToInt()
                        PopoverSlider("Core Shift", inkBleedConfig.coreShiftRatio, -0.50f..0.50f, if (shiftPct >= 0) "+$shiftPct%" else "$shiftPct%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(coreShiftRatio = it))
                        }
                        PopoverSlider("Meniscus Rim", inkBleedConfig.meniscusRim, 0.00f..1.00f, "${(inkBleedConfig.meniscusRim * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(meniscusRim = it))
                        }
                        PopoverSlider("Chroma Halo", inkBleedConfig.chromaHalo, 0.00f..1.00f, "${(inkBleedConfig.chromaHalo * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(chromaHalo = it))
                        }
                        PopoverSlider("Fiber Feathering", inkBleedConfig.fiberFeathering, 0.00f..1.00f, "${(inkBleedConfig.fiberFeathering * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(fiberFeathering = it))
                        }
                        PopoverSlider("Paper Grain Mix", inkBleedConfig.paperGrainMix, 0.00f..1.00f, "${(inkBleedConfig.paperGrainMix * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(paperGrainMix = it))
                        }
                        PopoverSlider("Edge AA", inkBleedConfig.aaWidth, 0.10f..2.50f, String.format(Locale.US, "%.2fpx", inkBleedConfig.aaWidth)) {
                            onInkBleedConfigChange(inkBleedConfig.copy(aaWidth = it))
                        }
                        PopoverSlider("Quad Margin", inkBleedConfig.quadMarginRatio, 0.20f..1.60f, "${(inkBleedConfig.quadMarginRatio * 100f).roundToInt()}%") {
                            onInkBleedConfigChange(inkBleedConfig.copy(quadMarginRatio = it))
                        }
                    } else {
                        // PEN & FEEL TAB
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Stroke Stabilization",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                            )
                            AppleToggleSwitch(
                                checked = strokeStabilizationEnabled,
                                onCheckedChange = onStrokeStabilizationEnabledChange
                            )
                        }
                        if (strokeStabilizationEnabled) {
                            PopoverSlider(
                                label = "Smoothing Amount",
                                value = strokeStabilizationLevel,
                                valueRange = 0.0f..1.0f,
                                formattedValue = "${(strokeStabilizationLevel * 100f).roundToInt()}%",
                                onValueChange = onStrokeStabilizationLevelChange
                            )
                        }

                        if (onMotionPredictionEnabledChange != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Motion Prediction",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                                )
                                AppleToggleSwitch(
                                    checked = motionPredictionEnabled,
                                    onCheckedChange = onMotionPredictionEnabledChange
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "PRESSURE CURVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val pressurePresets = listOf(
                            "Standard" to PressureCurveDefaults.STANDARD,
                            "Soft" to PressureCurveDefaults.SOFT,
                            "Firm" to PressureCurveDefaults.FIRM,
                            "Linear" to PressureCurveDefaults.LINEAR
                        )
                        AppleSegmentedControl(
                            items = pressurePresets,
                            selectedItem = pressurePresets.firstOrNull { it.second == pressureBezier } ?: pressurePresets.first(),
                            onItemSelected = { onPressureBezierChange(it.second) },
                            labelProvider = { it.first },
                            height = 29.dp
                        )

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "VELOCITY THINNING",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val velocityPresets = listOf(
                            "Calligraphy" to VelocityCurveDefaults.CALLIGRAPHIC,
                            "Subtle" to VelocityCurveDefaults.SUBTLE,
                            "Linear" to VelocityCurveDefaults.LINEAR,
                            "Off" to VelocityCurveDefaults.OFF
                        )
                        AppleSegmentedControl(
                            items = velocityPresets,
                            selectedItem = velocityPresets.firstOrNull { it.second == velocityBezier } ?: velocityPresets.first(),
                            onItemSelected = { onVelocityBezierChange(it.second) },
                            labelProvider = { it.first },
                            height = 29.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PopoverSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    formattedValue: String,
    onValueChange: (Float) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
            )
            Text(
                text = formattedValue,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = AppleColors.systemBlue(isDark)
            )
        }
        AppleSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
