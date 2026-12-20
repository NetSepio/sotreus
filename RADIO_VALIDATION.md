# Radio evidence validation

## Implemented checks

- Wi-Fi and BLE use monotonic hardware observation timestamps, not callback time. Measurements
  older than 30 seconds, in the future, or already processed for that address are rejected.
- Coordinates are matched from a short in-memory fix buffer, not the most recent stored route point.
  Route coordinates are written only when route saving is enabled. Movement summaries contain no coordinates.
- Movement evidence is scoped to an active Journey and one radio/address. It resets after scanning
  restarts, session changes, disabled detection or an observation gap over two minutes.
- At least three geographic anchors, 300 m plus both fixes' accuracy apart, 600 m overall separation,
  eight minutes, twelve samples at least ten seconds apart, and fixes within twenty seconds with
  accuracy no worse than fifty metres are required. These are initial thresholds for field calibration.
- Online results enrich a public /24 vendor prefix only. Locally assigned, random, unknown and
  anonymous addresses are not queried. A more specific local registry match is not overwritten.
- Requests are manual and opt-in. Disabling lookup blocks subsequent requests; revoking consent
  during a request prevents caching its answer. Leaving the screen cancels its ViewModel request
  when that ViewModel is cleared. HTTP calls are cancelled with the coroutine.
- Cache expiry is 30 days for a vendor and one day for a miss. HTTP failures do not overwrite a
  previously saved result. Requests are serialised with one-second spacing and Retry-After handling.
  Clearing the cache serialises with in-flight requests so their answers cannot repopulate it.

## Automated validation

Run the normal CI command:

```bash
./gradlew test lint assembleGenericDebug assembleSolanaMobileDebug
python3 -m unittest discover -s tools/lookups -p 'test_*.py'
python3 -m unittest discover -s tools/tests -p 'test_*.py'
```

Regressions cover hardware timestamps, cached observations, GPS jitter, address changes, stale or
inaccurate fixes, outages, duplicate packets, family-independent movement attention, prefix-only
requests, consent changes, cancellation, cache TTLs, concurrency, malformed/oversized replies and
rate limiting. The generated binary is loaded by the real runtime lookup in a test. Schema 6
adds the vendor cache and corrects legacy private-address confidence/vendor fields; existing evidence and user labels are retained.

## Connected phone validation — 2026-10-23

Tested the generic debug APK on a Huawei Mate 9 (MHA-AL00), Android 9 / API 28,
using real radios and location. Android 9 support includes a legacy Wi-Fi settings intent,
foreground-service compatibility and GPS/network providers without a Play services dependency.

| Check | Observed result |
|---|---|
| Install, launch, grant permissions and observe | Real BLE and Wi-Fi results; no app crash in the checked logs |
| Update installed test build without clearing data | All 1,432 earlier observations retained |
| Manual online lookup after consent | Public Wi-Fi prefix returned TP-Link Systems Inc.; source and dates visible |
| Repeat lookup | Existing persistent cache reused without changing its fetch time |
| Locally assigned Wi-Fi address | Online request unavailable; limitation explained |
| Active Journey, route saving off, screen off for 179 s | 584 BLE observations across 183 addresses; latest observation 176 s after sleep |
| Stored location after the completed 415 s Journey | Zero route points and zero observation coordinates or plus codes |
| Stationary Journey | Zero movement alerts; this is a smoke check, not a false-alert rate measurement |
| Long live timeline | End Journey remains visible while scrolling and successfully ends the session |

The phone kept the foreground service and its GPS/network requests active while asleep.
No fresh Wi-Fi observations arrived during the screen-off interval. Android reported throttling,
and the UI displayed aging results; those cached results were not counted as new measurements.
Android 9 does not expose BLE address-type metadata needed to establish a public prefix, so
unknown BLE addresses remain ineligible for online lookup. A manufacturer payload can still
identify a protocol family locally without establishing the product model or owner.

Final automated run: 460 Gradle tests, zero failures/errors; five Python tests passed;
lint and both generic/Solana debug APK builds succeeded. These are debug-build smoke tests,
not release performance or battery benchmarks. Real movement across separated locations,
address rotation and detection accuracy still need the field trials below. No physical trip
was performed during this connected-phone test. Both test Journeys were ended, online lookup
was returned to off, and the final APK was left installed with no active observation service.

