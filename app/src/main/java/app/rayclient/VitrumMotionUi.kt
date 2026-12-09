package app.rayclient

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

/** Animate only the decorative draw color, not layout or semantics. */
@Composable
internal fun selectionFill(selected: Boolean, color: Color): State<Color> =
    animateColorAsState(if (selected) color else color.copy(alpha = 0f),
        animationSpec = tween(VitrumMotionPolicy.SELECTION_MS), label = "selection fill")

/** Read the animated state during draw rather than in composition. */
internal fun Modifier.motionFill(color: State<Color>): Modifier =
    drawBehind { drawRect(color.value) }

/** The surrounding clickable retains its full layout, ripple, focus and touch area.
 * The inner artwork alone scales; canceled gestures release automatically. */
@Composable
internal fun pressScale(source: MutableInteractionSource, still: Boolean = false): State<Float> {
    val pressed by source.collectIsPressedAsState()
    return animateFloatAsState(VitrumMotionPolicy.pressScale(pressed, still),
        animationSpec = tween(VitrumMotionPolicy.duration(
            if (pressed) VitrumMotionPolicy.PRESS_MS else VitrumMotionPolicy.RELEASE_MS, still)),
        label = "press scale")
}

internal fun Modifier.motionScale(scale: State<Float>): Modifier =
    graphicsLayer { scaleX = scale.value; scaleY = scale.value }
