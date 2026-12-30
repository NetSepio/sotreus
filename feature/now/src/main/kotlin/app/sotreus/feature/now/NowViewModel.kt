package app.sotreus.feature.now

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sotreus.core.data.live.LiveRadio
import app.sotreus.core.data.live.LiveSnapshot
import app.sotreus.core.data.repository.AttentionListItem
import app.sotreus.core.data.repository.AttentionRepository
import app.sotreus.core.data.repository.PlaceRepository
import app.sotreus.core.data.repository.PlaceSummary
import app.sotreus.core.data.settings.SettingsRepository
import app.sotreus.core.data.pipeline.ObservationPipeline
import app.sotreus.core.model.NowView
import app.sotreus.core.model.PresenceState
import app.sotreus.core.model.SotreusSettings
import app.sotreus.core.model.UserEntityState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class NowFilter { ALL, NEW, TAGGED, FAMILIAR, BY_CLASS }

enum class NowSort { STRONGEST, NEWEST, NAME, SIGNATURES }

/** Now (screens 03/04): one route, Bands and List share this state. */
data class NowUiState(
    val snapshot: LiveSnapshot = LiveSnapshot(),
    val settings: SotreusSettings = SotreusSettings(),
    val view: NowView = NowView.BANDS,
    val filter: NowFilter = NowFilter.ALL,
    val sort: NowSort = NowSort.STRONGEST,
    val openAttention: List<AttentionListItem> = emptyList(),
    val places: List<PlaceSummary> = emptyList(),
    /** V2: the Edge's state while it is the sensor; null when this phone's radios sense. */
    val edge: app.sotreus.core.data.edge.EdgeLive? = null,
    /** V2: accuracy of the last phone fix that tagged an Edge sighting. */
    val edgeFixAccuracyM: Float? = null,
    /** Plus code of where the phone is, shown when no saved place matches. Null without a recent fix. */
    val hereCode: String? = null,
    /** Town, state and country for an unsaved place, looked up on the phone. Null without a fix or outside listed areas. */
    val hereArea: app.sotreus.context.environment.AreaName? = null,
) {
    val live: List<LiveRadio> get() = snapshot.radios.filterNot { it.stale }
    val families: Int get() = live.mapNotNull { it.family }.distinct().size
    val familiar: Int get() = live.count { it.presence == PresenceState.FAMILIAR }
    val changed: Int get() = live.count { it.presence == PresenceState.NEW || it.presence == PresenceState.SEEN_ELSEWHERE }
    val seenElsewhere: Int get() = live.count { it.presence == PresenceState.SEEN_ELSEWHERE }
    val tagged: Int get() = live.count { it.userState == UserEntityState.TAGGED || it.userState == UserEntityState.WATCH }

    /** No baseline yet for a saved place (first visit). Unsaved places compare with history. */
    val learning: Boolean get() = snapshot.placeId != null && snapshot.baselineVisits == 0

    val needsPermissions: Boolean get() = !settings.simulatedRadios && edge == null && snapshot.access?.canScan == false

    val wifiAgeMs: Long? get() = snapshot.status.wifiLastFreshMs.takeIf { it > 0 }?.let { snapshot.atMs - it }

    /** Wi-Fi data older than one scan interval, or Android refused the last scan. */
    val wifiThrottled: Boolean
        get() = snapshot.status.running && (snapshot.status.wifiLastRequestRejected || (wifiAgeMs ?: 0) > snapshot.status.wifiScanIntervalMs)

    fun rows(): List<LiveRadio> {
        val base = when (filter) {
            NowFilter.ALL, NowFilter.BY_CLASS -> snapshot.radios
            NowFilter.NEW -> snapshot.radios.filter { it.presence == PresenceState.NEW || it.presence == PresenceState.SEEN_ELSEWHERE }
            NowFilter.TAGGED -> snapshot.radios.filter { it.userState == UserEntityState.TAGGED || it.userState == UserEntityState.WATCH }
            NowFilter.FAMILIAR -> snapshot.radios.filter { it.presence == PresenceState.FAMILIAR }
        }
        val sorted = when (sort) {
            // 3 dB buckets with a stable tie-break, so rows don't jump under a finger as RSSI jitters.
            NowSort.STRONGEST -> base.sortedWith(compareByDescending<LiveRadio> { Math.floorDiv(it.avgRssi30.toInt(), 3) }.thenBy { it.entityId })
            NowSort.NEWEST -> base.sortedWith(compareByDescending<LiveRadio> { it.lastHeardMs / 10_000 }.thenBy { it.entityId })
            NowSort.NAME -> base.sortedBy { (it.userName ?: it.advertisedName ?: "￿").lowercase() }
            NowSort.SIGNATURES -> base.sortedWith(compareByDescending<LiveRadio> { it.family != null }.thenBy { it.family?.ordinal ?: 99 }.thenBy { it.entityId })
        }
        // Stale rows sink to the bottom but stay visible.
        return sorted.sortedBy { it.stale }
    }
}

/** How Now leads to Mesh while Mesh does not hold the first tab. */
enum class MeshOpen {
    NONE,
    /** This phone senses and the Edge is connected in Mesh mode. */
    LIVE,
    /** The Edge is out of reach and was last in Mesh mode: its stored messages and nodes. */
    AWAY;

    companion object {
        fun of(m: app.sotreus.core.data.mesh.MeshLive, edgeSource: Boolean): MeshOpen = when {
            !m.meshMode || (edgeSource && m.active) -> NONE
            m.connected -> LIVE
            else -> AWAY
        }
    }
}

