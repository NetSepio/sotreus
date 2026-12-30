package app.sotreus.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import app.sotreus.core.model.MapBackground
import app.sotreus.core.model.MapStyles

/**
 * A MapView that follows the screen's lifecycle and is destroyed with the composable.
 *
 * The lifecycle can change while the map stays on screen: opening the screen that is already open (its tab, tapped
 * again) keeps the composition but gives it a new back stack entry. The map is then only stopped and started again. A
 * destroyed MapView has no Vulkan backend left, so starting it again crashes on its next frame.
 */
@Composable
internal fun rememberLifecycleMapView(): MapView {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember { MapLibre.getInstance(context); MapView(context).apply { onCreate(null) } }
    // Declared first, so it is disposed last: the map is always stopped before it is destroyed.
    DisposableEffect(view) { onDispose { view.onDestroy() } }
    DisposableEffect(view, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> when (event) {
            Lifecycle.Event.ON_START -> view.onStart()
            Lifecycle.Event.ON_RESUME -> view.onResume()
            Lifecycle.Event.ON_PAUSE -> view.onPause()
            Lifecycle.Event.ON_STOP -> view.onStop()
            else -> Unit
        } }
        // Brings the map up to the lifecycle's current state, then follows it.
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); view.onPause(); view.onStop() }
    }
    return view
}

/**
 * [MapBackground.NONE] is a blank local style with no network requests. [MapBackground.OFFLINE] reads the street
 * style and tiles only from the area downloaded on this phone: MapLibre's connection flag is switched off, so nothing
 * is requested even where the area ends. [MapBackground.ONLINE] loads tiles as the map moves.
 */
internal fun mapStyle(background: MapBackground, ink: Color): Style.Builder {
    MapLibre.setConnected(if (background == MapBackground.OFFLINE) false else null)
    return if (background == MapBackground.NONE) Style.Builder().fromJson("""{"version":8,"sources":{},"layers":[{"id":"background","type":"background","paint":{"background-color":"${ink.hex()}"}}]}""")
    else Style.Builder().fromUri(MapStyles.STREETS)
}

internal fun Color.hex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

