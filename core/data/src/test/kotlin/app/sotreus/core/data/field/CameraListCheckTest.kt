package app.sotreus.core.data.field

import app.sotreus.intelligence.fieldwatch.FlockApproach
import app.sotreus.intelligence.fieldwatch.FlockCamera
import app.sotreus.intelligence.fieldwatch.FlockStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CameraListCheckTest {
    @get:Rule val folder = TemporaryFolder()
    private val day = 86_400_000L
    private val cameras = List(FlockApproach.MIN_COUNT) { FlockCamera(it.toLong(), 1.0, 2.0, emptyList()) }

    @Test fun unchangedListRenewsOnlyTheCheckAndSurvivesReopening() {
        val file = folder.newFile()
        assertTrue(FlockStore.install(file, cameras, "v1", day))
        val header = FlockStore.peek(file)!!
        val bytes = file.readBytes()
        val now = 40 * day
        assertEquals(39L, CameraListState(savedAtMs = header.savedAt).staleDays(now))
        assertNull(CameraListCheck.notModified(file, header, now))
        assertArrayEquals(bytes, file.readBytes())
        val reopened = FlockStore.peek(file)!!
        val checked = CameraListCheck.lastChecked(file, reopened)
        assertEquals(now, checked)
        val state = CameraListState(savedAtMs = reopened.savedAt, checkedAtMs = checked)
        assertNull(state.staleDays(now))
        assertNull(state.staleDays(now + 30 * day))
        assertEquals(31L, state.staleDays(now + 31 * day))
        assertNull(CameraListCheck.notModified(file, reopened, now + 32 * day))
        assertEquals(now + 32 * day, CameraListCheck.lastChecked(file, reopened))
    }

    @Test fun aMissingOrReplacedDownloadCannotInheritAnOldCheck() {
        val file = folder.newFile()
        assertEquals(CameraListFailure.SERVER, CameraListCheck.notModified(file, null, day))
        assertTrue(FlockStore.install(file, cameras, "v1", day))
        val old = FlockStore.peek(file)!!
        assertNull(CameraListCheck.notModified(file, old, 10 * day))
        assertTrue(FlockStore.install(file, cameras, "v2", day))
        assertEquals(CameraListFailure.SAVE, CameraListCheck.notModified(file, old, 20 * day))
        assertEquals(day, CameraListCheck.lastChecked(file, FlockStore.peek(file)!!))
        CameraListCheck.clear(file)
        assertEquals(day, CameraListCheck.lastChecked(file, old))
    }
}
