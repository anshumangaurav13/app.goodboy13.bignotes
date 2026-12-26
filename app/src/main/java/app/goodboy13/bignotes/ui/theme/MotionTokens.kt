package app.goodboy13.bignotes.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.animateFloatAsState

/**
 * Alabaster & Charcoal — Tactile Micro-Detent motion tokens (v1.0):
 * - Fast / press / exit: 80ms
 * - Standard / enter / settle: 190ms
 * - Easing: cubic-bezier(0.34, 1.3, 0.64, 1)
 * - Active press scale: 0.985
 * - Hold-to-sweep destructive duration: 450ms
 * - Full reduced-motion compliance via Android ANIMATOR_DURATION_SCALE.
 */
object BigNotesMotion {
    const val FAST_MS = 80
    const val BASE_MS = 190
    const val HOLD_SWEEP_MS = 450
    const val SAVE_PULSE_MS = 900

    val EaseDetent = CubicBezierEasing(0.34f, 1.3f, 0.64f, 1.0f)
    val EaseLinear = CubicBezierEasing(0f, 0f, 1f, 1f)
    /** Monotonic non-overshooting settle curve for layout dimensions/padding (prevents negative Dp). */
    val EaseSettle = CubicBezierEasing(0.2f, 1.0f, 0.36f, 1.0f)

    const val PRESS_SCALE = 0.985f

    fun <T> fastTween(
        durationMs: Int = FAST_MS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(durationMillis = durationMs, easing = EaseDetent)

    fun <T> baseTween(
        durationMs: Int = BASE_MS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(durationMillis = durationMs, easing = EaseDetent)

    fun <T> enterTween(
        durationMs: Int = BASE_MS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> = baseTween(durationMs, reducedMotion)

    fun <T> exitTween(
        durationMs: Int = FAST_MS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> = fastTween(durationMs, reducedMotion)

    fun <T> detentTween(
        durationMs: Int = BASE_MS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<T> = baseTween(durationMs, reducedMotion)
}

/**
 * Reads system animator duration scale. When 0f, animations collapse to instant transitions.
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
 * Tactile Micro-Detent active press scale (0.985f at 80ms with EaseDetent).
 * Hover feedback is strictly tonal surface shift (never scale or drop shadows).
 */
@Composable
fun Modifier.tactilePress(
    isPressed: Boolean,
    pressedScale: Float = BigNotesMotion.PRESS_SCALE,
    reducedMotion: Boolean = rememberReducedMotion()
): Modifier {
    if (reducedMotion) return this
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1.0f,
        animationSpec = BigNotesMotion.fastTween(BigNotesMotion.FAST_MS, reducedMotion = false),
        label = "acPressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
