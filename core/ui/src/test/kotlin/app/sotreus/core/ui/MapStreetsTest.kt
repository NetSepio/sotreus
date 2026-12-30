package app.sotreus.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.sotreus.core.designsystem.theme.NightInstrumentColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Streets must be readable on the map's dark ground. The style's own roads have a contrast of about 1.1. */
class MapStreetsTest {
    private val c = NightInstrumentColors

    private fun contrast(color: Color?): Float = ((color ?: c.ink).luminance() + 0.05f) / (c.ink.luminance() + 0.05f)

    private fun road(id: String) = contrast(streetLine(id, "transportation", c))

    @Test
    fun roadsStandOutAndGetLighterWithSize() {
        assertTrue(road("highway_minor") > 1.5f)
        assertTrue(road("highway_major_inner") > 3f)
        assertTrue(road("highway_motorway_inner") > 4.5f)
        assertTrue(road("highway_minor") < road("highway_major_subtle") && road("highway_major_subtle") < road("highway_motorway_subtle"))
    }

    @Test
    fun namesReachTextContrast() {
        listOf("place", "transportation_name", "water_name").forEach { assertTrue(it, contrast(streetLabel(it, c)) > 4.5f) }
    }

    @Test
    fun casingsAndRailDashesStayTheGroundColour() {
        listOf("highway_major_casing", "highway_motorway_casing", "railway_dashline").forEach { assertEquals(it, c.ink, streetLine(it, "transportation", c)) }
    }

    @Test
    fun theMapsOwnLayersAreLeftAlone() {
        assertNull(streetLine("link-line", null, c))
        assertNull(streetFill(null, c))
        assertNull(streetLabel(null, c))
    }
}
