package app.rayclient

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Equal-priority actions, in reading order, with room for larger labels. */
@Composable
internal fun AdaptiveActionPair(
    modifier: Modifier = Modifier,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stack = VitrumAdaptiveLayout.stackActions(maxWidth.value, LocalDensity.current.fontScale)
        if (stack) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                first(Modifier.weight(1f))
                second(Modifier.weight(1f))
            }
        }
    }
}

/** Metric and label remain in logical reading order at every font scale. */
@Composable
internal fun AdaptiveLabelValue(
    modifier: Modifier = Modifier,
    label: @Composable (Modifier) -> Unit,
    value: @Composable () -> Unit
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (VitrumAdaptiveLayout.stackActions(maxWidth.value, LocalDensity.current.fontScale)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                label(Modifier.fillMaxWidth())
                value()
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                label(Modifier.weight(1f))
                value()
            }
        }
    }
}
