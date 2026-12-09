package app.rayclient

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Visualizes the service state, not measured protection or a progress percentage.
 * One accessible click target owns both the orbital artwork and the action label. */
@Composable
internal fun ConnectionHero(
    mode: HomeVisualMode,
    title: String,
    subtitle: String,
    actionLabel: String,
    enabled: Boolean,
    still: Boolean,
    modifier: Modifier = Modifier,
    elapsed: @Composable () -> Unit,
    hint: @Composable () -> Unit,
    onAction: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val target = when (mode) {
        HomeVisualMode.OFF -> scheme.onSurfaceVariant
        HomeVisualMode.RUNNING -> Pal.Green
        HomeVisualMode.BLOCKED, HomeVisualMode.ERROR -> Pal.Red
        HomeVisualMode.SELECTING, HomeVisualMode.CONNECTING, HomeVisualMode.SWITCHING -> Pal.Amber
    }
    val tint by animateColorAsState(target, animationSpec = if (still) snap() else tween(320), label = "connection tint")
    val intensity by animateFloatAsState(if (mode == HomeVisualMode.OFF) 0.28f else 1f,
        animationSpec = if (still) snap() else tween(320), label = "connection emphasis")
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val artworkScale = pressScale(interaction, still = still || !enabled)
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(VitrumVisualTokens.HERO_RADIUS.dp),
        color = scheme.surfaceContainerLow, border = BorderStroke(1.dp, tint.copy(alpha = 0.34f))) {
        Column(Modifier.fillMaxWidth().padding(VitrumVisualTokens.CONTENT_PADDING.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
                Text(title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                    color = scheme.onSurface)
            }
            if (VitrumVisualTokens.showConnectionSubtitle(mode)) {
                Text(subtitle, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, color = if (mode == HomeVisualMode.BLOCKED || mode == HomeVisualMode.ERROR)
                        scheme.error else scheme.onSurfaceVariant)
            }
            elapsed()
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = VitrumVisualTokens.INLINE_GAP.dp)) {
                val diameter = VitrumVisualTokens.orbDiameter(maxWidth.value, LocalDensity.current.fontScale).dp
                val primary = enabled && (mode == HomeVisualMode.OFF || mode == HomeVisualMode.ERROR)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(VitrumVisualTokens.ACTION_RADIUS.dp))
                    .clickable(interactionSource = interaction, indication = LocalIndication.current,
                        enabled = enabled, role = Role.Button) {
                        haptic.tap(HapticFeedbackType.LongPress)
                        onAction()
                    }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
                    Box(Modifier.size(diameter).motionScale(artworkScale), contentAlignment = Alignment.Center) {
                        OrbitArtwork(tint, scheme.surfaceContainerHighest, intensity, mode, Modifier.fillMaxSize())
                        Icon(RayIcons.Plug, contentDescription = null, modifier = Modifier.size(diameter * 0.26f),
                            tint = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
                    }
                    Box(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
                        .clip(RoundedCornerShape(VitrumVisualTokens.ACTION_RADIUS.dp))
                        .background(if (primary) scheme.primary else scheme.surfaceContainerHighest)
                        .padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(actionLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = when {
                                !enabled -> scheme.onSurfaceVariant
                                primary -> scheme.onPrimary
                                else -> scheme.onSurface
                            })
                    }
                }
            }
            hint()
        }
    }
}

/** Fixed ornamental rings, not a determinate progress indicator. No infinite animation,
 * no extra polling, no bitmap allocations and no claims about traffic paths. */
@Composable
private fun OrbitArtwork(tint: Color, centerColor: Color, intensity: Float, mode: HomeVisualMode,
                         modifier: Modifier = Modifier) {
    val directions = remember { List(48) { i ->
        val angle = i * Math.PI / 24
        Offset(cos(angle).toFloat(), sin(angle).toFloat())
    } }
    Canvas(modifier) {
        val r = size.minDimension / 2f
        if (r <= 0f) return@Canvas
        drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.18f * intensity), Color.Transparent),
            center = center, radius = r), radius = r)
        for ((i, direction) in directions.withIndex()) {
            val inner = r * if (i % 4 == 0) 0.82f else 0.87f
            val outer = r * 0.92f
            val dx = direction.x
            val dy = direction.y
            drawLine(tint.copy(alpha = if (i % 4 == 0) 0.44f else 0.19f),
                Offset(center.x + dx * inner, center.y + dy * inner),
                Offset(center.x + dx * outer, center.y + dy * outer),
                strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
        }
        drawCircle(tint.copy(alpha = 0.20f), r * 0.74f, style = Stroke(1.dp.toPx()))
        drawCircle(tint.copy(alpha = 0.36f), r * 0.64f, style = Stroke(1.dp.toPx()))
        val arcRadius = r * 0.74f
        val top = Offset(center.x - arcRadius, center.y - arcRadius)
        val arcSize = Size(arcRadius * 2, arcRadius * 2)
        // Symmetric arcs differentiate states; they do not represent measured progress.
        val sweep = when (mode) {
            HomeVisualMode.OFF -> 32f
            HomeVisualMode.RUNNING -> 132f
            HomeVisualMode.BLOCKED, HomeVisualMode.ERROR -> 64f
            else -> 84f
        }
        for (angle in listOf(-135f, 45f)) drawArc(tint.copy(alpha = 0.86f * intensity),
            startAngle = angle, sweepAngle = sweep, useCenter = false, topLeft = top, size = arcSize,
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.32f * intensity), centerColor),
            center = center, radius = r * 0.55f), radius = r * 0.55f)
        drawCircle(tint.copy(alpha = 0.72f), r * 0.55f, style = Stroke(1.5.dp.toPx()))
    }
}
