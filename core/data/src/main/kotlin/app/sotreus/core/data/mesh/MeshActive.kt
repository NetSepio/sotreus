package app.sotreus.core.data.mesh

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** What decides whether Mesh is on: which Edge, whether it is connected, and its last known mode. */
internal data class MeshLink(val deviceId: String?, val connected: Boolean, val meshMode: Boolean)

/**
 * Mesh is on only while the Edge is connected in Mesh mode (HANDOFF_V3_MESH.md §2.1). A link that
 * drops keeps it on for [graceMs], because the Edge restarts into a mode (about 15 s) and a walk
 * around a corner drops the link for a moment; after that the first tab is Now again. Leaving Mesh
 * mode, or another Edge, ends it at once. An Edge not reached in this run never turns it on.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<MeshLink>.meshActive(graceMs: Long): Flow<Boolean> {
    var on = false
    var id: String? = null
    return distinctUntilChanged().transformLatest { link ->
        if (link.deviceId != id) {
            id = link.deviceId
            on = false
        }
        if (on && link.meshMode && !link.connected) {
            emit(true)
            delay(graceMs)
        }
        on = link.meshMode && link.connected
        emit(on)
    }.distinctUntilChanged()
}
