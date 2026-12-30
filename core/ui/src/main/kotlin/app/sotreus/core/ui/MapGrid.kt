package app.sotreus.core.ui

import android.graphics.PointF
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sotreus.core.designsystem.theme.SotreusColors
import app.sotreus.core.designsystem.theme.SotreusTheme
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

// What a map shows instead of streets (Map background: None): a grid whose squares are as wide as the scale bar.

/** Adds the grid under everything added after it. [drawGrid] fills it. */
internal fun Style.addGrid(c: SotreusColors) {
    addSource(GeoJsonSource(GRID_SOURCE, FeatureCollection.fromFeatures(emptyArray())))
    addLayer(LineLayer(GRID_LAYER, GRID_SOURCE).withProperties(lineColor(c.lineStrong.hex()), lineWidth(1f)))
}

/** Redraws the grid for where the map is now. Call it as the camera moves. */
internal fun MapLibreMap.drawGrid(view: View) {
    val m = metersPerPx(view) ?: return
    style?.getSourceAs<GeoJsonSource>(GRID_SOURCE)?.setGeoJson(grid(this, niceMeters(m * scaleMaxPx(view))))
}

/** Meters across a short horizontal run at the centre of the view; independent of tile size and screen density. */
internal fun MapLibreMap.metersPerPx(view: View): Double? {
    val w = view.width.toFloat()
    val h = view.height.toFloat()
    if (w <= 0f || h <= 0f) return null
    val run = w / 4f
    val a = projection.fromScreenLocation(PointF(w / 2f - run / 2f, h / 2f))
    val b = projection.fromScreenLocation(PointF(w / 2f + run / 2f, h / 2f))
    return (a.distanceTo(b) / run).takeIf { it.isFinite() && it > 0.0 }
}

/** A plain scale: a bar and its length on the ground. It measures the map, not any radio. */
@Composable
internal fun ScaleBar(metersPerPx: Double, modifier: Modifier = Modifier) {
    val c = SotreusTheme.colors
    val density = LocalDensity.current
    val maxPx = with(density) { SCALE_MAX.toPx() }
    val meters = niceMeters(metersPerPx * maxPx)
    val width = with(density) { (meters / metersPerPx).toFloat().toDp() }
    val label = if (meters >= 1_000) stringResource(R.string.route_scale_km, formatKm(meters)) else stringResource(R.string.route_scale_m, meters.roundToInt())
    Column(
        modifier.background(c.ink.copy(alpha = OVERLAY_ALPHA), SotreusTheme.shapes.pill).padding(horizontal = SotreusTheme.spacing.l, vertical = SotreusTheme.spacing.s),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(SotreusTheme.spacing.xs),
    ) {
        // Not MonoLabel: its capitals would turn "m" into "M".
        Text(label, style = SotreusTheme.typography.monoLabelS, color = c.textSoft)
        Box(Modifier.width(width).height(SCALE_THICKNESS).background(c.text))
    }
}

private fun formatKm(meters: Double): String = if (meters % 1_000.0 == 0.0) (meters / 1_000).roundToInt().toString() else "%.1f".format(meters / 1_000)

/** Largest 1–2–5 step at or under [limit] meters. */
internal fun niceMeters(limit: Double): Double {
    if (!limit.isFinite() || limit <= 1.0) return 1.0
    val power = 10.0.pow(floor(kotlin.math.log10(limit)))
    val lead = limit / power
    return power * when { lead >= 5 -> 5.0; lead >= 2 -> 2.0; else -> 1.0 }
}

/** Offline grid: squares one scale-bar step wide, over three screens' worth of map so a pan does not show bare edges. */
private fun grid(target: MapLibreMap, stepM: Double): FeatureCollection {
    val box = target.projection.visibleRegion.latLngBounds
    val south = box.latitudeSouth; val north = box.latitudeNorth
    val west = box.longitudeWest; val east = box.longitudeEast
    val midLat = (south + north) / 2
    val cosLat = cos(midLat * PI / 180.0).coerceAtLeast(0.01)
    var latStep = stepM / M_PER_DEG
    var lonStep = stepM / (M_PER_DEG * cosLat)
    val spanLat = (north - south).coerceAtLeast(latStep)
    val spanLon = (east - west).coerceAtLeast(lonStep)
    while (3 * spanLat / latStep + 3 * spanLon / lonStep > MAX_GRID_LINES) { latStep *= 2; lonStep *= 2 }
    val s = (south - spanLat).coerceAtLeast(-85.0); val n = (north + spanLat).coerceAtMost(85.0)
    val w = (west - spanLon).coerceAtLeast(-180.0); val e = (east + spanLon).coerceAtMost(180.0)
    val lines = ArrayList<Feature>()
    var lat = floor(s / latStep) * latStep
    while (lat <= n) { lines += Feature.fromGeometry(LineString.fromLngLats(listOf(Point.fromLngLat(w, lat), Point.fromLngLat(e, lat)))); lat += latStep }
    var lon = floor(w / lonStep) * lonStep
    while (lon <= e) { lines += Feature.fromGeometry(LineString.fromLngLats(listOf(Point.fromLngLat(lon, s), Point.fromLngLat(lon, n)))); lon += lonStep }
    return FeatureCollection.fromFeatures(lines)
}

private fun scaleMaxPx(view: android.view.View): Double = SCALE_MAX.value * view.resources.displayMetrics.density.toDouble()

private const val GRID_SOURCE = "grid"
private const val GRID_LAYER = "grid-lines"
private const val MAX_GRID_LINES = 80
private const val M_PER_DEG = 111_320.0

/** Behind controls that sit on a map. */
internal const val OVERLAY_ALPHA = 0.8f
internal const val PREVIEW_M_PER_PX = 0.5
private val SCALE_MAX = 96.dp
private val SCALE_THICKNESS = 2.dp
