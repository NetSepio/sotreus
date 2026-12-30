# Changelog

All notable changes to Sotreus Android. Versions follow `versionName` in `app/build.gradle.kts`.

## 1.3.4 — 2026-12-31

### Added

- SOS in Mesh mode. Hold the button on Mesh, then a five second countdown with a large
  Cancel sends `SOS`, your note and this phone's exact location to the favourite nodes and channels
  you chose. It shows sent, delivered or failed for each, repeats at a limited rate until someone
  replies or you stop it, and ends with “I'm safe”. It alerts people on your mesh. It does not
  contact emergency services.
- When an SOS can't be sent, Sotreus says why at once: no Edge connected, Edge in Awareness mode
  (with a switch that sends once it reconnects), or the Edge's own error.
- While an SOS is on, Now leads back to it if your Edge drops out of reach or leaves Mesh mode.
- An SOS from someone else has its own high-importance notification channel.
- A test that runs the same steps and sends nothing.
- Switch between Awareness and Mesh from Now and Mesh, as well as from the Edge screen.
- Frequency slot in Mesh settings: Automatic or a number, with its frequency. It says when your Edge
  is away from the usual slot for its preset.

### Fixed

- Mesh takes the first tab only while your Edge is connected in Mesh mode. When it is out of reach,
  Now comes back after 30 seconds and stored messages stay one tap away.
- The Long Moderate main channel is called LongMod, as on your Edge and in Meshtastic.
- A mesh message now notifies when its conversation is open but the phone is locked or another app
  is in front.
- Sotreus no longer closes when you tap the tab you are already on, or otherwise re-open the same
  screen, while its map is showing.
- The Mesh map is no longer an empty dark panel while street maps are off. It shows a grid with a
  scale bar, says that streets are off and can turn them on. Street maps stay off until you do.
- Street maps are easier to read. Roads, water and names stand out from the dark background on
  every map.

### Changed

- Android version code 13. No Room schema change. Adds the wake lock permission, which keeps an SOS
  going while the phone is locked.

## 1.3.3 — 2026-12-20

### Added

