package app.goodboy13.bignotes.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

/**
 * Centralized UI motion tokens grounded in Disney's 12 Animation Principles
 * tuned to Apple iOS / iPadOS spring & curve physics:
 * - Natural deceleration (EaseOutNatural / EaseIOSDefault) for entering panels & popovers
 * - Snappy detents (EaseSnappy) for color & hairline transitions
 * - Expressive iOS spring physics for tactile drag/release, segmented thumbs, and radial bloom
 * - Reduced-motion respect via Android's global ANIMATOR_DURATION_SCALE
 */
object BigNotesMotion {
    // Timing budgets (kept strictly <= 360ms for navigational/tool UI)
    const val MICRO_MS = 135
    const val STANDARD_MS = 240
    const val CONTAINER_MS = 280
    const val IOS_SHEET_MS = 300
    const val CALM_PULSE_MS = 650

    // Production easing curves
    val EaseOutNatural = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)
    val EaseIOSDefault = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val EaseSnappy = CubicBezierEasing(0.40f, 0.0f, 0.20f, 1.0f)
    val EaseInNatural = CubicBezierEasing(0.70f, 0.0f, 0.84f, 0.0f)
    val EaseOvershoot = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1.0f)

    fun <T> snappyTween(durationMs: Int = MICRO_MS, reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(durationMillis = durationMs, easing = EaseSnappy)

    fun <T> enterTween(durationMs: Int = STANDARD_MS, reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(durationMillis = durationMs, easing = EaseIOSDefault)

    fun <T> exitTween(durationMs: Int = MICRO_MS, reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(durationMillis = durationMs, easing = EaseInNatural)

    fun <T> tactileSpring(
        dampingRatio: Float = 0.76f,
        stiffness: Float = Spring.StiffnessMediumLow,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    fun <T> iosSpring(
        dampingRatio: Float = 0.78f,
        stiffness: Float = 420f,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    fun <T> iosBouncySpring(
        dampingRatio: Float = 0.62f,
        stiffness: Float = 480f,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)
}

/**
 * Reads the system animator duration scale. When 0f, animations collapse to instant/opacity-safe transitions.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0.0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Applies tactile press compression (Squash & Stretch) and optional selection overshoot.
 * Also applies subtle Apple-style highlight opacity on press.
 */
@Composable
fun Modifier.tactileScale(
    isPressed: Boolean,
    isSelected: Boolean = false,
    pressedScale: Float = 0.90f,
    selectedScale: Float = 1.06f,
    reducedMotion: Boolean = rememberReducedMotion()
): Modifier {
    val targetScaleX = when {
        isPressed -> pressedScale * 1.02f // Subtle volume-conserving horizontal squash
        isSelected -> selectedScale
        else -> 1.0f
    }
    val targetScaleY = when {
        isPressed -> pressedScale * 0.98f
        isSelected -> selectedScale
        else -> 1.0f
    }
    val targetAlpha = if (isPressed) 0.84f else 1.0f

    val scaleX by animateFloatAsState(
        targetValue = targetScaleX,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = 0.58f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tactileScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = targetScaleY,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = 0.58f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tactileScaleY"
    )
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = BigNotesMotion.snappyTween(90, reducedMotion),
        label = "tactileAlpha"
    )
    return this.graphicsLayer {
        this.scaleX = scaleX
        this.scaleY = scaleY
        this.alpha = alpha
    }
}