@HiltViewModel
class NowViewModel @Inject constructor(
    pipeline: ObservationPipeline,
    private val insights: app.sotreus.core.data.field.FieldInsights,
    private val settings: SettingsRepository,
    private val placeRepository: PlaceRepository,
    attention: AttentionRepository,
    private val location: app.sotreus.sensing.LocationSource,
    phone: app.sotreus.core.data.pipeline.PhoneLocation,
    areas: app.sotreus.context.environment.AreaNameRepository,
    private val edgeRepo: app.sotreus.core.data.edge.EdgeRepository,
    mesh: app.sotreus.core.data.mesh.MeshHub,
    sosHub: app.sotreus.core.data.mesh.sos.SosHub,
) : ViewModel() {
    /**
     * V3: an SOS is on. It is started on Mesh only (HANDOFF_V3_MESH.md §6); when the Edge leaves Mesh
     * mode or drops out of reach meanwhile, Now leads back to it, so it can always be ended.
     */
    val sosOn: StateFlow<Boolean> = sosHub.state.map { !it.free }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** V3: Now shows while the paired Edge is, or was last, in Mesh mode: it offers Open Mesh (HANDOFF_V3_MESH.md §2.1). */
    val meshOpen: kotlinx.coroutines.flow.StateFlow<MeshOpen> = combine(settings.settings, mesh.state) { s, m ->
        MeshOpen.of(m, edgeSource = s.sensingSource == app.sotreus.core.model.SensingSource.EDGE)
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), MeshOpen.NONE)

    /** Why the Edge did not take the mode switch, in its own words. */
    val modeError = MutableStateFlow<String?>(null)

    /** Awareness | Mesh, confirmed by the owner. The Edge restarts into it. */
    fun setMeshMode(mesh: Boolean) = viewModelScope.launch {
        modeError.value = null
        edgeRepo.setMode(if (mesh) app.sotreus.edge.protocol.EdgeMode.MESH else app.sotreus.edge.protocol.EdgeMode.AWARENESS)
            .onFailure { modeError.value = it.message }
    }

    /** The area for the latest fix, looked up again only when the phone has moved about a kilometre. */
    private val hereArea = phone.latest
        .map { fix -> fix?.takeIf { !it.mock }?.let { Math.round(it.lat * 100) / 100.0 to Math.round(it.lon * 100) / 100.0 } }
        .distinctUntilChanged()
        .map { cell -> cell?.let { (lat, lon) -> areas.areaAt(lat, lon) } }

    /** Set when a place was created but no location fix was available. */
    val locationFailed = MutableStateFlow(false)

    private val filter = MutableStateFlow(NowFilter.ALL)
    private val sort = MutableStateFlow(NowSort.STRONGEST)

    val state: StateFlow<NowUiState> = combine(
        pipeline.snapshot,
        combine(settings.settings, edgeRepo.live, edgeRepo.lastFix) { s, e, fix -> Triple(s, e, fix) },
        combine(filter, sort) { f, s -> f to s },
        attention.observeOpen(),
        combine(placeRepository.observePlaces(), phone.latest, hereArea) { p, fix, area -> Triple(p, fix, area) },
    ) { snap, (s, edgeLive, edgeFix), (f, so), att, (places, fix, area) ->
        // Only a recent, real fix labels the unsaved place; an old one would name somewhere the phone has left.
        val here = fix?.takeIf { !it.mock && snap.atMs - it.atMs in 0..HERE_MAX_AGE_MS }
            ?.let { app.sotreus.intelligence.PlusCode.areaLabel(it.lat, it.lon, s.maskCoordinates) }
        NowUiState(
            snapshot = snap, settings = s, view = s.nowView, filter = f, sort = so, openAttention = att, places = places,
            hereCode = here, hereArea = area.takeIf { here != null },
            edge = edgeLive.takeIf { s.sensingSource == app.sotreus.core.model.SensingSource.EDGE && !s.simulatedRadios },
            edgeFixAccuracyM = edgeFix?.accuracyM,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NowUiState())

    fun hideBurst() { insights.hideBurst() }

    /** The owner's explicit switch back to this phone's radios. */
    fun usePhoneRadios() = viewModelScope.launch { edgeRepo.usePhoneRadios() }

    /** The Edge's live table is polled only while Now is on screen. */
    fun edgeLiveVisible(visible: Boolean) = edgeRepo.liveVisible(visible)

    fun setView(v: NowView) = viewModelScope.launch { settings.setNowView(v) }
    fun setShowAddresses(on: Boolean) = viewModelScope.launch { settings.setShowAddresses(on) }
    fun setAutoPlaces(on: Boolean) = viewModelScope.launch { settings.setAutoPlaces(on) }
    fun dismissNotifyAsk() = viewModelScope.launch { settings.dismissEdgeNotifyAsk() }
    fun setFilter(f: NowFilter) { filter.value = f }
    fun setSort(s: NowSort) { sort.value = s }
    fun selectPlace(id: Long?) = viewModelScope.launch { placeRepository.select(id) }
    fun createPlace(name: String, withLocation: Boolean, radiusM: Int) = viewModelScope.launch {
        val fix = if (withLocation) location.currentFix() else null
        placeRepository.createWithLocation(name, fix?.lat, fix?.lon, select = true, radiusM = radiusM)
        locationFailed.value = withLocation && fix == null
    }

    private companion object {
        const val HERE_MAX_AGE_MS = 2 * 60_000L
    }
}
