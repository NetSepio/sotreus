package app.sotreus.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.sotreus.core.model.AircraftMode
import app.sotreus.core.model.AirQualityMode
import app.sotreus.core.model.FinderSensitivity
import app.sotreus.core.model.GeotagMode
import app.sotreus.core.model.MapBackground
import app.sotreus.core.model.SatelliteGroup
import app.sotreus.core.model.NowView
import app.sotreus.core.model.RetentionPolicy
import app.sotreus.core.model.ScanIntensity
import app.sotreus.core.model.SotreusSettings
import app.sotreus.core.model.StampingMode
import app.sotreus.intelligence.PlaceGeofence
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("sotreus_settings")

/** On-device preferences. Never synced. */
@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object Keys {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val trackerStopHistory = booleanPreferencesKey("tracker_stop_history")
        val finderSensitivity = stringPreferencesKey("finder_sensitivity")
        val separatedTags = booleanPreferencesKey("separated_tags")
        val remoteIdGroups = booleanPreferencesKey("remote_id_groups")
        val lowBatteryPct = intPreferencesKey("low_battery_pct")
        val gnssSpoofChecks = booleanPreferencesKey("gnss_spoof_checks")
        val gnssSensitivity = stringPreferencesKey("gnss_sensitivity")
        val gnssMonitoring = booleanPreferencesKey("gnss_monitoring")
        val livePath = booleanPreferencesKey("live_path")
        /** Read only, so a phone that had Online street maps on keeps them after the choice became three-way. */
        val onlineRouteMaps = booleanPreferencesKey("online_route_maps")
        val mapBackground = stringPreferencesKey("map_background")
        val languageTag = stringPreferencesKey("language_tag")
        val currentPlace = longPreferencesKey("current_place_id")
        val currentPlaceAuto = booleanPreferencesKey("current_place_auto")
        val placeSelectedAt = longPreferencesKey("current_place_selected_at_ms")
        val placeAnchorLat = doublePreferencesKey("current_place_anchor_lat")
        val placeAnchorLon = doublePreferencesKey("current_place_anchor_lon")
        val placeByLocation = booleanPreferencesKey("place_by_location")
        val plusCodeTags = booleanPreferencesKey("plus_code_tags")
        val autoPlaces = booleanPreferencesKey("auto_places")
        val edgeNotifyAskDismissed = booleanPreferencesKey("edge_notify_ask_dismissed")
        val autoPlacesSortedObs = androidx.datastore.preferences.core.longPreferencesKey("auto_places_sorted_obs_id")
        val autoPlacesSortedEnc = androidx.datastore.preferences.core.longPreferencesKey("auto_places_sorted_enc_id")
        val autoPlacesSortVersion = intPreferencesKey("auto_places_sort_version")
        val autoPlacesVisitsObs = longPreferencesKey("auto_places_visits_obs_id")
        val autoPlaceRadius = intPreferencesKey("auto_place_radius_m")
        val nowView = stringPreferencesKey("now_view")
        val retention = stringPreferencesKey("retention")
        val mask = booleanPreferencesKey("mask_coordinates")
        val geotagMode = stringPreferencesKey("geotag_mode")
        val geotagNext = booleanPreferencesKey("geotag_next")
        val journeyMovement = booleanPreferencesKey("journey_movement")
        val onlineVendorLookup = booleanPreferencesKey("online_vendor_lookup")
        val intensity = stringPreferencesKey("scan_intensity")
        val staleHold = intPreferencesKey("stale_hold_s")
        val stamping = stringPreferencesKey("stamping_mode")
        val presence = booleanPreferencesKey("nearby_presence")
        val tick = booleanPreferencesKey("tick_sound")
        val simulated = booleanPreferencesKey("simulated_radios")
        val sensingSource = stringPreferencesKey("sensing_source")
        val edgeMaxAccuracy = intPreferencesKey("edge_max_accuracy_m")
        val edgeTogetherDbm = intPreferencesKey("edge_together_min_dbm")
        val edgeStationaryLimit = intPreferencesKey("edge_stationary_limit_m")
        val forceSolana = booleanPreferencesKey("force_solana_ui")
        val showAddresses = booleanPreferencesKey("show_addresses")
        val contextEnabled = booleanPreferencesKey("context_enabled")
        val aircraftMode = stringPreferencesKey("aircraft_mode")
        val aircraftRadius = intPreferencesKey("aircraft_radius_km")
        val satellitesEnabled = booleanPreferencesKey("satellites_enabled")
        val satelliteGroups = stringPreferencesKey("satellite_groups")
        val remoteIdEnabled = booleanPreferencesKey("remote_id_enabled")
        val earthquakesEnabled = booleanPreferencesKey("earthquakes_enabled")
        val earthquakeRadius = intPreferencesKey("earthquake_radius_km")
        val hazardsEnabled = booleanPreferencesKey("hazards_enabled")
        val airQualityMode = stringPreferencesKey("air_quality_mode")
        val officialWarnings = booleanPreferencesKey("official_warnings")
        // Before warnings followed the phone's location, a region was picked by hand.
        val legacyNwsArea = stringPreferencesKey("nws_area")
        val legacyMeteoAlarmCountry = stringPreferencesKey("meteoalarm_country")
        val openAqEnabled = booleanPreferencesKey("openaq_enabled")
        val openAqKey = stringPreferencesKey("openaq_key_wrapped")
        val cameraPlates = booleanPreferencesKey("camera_plates")
        val cameraOthers = booleanPreferencesKey("camera_others")
        val presenceKey = stringPreferencesKey("presence_key_wrapped")
        val walletAuthToken = stringPreferencesKey("wallet_auth_token_mainnet_wrapped")
        val walletPackage = stringPreferencesKey("wallet_package")
        val legacyWalletAuthToken = stringPreferencesKey("wallet_auth_token_wrapped")
        val notificationsAsked = booleanPreferencesKey("notifications_asked")
        val sosSetup = stringPreferencesKey("sos_setup")
        val sosRun = stringPreferencesKey("sos_run")
    }

    private val store get() = context.settingsStore

    val settings: Flow<SotreusSettings> = store.data.map { p ->
        val d = SotreusSettings()
        SotreusSettings(
            onboardingDone = p[Keys.onboardingDone] ?: d.onboardingDone,
            trackerStopHistory = p[Keys.trackerStopHistory] ?: d.trackerStopHistory,
            finderSensitivity = p[Keys.finderSensitivity].enumOr(d.finderSensitivity),
            separatedTags = p[Keys.separatedTags] ?: d.separatedTags,
            remoteIdGroups = p[Keys.remoteIdGroups] ?: d.remoteIdGroups,
            lowBatteryPct = p[Keys.lowBatteryPct]?.takeIf { it in app.sotreus.intelligence.LowBattery.CHOICES } ?: d.lowBatteryPct,
            gnssMonitoring = p[Keys.gnssMonitoring] ?: d.gnssMonitoring,
            gnssSpoofChecks = p[Keys.gnssSpoofChecks] ?: d.gnssSpoofChecks,
            gnssSensitivity = p[Keys.gnssSensitivity] ?: d.gnssSensitivity,
            livePath = p[Keys.livePath] ?: d.livePath,
            mapBackground = p[Keys.mapBackground].enumOr(if (p[Keys.onlineRouteMaps] == true) MapBackground.ONLINE else d.mapBackground),
            cameraPlates = p[Keys.cameraPlates] ?: d.cameraPlates,
            cameraOthers = p[Keys.cameraOthers] ?: d.cameraOthers,
            languageTag = p[Keys.languageTag] ?: d.languageTag,
            currentPlaceId = p[Keys.currentPlace]?.takeIf { it > 0 },
            currentPlaceByLocation = p[Keys.currentPlaceAuto] ?: d.currentPlaceByLocation,
            placeByLocation = p[Keys.placeByLocation] ?: d.placeByLocation,
            plusCodeTags = p[Keys.plusCodeTags] ?: d.plusCodeTags,
            autoPlaces = p[Keys.autoPlaces] ?: d.autoPlaces,
            edgeNotifyAskDismissed = p[Keys.edgeNotifyAskDismissed] ?: d.edgeNotifyAskDismissed,
            autoPlaceRadiusM = p[Keys.autoPlaceRadius]?.takeIf { it in app.sotreus.core.model.SotreusDefaults.AUTO_PLACE_RADII_M } ?: d.autoPlaceRadiusM,
            nowView = p[Keys.nowView].enumOr(d.nowView),
            retention = p[Keys.retention].enumOr(d.retention),
            maskCoordinates = p[Keys.mask] ?: d.maskCoordinates,
            geotagMode = p[Keys.geotagMode].enumOr(d.geotagMode),
            geotagNextSession = p[Keys.geotagNext] ?: d.geotagNextSession,
            journeyMovement = p[Keys.journeyMovement] ?: d.journeyMovement,
            onlineVendorLookup = p[Keys.onlineVendorLookup] ?: d.onlineVendorLookup,
            scanIntensity = p[Keys.intensity].enumOr(d.scanIntensity),
            staleHoldSeconds = p[Keys.staleHold] ?: d.staleHoldSeconds,
            stampingMode = p[Keys.stamping].enumOr(d.stampingMode),
            nearbyPresence = p[Keys.presence] ?: d.nearbyPresence,
            tickSound = p[Keys.tick] ?: d.tickSound,
            simulatedRadios = p[Keys.simulated] ?: d.simulatedRadios,
            sensingSource = p[Keys.sensingSource].enumOr(d.sensingSource),
            edgeMaxAccuracyM = (p[Keys.edgeMaxAccuracy] ?: d.edgeMaxAccuracyM).coerceIn(5, 100),
            edgeTogetherMinDbm = (p[Keys.edgeTogetherDbm] ?: d.edgeTogetherMinDbm).coerceIn(-90, -40),
            edgeStationaryLimitM = (p[Keys.edgeStationaryLimit] ?: d.edgeStationaryLimitM).coerceIn(5, 100),
            forceSolanaUi = p[Keys.forceSolana] ?: d.forceSolanaUi,
            showAddresses = p[Keys.showAddresses] ?: d.showAddresses,
            contextEnabled = p[Keys.contextEnabled] ?: d.contextEnabled,
            aircraftMode = p[Keys.aircraftMode].enumOr(d.aircraftMode),
            aircraftRadiusKm = p[Keys.aircraftRadius] ?: d.aircraftRadiusKm,
            satellitesEnabled = p[Keys.satellitesEnabled] ?: d.satellitesEnabled,
            satelliteGroups = p[Keys.satelliteGroups]?.split(",")?.mapNotNull { n -> SatelliteGroup.entries.firstOrNull { it.name == n } }?.toSet()
                ?: d.satelliteGroups,
            remoteIdEnabled = p[Keys.remoteIdEnabled] ?: d.remoteIdEnabled,
            earthquakesEnabled = p[Keys.earthquakesEnabled] ?: d.earthquakesEnabled,
            earthquakeRadiusKm = p[Keys.earthquakeRadius] ?: d.earthquakeRadiusKm,
            hazardsEnabled = p[Keys.hazardsEnabled] ?: d.hazardsEnabled,
            airQualityMode = p[Keys.airQualityMode].enumOr(d.airQualityMode),
            officialWarnings = p[Keys.officialWarnings]
                ?: (!p[Keys.legacyNwsArea].isNullOrEmpty() || !p[Keys.legacyMeteoAlarmCountry].isNullOrEmpty()),
            openAqEnabled = p[Keys.openAqEnabled] ?: d.openAqEnabled,
        )
    }

    suspend fun current(): SotreusSettings = settings.first()
    suspend fun setTrackerStopHistory(on: Boolean) { store.edit { it[Keys.trackerStopHistory] = on } }
    suspend fun setFinderSensitivity(level: FinderSensitivity) { store.edit { it[Keys.finderSensitivity] = level.name } }
    suspend fun setSeparatedTags(on: Boolean) { store.edit { it[Keys.separatedTags] = on } }
    suspend fun setRemoteIdGroups(on: Boolean) { store.edit { it[Keys.remoteIdGroups] = on } }
    suspend fun setLowBatteryPct(pct: Int) { if (pct in app.sotreus.intelligence.LowBattery.CHOICES) store.edit { it[Keys.lowBatteryPct] = pct } }
    suspend fun setGnssSpoofChecks(on: Boolean) { store.edit { it[Keys.gnssSpoofChecks] = on } }
    suspend fun setGnssSensitivity(level: String) { require(level in setOf("LOW", "MEDIUM", "HIGH")); store.edit { it[Keys.gnssSensitivity] = level } }
    suspend fun setGnssMonitoring(on: Boolean) { store.edit { it[Keys.gnssMonitoring] = on } }
    suspend fun setLivePath(on: Boolean) { store.edit { it[Keys.livePath] = on } }
    suspend fun setSensingSource(v: app.sotreus.core.model.SensingSource) { store.edit { it[Keys.sensingSource] = v.name } }
    suspend fun setEdgeQuality(maxAccuracyM: Int, togetherMinDbm: Int) {
        store.edit { it[Keys.edgeMaxAccuracy] = maxAccuracyM.coerceIn(5, 100); it[Keys.edgeTogetherDbm] = togetherMinDbm.coerceIn(-90, -40) }
    }
    suspend fun setEdgeStationaryLimit(meters: Int) { store.edit { it[Keys.edgeStationaryLimit] = meters.coerceIn(5, 100) } }
    suspend fun setMapBackground(v: MapBackground) { store.edit { it[Keys.mapBackground] = v.name; it.remove(Keys.onlineRouteMaps) } }
    suspend fun setCameraPlates(on: Boolean) { store.edit { it[Keys.cameraPlates] = on } }
    suspend fun setCameraOthers(on: Boolean) { store.edit { it[Keys.cameraOthers] = on } }
    suspend fun setLanguageTag(tag: String) { store.edit { it[Keys.languageTag] = tag } }


    suspend fun setOnboardingDone() { store.edit { it[Keys.onboardingDone] = true } }
    // --- Current place -------------------------------------------------------------------------
    // A place is picked by hand (remembering where the phone was, so the pick holds only nearby) or by
    // phone location. Location writes are conditional on the selection they decided from, so they never
    // overwrite a hand pick made meanwhile. The anchor is one point on this phone, never a history.

    suspend fun placeSelection(): PlaceGeofence.Selection {
        val p = store.data.first()
        return PlaceGeofence.Selection(
            placeId = p[Keys.currentPlace]?.takeIf { it > 0 },
            auto = p[Keys.currentPlaceAuto] ?: false,
            anchorLat = p[Keys.placeAnchorLat],
            anchorLon = p[Keys.placeAnchorLon],
            selectedAtMs = p[Keys.placeSelectedAt] ?: 0L,
        )
    }

    /** The user picked [id] (null = Unsaved place) by hand, standing at [anchorLat]/[anchorLon] if known. */
    suspend fun selectPlaceByHand(id: Long?, anchorLat: Double?, anchorLon: Double?, now: Long) {
        store.edit {
            it[Keys.currentPlace] = id ?: 0L
            it[Keys.currentPlaceAuto] = false
            it[Keys.placeSelectedAt] = now
            if (anchorLat != null && anchorLon != null) {
                it[Keys.placeAnchorLat] = anchorLat
                it[Keys.placeAnchorLon] = anchorLon
            } else {
                it.remove(Keys.placeAnchorLat)
                it.remove(Keys.placeAnchorLon)
            }
        }
    }

    /** Phone location picked [id] (null = no saved place). Skipped if the selection changed since [decidedFrom]. */
    suspend fun selectPlaceByLocation(id: Long?, now: Long, decidedFrom: PlaceGeofence.Selection) {
        store.edit {
            if ((it[Keys.placeSelectedAt] ?: 0L) != decidedFrom.selectedAtMs) return@edit
            it[Keys.currentPlace] = id ?: 0L
            it[Keys.currentPlaceAuto] = true
            it[Keys.placeSelectedAt] = now
            it.remove(Keys.placeAnchorLat)
            it.remove(Keys.placeAnchorLon)
        }
    }

    /** Records where a hand pick made without a fix was made. Skipped if the selection changed since [decidedFrom]. */
    suspend fun anchorPlaceSelection(lat: Double, lon: Double, decidedFrom: PlaceGeofence.Selection) {
        store.edit {
            if ((it[Keys.placeSelectedAt] ?: 0L) != decidedFrom.selectedAtMs || it[Keys.currentPlaceAuto] == true) return@edit
            it[Keys.placeAnchorLat] = lat
            it[Keys.placeAnchorLon] = lon
        }
    }

    /** Forgets where a hand pick was made (with the rest of the phone's location data). */
    suspend fun clearPlaceAnchor() {
        store.edit {
            it.remove(Keys.placeAnchorLat)
            it.remove(Keys.placeAnchorLon)
        }
    }

    suspend fun setPlaceByLocation(v: Boolean) { store.edit { it[Keys.placeByLocation] = v } }
    suspend fun setPlusCodeTags(v: Boolean) { store.edit { it[Keys.plusCodeTags] = v } }
    suspend fun setAutoPlaces(on: Boolean) { store.edit { it[Keys.autoPlaces] = on } }
    suspend fun dismissEdgeNotifyAsk() { store.edit { it[Keys.edgeNotifyAskDismissed] = true } }

    /** How far automatic places has sorted stored rows: the last observation and encounter ids. */
    suspend fun autoPlacesSortedThrough(): Pair<Long, Long> = store.data.first().let { (it[Keys.autoPlacesSortedObs] ?: 0L) to (it[Keys.autoPlacesSortedEnc] ?: 0L) }

    suspend fun setAutoPlacesSortedThrough(observationId: Long, encounterId: Long) {
        store.edit { it[Keys.autoPlacesSortedObs] = observationId; it[Keys.autoPlacesSortedEnc] = encounterId }
    }

    /** The sorting rules the stored watermark was made with; 0 when never sorted. */
    suspend fun autoPlacesSortVersion(): Int = store.data.first()[Keys.autoPlacesSortVersion] ?: 0

    /** New sorting rules: sort every unplaced row again, and record visits again, from the start. */
    suspend fun restartAutoPlacesSort(version: Int) {
        store.edit {
            it[Keys.autoPlacesSortedObs] = 0L
            it[Keys.autoPlacesSortedEnc] = 0L
            it[Keys.autoPlacesVisitsObs] = 0L
            it[Keys.autoPlacesSortVersion] = version
        }
    }

    /** The last observation id whose filed sightings have their visits recorded. */
    suspend fun autoPlacesVisitsThrough(): Long = store.data.first()[Keys.autoPlacesVisitsObs] ?: 0L

    suspend fun setAutoPlacesVisitsThrough(observationId: Long) { store.edit { it[Keys.autoPlacesVisitsObs] = observationId } }
    suspend fun setAutoPlaceRadius(meters: Int) { if (meters in app.sotreus.core.model.SotreusDefaults.AUTO_PLACE_RADII_M) store.edit { it[Keys.autoPlaceRadius] = meters } }
    suspend fun setNowView(v: NowView) { store.edit { it[Keys.nowView] = v.name } }
    suspend fun setRetention(v: RetentionPolicy) { store.edit { it[Keys.retention] = v.name } }
    suspend fun setMaskCoordinates(v: Boolean) { store.edit { it[Keys.mask] = v } }
    suspend fun setGeotagMode(v: GeotagMode) { store.edit { it[Keys.geotagMode] = v.name } }
    suspend fun setGeotagNextSession(v: Boolean) { store.edit { it[Keys.geotagNext] = v } }
    suspend fun setJourneyMovement(v: Boolean) { store.edit { it[Keys.journeyMovement] = v } }
    suspend fun setOnlineVendorLookup(v: Boolean) { store.edit { it[Keys.onlineVendorLookup] = v } }
    suspend fun setScanIntensity(v: ScanIntensity) { store.edit { it[Keys.intensity] = v.name } }
    suspend fun setStampingMode(v: StampingMode) { store.edit { it[Keys.stamping] = v.name } }
    suspend fun setNearbyPresence(v: Boolean) { store.edit { it[Keys.presence] = v } }
    suspend fun setTickSound(v: Boolean) { store.edit { it[Keys.tick] = v } }
    suspend fun setSimulatedRadios(v: Boolean) { store.edit { it[Keys.simulated] = v } }
    suspend fun setContextEnabled(v: Boolean) { store.edit { it[Keys.contextEnabled] = v } }
    suspend fun setAircraftMode(v: AircraftMode) { store.edit { it[Keys.aircraftMode] = v.name } }
    suspend fun setAircraftRadiusKm(v: Int) { store.edit { it[Keys.aircraftRadius] = v } }
    suspend fun setSatellitesEnabled(v: Boolean) { store.edit { it[Keys.satellitesEnabled] = v } }
    suspend fun setSatelliteGroups(v: Set<SatelliteGroup>) { store.edit { it[Keys.satelliteGroups] = v.joinToString(",") { g -> g.name } } }
    suspend fun setRemoteIdEnabled(v: Boolean) { store.edit { it[Keys.remoteIdEnabled] = v } }
    suspend fun setEarthquakesEnabled(v: Boolean) { store.edit { it[Keys.earthquakesEnabled] = v } }
    suspend fun setEarthquakeRadiusKm(v: Int) { store.edit { it[Keys.earthquakeRadius] = v } }
    suspend fun setHazardsEnabled(v: Boolean) { store.edit { it[Keys.hazardsEnabled] = v } }
    suspend fun setAirQualityMode(v: AirQualityMode) { store.edit { it[Keys.airQualityMode] = v.name } }
    suspend fun setOfficialWarnings(v: Boolean) {
        store.edit {
            it[Keys.officialWarnings] = v
            it.remove(Keys.legacyNwsArea)
            it.remove(Keys.legacyMeteoAlarmCountry)
        }
    }
    suspend fun setOpenAqEnabled(v: Boolean) { store.edit { it[Keys.openAqEnabled] = v } }
    suspend fun setShowAddresses(v: Boolean) { store.edit { it[Keys.showAddresses] = v } }
    suspend fun setForceSolanaUi(v: Boolean) { store.edit { it[Keys.forceSolana] = v } }

    // Wrapped (Keystore-encrypted) secrets. Callers wrap/unwrap with SecretBox.
    /** The user's own OpenAQ API key. Never exported, never logged. */
    val openAqKeyWrapped: Flow<String?> = store.data.map { it[Keys.openAqKey] }
    suspend fun setOpenAqKeyWrapped(v: String?) { store.edit { if (v == null) it.remove(Keys.openAqKey) else it[Keys.openAqKey] = v } }
    suspend fun presenceKeyWrapped(): String? = store.data.first()[Keys.presenceKey]
    suspend fun setPresenceKeyWrapped(v: String?) { store.edit { if (v == null) it.remove(Keys.presenceKey) else it[Keys.presenceKey] = v } }
    suspend fun walletAuthTokenWrapped(): String? = store.data.first()[Keys.walletAuthToken]
    suspend fun setWalletAuthTokenWrapped(v: String?) {
        store.edit {
            it.remove(Keys.legacyWalletAuthToken)
            if (v == null) it.remove(Keys.walletAuthToken) else it[Keys.walletAuthToken] = v
        }
    }

    /** The wallet app chosen at sign-in; later wallet requests go only to it. */
    suspend fun walletPackage(): String? = store.data.first()[Keys.walletPackage]
    suspend fun setWalletPackage(v: String?) { store.edit { if (v == null) it.remove(Keys.walletPackage) else it[Keys.walletPackage] = v } }

    /** The optional session-notice permission is asked for once, in context, never again. */
    suspend fun notificationsAsked(): Boolean = store.data.first()[Keys.notificationsAsked] ?: false
    suspend fun setNotificationsAsked() { store.edit { it[Keys.notificationsAsked] = true } }

    // The SOS (HANDOFF_V3_MESH.md §6): who receives it and the note, and the one that is on. Erase clears both.
    val sosSetupJson: Flow<String?> = store.data.map { it[Keys.sosSetup] }
    suspend fun setSosSetupJson(v: String?) { store.edit { if (v == null) it.remove(Keys.sosSetup) else it[Keys.sosSetup] = v } }
    suspend fun sosRunJson(): String? = store.data.first()[Keys.sosRun]
    suspend fun setSosRunJson(v: String?) { store.edit { if (v == null) it.remove(Keys.sosRun) else it[Keys.sosRun] = v } }

    private inline fun <reified E : Enum<E>> String?.enumOr(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
}
