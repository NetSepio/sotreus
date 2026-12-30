package app.sotreus.core.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.sotreus.core.model.MapBackground
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.maps.renderer.MapRenderer
import java.util.concurrent.atomic.AtomicInteger

/**
 * A map that is still drawing while its screen changes under it. A frame drawn after MapLibre has freed the map's
 * Vulkan backend is a native crash (`MapRenderer::render`), which ends the whole test run. The map draws without a
 * pause here, so every change lands in the middle of a frame.
 */
@RunWith(AndroidJUnit4::class)
class MapTeardownTest {
    @get:Rule val rule = createComposeRule()
    private val frames = AtomicInteger()

    /**
     * Re-opening the screen that is already open (tapping its tab again) keeps the composition but gives it a new
     * back stack entry, so a new lifecycle. The map must carry on.
     */
    @Test
    fun aNewLifecycleUnderAnOpenMapKeepsItDrawing() {
        var owner by mutableStateOf(rule.runOnUiThread { Owner() })
        rule.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { DrawingMap() } }
        awaitFrames()
        repeat(SWAPS) {
            rule.runOnUiThread { owner = Owner() }
            rule.waitForIdle()
            awaitFrames()
        }
    }

    @Test
    fun closingAMapWhileItDraws() {
        var open by mutableStateOf(false)
        rule.setContent { if (open) DrawingMap() }
        repeat(CLOSES) { round ->
            open = true
            awaitFrames()
            Thread.sleep((round % 17).toLong())
            open = false
            rule.waitForIdle()
        }
    }

    @Composable
    private fun DrawingMap() {
        val view = rememberLifecycleMapView()
        AndroidView(
            factory = {
                view.apply {
                    addOnDidFinishRenderingFrameListener { _: Boolean, _: Double, _: Double -> frames.incrementAndGet() }
                    getMapAsync { it.setStyle(mapStyle(MapBackground.NONE, Color.Black)) }
                    setRenderingRefreshMode(MapRenderer.RenderingRefreshMode.CONTINUOUS)
                }
            },
            modifier = Modifier.fillMaxWidth().height(400.dp),
        )
    }

    private fun awaitFrames() {
        frames.set(0)
        rule.waitUntil(10_000) { frames.get() > 2 }
    }

    private class Owner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    private companion object {
        const val SWAPS = 20
        const val CLOSES = 40
    }
}
