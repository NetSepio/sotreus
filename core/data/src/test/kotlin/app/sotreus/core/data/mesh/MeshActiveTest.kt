package app.sotreus.core.data.mesh

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mesh takes the first tab only while the Edge is connected in Mesh mode (HANDOFF_V3_MESH.md §2.1). */
@OptIn(ExperimentalCoroutinesApi::class)
class MeshActiveTest {
    private val link = MutableStateFlow(MeshLink("e1", connected = false, meshMode = true))
    private val seen = mutableListOf<Boolean>()

    private fun TestScope.watch() = backgroundScope.launch { link.meshActive(GRACE).collect { seen += it } }.also { runCurrent() }

    private fun TestScope.set(l: MeshLink) { link.value = l; runCurrent() }

    @Test fun anEdgeNotReachedYetLeavesNowInPlace() = runTest {
        watch()
        advanceTimeBy(GRACE * 3)
        assertEquals(listOf(false), seen)
    }

    @Test fun aLostEdgeGivesNowBackAfterTheGrace() = runTest {
        link.value = MeshLink("e1", true, true)
        watch()
        set(MeshLink("e1", false, true))
        advanceTimeBy(GRACE - 1)
        assertEquals(listOf(true), seen)
        advanceTimeBy(2)
        assertEquals(listOf(true, false), seen)
        set(MeshLink("e1", true, true))
        assertEquals("back when it reconnects", listOf(true, false, true), seen)
    }

    @Test fun theRestartIntoMeshDoesNotFlicker() = runTest {
        link.value = MeshLink("e1", true, false)
        watch()
        set(MeshLink("e1", true, true))
        set(MeshLink("e1", false, true))
        advanceTimeBy(15_000)
        set(MeshLink("e1", true, true))
        advanceTimeBy(GRACE * 2)
        assertEquals(listOf(false, true), seen)
    }

    @Test fun switchingToAwarenessCountsAtOnceEvenWhileAway() = runTest {
        link.value = MeshLink("e1", true, true)
        watch()
        set(MeshLink("e1", true, false))
        assertEquals(listOf(true, false), seen)
        set(MeshLink("e1", true, true))
        set(MeshLink("e1", false, true))
        set(MeshLink("e1", false, false))
        assertEquals(listOf(true, false, true, false), seen)
    }

    @Test fun anotherEdgeStartsAgain() = runTest {
        link.value = MeshLink("e1", true, true)
        watch()
        set(MeshLink("e2", false, true))
        assertEquals(listOf(true, false), seen)
    }

    private companion object { const val GRACE = 30_000L }
}
