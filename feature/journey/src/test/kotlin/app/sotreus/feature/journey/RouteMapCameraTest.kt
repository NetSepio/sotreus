package app.sotreus.feature.journey

import app.sotreus.intelligence.fieldwatch.FlockCamera
import app.sotreus.intelligence.fieldwatch.SensorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RouteMapCameraTest {
    private val speed = FlockCamera(
        key = -9_007_199_254_740_993L, lat = 40.0, lon = -80.0, facings = listOf(90),
        kind = SensorKind.SPEED, operatorName = "Long operator name ".repeat(3),
        mount = "pole", zone = "traffic", checkedDay = 19_000, editedSec = 1_700_000_000,
    )

    @Test fun detailsFollowTheSelectedMarkerWhenTheListChanges() {
        val other = speed.copy(key = speed.key + 1)
        val plate = speed.copy(kind = SensorKind.PLATE)
        val refreshed = speed.copy(operatorName = "New operator")
        val known = RouteCameras(on = true, cameras = listOf(other, plate, refreshed))
        assertSame(refreshed, known.selectedCamera(speed.mapKey))
        assertSame(plate, known.selectedCamera(plate.mapKey))
        assertNull(known.selectedCamera(null))
        assertNull(known.copy(on = false).selectedCamera(speed.mapKey))
        assertNull(known.copy(cameras = listOf(other, plate)).selectedCamera(speed.mapKey))
    }

    @Test fun metadataDoesNotChangeTheMarkerType() {
        assertEquals(R.string.camera_speed, speed.typeLabel)
        assertEquals(speed.typeLabel, speed.copy(operatorName = "", mount = "", checkedDay = 0, editedSec = 0).typeLabel)
        assertEquals(R.string.camera_flock, speed.copy(kind = SensorKind.PLATE, flock = true).typeLabel)
    }
}
