package app.sotreus.feature.mesh

import app.sotreus.core.data.mesh.sos.SosBlock
import app.sotreus.core.data.mesh.sos.SosSetup
import app.sotreus.core.data.mesh.sos.SosState
import app.sotreus.core.testing.FakeSotreusData
import app.sotreus.core.ui.SosEntryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SosEntryTest {
    private val setup = FakeSotreusData.sosSetup

    @Test fun theButtonFollowsTheSos() {
        assertEquals(SosEntryState.SET_UP, sosEntry(SosState.Idle, SosSetup()))
        assertEquals(SosEntryState.READY, sosEntry(SosState.Idle, setup))
        assertEquals("not sent: hold again", SosEntryState.READY, sosEntry(SosState.Blocked(SosBlock.NO_EDGE), setup))
        assertEquals("a test does not take its place", SosEntryState.READY, sosEntry(SosState.Countdown(3, true, emptyList()), setup))
        assertEquals(SosEntryState.ON, sosEntry(SosState.Countdown(3, false, emptyList()), setup))
        assertEquals(SosEntryState.ON, sosEntry(SosState.Switching, setup))
        assertEquals("even after its recipients were taken out", SosEntryState.ON, sosEntry(SosState.Active(FakeSotreusData.sosRun), SosSetup()))
    }

    @Test fun recipientsSayWhoCanReadThem() {
        val cfg = FakeSotreusData.meshConfig
        val open = cfg.sosTarget(0)
        val team = cfg.sosTarget(1)
        assertTrue("the default key is known to everyone", open.isPublic && open.isChannel)
        assertFalse(team.isPublic)
        assertEquals("Team", team.name)
        val node = FakeSotreusData.meshNodes.first().sosTarget()
        assertEquals("dm:${FakeSotreusData.MESH_BASE}" to "Base Camp", node.conversation to node.name)
        assertFalse(node.isChannel)
    }
}