Release preparation for 1.1.0 (version code 3) also passed both signed release APK builds and the
generic Play bundle build. APK signatures, distinct distribution certificates and minimum API 28
were verified. Release workflow validation accepted `v1.1.0`, rejected a mismatched tag and
extracted only the matching changelog section for GitHub release notes.

## Version 1.1.1 integration

Compared with [Fieldwatch 1.1.30 at ddc0d8c](https://github.com/OffGridPete/Fieldwatch/commit/ddc0d8cde52b7708884668c9c666c92db1c2f427),
updating the prior e71b9b2 import selectively rather than replacing Sotreus' radio/lookup pipeline.

| Priority | Recommendation implemented | Sotreus integration |
|---|---|---|
| High | Catalog and recognition corrections | Catalog 170 (since 1.3.3), narrowed Flock tests, current Chipolo matching, Polar/GoPro disambiguation, richer payload decoders |
| High | Scanner recovery and callback isolation | Radio/provider broadcasts, Location off/on quiet window, malformed record/callback guards, foreground session restoration |
| Medium | Local crash recovery | Java/native exit notes where available, redaction, copy/Continue gate, no automatic upload |
| Medium | Seven-day tracker stops | Separate opt-in, public finder address or explicit UAS ID, two samples, accurate nonmock fixes, eight stops/400 identifiers, deletion and retention |
| Medium | Remote ID metadata | Operator location kind/altitude, height/reference, EU category/class, separately labelled spatial exports |
| Optional | GNSS health | One-minute calibration, no-coordinate profile, receiver pause handling, sensitivity and optional side checks, session notes |
| Optional | Route maps and smoothing | In-memory GPS path, saved-route view, offline blank map, explicit online tile consent, recenter/zoom/pan |
| Optional | GeoJSON/ATAK | Privacy choices applied to all geometries and identifiers, escaped CoT/KML, bounded saved routes |
| Optional | Language packs | 27 partial community packs, English fallback/template, bounded local imports with key/printf validation |
| Integration | Existing imported components | Pairing/name/Wi-Fi flood evidence, decoded states and signature pack management are now surfaced |

Preserved: the 23 October IEEE/Nordic vendor database, longest-prefix local lookup, manual keyless
online prefix lookup, actual hardware observation times and the distinction between detection and
route saving. Database schema 7 has an explicit 6→7 migration; no destructive migration is used
for this upgrade. Vendor asset SHA-256 remains
`5b9c66e5b64c68a6f9495670265922b1c3c4681e47411928cc460d5b93ef3d43`.

New automated regressions cover continuous travel with GPS gaps versus true quiet returns,
public/unknown/random identifiers, opt-in/excluded states, invalid/mock fixes, stop deletion,
spatial coordinate/time reduction and per-export salts, one-point KML, XML escaping and package
manifest references, signature export/import round trips and older-stock rejection, translation
placeholders, crash redaction and schema-7 preservation/defaults.

Connected Android 9 validation for 1.1.1:

| Check | Observed result |
|---|---|
| Actual schema 6→7 upgrade | All 11,621 pre-upgrade observation rows and the vendor cache retained; both tracker tables created |
| Field tools defaults | Stop history, GNSS monitoring, live path and online maps off; monitoring requires calibration |
| GNSS calibration | Start/countdown worked; no profile saved in the indoor smoke test; no GNSS warning inferred |
| French pack and English restore | Existing resource-backed screens translated; English restored; template exported locally |
| Staged recovery note (no deliberate crash) | Recovery dialog shown before observation, Continue resumes, no foreground session service started |
| Route-off Journey with screen asleep | 63 observations by the checkpoint, latest 158 s after start; zero saved route points or observation coordinates/plus codes |
| Force-stop/reopen active Journey | Foreground session service restored when visible; test Journey ended normally |
| Synthetic saved route | MapLibre rendered the offline path; explicitly enabled OpenFreeMap tiles loaded; online maps returned to off |
| Phone-generated GeoJSON and ATAK | Route and two advertised Remote ID markers; coarsened coordinates/time, salted UAS ID; ZIP/manifest/KML/CoT parsed |
| Delete synthetic session | Normal deletion flow used; temporary synthetic data and export files removed after checks |
| Location off/on | Original GPS/network providers restored, observation resumed with a fresh BLE result; no callback/runtime crash in checked logs |

Release preparation passed **549 Gradle test executions (544 unique methods)** with zero failures,
**seven Python tests**, lint, both debug APKs, both signed release APKs and the generic release
bundle. The final generic debug APK was left installed; no Journey or observation service is active.
The smoke tests do not measure detection accuracy or battery use. No physical trip or successful
outdoor GNSS calibration was performed.

A GNSS warning is a receiver condition, not proof of interference. Outdoor calibration and
controlled interference trials were not performed. Partial translations need human review.
ATAK packages are structurally checked; interoperability needs an actual ATAK client trial.
The live map displays the phone's path, not the positions of nearby radios, and can reveal that
path even while coordinate text is masked.

## Version 1.3.1 integration

Synced from Fieldwatch `24562fb` (1.1.41, catalog 98) to `60c8ecc` (1.2.2, catalog 118).

| Area | Sotreus integration |
|---|---|
| Catalog and engine | Catalog 118; Bluetooth-only and hidden-network rules; unknown rules kept but never match; RSI-1 files |
| Decoders | HomeKit, Matter, BTHome, Sidewalk, Exposure Notification, SmartTag, Wi-Fi Interworking, Find My and Find Hub lengths |
| Remote ID | Status, declared emergency (held 10 s), authentication type (not checked), French Direct Remote ID |
| Readings | No-reading packets stay out of trails, evidence, encounters and averages; no Bluetooth frequency |
| Opt-in, off by default | Separated finder tags, groups of aircraft, Battery saver at low battery |
| Services | Location service type falls back to connected device when Android refuses it, and is asked for again on screen |

The upstream decoder and engine tests came across with the files they cover. **1,015 Gradle test
executions** and **10 Python tests** passed with zero failures, with lint, both debug APKs and the
generic release R8 step. The schema 14→15 migration was checked against the exported schemas.

Checked on the Seeker (Android 16) on 2026-11-24, with the solanaMobile debug build installed over an
earlier debug build (labelled 1.2.0, schema 14) and its data kept:

| Check | Observed result |
|---|---|
| Actual schema 14→15 upgrade | Database check ok; no observation, encounter or entity missing; 86,919 Edge records kept |
| Start and browsing | No crash; phone scanning resumed |
| Stored readings | None at 0 dBm or above, or at −127 dBm or below |
| Signatures, Sensors, Field tools, Context sources | Catalog 118 with 364 signatures, schema v15, the three new choices off |
| Decoded rows | A Wi-Fi network's page lists its elements |
| Location "Used for" line | Read "Scan APIs only · Places"; corrected afterwards, the correction not yet seen on the phone |

Not checked: an upgrade from the released 1.3.0 package, the other decoders against known devices,
Remote ID, the opt-in features in use, the location-type fallback, and the Edge (out of reach).

## Version 1.3.2 integration

Synced from Fieldwatch `60c8ecc` (1.2.2, catalog 118) to `9e947a0` (1.2.5, catalog 141).

| Area | Sotreus integration |
|---|---|
| Catalog and engine | Catalog 141 (96 new rows, none removed); Bluetooth appearance rule; older-format signature files leave it out |
| Finder tags | Find My owner status on Now and the radio page; Separated finder tags follows Find My at every length except the short form |
| Bluetooth radio page | PHY, advertising set, legacy or extended, complete or cut short, while the radio is in range; not stored |
| Languages | Japanese (an upstream AI draft); 27 community packs rebuilt |
| Held | Ignore tags that pass by (rule ported, kept off), owner filters, candidate export, collection history, alert voice Wi-Fi names |

**1,060 Gradle test executions** and **10 Python tests** passed with zero failures, with lint, both
debug APKs and the generic release R8 step. No database change.

Checked on a Huawei MHA-AL00 (Android 9) on 2026-12-08, with a fresh install of the generic debug
build (no earlier data on the phone):

| Check | Observed result |
|---|---|
| Install and first start | Version 1.3.2, schema 15; welcome, permission screen and Location prompt; no crash or ANR |
| Scanning | Bluetooth and Wi-Fi results within a minute; 46 radios listed |
| Signatures | Catalog 141 with 460 signatures |
| Find My owner status | Now row ends "Often near owner"; the radio page's Decoded radio evidence reads "Find My — Often near owner. This is not certain."; the signature reads "AirTag / Find My" |
| Advertisement details | Radio metadata lists Radio PHY LE 1M, Advertising type Legacy, Advertisement data Complete |
| Japanese | Selectable, 212 translated entries, no crash; switched back to English |

Not checked: an upgrade over existing data (the Seeker was not connected), the solanaMobile build,
the "Owner seen recently" and "Owner not seen" states (only the short form was in range), the
appearance rule against a hearing aid, Separated finder tags in use, and the Edge.

## Version 1.3.3 integration

Compared [Fieldwatch 1.2.5 to 1.2.7](https://github.com/OffGridPete/Fieldwatch/compare/9e947a0...62df564).
Android version code 12, minimum API 28, Room schema 15.

| Area | Sotreus integration and checks |
|---|---|
| Catalog | 141 → 170, 460 → 559 signatures. Added 100 and removed ScentAir. Fixtures exclude Jawbone and Quuppa from Tile. Saved packs are checked for retired rows, publisher collisions and rule retention. |
| Separated finder tags | Opt-in Low, Standard and High. Tests cover gaps, distinct stops, owner return, sensitivity changes and clearing on disable. The Journey movement thresholds and route preference are unchanged. |
| Bluetooth | Added Find My type claims, sensor and battery readings, mesh setup, SwitchBot, Victron and tire data. Tests cover malformed advertisements, encrypted readings, Sidewalk byte order and masked details. |
| Wi-Fi | Tested WPS, EasyMesh, BSS Load, country, AP names, multiple BSSIDs, neighbors, channel 14 and overlapping band numbers. Tests separate phone and Edge observations, exclude probe requests and cover changes in radio role. A simulated Edge proximity check preserves the client's role before the full record arrives. WPS raw bytes are discarded. |
| Maps | Camera cache v4 adds edit and check dates, operator, mount and area. Tests cover camera selection and type, v2 and v3 reads, v4 round-trips, stale dates, unchanged lists (HTTP 304) and recovery from bad downloads. Refresh is manual. |
| Languages | 27 partial community packs rebuilt with English fallback. |

Sotreus keeps its own vendor tables and lookup consent, Edge and Mesh controls, and existing
location and alert policies. This port leaves out inferred address linking, boot and external
automation, packet captures, cellular monitoring, new background scan modes, spoken perimeter
warnings and Fieldwatch-specific list, report and map interfaces.

The automated run passed **1,193 Gradle test executions** and **14 Python tests**, Android lint,
both debug APK builds and generic release R8 optimization. Both debug APKs contain version 1.3.3
(code 12), the offline radio database and 28 language files including the English template.

No Android device was connected. Hardware checks still needed include installing over 1.3.2,
a controlled walk with known tags at each sensitivity, screen-off Journey scanning with route
saving disabled, Android 11+ beacon details, and a manual camera list refresh. On a narrow map
with large text, verify that “mapped, not sensed” stays visible and tapping the label shows the
selected camera’s details.

## Field test matrix before release

Use devices whose identity and movement are known; record ground truth separately from app results.
Do not treat simulated radios or an emulator as detection-accuracy validation.

| Scenario | Expected evidence |
|---|---|
| Carry a stable-address BLE device across three separated locations for 10+ min | Movement summary with correct sample count, duration and geographic span |
| Leave a BLE device or AP at the starting location | No continued movement from cached observations |
| Repeat a Wi-Fi scan with unchanged per-AP timestamps | No new observation or encounter |
| Use two identical products with different addresses | Separate entities |
| Let a BLE address rotate halfway through a trip | Continuity breaks; no automatic identity merge |
| Remain stationary with GPS jitter | No movement summary |
| Disable location or enter a building with poor fixes | Waiting-for-location state; no unsupported movement samples |
| Turn off route saving, then lock the screen during an active Journey | Location supports detection; session_locations and observation coordinates remain empty |
| Stop scanning or force-stop the process for more than two minutes | New evidence starts from zero; earlier summary remains historical |
| Travel with other passengers, then separate | Shared transport can produce evidence; no inference of intent |
| Disable online lookup or inspect a private BLE address | No vendor API request |
| Go offline, receive HTTP 429 or clear cache during a lookup | Graceful failure/backoff; existing local classification retained |
| Upgrade an install with schema 5 | Labels, observations and sessions preserved; cache table created |

Measure false alerts per journey-hour, missed carried devices, time to first evidence, observation
coverage, location availability and battery use. Run screen-on/off trials on multiple Android
versions and OEMs. Android scan throttling, radio visibility and private addresses limit coverage.