- Updated to [Fieldwatch 1.2.7](https://github.com/OffGridPete/Fieldwatch/tree/62df5647b87fd03ae8915d109ed28239115e9d3b).
  Catalog 170 has 559 signatures, including 100 additions such as Pocket, SRAM, Trek CarBack,
  Jabra and WiZ. Bee Pioneer can also match its short Bluetooth service.
- Find My details show the type a radio advertises alongside its owner status. A device can
  imitate these fields. They cannot identify an owner or establish intent.
- Field Tools offers Low, Standard and High sensitivity for separated finder tags. The feature
  stays off by default. Standard keeps the existing 30 minutes and three places at least 100 m apart.
- Device details can show advertised battery and environmental readings, SwitchBot status, tire
  pressure, Victron models and Bluetooth mesh setup. Encrypted Xiaomi readings stay hidden.
- Wi-Fi details show available WPS maker and model, EasyMesh role, country, AP name, channel
  utilization, client count and other radios named in the beacon on Android 11 and later.
  Counts include only access points heard by the same receiver, identified as the phone or Edge.
  Devices searching for networks are excluded.
- Camera labels wrap to keep the camera type and “mapped, not sensed” visible. Tap a label to
  see the operator, mounting, area and map dates when available. Freshness notes flag lists last
  checked over 30 days ago and records last edited or checked over two years ago.

### Fixed

- Starting a proximity check on an Edge Wi-Fi client keeps its client label even before the
  full device record arrives.
- Reduced false Tile, JLab and eufy camera matches, removed the ScentAir rule, corrected
  Amazon Sidewalk service byte order and mapped 2484 MHz to Wi-Fi channel 14.
- Updating an unchanged camera list now clears the reminder and saves the successful check
  date while preserving the download date.
- Local signature saves retain newer rule types. Upgrading older packs preserves custom rows
  and keeps retired bundled rules out. Changing units or scale in an imported rule refreshes
  cached readings. Existing camera downloads remain readable.

### Changed

- Rebuilt the 27 partial community translations. Android version code 12. No Room schema change,
  new permissions or automatic network requests. Offline vendor data and opt-in lookups are unchanged.

## 1.3.2 — 2026-12-08

Brings the signature catalog, the matching engine and the advertisement decoders up to Fieldwatch
1.2.5 (upstream commit `9e947a0`).

### Added

- Signature catalog 141 (from 118): 96 new device families and new names on existing ones, among
  them hearing aids (Starkey, Phonak, Widex, and any radio that advertises a hearing-aid appearance
  or the Hearing Access service), vehicle and equipment telematics (Teltonika, CalAmp, Pacific Track,
  Maxtrack, Komatsu, Caterpillar), fitness equipment, payment readers, camera setup networks (VIGI,
  Amcrest, CloudEdge, Kasa Cam, YCC365) and the Contixo F22 drone. Meshtastic also matches its
  service UUID, so a renamed node is recognised. Find My is now called "AirTag / Find My". No row is
  removed; signatures you added stay.
- A signature rule can match a Bluetooth appearance; a category code also matches its
  subcategories. Signature files in the older Fieldwatch format leave that rule out so older readers
  still open them; RSI-1 files keep it.
- Owner status for Find My tags: the decoded line on Now and the radio page's Decoded table say
  "Owner seen recently", "Owner not seen in the current key window" or, for the short form, "Often
  near owner"; the radio page adds that the short form is not certain.
- A Bluetooth radio's page shows, while the radio is in range, its PHY, the advertising set, whether
  the advertisement was legacy or extended, and whether Android delivered it complete or cut short.
  Nothing new is stored.
- Japanese language pack. Fieldwatch marks its wording as an AI draft that has not been reviewed.

### Changed

- Separated finder tags follows a Find My tag that says its owner was not seen at any advertisement
  length except the short form; "Owner seen recently" stops the count. The 30 minutes and three
  places stay.
- The test alert phrase uses the new "AirTag / Find My" name.
- The 27 community packs are rebuilt from Fieldwatch 1.2.5 (about 200–220 lines each).
- Build logic compiles Kotlin for Java 17, matching its Java target.
- Bump the Android version to 1.3.2 (code 11). No database change.

### Fixed

- A Find My tag's page showed no decoded rows; it now shows the owner status.
- On Android 9 to 12, Now's "Radios not available" card named Nearby permissions that version does
  not have. It now names only the permissions the phone asks for: Location up to Android 11, Nearby
  devices and Location on Android 12.
- The permission screen said background location is not used. It now says it is asked for only to
  share this phone's position on the mesh, in Mesh mode.
- `ChromeLines.kt`, ported from Fieldwatch, now carries the MIT notice.

## 1.3.1 — 2026-11-24

Brings the signature catalog, the matching engine and the advertisement decoders up to Fieldwatch
1.2.2 (upstream commit `60c8ecc`).

### Added

- Signature catalog 118 (from 98): about 110 new device families, including two-way radios, dash
  cameras, TVs, appliances, vehicles and hearing aids, and corrected ones (Find My, Pebblebee,
  Brilliant and Even glasses, Meta Quest apart from Meta glasses, DJI's older DroneID beacon). Two
  new kinds: two-way radios and military equipment.
- Read what more advertisements say: HomeKit category and pairing, Matter setup, BTHome sensor
  readings, Amazon Sidewalk, Exposure Notification, whether a SmartTag is with its owner, and what a
  Wi-Fi network says about itself (kind, internet, venue). A radio's page lists them, and Now shows
  the short ones.
- Remote ID: operational status, an emergency an aircraft declares, the authentication type it
  claims (never checked) and the French Direct Remote ID plate. Makers from more serial numbers.
- Separated finder tags (Field tools, off by default): an Attention item when a tag that says it is
  away from its owner is heard for 30 minutes at three places at least 100 m apart. A SmartTag is
  followed across address changes. Only the minutes and the number of places are kept.
- Note groups of aircraft (Context sources, off by default): a line when five or more Remote ID
  aircraft are first heard within 30 seconds.
- Battery saver at low battery (Sensors, off by default): at 10, 15, 20 or 30% and not charging,
  this phone scans in Battery saver and Now says so. The chosen scan intensity is kept.
- Import and export signatures as RSI-1 files (`.rsi`). Signatures from other publishers stay apart
  from the bundled ones, rules this version does not know are kept but never match, and a file made
  for a newer version says so.

### Fixed

- A Bluetooth or Wi-Fi result without a signal reading was stored and ranked as the strongest radio
  in range, and reached the proximity check. It now waits for a real reading.
- A Journey, a Sit or the Edge link started while Sotreus was in the background could be refused by
  Android 14 and newer because of the location service type. It now runs without location and asks
  again when Sotreus is on screen; its notification says so.
- Stop reporting 2402 MHz for Bluetooth: neither Android nor the Edge measures the channel.
- Apple Continuity types were named one off (Handoff, Instant Hotspot, AirPlay); Find My and Find Hub
  no longer claim more than their length says.
- A Bluetooth service whose number only contains FFFA is no longer taken for Remote ID.
- Keep Remote ID messages that only carry a status or an authentication type, and what an aircraft
  said before it sent its ID.
- A Wi-Fi Remote ID element from the Edge keeps the maker number the Edge sent.
- Bluetooth-only signature rules no longer match Wi-Fi radios, and a hidden-network rule no longer
  matches Bluetooth.

### Changed

- The English language template covers the Edge and Mesh screens added since 1.1.4; the 26 community
  packs are rebuilt from Fieldwatch 1.2.2, from about 120 to about 210 lines each.
- Exported signatures and language templates carry the real app version.
- Move the database to schema 15 (from 14); existing data is kept. Bump the Android version to 1.3.1
  (code 10). Build with Android Gradle Plugin 9.5.1.

## 1.3.0 — 2026-11-13

### Added

- Use a Sotreus Edge in Mesh mode as a Meshtastic-compatible radio. While the Edge is in Mesh mode
  and is the source, the Mesh tab takes Now's place; it goes back to Now in Awareness mode.
- Send and receive mesh messages on channels and as direct messages, with replies, reactions,
  quick messages and delivery status (sent, relayed, delivered, no reply, failed). Ask a
  store & forward node for missed messages. New messages raise a notification; their text is
  hidden on the lock screen.
- See the nodes your Edge hears: role, hops, last packet's signal, battery and readings. A node's
  page shows its reported position, a traceroute, its neighbours, Ask position, Favourite, Ignore,
  and Remove from your Edge's node list when the Edge supports it.
- Show this phone, nodes at the positions they report, and waypoints on the Mesh map, with the
  distance and bearing to a node worked out from the two positions only. Long-press to send a
  waypoint.
- Edit, add and delete channels, share them as a Meshtastic link and QR code, and import one by
  scanning or pasting.
- Change mesh settings from the app: owner names, region, preset, role, hop limit, rebroadcast,
  transmit power, licensed (ham) mode, modules (MQTT, store & forward, remote admin, telemetry,
  range test and others), TAK team and role, and a new identity. Read the radio's status.
- Choose your position on the mesh, asked once before anything is shared: this phone's location
  (the default), your Edge's set position (the default for a stationary Edge), a point on a map,
  or off.
- Fill an unset LoRa region from this phone's mobile network country, and say so.
- Switch the Edge between Awareness and Mesh mode from the Edge screen.
- Ask before a Journey or Sit uses this phone's radios while the Edge is in Mesh mode; the radios
  are used for that session only.

### Changed

- Map pickers (places, the Edge's position, your mesh position) follow Field tools › Map
  background. With None they load nothing from the internet and offer this phone's location or
  typed coordinates; a street map can still be loaded for that screen.
- Keep the Edge link running in Mesh mode, whatever senses.
- Request background location for sharing your position on the mesh only.
- Move the database to schema 14 (from 13); existing data is kept, and mesh text received
  earlier moves to the new mesh tables. Bump the Android version to 1.3.0 (code 9).

## 1.2.0 — 2026-11-10

### Added

- Pair a Sotreus Edge from Settings › Sotreus Edge. Android lists the Edge, and you type the
  6-digit code from its display; the bond encrypts the link. Pairing needs no scan permission.
- Use the Edge as the sensor. While it is chosen, this phone's Bluetooth and Wi-Fi scanning stays
  off, and Now, History, Places, Journey/Sit and the proximity check use what the Edge hears.
  Context (aircraft, satellites, environment, known cameras) stays on this phone. "Use this phone's
  radios" switches back; Sotreus never switches by itself.
- Hand new records from the Edge straight to this phone while connected. What the Edge heard while
  away syncs on reconnect, and the Edge deletes records once this phone has saved them.
- Keep the Edge link running while Sotreus is closed, with a visible notification that says whether
  the Edge is connected. It starts again when the Edge comes back in range, after Android restarts
  Sotreus, and after an app update.
- Add the Edge screen: link signal, with this phone or apart, records on the Edge, records with an
  unknown time, last sync, Sync now, and Forget this Edge (sightings already on this phone stay).
- Choose how the Edge is used. Travel: while the phone and Edge are together, this phone's location
  tags sightings ("Use this phone's location"), under a visible notification. Stationary: set the
  Edge's position once, from this phone (averaged fixes), on a map, or by typed coordinates; it is
  stored on the Edge. Sotreus asks when a stationary Edge may have moved.
- Give each Edge sighting the Edge's location at the time it heard the radio, with its source (the
  Edge's fixed position, this phone with the Edge, or none) and accuracy. A location is never
  filled from an older fix or between fixes.
- Show the Edge's link and freshness on Now, add a Sweep view, and group the list By category with
  each guess's basis (signature, advertisement, network or vendor).
- Add Automatic places, asked once on Now: Sotreus files what it hears under places it makes where
  you stay a few minutes, from this phone's location or a stationary Edge's position. Places made
  from synced history get their visits too.
- Show "Records lost" on the Edge screen when the Edge's storage overwrote records before this phone
  synced them, or a restart lost them; "At least N" when a restart's loss is not known.
- Add Full-size Bluetooth packets on the Edge screen: about 5 times fewer packets for the same data.
  It turns itself off for that Edge after two links in a row drop within 2 minutes, and says when.
- Add a Field tools limit for setting a stationary Edge's position from this phone (default 30 m).

### Changed

- Request companion-device presence and network state for the Edge link. No background location
  permission.
- Move the database to schema 13 (from 7); existing data is kept. Bump the Android version to 1.2.0
  (code 8).

## 1.1.4 — 2026-11-05

### Added

- Add the Bitchat mesh signature (Fieldwatch catalog 97, upstream commit `cf03b3c`). It matches
  the BLE service advertisement only, not the name, and is not on the default watchlist.

- Add a Map background choice in Field tools: None (plain grid), Downloaded area only, or Online
  street maps. Downloaded area only never loads tiles while a map is open; MapLibre's connection
  flag is switched off, so the map server does not see where a map is opened.
- Download one street area (10, 25 or 50 km around this phone, centre rounded to 0.05°) for offline
  use, with a tile estimate before the download, progress, cancel, replace and delete. The old area
  is kept until a new one finishes. It also serves the proximity check's signal map.
- Open the route map full screen, with Close view / Whole path, a Recenter button after panning, a
  scale bar, and an "About this map" sheet holding the key, the map source, known cameras and
  caveats. With no street map, a faint grid one scale-bar step wide shows distance.
- Draw the path with a dark casing, fading from earlier to newer; a hollow dot marks the start and
  a solid dot the newest end. On a live path the solid dot is this phone's latest fix (30 s or
  newer) with an accuracy ring. Approximate network-fix paths are dashed.
- Open a live route map on this phone's latest fix and accuracy ring before the first GPS fix of
  25 m or better starts the path, with a note saying so. An open map stays when that fix goes stale.

### Fixed

- Ease the route map between fixes instead of re-fitting the whole path on every update.
- Match Samsung SmartTags by name or service FD5A only (Fieldwatch catalog 98, upstream commit
  `5bf0d43`). A Samsung phone, TV, Buds or watch that only sends Samsung's company ID no longer
  matches the SmartTag row.
- Keep imported signatures when the bundled catalog moves on. A pack saved under an older catalog
  still loads; its copies of stock rows give way to the bundled ones.

### Changed

- Remove the Seed Vault Wallet package from the solanaMobile manifest queries. Wallet connection
  still goes through Mobile Wallet Adapter.
- Bring the GPS warning wording up to Fieldwatch 1.1.41 (upstream commit `24562fb`): an
  app-generated location reads "An app on this phone is generating the GPS location" instead of
  "Mock location app", and the notes are shorter. Wi-Fi throttle and disclaimer text say Android
  instead of OS.
- Replace the Online street maps switch with the Map background choice; a phone that had it on
  keeps online maps.
- Bump the stock catalog to 98 and Android version to 1.1.4 (code 7). No database schema change.

## 1.1.3 — 2026-10-31

### Added

- Add Context › Environment, with each source off by default and labelled Network or Predicted:
  USGS earthquakes and GDACS disasters (world lists filtered on the phone; nothing about you is
  sent), Open-Meteo air quality (one rounded 0.5° or 0.1° cell centre), and OpenAQ station
  readings with the user's own Keystore-wrapped API key. Sources load in parallel, cached data shows
  at once, and only what a source returned is drawn; empty or unavailable sources are named in one line.
- Add official weather warnings that follow the phone's location: NWS in the US and MeteoAlarm in 39
  European countries. The region is looked up on the phone from bundled Natural Earth boundaries;
  only the state or country code is sent. Elsewhere nothing is requested.
- Show air quality on the regional scale: European AQI in Europe, US AQI in the US and elsewhere,
  with a note naming the scale.
- Name the area on the phone (town, state or province, country) from bundled Natural Earth places.
  Environment opens with it; with coordinates masked, only the state and country are shown.
- Show earthquakes and GDACS events that overlapped a session in its summary.
- Port Fieldwatch 1.1.37 known cameras (upstream commit `4f74cec`): download the United States
  plate-reader list and the speed, red-light and other camera list (OpenStreetMap data, ODbL) from
  Field tools. Route maps draw them in the Network colour, labelled "mapped, not sensed", and count
  the ones a path passed within 150 m. No spoken warning.
- Name an unsaved place by its plus code (block, or area when coordinates are masked); the Now
  header alternates it with the area name.
- Let a new place choose how far it reaches (50 m to 1 km), so moving around a café, campus or mall
  keeps the place; leaving it switches to another saved place or the plus code.
- Attach the R8 mapping files for both flavors to each GitHub release.

### Fixed

- Download MeteoAlarm feeds, which refused an Atom or JSON `Accept` header.
- Count a GDACS event that is still listed as current as overlapping a session.

### Changed

- Move Live path on Now to a round icon beside the observing pill.
- Narrow GDACS distances to the area each event type usually affects (cyclones 400 km, earthquakes
  300 km, floods 200 km, volcanoes and wildfires 100 km from the event centre).
- Bump Android version to 1.1.3 (code 6). No schema change; new settings default off.

## 1.1.2 — 2026-10-29

### Added

- Add a signal map to the proximity check (Fieldwatch 1.1.31–1.1.32 Hunt heat cloud, upstream
  commit `b67f207`): opt-in "Map this walk" follows steps and compass, places the walk on two
  agreeing GPS fixes, colors each spot by loudness and rings the loudest patch. It never places the
  other radio. In memory only; street tiles only with Online street maps on.
- Allow the proximity check for Wi-Fi entities, with a caveat that Android throttles Wi-Fi scans.
- Mark radios heard during a session on the route map, at this phone's position when heard. A mark
  uses the session timeline's wording.

### Fixed

- Show a session's route when only network fixes (about ±100 m) were saved, labelled as an
  approximate path, instead of "No path to display". Accurate GPS fixes are still preferred.
- Fall back to the session's saved route when live path is on but has no GPS fix yet.

### Changed

- Rewrite the welcome screen: "Perceive the signals." headline, a shorter lead, and a Memory row in
  place of the Evidence row.
- Bump Android version to 1.1.2 (code 5). No schema change.

## 1.1.1 — 2026-10-23

### Added

- Add opt-in, seven-day tracker stop history, bounded to eight stops per stable identifier and
  400 identifiers. Require accurate matched fixes and repeated samples; skip unknown/rotating BLE
  addresses, mock fixes, simulated devices and Mine/Expected/Ignore labels.
- Add calibrated GNSS health monitoring, receiver pause recovery, sensitivity controls and optional
  position, motion and network-time checks. Calibration stores receiver statistics without coordinates.
- Add live smoothed phone paths, saved-route viewing, offline path maps and separately opted-in
  OpenFreeMap street maps. Live paths remain in memory unless route saving is enabled.
- Add privacy-aware GeoJSON and ATAK Mission Package exports with phone paths, radio hear points
  and separately labelled, unverified Remote ID aircraft/operator positions.
- Add 26 partial community language packs, safe local pack import and an exportable English template.
- Add bounded signature-pack preview/import/export and bundled-catalog restore.
- Add local crash recovery diagnostics with address/URL/coordinate redaction and an explicit
  Continue action before restarting observation.

### Fixed

- Recover scanner state after Location/radio changes, isolate malformed scan records and callbacks,
  and restore an unfinished session's foreground service when the app becomes visible again.
- Wire pairing/name/Wi-Fi flood evidence into live conditions, optional burst hiding and session
  noise filtering, while preserving raw observations.
- Apply current signature classifications and expose decoded states on live and detail views.
- Preserve Remote ID operator location semantics, altitude, height reference and EU classification.
- Keep continuous sightings distinct from quiet returns even when GPS is temporarily unavailable.

### Changed

- Selectively port Fieldwatch 1.1.30 / catalog 96 (commit `ddc0d8c`), including recognition corrections
  and Polar/GoPro disambiguation. Keep Sotreus' newer vendor database, opt-in keyless prefix lookup,
  hardware measurement freshness and detection/route-saving separation.
- Bump Android version to 1.1.1 (code 4). Schema 7 adds tracker history, flood flags and Remote ID
  metadata through a non-destructive migration from schema 6.

### Validation and limits

- Passed 549 Gradle test executions, seven Python tests, lint, both debug and signed release APK
  builds, and the generic bundle. Connected Android 9 checks covered data migration, screen-off
  route-free observation, service recovery, languages, maps and spatial exports; details are in
  `RADIO_VALIDATION.md`.
- Shared movement and repeated broadcasts are evidence, not proof of a device identity, owner or
  intent. GNSS warnings require calibration and can reflect poor reception. Language coverage is
  partial. Detection accuracy, battery cost and outdoor GNSS behaviour still require field trials.

## 1.1.0 — 2026-10-23

### Added

- Add Journey movement evidence with geographic, accuracy, duration, sample and continuity checks.
- Separate active Journey location use from route storage, with Privacy controls and live availability status.
- Add opt-in manual MACLookup vendor-prefix lookups, source dates, persistent positive/negative caches,
  request cancellation, bounded responses and rate-limit handling. Private/unknown addresses stay local.
- Support Android 9 (API 28), with legacy Wi-Fi settings and foreground-service fallbacks.

### Fixed

- Reject repeated and stale Wi-Fi/BLE hardware measurements; retain their actual observation time.
- Match stored coordinates to measurement time and stop attributing observations to an expired automatic place.
- Correct Wi-Fi and BLE address confidence handling and refresh classification when payload evidence changes.
- Keep the End Journey / End Sit action visible while scrolling a busy live timeline.

### Changed

- Refresh the local radio database and add a reproducible source-hashed updater, including legacy IAB blocks.
- Database schema 6 adds the public vendor-prefix cache with a non-destructive migration from schema 5.
- Release tags must match the app version; GitHub release notes include this changelog section.

### Validation and limits

- Passed 460 Gradle tests, five Python tests, lint, both debug and signed release APK builds, and
  the Play bundle build. Tested on a Huawei Mate 9
  running Android 9, including opt-in lookup, cache reuse and screen-off BLE observations without route storage.
- Movement thresholds still need field calibration across separated locations. Address rotation breaks
  continuity, Wi-Fi scan throttling limits coverage, and vendor records do not establish an exact product or owner.

## 1.0.1 — 2026-10-09

### Fixed

- Devices discovered after reopening the app, or after moving, were tagged with the place that
  was selected earlier. The place now follows the phone's location
  ([#1](https://github.com/NetSepio/sotreus/issues/1)).
- When the app opens, the radios wait for a new location fix (up to 10 s, shown as **Locating**
  on Now) before scanning, so nothing is tagged to where the app was last used. A cached fix from
  before the app opened doesn't count.
- One-off location fixes carry the time they were taken. An old last-known fix is no longer
  stamped as current.
- Location updates use `LocationListenerCompat`, avoiding a known Android 10 crash when a
  location provider is turned off.

### Added

- **Pick places by location** (Privacy & retention, on by default): a saved place with a location
  is picked while the phone is within its radius. It is left only once the phone is clearly
  outside, so small moves and GPS jitter don't change the place. Stores no path.
- **Place radius**: choose 50, 100, 150 or 300 m on the place screen.
- A place you pick by hand stays while the phone is near where you picked it, then location takes
  over again. Now shows **Place · by location** when location picked the place.
- **Tag observations with a plus code** (Privacy & retention, off by default): each observation
  keeps a ~14 m plus code of where the phone was while Sotreus is open. Shown in raw evidence
  (masked with coordinates), exported in full or shortened to ~5.5 km in privacy-reduced exports,
  and never part of a proof.
- Sensors › Location shows what location is used for and how old the last fix is.

### Changed

- Leaving a place and coming back within 30 minutes continues the same visit.
- Database schema 5: observations get a nullable `plus_code` column (migration from 4).
- Location runs only while Sotreus is open and observing, or during a geotagged session. No
  background location.

## 1.0.0 — 2026-10-06

First release. See [What's in V1](README.md#whats-in-v1).
