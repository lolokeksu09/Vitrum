package app.rayclient

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

/** Reports the configuration used by Compose, exclusively in synthetic Demo mode. */
@Composable
internal fun ShowcaseCaptureProfile() {
    val config = LocalConfiguration.current
    val font = LocalDensity.current.fontScale
    val density = config.densityDpi
    val width = config.screenWidthDp
    val height = config.screenHeightDp
    LaunchedEffect(font, density, width, height) {
        Log.i("VitrumCapture", "profile font=$font density=$density width=$width height=$height")
    }
}
