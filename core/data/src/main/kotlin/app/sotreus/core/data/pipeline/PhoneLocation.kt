package app.sotreus.core.data.pipeline

import app.sotreus.core.data.settings.SettingsRepository
import app.sotreus.core.database.dao.PlaceDao
import app.sotreus.intelligence.PlaceGeofence
import app.sotreus.sensing.LocationSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * The phone's location while Sotreus is visible, or a session uses movement or route location. It
 * picks the saved place the phone is in ([PlaceGeofence]) and supplies the optional plus-code tag.
 * A short fix buffer is held in memory to match radio measurements; the one coordinate written by this class is where a hand
 * pick was made, so that pick holds only near there.
 */
@Singleton
class PhoneLocation @Inject constructor(
    private val source: LocationSource,
    private val settings: SettingsRepository,
    private val places: PlaceDao,
    private val autoPlaces: AutoPlaceTracker,
) {
    private val mutex = Mutex()
    private val history = ArrayDeque<LocationSource.Fix>()

    private val _latest = MutableStateFlow<LocationSource.Fix?>(null)
    val latest: StateFlow<LocationSource.Fix?> = _latest.asStateFlow()

    private val _locating = MutableStateFlow(false)

    /** True while observation waits for a fix before the radios start. */
    val locating: StateFlow<Boolean> = _locating.asStateFlow()

    fun canLocate(): Boolean = source.hasPermission() && source.isEnabled()
    fun hasPermission(): Boolean = source.hasPermission()
    fun isEnabled(): Boolean = source.isEnabled()

    /** The latest fix if it was taken at most [maxAgeMs] before [now]. An older fix is never passed off as current. */
    fun fresh(now: Long, maxAgeMs: Long = FRESH_MS): LocationSource.Fix? = _latest.value?.takeIf { !it.mock && now - it.atMs in 0..maxAgeMs }

    /**
     * The best place there is for an SOS: this minute's fix, else a new one within [timeoutMs], else the
     * last one known, up to a day old. Its age is said in the message, so an old fix is never passed
     * off as current. Null without any.
     */
    suspend fun bestNow(timeoutMs: Long): LocationSource.Fix? {
        fresh(System.currentTimeMillis())?.let { return it }
        if (canLocate()) source.freshFix(timeoutMs)?.takeIf { !it.mock }?.let { fix -> accept(fix); return fix }
        val now = System.currentTimeMillis()
        return listOfNotNull(_latest.value, source.lastKnown()).filter { !it.mock && now - it.atMs in 0..LAST_KNOWN_MAX_AGE_MS }.maxByOrNull { it.atMs }
    }

    /** A short in-memory buffer matches a radio measurement to when it was actually taken. */
    fun at(observedAtMs: Long): LocationSource.Fix? = synchronized(history) {
        history.filter { it.atMs <= observedAtMs + 2_000 && abs(it.atMs - observedAtMs) <= 20_000 }
            .minByOrNull { abs(it.atMs - observedAtMs) }
    }

    /** Foreground fixes, frequent enough to follow the phone between places. */
    fun updates(fast: Boolean = false): Flow<LocationSource.Fix> = source.updates(if (fast) 1_000L else UPDATE_INTERVAL_MS, minDistanceM = 0f)

    /** Every fix comes through here: visible app, active session, or a one-off fix. */
    suspend fun offer(fix: LocationSource.Fix) {
        if (accept(fix)) resolve()
    }

    private fun accept(fix: LocationSource.Fix): Boolean {
        if (fix.mock) return false
        if (!PlaceGeofence.isBetter(fix.geo(), _latest.value?.geo())) return false
        _latest.value = fix
        synchronized(history) {
            history.addLast(fix)
            while (history.isNotEmpty() && (fix.atMs - history.first().atMs > 3 * 60_000 || history.size > 100)) history.removeFirst()
        }
        return true
    }

    /**
     * Location first (issue #1): before the radios start, make sure the selected place reflects where
     * the phone is now, so nothing is tagged to where the app was last used. Reuses this run's own fix
     * up to [REUSE_MS] old, else waits up to [timeoutMs] for a new one; the platform's cached fix from
     * before the app opened doesn't count. A place that location picked earlier and can't be confirmed
     * now is dropped to Unsaved place; a hand pick stays.
     */
    suspend fun settleBeforeScan(timeoutMs: Long = START_TIMEOUT_MS) {
        val s = settings.current()
        if (!s.placeByLocation) return
        if (s.currentPlaceId == null && places.located().isEmpty()) return
        if (fresh(System.currentTimeMillis(), REUSE_MS) == null) {
            if (!canLocate()) {
                dropUnconfirmed()
                return
            }
            _locating.value = true
            try {
                source.freshFix(timeoutMs)?.let(::accept)
            } finally {
                _locating.value = false
            }
        }
        if (fresh(System.currentTimeMillis(), RESOLVE_MAX_AGE_MS) != null) resolve() else dropUnconfirmed()
    }

    /** Re-checks the place with the latest fix, e.g. after a place's location or radius changed. */
    suspend fun recheck() = resolve()

    private suspend fun resolve() = mutex.withLock {
        val now = System.currentTimeMillis()
        val fix = fresh(now, RESOLVE_MAX_AGE_MS) ?: return@withLock
        // Automatic places pick (and make) places by their own rules: docs/plans/auto-places.md.
        if (autoPlaces.enabled()) {
            autoPlaces.onFix(fix, now)
            return@withLock
        }
        if (!settings.current().placeByLocation) return@withLock
        val selection = settings.placeSelection()
        val areas = places.located().mapNotNull { p ->
            val lat = p.lat ?: return@mapNotNull null
            val lon = p.lon ?: return@mapNotNull null
            PlaceGeofence.Area(p.id, lat, lon, p.radiusM ?: PlaceGeofence.DEFAULT_RADIUS_M)
        }
        when (val d = PlaceGeofence.decide(selection, areas, fix.geo(), now)) {
            PlaceGeofence.Decision.Keep -> Unit
            PlaceGeofence.Decision.Anchor -> settings.anchorPlaceSelection(fix.lat, fix.lon, selection)
            is PlaceGeofence.Decision.Select -> settings.selectPlaceByLocation(d.placeId, now, selection)
        }
    }

    private suspend fun dropUnconfirmed() = mutex.withLock {
        val selection = settings.placeSelection()
        if (selection.auto && selection.placeId != null) settings.selectPlaceByLocation(null, System.currentTimeMillis(), selection)
    }

    private fun LocationSource.Fix.geo() = PlaceGeofence.Fix(atMs, lat, lon, accuracyM)

    companion object {
        /** A fix this recent is "now": anchors a hand pick and tags observations with a plus code. */
        const val FRESH_MS = 60_000L
        private const val REUSE_MS = 15_000L
        private const val LAST_KNOWN_MAX_AGE_MS = 24 * 60 * 60_000L
        private const val RESOLVE_MAX_AGE_MS = 2 * 60_000L
        private const val START_TIMEOUT_MS = 10_000L
        private const val UPDATE_INTERVAL_MS = 10_000L
    }
}
