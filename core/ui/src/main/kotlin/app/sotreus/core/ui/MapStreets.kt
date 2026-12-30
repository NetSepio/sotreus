package app.sotreus.core.ui

import androidx.compose.ui.graphics.Color
import app.sotreus.core.designsystem.theme.SotreusColors
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.backgroundColor
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.SymbolLayer

/**
 * Recolours the street style with the app's own theme. The style draws near-black roads on near-black ground, which
 * cannot be read outdoors. The style itself is not swapped: a downloaded area is found by its address. Call it when
 * the style has loaded, before the map's own layers are added.
 */
internal fun Style.readableStreets(c: SotreusColors) {
    layers.forEach { layer ->
        when (layer) {
            is BackgroundLayer -> layer.setProperties(backgroundColor(c.ink.hex()))
            is FillLayer -> streetFill(layer.sourceLayer, c)?.let { layer.setProperties(fillColor(it.hex())) }
            is LineLayer -> streetLine(layer.id, layer.sourceLayer, c)?.let { layer.setProperties(lineColor(it.hex())) }
            is SymbolLayer -> streetLabel(layer.sourceLayer, c)?.let { layer.setProperties(textColor(it.hex()), textHaloColor(c.ink.hex())) }
            else -> Unit
        }
    }
}

/** Ground, by the OpenMapTiles layer it comes from. Null leaves the style's own colour. */
internal fun streetFill(sourceLayer: String?, c: SotreusColors): Color? = when (sourceLayer) {
    "water" -> c.lineMid
    "landcover", "landuse", "building", "aeroway" -> c.surfaceBanner
    "transportation" -> c.lineStrong
    else -> null
}

/** Roads get lighter as they get bigger. Casings and rail dashes stay the ground colour, so crossings stay legible. */
internal fun streetLine(id: String, sourceLayer: String?, c: SotreusColors): Color? = when (sourceLayer) {
    "waterway" -> c.lineMid
    "aeroway" -> if ("casing" in id) c.ink else c.lineStrong
    "boundary" -> c.textDim
    "transportation" -> when {
        "casing" in id || "dashline" in id -> c.ink
        "motorway" in id -> c.textDim
        "major" in id -> c.familiarGlyph
        else -> c.lineStrong
    }
    else -> null
}

internal fun streetLabel(sourceLayer: String?, c: SotreusColors): Color? = when (sourceLayer) {
    "place" -> c.textSoft
    "transportation_name" -> c.textMuted
    "water_name" -> c.textDim
    else -> null
}
