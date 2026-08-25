package org.privamesh.desktop

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

/**
 * How things move.
 *
 * One place for the timings so the app reads as a single piece of software. The
 * rule is that motion explains a change and then gets out of the way: nothing
 * here is decoration, and nothing runs longer than a glance.
 */
object Motion {

    /** Standard ease for things entering and leaving. */
    val easing: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Panels and overlays: long enough to be seen, short enough not to be waited on. */
    const val PANEL_MILLIS = 180

    /** Screen to screen. Slightly slower, because the whole surface changes. */
    const val SCREEN_MILLIS = 240

    /** Hover and press feedback, which has to feel immediate. */
    const val TOUCH_MILLIS = 90

    fun <T> panelSpec() = tween<T>(durationMillis = PANEL_MILLIS, easing = easing)
    fun <T> screenSpec() = tween<T>(durationMillis = SCREEN_MILLIS, easing = easing)
    fun <T> touchSpec() = tween<T>(durationMillis = TOUCH_MILLIS, easing = easing)

    /** For anything that should settle rather than stop, like a growing panel. */
    fun <T> settleSpec() = spring<T>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
}

/**
 * Hover and press state for one control, plus the two numbers the design uses to
 * show them: a brightness lift and a slight scale down under the pointer.
 *
 * A desktop has a pointer, so hover is the main way a control says it is a
 * control. Without it every button here is a rectangle that might do nothing.
 */
/**
 * Hover and press state for one control, plus the two numbers the design uses to
 * show them: a slight scale down under the press and a brightness lift on hover.
 *
 * A desktop has a pointer, so hover is the main way a control says it is a
 * control. Without it every button here is a rectangle that might do nothing.
 */
data class Feedback(
    val interactionSource: MutableInteractionSource,
    val isHovered: Boolean,
    val isPressed: Boolean,
    /** Multiply the control's size by this. */
    val scale: Float,
    /** 0 at rest, 1 fully lifted. Brightens a fill or a border. */
    val lift: Float,
)

@Composable
fun rememberFeedback(enabled: Boolean = true, pressScale: Float = 0.97f): Feedback {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressScale else 1f,
        animationSpec = Motion.touchSpec(),
        label = "press",
    )
    val lift by animateFloatAsState(
        targetValue = if (hovered && enabled) 1f else 0f,
        animationSpec = Motion.touchSpec(),
        label = "hover",
    )

    return Feedback(
        interactionSource = interactionSource,
        isHovered = hovered,
        isPressed = pressed,
        scale = scale,
        lift = lift,
    )
}
