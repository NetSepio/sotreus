package app.sotreus.feature.mesh

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sotreus.core.data.edge.EdgeRepository
import app.sotreus.core.data.mesh.MeshHub
import app.sotreus.core.data.mesh.sos.SosHub
import app.sotreus.core.data.mesh.sos.SosLink
import app.sotreus.core.data.mesh.sos.SosSetup
import app.sotreus.core.data.mesh.sos.SosState
import app.sotreus.core.data.mesh.sos.SosTarget
import app.sotreus.core.data.pipeline.PhoneLocation
import app.sotreus.core.data.settings.SettingsRepository
import app.sotreus.core.database.dao.MeshDao
import app.sotreus.core.database.entity.MeshNodeEntity
import app.sotreus.core.model.SensingSource
import app.sotreus.core.ui.SosEntryState
import app.sotreus.edge.protocol.EdgeMode
import app.sotreus.edge.protocol.mesh.MeshConfig
import app.sotreus.edge.protocol.mesh.MeshNodeId
import app.sotreus.edge.protocol.mesh.SosText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Everything the SOS screens (M9–M11) show. */
internal data class SosUi(
    val state: SosState = SosState.Idle,
    val setup: SosSetup = SosSetup(),
    val link: SosLink = SosLink(),
    /** Favourite nodes, as recipients to choose from. */
    val nodes: List<MeshNodeEntity> = emptyList(),
    /** Null until the Edge was reached in this run: its channels are not known yet. */
    val config: MeshConfig? = null,
    val edgeSource: Boolean = true,
    val message: String? = null,
    /** Where the message would say this phone is; [locating] until the first answer. */
    val place: SosText.Place? = null,
    val locating: Boolean = false,
    /** Without it no coordinates will follow either, so nothing promises them. */
    val locationAllowed: Boolean = true,
    val nowMs: Long = System.currentTimeMillis(),
) {
    /** What an SOS with this note would say now. */
    fun text(note: String): String = SosText.build(note, place)
}

/** What the button on Mesh does in this state. */
internal fun sosEntry(state: SosState, setup: SosSetup): SosEntryState = when {
    !state.free -> SosEntryState.ON
    setup.targets.isEmpty() -> SosEntryState.SET_UP
    else -> SosEntryState.READY
}

internal fun MeshNodeEntity.sosTarget() = SosTarget("dm:$num", longName ?: shortName ?: MeshNodeId.format(num))

internal fun MeshConfig.sosTarget(index: Int): SosTarget = channels[index].let { ch ->
    SosTarget("ch:$index", ch.displayName(index, preset), ch.tag(preset, index), isPublic = ch.isPublic)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class SosViewModel @Inject constructor(
    private val sos: SosHub,
    private val edge: EdgeRepository,
    private val location: PhoneLocation,
    mesh: MeshHub,
    dao: MeshDao,
    settings: SettingsRepository,
) : ViewModel() {
    private val message = MutableStateFlow<String?>(null)
    private val tick = flow { while (true) { emit(System.currentTimeMillis()); delay(TICK_MS) } }
    private val nodes = mesh.state.map { it.deviceId }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else dao.observeNodes(id).map { list -> list.filter { it.favorite && !it.ignored } }
    }

    private val place = sos.places().map { it to false }.onStart { emit(null to true) }

    val state: StateFlow<SosUi> = combine(
        combine(sos.state, sos.setup, sos.link, ::Triple), nodes, mesh.state.map { it.config }.distinctUntilChanged(),
        settings.settings.map { it.sensingSource == SensingSource.EDGE }.distinctUntilChanged(), combine(message, tick, place, ::Triple),
    ) { (s, setup, link), n, cfg, edgeSource, (msg, now, at) -> SosUi(s, setup, link, n, cfg, edgeSource, msg, at.first, at.second, location.hasPermission(), now) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SosUi(sos.state.value, sos.setup.value, sos.link.value, locating = true))

    fun hasLocationPermission(): Boolean = location.hasPermission()

    fun begin(test: Boolean = false) = sos.begin(test)
    fun cancel() = sos.cancel()
    fun switchAndSend() = sos.switchAndSend()
    fun safe() = sos.safe()
    fun stopRepeating() = sos.stopRepeating()
    fun sendAgain() = sos.sendAgain()
    fun close() = sos.close()

    fun save(setup: SosSetup, done: () -> Unit) = viewModelScope.launch { sos.saveSetup(setup); done() }

    /** The owner's explicit switch of the sensor to the Edge, which also connects to it. */
    fun useEdge() = viewModelScope.launch { edge.useEdge() }

    /** Back to Mesh mode while an SOS is on and the Edge was switched away from it. */
    fun switchToMesh() = viewModelScope.launch {
        message.value = null
        edge.setMode(EdgeMode.MESH).onFailure { message.value = it.message }
    }

    private companion object {
        const val TICK_MS = 5_000L
    }
}
