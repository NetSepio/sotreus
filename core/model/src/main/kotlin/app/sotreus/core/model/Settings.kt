package app.sotreus.core.model

enum class RetentionPolicy { KEEP_ALL, KEEP_30_DAYS, KEEP_TAGGED_EXPIRE_REST }

enum class GeotagMode { ASK_EACH_TIME, ALWAYS, NEVER }

enum class StampingMode { OFF, MANUAL_ONLY, ASK_END_JOURNEY, ASK_END_SIT }

enum class FinderSensitivity { LOW, STANDARD, HIGH }

enum class NowView { BANDS, LIST }

/** How much of the phone's location an aircraft query reveals (architecture handoff §14.1). */
enum class AircraftMode { OFF, COARSE_AREA, EXACT_AREA }

/** How precisely the phone's location is rounded before an air-quality request (architecture handoff §14.5). */
enum class AirQualityMode { OFF, COARSE, FINE }

/**
 * What path and signal maps draw under the path. [NONE] and [OFFLINE] make no network requests while a map is
 * open; [OFFLINE] draws only a street area the user downloaded. [ONLINE] loads street tiles as the map moves.
 */
enum class MapBackground { NONE, OFFLINE, ONLINE }

/** The street style. Downloads and maps must use the same address, or a downloaded area is never found. */
object MapStyles {
    const val STREETS = "https://tiles.openfreemap.org/styles/dark"
}

/** CelesTrak groups Sotreus can predict. [celestrakGroup] is the CelesTrak GROUP name. */
enum class SatelliteGroup(val celestrakGroup: String) {
    EARTH_OBSERVATION("resource"),
    WEATHER("weather"),
    SPACE_STATIONS("stations"),
}

/** User preferences. Stored on the device only. */
data class SotreusSettings(
    val onboardingDone: Boolean = false,
    val currentPlaceId: Long? = null,
    /** The current place was picked by phone location (inside its radius), not by hand. */
    val currentPlaceByLocation: Boolean = false,
    /** Pick saved places by phone location while Sotreus is open. Uses location; stores no coordinates. */
    val placeByLocation: Boolean = true,
    /** Tag each observation with a ~14 m plus code of the phone's location while Sotreus is open. */
    val plusCodeTags: Boolean = false,
    /**
     * Automatic places (docs/plans/auto-places.md): file located sightings under places made where
     * the listener settles. Null until the owner has been asked once; then their choice.
     */
    val autoPlaces: Boolean? = null,
    /** Radius of a new automatic place, in metres. */
    val autoPlaceRadiusM: Int = 50,
    /** "Not now" on Now's ask to allow notifications for the Edge running in the background. */
    val edgeNotifyAskDismissed: Boolean = false,
    val nowView: NowView = NowView.BANDS,
    val retention: RetentionPolicy = RetentionPolicy.KEEP_30_DAYS,
    val maskCoordinates: Boolean = true,
    val geotagMode: GeotagMode = GeotagMode.ASK_EACH_TIME,
    val geotagNextSession: Boolean = false,
    /** Use location during an active Journey; retain movement summaries even without saving a route. */
    val journeyMovement: Boolean = true,
    /** Manual vendor-prefix requests only. No radio addresses or location are uploaded. */
    val onlineVendorLookup: Boolean = false,
    val scanIntensity: ScanIntensity = ScanIntensity.BALANCED,
    /** At or below this battery percentage, and not charging, this phone scans in Battery saver. 0 is off. */
    val lowBatteryPct: Int = 0,
    val staleHoldSeconds: Int = SotreusDefaults.BLE_STALE_HOLD_SECONDS_DEFAULT,
    val stampingMode: StampingMode = StampingMode.ASK_END_JOURNEY,
    val nearbyPresence: Boolean = false,
    val tickSound: Boolean = true,
    val simulatedRadios: Boolean = false,
    /** V2: which radios sense. Pairing an Edge sets EDGE; the owner can switch back (Settings › Sensors). */
    val sensingSource: SensingSource = SensingSource.PHONE,
    /** V2 quality limits for tagging Edge sightings with this phone's location (HANDOFF_V2_EDGE.md §4.4). */
    val edgeMaxAccuracyM: Int = SotreusDefaults.EDGE_MAX_ACCURACY_M,
    val edgeTogetherMinDbm: Int = SotreusDefaults.EDGE_TOGETHER_MIN_DBM,
    /** V2: a stationary Edge's averaged position is accepted at or below this (Field tools). */
    val edgeStationaryLimitM: Int = SotreusDefaults.EDGE_STATIONARY_LIMIT_M,
    val forceSolanaUi: Boolean = false,
    /** Now › List shows each radio's address, to spot your own devices. */
    val showAddresses: Boolean = false,
    /** Master switch for every context source. Off means no context network requests at all. */
    val contextEnabled: Boolean = true,
    val aircraftMode: AircraftMode = AircraftMode.OFF,
    val aircraftRadiusKm: Int = 25,
    val satellitesEnabled: Boolean = true,
    val satelliteGroups: Set<SatelliteGroup> = SatelliteGroup.entries.toSet(),
    /** Local Remote ID decoding (beta until validated across devices and regions). */
    val remoteIdEnabled: Boolean = true,
    /** Note many Remote ID aircraft first heard at once. */
    val remoteIdGroups: Boolean = false,
    /** USGS earthquakes: the world list is downloaded and filtered on the phone. Sends no location. */
    val earthquakesEnabled: Boolean = false,
    val earthquakeRadiusKm: Int = 300,
    /** GDACS disasters: the world list is downloaded and filtered on the phone. Sends no location. */
    val hazardsEnabled: Boolean = false,
    val airQualityMode: AirQualityMode = AirQualityMode.OFF,
    /**
     * Official weather warnings for where this phone is: NWS in the US, MeteoAlarm in covered European
     * countries. The region is looked up on the phone; only its state or country code is sent.
     */
    val officialWarnings: Boolean = false,
    /** OpenAQ measured air quality. Needs the user's own API key; sends it and one 0.5° cell's bounds. */
    val openAqEnabled: Boolean = false,
    /** Independent opt-ins: stopping location storage does not disable Journey detection. */
    val trackerStopHistory: Boolean = false,
    /** Attention item when a finder tag that says it is away from its owner stays with this phone. Keeps no coordinates. */
    val separatedTags: Boolean = false,
    val finderSensitivity: FinderSensitivity = FinderSensitivity.STANDARD,
    val gnssMonitoring: Boolean = false,
    val gnssSpoofChecks: Boolean = false,
    val gnssSensitivity: String = "MEDIUM",
    val livePath: Boolean = false,
    val mapBackground: MapBackground = MapBackground.NONE,
    /** Draw saved plate readers on path maps. The list is downloaded separately; nothing is sent about you. */
    val cameraPlates: Boolean = false,
    /** Draw saved speed, red-light, gunshot and other cameras on path maps. */
    val cameraOthers: Boolean = false,
    val languageTag: String = "en",

) {
    /** Street tiles load from the network while a map is open. */
    val onlineRouteMaps: Boolean get() = mapBackground == MapBackground.ONLINE
}

/** Spatial exports use the same explicit privacy choices as JSON. */
enum class ExportFormat { JSON, GEOJSON, ATAK }
