# BNS Ride: Google Maps integration report

This change adds Google Maps, real GPS, road-based smart ride matching, greedy route
optimization (with 2-opt) and live driver tracking to the existing BNS Ride project. It is an
extension of the existing code, not a rewrite: no file, feature, endpoint or database column was
removed, and every existing request and response keeps working (new JSON fields are only added at
the end, new columns are nullable).

Contents

1. Summary of the features
2. Modified files
3. New files
4. Database changes
5. New and modified APIs
6. Greedy Ride Matching
7. Greedy Route Optimization
8. 2-opt improvement
9. Live tracking
10. Google Cloud setup
11. Running the backend and the app
12. Tests that were run, and their results
13. Limitations and manual steps
14. Update 2: booking modes, Instant Booking as in the presentation, weekly timetable location

---

## 0. What was found before changing anything (and one conflict)

* Backend: Spring Boot 4.1 / Java 21 / MySQL, stateless JWT, REST controllers, FCM push,
  scheduled housekeeping (`TripScheduler`), a Birzeit weekly-commute feature (`commute` package)
  and the OCR service for driver documents.
* App: Flutter, REST through `ApiService`, polling for chat, FCM for notifications.
* **Scheduled Ride exists**: a driver publishes a trip (`POST /api/trips`), passengers search
  (`GET /api/trips/search`) and request a seat (`POST /api/trips/{id}/book`, status `PENDING`),
  the driver accepts/rejects, starts (30 min before departure) and completes the trip.
* **Instant Ride did not exist in the code.** It only appears in the presentation (slide
  "Instant Booking"). The task asked to "preserve the current Instant Ride workflow", which
  was impossible, so the safest minimal solution was chosen:
  * a trip gets a `rideType` (`SCHEDULED` / `INSTANT`). Every existing trip has `NULL`, which
    means scheduled, so nothing existing changes;
  * an instant ride is a normal trip that leaves within `app.instant.max-lead-minutes` (30) from
    the driver's current GPS position, and shares the driver's position while it is open;
  * instant rides have their **own** search (`/api/rides/instant/search`) and request endpoint
    (`/api/rides/instant/{id}/request`); the scheduled search never returns them and the
    scheduled booking endpoint refuses them. That keeps the two workflows separate;
  * both use the **same** existing booking rules (`BookingController.requestSeat`): `PENDING`,
    the driver accepts or rejects, seats are taken on accept, female-only, no duplicates,
    notifications, cancellation, completion, ratings and chat.
* The weekly-commute feature already had its own small matching on fixed public stops; it was
  left exactly as it is.

## 1. Summary of the Google Maps features

| Area | What was added |
|---|---|
| Maps in the app | Interactive Google Map (`google_maps_flutter`) inside the existing screens: create trip, find a trip, trip requests (driver), my rides, passenger home. |
| GPS | Real GPS through `geolocator`, with handling for: GPS turned off (button to open location settings), permission denied, permission blocked (button to open app settings), no fix in 15 s (falls back to the last known position, then asks to pick on the map). |
| Pickup / destination selection | Full-screen map picker (move the map under a pin, optional short name). Used for the driver's start/destination, the campus if it has no stored location, the passenger's pickup (to university) or drop-off (from university). |
| Road distance and time | Backend calls the **Google Routes API**: *Compute Routes* (route, polyline, distance, duration, per-leg times) and *Compute Route Matrix* (many-to-many road times). The API key stays on the server. |
| Instant Ride | Driver: "Instant (now)" in Create trip, starts from current GPS, "leaving in 5-30 min", shares location while open. Passenger: "Ride now" on the home tab, shows drivers near the passenger ranked by match, with the driver's road ETA to the pickup. |
| Scheduled Ride | Passenger can pin a pickup/drop-off and a preferred time in Find a trip; trips are filtered and ranked with road detour and pickup-time compatibility; the pickup coordinates and preferred time are saved with the booking. Without a pin, the search is exactly the old one. |
| Smart matching (driver) | "Smart matching" on the trip screen runs **Greedy Ride Matching** over the pending requests and explains why each request is suggested or not. "Accept suggested" uses the existing accept endpoint; nothing is accepted automatically. |
| Route optimization | **Greedy Route Optimization** decides the pickup order, then **2-opt** improves it; the driver sees the numbered pickup order, ETAs, road route and how much 2-opt saved. |
| Live tracking | Driver app sends GPS every 5 s during an active trip (and while an instant ride is open); accepted passengers see the moving driver, route, ETA to their pickup and to the destination. Stops automatically when the trip is completed, cancelled or expires. |

## 2. Modified files (existing files; additions only unless noted)

Backend `bnsride/`

| File | Why |
|---|---|
| `model/Trip.java` | nullable `rideType`, origin/destination coordinates, planned route polyline/distance/duration, helper methods. |
| `model/Booking.java` | nullable pickup / drop-off coordinates + labels, `requestedPickupTime`. |
| `model/University.java` | nullable campus `latitude`/`longitude`. |
| `repository/TripRepository.java` | 2 derived queries (instant rides, "driver already has an active instant ride"). |
| `repository/BookingRepository.java` | `findFirstByTripIdAndPassengerId` for tracking authorization. |
| `dto/CreateTripRequest.java` | optional `rideType`, origin/destination, current GPS. |
| `dto/TripResponse.java` | appended `rideType`, `hasCoordinates`, `routeDistanceMeters`, `routeDurationSeconds` (no raw coordinates, for privacy). |
| `dto/BookingResponse.java`, `dto/TripBookingResponse.java` | appended pickup/drop-off fields. |
| `dto/UniversityResponse.java` | appended `latitude`, `longitude`. |
| `controller/TripController.java` | constructor gets `TripGeoService`; 3 calls added to `create` (validate maps fields, apply coordinates + planned route, start instant sharing). All existing checks unchanged. |
| `controller/BookingController.java` | `search` skips instant rides (1 line); `book` accepts an **optional** body with the map location and refuses instant rides; new overload `requestSeat(trip, me, meeting, location)` - the old 3-argument method still exists and behaves the same. `TripGeoService` is field-injected so the existing constructor and `CommuteBookingTest` are unchanged. |
| `controller/UniversityController.java` | passes the campus coordinates. |
| `resources/application.properties.example` | new `app.maps.*`, `app.match.*`, `app.instant.*`, `app.tracking.*` settings (no secrets). |

Flutter `bns_ride/`

| File | Why |
|---|---|
| `pubspec.yaml` | `google_maps_flutter`, `geolocator`. |
| `android/app/src/main/AndroidManifest.xml` | `ACCESS_FINE_LOCATION`, foreground-service permissions for live location, Maps key meta-data (placeholder). |
| `android/app/build.gradle.kts` | reads the Android Maps key from `android/secrets.properties` (git-ignored) or `MAPS_API_KEY`. |
| `android/.gitignore`, `ios/.gitignore` | ignore the key files. |
| `ios/Runner/Info.plist`, `ios/Runner/AppDelegate.swift` | location permission text, `GMSApiKey` from `Secrets.xcconfig`, `GMSServices.provideAPIKey`. |
| `ios/Flutter/Debug.xcconfig`, `Release.xcconfig` | optional includes of the CocoaPods config and `Secrets.xcconfig`. |
| `ios/Runner.xcodeproj/project.pbxproj` | iOS deployment target 13.0 -> 15.0 (required by the Google Maps iOS SDK). The only non-additive edit. |
| `lib/models/trip.dart`, `booking.dart`, `trip_booking.dart`, `university.dart` | optional new fields (default values keep old JSON working). |
| `lib/services/api_service.dart` | optional maps parameters on `createTrip` / `bookTrip`; new maps endpoints. |
| `lib/screens/trips/create_trip_screen.dart` | ride type (Scheduled / Instant), map pick for the start or destination, campus pin when unknown, road route preview, "leaving in" for instant. |
| `lib/screens/trips/search_trips_screen.dart` | optional pickup/drop-off pin + preferred time: ranked results with road detour and pickup time; seat request carries the location. |
| `lib/screens/trips/trip_requests_screen.dart` | map panel (route, pickups, pickup order, live sharing, smart matching); sharing starts on "Start trip" and stops on complete/cancel. |
| `lib/screens/trips/my_bookings_screen.dart` | "Track driver live" link while the trip is active. |
| `lib/screens/home/passenger_home_tab.dart` | "Ride now" quick action; "Track driver live" on the next ride. |
| `lib/core/widgets/trip_card.dart` | "Instant" chip and planned road distance/time chip. |

## 3. New files

Backend `bnsride/src/main/java/com/bns/bnsride/`

| File | Responsibility |
|---|---|
| `maps/routing/GeoPoint.java`, `GeoMath.java`, `PolylineCodec.java` | coordinates, straight-line geometry for pre-filtering, Google polyline encode/decode. |
| `maps/routing/GoogleRoutesClient.java` | Google Routes API client (computeRoutes, computeRouteMatrix with chunking). |
| `maps/routing/RoutingService.java` | caching, failure cool-down, clearly-flagged offline estimate fallback. |
| `maps/routing/RouteMatrix.java`, `RouteResult.java`, `EstimatedRouting.java` | road time/distance matrix, route result, fallback estimate. |
| `maps/matching/GreedyRideMatcher.java` | **Greedy Ride Matching** (which passengers). |
| `maps/matching/GreedyRouteOptimizer.java` | **Greedy Route Optimization + 2-opt** (pickup order). |
| `maps/matching/MatchingConfig.java`, `MatchCandidate.java`, `MatchProblem.java`, `MatchResult.java`, `CandidateEvaluation.java`, `RouteStop.java`, `RoutePlan.java` | algorithm inputs/outputs (plain Java, no Spring: unit-testable). |
| `maps/RideMatchingService.java` | connects DB entities to the algorithms: driver matching, remaining route, scheduled and instant search. |
| `maps/TripGeoService.java` | maps part of trip creation and seat requests. |
| `maps/InstantBookingService.java` | instant request through the existing `requestSeat` with the trip row locked. |
| `maps/tracking/LiveTrackingService.java`, `TrackingPolicy.java` | live location, authorization, ETA cache, cleanup job. |
| `maps/MapsSettings.java`, `MapsViews.java`, `ApiProblem.java`, `RequestRateLimiter.java` | configuration, JSON shapes, errors, per-user limits on billed endpoints. |
| `controller/MapsController.java`, `RideSearchController.java`, `TripMapsController.java` | REST endpoints (section 5). |
| `model/TripLiveLocation.java`, `repository/TripLiveLocationRepository.java` | live location table. |
| `dto/BookingLocationRequest.java` | optional body of a seat request. |
| `config/GeoDataSeeder.java` | fills the Birzeit campus coordinates if empty. |

Tests `bnsride/src/test/java/com/bns/bnsride/maps/`: `routing/RoutingCoreTest`, `matching/GreedyRouteOptimizerTest`, `matching/GreedyRideMatcherTest`, `matching/TestMatrices`, `tracking/TrackingPolicyTest`, `TripGeoServiceTest`.

Flutter `bns_ride/`

| File | Responsibility |
|---|---|
| `lib/services/location_service.dart` | GPS + permission/disabled/unavailable handling. |
| `lib/services/location_share_service.dart` | driver's live location sharing (one trip at a time, auto-stop). |
| `lib/core/utils/geo.dart` | polyline decoding, bounds, distance/duration formatting. |
| `lib/core/widgets/map_card.dart`, `location_pick_row.dart`, `match_chips.dart` | map inside screens, location field, match facts. |
| `lib/models/maps_models.dart` | lenient models of the new responses. |
| `lib/screens/maps/map_picker_screen.dart` | pick a point on the map. |
| `lib/screens/maps/instant_ride_screen.dart` | passenger Instant Ride ("Ride now"). |
| `lib/screens/maps/live_tracking_screen.dart` | passenger live tracking. |
| `lib/screens/maps/trip_map_panel.dart`, `matching_sheet.dart` | driver map panel and smart matching sheet. |
| `test/maps_utils_test.dart` | unit tests for polyline/format/model parsing. |
| `android/secrets.properties.example`, `ios/Flutter/Secrets.xcconfig.example`, `ios/Podfile` | key templates, CocoaPods platform 15. |

Docs: `docs/GOOGLE_MAPS_INTEGRATION.md` (this file), `docs/db/google_maps_migration.sql`, `README.md`.

## 4. Database changes

Hibernate (`ddl-auto=update`) applies them automatically; `docs/db/google_maps_migration.sql`
shows the exact SQL.

* `trips`: `ride_type`, `origin_latitude`, `origin_longitude`, `destination_latitude`,
  `destination_longitude`, `route_polyline` (TEXT), `route_distance_meters`, `route_duration_seconds`.
* `bookings`: `pickup_latitude`, `pickup_longitude`, `pickup_label`, `dropoff_latitude`,
  `dropoff_longitude`, `dropoff_label`, `requested_pickup_time`.
* `universities`: `latitude`, `longitude` (Birzeit is filled automatically from the coordinates
  the commute feature already used: 31.9582, 35.1809).
* New table `trip_live_locations` (one row per trip, primary key = trip id). Kept apart from
  `trips` on purpose: positions arrive every few seconds, and writing them into `trips` would
  fight with the pessimistic row locks the booking flow takes and could overwrite seat counts.

All new columns are nullable wrappers (`Double`, `Integer`, `String`), so existing rows remain valid
and every reader treats `NULL` as "no map data" (old trips still appear in search, unranked).
Coordinates are validated on the server (`GeoPoint`: finite, in range, not 0,0) and exchanged as
decimal degrees named `...Latitude` / `...Longitude` in both directions.

## 5. New and modified APIs

All new endpoints are under `/api/**`, so the existing JWT filter and `anyRequest().authenticated()`
protect them; `SecurityConfig` and the JWT code were not changed. Errors use the existing
`{"error": "...", "code": "..."}` shape.

| Method & path | Who | What |
|---|---|---|
| `POST /api/trips` *(modified, optional fields)* | driver | `rideType` (`SCHEDULED`/`INSTANT`), `originLatitude/Longitude`, `destinationLatitude/Longitude`, `currentLatitude/Longitude/Accuracy`. Instant: must leave within 30 min, needs current GPS, one active instant ride per driver. Stores the planned road route. |
| `GET /api/trips/search` *(modified, 1 filter)* | user | unchanged, except instant rides are not listed. |
| `POST /api/trips/{id}/book` *(modified, optional body)* | passenger | body `{pickupLatitude, pickupLongitude, pickupLabel, dropoffLatitude, dropoffLongitude, dropoffLabel, requestedPickupTime}`; empty body = old behaviour. Instant rides refused here. |
| `GET /api/universities` *(modified)* | public | appends `latitude`, `longitude`. |
| `GET /api/maps/status` | user | whether the Routes API key is configured / working (no key returned). |
| `POST /api/maps/route` | user | `{originLatitude, originLongitude, destinationLatitude, destinationLongitude, departureTime?}` -> road `distanceMeters`, `durationSeconds`, `polyline`, `estimated`. Rate-limited. |
| `GET /api/rides/scheduled/search?direction&lat&lng[&universityId&date&time]` | passenger | scheduled trips filtered + ranked for a pickup (to uni) / drop-off (from uni) and preferred time: `suitable[]`, `notSuitable[]` (with reasons), `withoutLocation[]` (older trips). |
| `GET /api/rides/instant/search?direction&lat&lng[&destLat&destLng&universityId]` | passenger | instant rides whose driver is online nearby, ranked; includes the driver's road ETA to the pickup. Each item also has `driver` (update 2): `gender`, `verified`, `vehicle` {make, model, year, color, seats} and `approximatePosition` (rounded to ~100 m). The scheduled search gets the same `driver` card without a position. |
| `POST /api/rides/instant/{tripId}/request` | passenger | re-checks the match (409 + reasons if it no longer fits), then creates the request through the existing booking rules. |
| `GET /api/trips/{id}/matching` | trip driver | Greedy Ride Matching over the pending requests: `suggested[]` (score, factors, added time/distance, ETA, explanation), `notSuggested[]` (reasons), current vs proposed route, greedy vs 2-opt durations, the active settings. |
| `GET /api/trips/{id}/route` | driver, accepted passenger | optimized pickup order of the accepted passengers + road polyline + ETAs. A passenger sees only their own stop. |
| `POST /api/trips/{id}/location` | trip driver | `{latitude, longitude, accuracy?, heading?, speed?}`; 409 `TRACKING_NOT_ACTIVE` when the trip is not trackable. Throttled (2 s), inaccurate fixes ignored. |
| `POST /api/trips/{id}/location/stop` | trip driver | pause sharing; the last position is erased at once. |
| `GET /api/trips/{id}/tracking` | driver, accepted passenger | driver position + age/stale flag, route polyline, ETA to my pickup, ETA to destination, stops before mine, next stop, and (update 2) `vehicle` including the plate number. 403 for anyone else. |

The Route Matrix is used internally only; it is not exposed as a public endpoint because every
element is billed.

## 6. Greedy Ride Matching (`GreedyRideMatcher`)

Decides **which** pending requests suit a driver's trip. It never accepts by itself.

1. **Retrieve**: pending requests of the trip (`PENDING`) as candidates, accepted passengers
   (`CONFIRMED`) as committed stops that always stay in the route.
2. **Distance-based pre-filter** (cheap, before any billed call): a request without a map location,
   or whose point is more than `max-route-offset-meters` (2 km) from the driver's planned road
   polyline, is set aside with its reason; at most `max-candidates` (12) closest are compared.
3. **Road times**: one Google *Compute Route Matrix* call for driver start + all stops + destination.
4. **Evaluate** every candidate against the current route: the route optimizer (section 7) builds
   the route with this passenger added; hard constraints then reject it if
   * the pickup is more than `max-farther-than-origin-seconds` farther from the destination than
     the driver's start (travelling backwards), or the drop-off lies beyond the destination;
   * it adds more than `max-detour-seconds` (10 min) or `max-detour-meters` (8 km);
   * the whole trip becomes more than `max-total-detour-seconds` (20 min) longer than the direct route;
   * its pickup window (requested time ± `pickup-tolerance-seconds`, 15 min) cannot be met,
     or for boarding on campus the departure is more than 15 min from the requested time;
   * no seats are left (the existing seat count is respected).
5. **Score** each suitable candidate, every factor normalised to [0,1] (1 = best):

   | factor | formula | default weight |
   |---|---|---|
   | detour time | 1 - added seconds / max detour seconds | 0.35 |
   | route proximity | 1 - offset / max route offset | 0.20 |
   | pickup time | 1 - abs(ETA - requested) / tolerance (1 if no request) | 0.20 |
   | detour distance | 1 - added meters / max detour meters | 0.15 |
   | destination compatibility | share of the driver's direct route the passenger rides along | 0.10 |
   | available seats | seats left after this pickup / total seats | 0.05 |

   `score = sum(weight x factor) / sum(weights)` - weights come from `app.match.weight.*`.
6. **Select** the highest score (ties: smaller detour, then earlier request) if it reaches
   `min-score` (0.15); add it to the route and take one seat.
7. **Recalculate** every remaining candidate against the new route (a passenger near someone just
   selected may now be cheap; others may now break a time window) and repeat until the car is full
   or nothing suitable remains.
8. Every request ends **suggested** (with "Round n: best of k suitable requests, score s, adds x min
   and y km, pickup around hh:mm") or **not suggested** with all the reasons it failed.

Complexity: with *c* candidates and *s* stops, each round evaluates *c* candidates and each
evaluation runs the route optimizer (O(s^3) with 2-opt, tiny because s is a handful of seats);
at most min(c, seats) rounds. **Greedy matching is a heuristic and does not guarantee the globally
best set of passengers.**

Example (real coordinates, offline estimate because Google is not reachable from the build
machine; driver Ramallah centre -> Birzeit campus at 07:40, 3 seats, Omar asked for 07:52):

```
Direct route Ramallah centre -> Birzeit campus: 20 min, 8.7 km (estimated=true)
SELECTED (greedy rounds):
  Omar  score 0.80  +62 s   Round 1: best of 5 suitable request(s) ... pickup around 07:56.
  Nour  score 0.78  +144 s  Round 2: best of 3 suitable request(s) ... pickup around 07:44.
  Lina  score 0.70  +142 s  Round 3: best of 2 suitable request(s) ... pickup around 07:53.
REJECTED:
  Sara  [No seats left: 3 higher-scoring passenger(s) were selected first]
  Yazan [3.7 km from the driver's route (limit 2.0 km), Pickup is farther from the destination than
         the driver's start (24 min vs 21 min by road), Adds 40 min to the trip (limit 10 min), ...]
  Hala  [Adds 11 min to the trip (limit 10 min)]
PROPOSED ROUTE: [Nour, Lina, Omar] -> campus, 26 min 35 s, 9.8 km
```

## 7. Greedy Route Optimization (`GreedyRouteOptimizer`)

Decides the **order** of the stops (separate class from matching).

* Start: the driver's current GPS position for an instant ride or a trip in progress (if the last
  position is younger than `location-max-age-minutes`), otherwise the planned origin at the planned
  departure time.
* Repeatedly choose the next stop with the lowest cost and advance the clock by the road time plus
  `dwell-seconds` (60) per stop:
  `cost = (1 - w) * T(current, s) + w * (T(current, s) + T(s, destination) - T(current, destination))`
  where T are Route Matrix road durations and `w = greedy-detour-weight` (0 = nearest next stop,
  1 = least detour towards the destination; default 0.5).
* Constraints while choosing: a drop-off never before its pickup; a stop whose pickup window would
  be missed is avoided; one-step look-ahead prefers a stop after which every other deadline is still
  reachable. Arriving before a window opens means waiting (counted in the duration).
* Then the destination. The result has the order, per-stop ETAs, total time/distance and whether it
  is feasible (with the reason if not).

Complexity: O(n^2) for n stops. Not guaranteed optimal.

## 8. 2-opt improvement (optional, `app.match.use-two-opt=true`)

After the greedy order, 2-opt tries every reversal of a block of consecutive stops (positions
i..k). A reversal is kept if the route stays feasible (time windows, pickup-before-drop-off) and its
total time is strictly shorter; passes repeat until no reversal helps (max 50 passes). Road times
are not symmetric (one-way streets), so each candidate order is re-timed in full: O(n) per candidate,
O(n^2) candidates per pass, so **O(n^3) per pass**. With a few seats this is microseconds. 2-opt
only reaches a local optimum (no single reversal helps); it does **not** guarantee the global optimum.

The API returns both values (`greedyDurationSeconds`, `finalDurationSeconds`,
`twoOptImprovementSeconds`), and the driver's screens show them. Example with six pickups and no
time windows (same coordinates as above, nearest-next greedy):

```
ORDER, greedy nearest-next only : [Sara, Nour, Lina, Omar, Hala, Yazan] = 5400 s
ORDER, greedy + 2-opt           : [Yazan, Sara, Nour, Lina, Omar, Hala] = 4052 s (6 moves, saved 1348 s)
```

## 9. Live tracking

**Technology choice.** The existing architecture is stateless JWT REST with polling (the chat polls
`GET /api/bookings/{id}/chat?after=`) and FCM for notifications. A WebSocket/STOMP server would add
a second authentication path, and Firebase Realtime Database would add a second data store with
its own security rules. Neither is justified for one position every 5 s per active trip, so live
tracking uses the same pattern as the chat: **REST polling**. FCM is not used to stream positions.

* Driver app: `LocationShareService` listens to the GPS stream (Android: foreground-service
  notification so it keeps working when the app is in the background) and posts the position every
  `driver-update-interval-seconds` (5). It starts on "Start trip" and right after publishing an instant
  ride, can be switched off by the driver at any time, resumes when the driver reopens an active
  trip, and stops by itself on complete/cancel or when the server answers that the trip is no longer
  trackable.
* Server: `TrackingPolicy` decides from the trip and booking status on every request:
  the driver may share while the trip is `IN_PROGRESS` (or an instant ride is `OPEN`/`FULL`);
  a passenger may watch only with a `CONFIRMED` booking on that trip, not marked `NO_SHOW`, while
  the trip is trackable. So tracking stops immediately when a trip is completed, cancelled (driver,
  admin or suspension) or expires, without changing any of those code paths. A cleanup job
  (`cleanup-interval-ms`) deletes positions of ended trips and clears positions that stopped updating.
* Only the trip's driver can post its position (others get 403). Search results never contain
  drivers' coordinates; a passenger sees the route but only their own stop.
* ETAs: from Google *Compute Routes* along the optimized order of the remaining stops, cached per trip
  and refreshed when older than `eta-refresh-seconds` (30) and the driver moved
  `eta-refresh-distance-meters` (200), or after three periods; a new pickup order is adopted only if it
  saves `reorder-min-gain-seconds` (60). Many passengers watching one trip share one calculation.
* Passenger app: `LiveTrackingScreen` polls every `passenger-poll-seconds` (4), moves the driver
  marker, draws the route, shows "Driver arrives in N min", distance, stops before you, arrival time,
  a "last update" warning when stale, and an end message when the trip is over.

## 10. Google Cloud setup

1. Google Cloud Console -> select (or create) the project -> **Billing** must be enabled.
2. **APIs & Services -> Library**, enable: **Maps SDK for Android**, **Maps SDK for iOS**,
   **Routes API**.
3. **APIs & Services -> Credentials**, create **three** keys:
   * **Android key**: Application restriction *Android apps* -> package `com.example.bns_ride` +
     SHA-1 fingerprint (debug: `cd bns_ride/android && ./gradlew signingReport`, or
     `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android`).
     API restriction: *Maps SDK for Android*. Put it in `bns_ride/android/secrets.properties`
     (`MAPS_API_KEY=...`).
   * **iOS key**: Application restriction *iOS apps* -> your bundle id. API restriction: *Maps SDK for iOS*.
     Put it in `bns_ride/ios/Flutter/Secrets.xcconfig` (`MAPS_API_KEY = ...`).
   * **Server key**: Application restriction *IP addresses* (your server's public IP; leave
     unrestricted only while testing on a laptop). API restriction: *Routes API* only. Give it to the
     backend as the environment variable `GOOGLE_ROUTES_API_KEY` (or in the git-ignored
     `application.properties`). Never put it in the Flutter app.
4. Optional: set a daily quota / budget alert. Route Matrix is billed per element; the backend caches
   results (`app.maps.cache-seconds`), caps candidates, rate-limits users, and
   `app.maps.matrix-routing-preference=TRAFFIC_UNAWARE` makes matrix calls cheaper.
5. Check it works: log in, then `GET /api/maps/status` -> `"usingGoogle": true`. If it shows
   `lastError` with *API key not valid* or *not authorized*, fix the key restriction / enabled APIs.

## 11. Running

Backend (`bnsride/`, Java 21, MySQL running):
```bash
cp src/main/resources/application.properties.example src/main/resources/application.properties   # once, then fill it in
export GOOGLE_ROUTES_API_KEY="your-server-key"      # Windows PowerShell: $env:GOOGLE_ROUTES_API_KEY="..."
./mvnw spring-boot:run                               # Windows: mvnw.cmd spring-boot:run
./mvnw test                                          # unit tests (contextLoads needs the MySQL database)
```

Flutter (`bns_ride/`):
```bash
cp android/secrets.properties.example android/secrets.properties     # put the Android key in it
cp ios/Flutter/Secrets.xcconfig.example ios/Flutter/Secrets.xcconfig # iOS only
flutter pub get
flutter analyze
flutter test
flutter run            # emulator: the API base URL stays http://10.0.2.2:8081/api (unchanged)
```
On the Android emulator set a location with *Extended controls -> Location* (otherwise GPS has no fix).
On iOS run `cd ios && pod install` once after `flutter pub get`.

OCR service: unchanged (`ocr_service/`).

## 12. Tests that were run, and their results

The build machine used for this change could not reach Maven Central, pub.dev or Google
(network policy), so the full Maven and Flutter builds could **not** be run there. What was run:

| Check | Result |
|---|---|
| `javac -Xlint:all` of all 69 changed/new backend source files plus the existing controllers and commute package that use them, against minimal stand-ins of the Spring/JPA/Jackson APIs they call | **compiled, 0 errors, 0 warnings** |
| New JUnit tests (`RoutingCoreTest` 7, `GreedyRouteOptimizerTest` 7, `GreedyRideMatcherTest` 10, `TrackingPolicyTest` 3, `TripGeoServiceTest` 4), executed with a minimal JUnit-compatible runner | **31 / 31 passed** |
| Existing commute `MatchingTest` (4) - regression | **4 / 4 passed** |
| Existing `CommuteBookingTest` logic (full trip / duplicate request -> no write, no notification) re-run with hand-written fakes instead of Mockito, plus a valid request through the unchanged 3-argument `requestSeat` | **passed** |
| Dart syntax of all 67 `lib/` files + the new test, with the tree-sitter Dart parser (the original 55 files also parse cleanly) | **0 syntax errors** |
| Every relative import and every `ApiService` / `LocationService` / `LocationShareService` member used exists | **OK** |
| Diff against the original ZIP: no file deleted; every replaced original line is a one-line extension (an added parameter/field) | **OK** |

**Not executed** (needs your machine, a database, the API keys or a phone): `./mvnw test` with
the real Spring context, `flutter analyze` / `flutter test` / `flutter build`, real calls to the
Google Routes API, map rendering, GPS on a device, and end-to-end runs of the regression list
(registration, OTP, login, documents/OCR, trips, bookings, chat, notifications, ratings, admin).
Suggested manual checklist:

1. Existing flows still work exactly as before (create a scheduled trip without touching the map,
   search without a pin, request, accept, start, complete, rate, chat, admin dashboard).
2. Create a scheduled trip with a pin -> trip card shows road km/min; `GET /api/maps/status`.
3. Passenger: Find a trip -> pin pickup + time -> ranked list with detour/pickup time -> request -> the
   driver sees the pickup marker.
4. Driver: Smart matching with 2-3 requests -> suggestions and reasons -> Accept suggested.
5. Instant: driver "Instant (now)" -> passenger "Ride now" -> sees driver ETA -> request -> accept.
6. Start trip -> passenger "Track driver live" -> marker moves (emulator: route playback) ->
   complete -> passenger sees "Live tracking has ended"; a non-passenger gets 403.
7. GPS off / permission denied on both screens -> clear message + Settings button.

## 13. Limitations and manual configuration

* **Instant Ride was newly added** (it was not in the code), as described in section 0.
* Passenger-side search estimates the detour against the driver's direct route (one cheap matrix
  call for all trips); other accepted passengers' stops are taken into account by the driver-side
  Greedy matcher and the pickup-order optimizer. This keeps search cost low.
* Only Birzeit has stored campus coordinates; for other universities the driver pins the campus on
  the map when creating a trip (or set them once with the SQL in `docs/db`).
* Without a Routes API key (or when Google fails) the backend falls back to straight-line x 1.35
  estimates and **labels them "approximate"** in every response and screen.
* iOS: location is used while the app is open (no background mode configured). Android keeps sharing
  in the background through a foreground-service notification. iOS was not built here.
* The driver's position is only sent while the app process is alive; if the phone kills the app the
  passenger sees "last update N min ago" until the driver reopens the trip (sharing resumes).
* Rate limits and caches are in memory (fine for one server).
* `BnsrideApplicationTests.contextLoads` (existing) needs the MySQL database to be running.
* Secrets: `application.properties`, `android/secrets.properties` and `ios/Flutter/Secrets.xcconfig`
  are git-ignored. Restrict every key as in section 10.

## 14. Update 2: booking modes, Instant Booking as in the presentation, weekly timetable location

Built on the team's updated version (their Gradle/AGP/Kotlin upgrades, `analysis_options.yaml`
and keys were kept as they were). Again only additions; nothing existing was removed.

**Two booking modes instead of opening straight on pre-booking** (presentation, system flow:
"Booking mode? Instant / Pre-booking")

* After login, a Birzeit student with no weekly timetable used to be sent straight into the
  timetable editor. The app now shows a start screen with two choices: **Instant** (passenger:
  *Ride now*; driver: *Go online now*) or **Pre-booking (scheduled)**, which opens the existing
  weekly timetable editor unchanged. "Not now" opens the home screen.
* The passenger **Search** tab is now *Book a ride* with the same two choices: *Ride now*
  (Instant booking) or *Reserve a scheduled trip* (the existing scheduled search screen).
* Driver *Create New Trip* first asks **Instant trip (leave now)** or **Scheduled trip**, and
  the create-trip form opens in that mode (the Scheduled/Instant switch is still there).

**Instant Booking** (presentation slide 9: "searches nearby available drivers using current GPS
location, destination, and direction, then displays ETA, vehicle info, and rating"; slide 16:
"nearby drivers with distance, ETA, rating" and "a single tap sends a booking request")

* Each nearby driver is shown as a card: name, car (make, model, year, colour from the approved
  vehicle licence), *Female* / *Verified* badges, rating, then seats left, distance, ETA and
  detour, and one **Request ride** button. The map shows "N drivers nearby" and their approximate
  positions. A *Female drivers only* filter matches the flow chart's "Filter female-only ride?".
* The vehicle comes from the existing document verification (`driver_documents`, status
  `APPROVED`, not expired); verification itself is unchanged. The plate number is not sent in
  search results; it is added to live tracking for the accepted passenger ("Look for: Toyota
  Corolla · Red · plate").
* The estimated fare from the presentation is **not** shown: the project has no fare rules or
  price field yet, and inventing prices was out of scope.

**Weekly timetable: "No recent location" and no map**

* Cause: the *Use nearby public stop* button asked Android only for a *last known* position
  younger than 5 minutes (`MainActivity.locate`). On an emulator, or a phone where no app used
  GPS recently, there is none, so it always answered "No recent location".
* Fix: the button now gets a fresh GPS fix with `geolocator` (permission request, GPS-off and
  denied cases with a Settings button, 15 s timeout, last-known fallback) and only falls back to
  the old native lookup. It also works on iOS now.
* A map of the public meeting points was added under "Preferred public meeting point": tap a
  marker to choose it; your position is shown after using the button. A position more than 40 km
  from every stop (typical for the Android emulator, which defaults to California) does not
  change the chosen stop and explains how to set the emulator location.

**Instant ride refused with "Departure time must be in the future"**

* Cause: the app sent the departure as the phone's local time without a time zone. An emulator
  left on UTC is 2 hours behind Palestine, so "in 30 minutes" on the phone was 90 minutes in the
  past for the server.
* Fix: the app now also sends `leaveInMinutes` for instant rides, and the server sets the
  departure to its own "now + N minutes" (`TripGeoService.applyInstantDeparture`, one call added in
  `TripController.create`). Scheduled rides are unchanged. The create-trip screen also warns, and
  refuses an instant ride, when the start is more than 200 km from the destination (the emulator's
  default California location).
* Still set the emulator's time zone to Jerusalem (Settings -> System -> Date & time), because
  other screens compare trip times with the phone's clock.

**Map picker:** tapping (or long-pressing) a spot now moves the pin there, besides dragging the map
under the pin, and the chosen coordinates are shown under the map (`map_picker_screen.dart`).

**Files**

* New: `bnsride/.../maps/DriverCardService.java`, test `maps/DriverCardServiceTest.java`;
  `bns_ride/lib/screens/trips/booking_mode_screen.dart`, `lib/core/widgets/driver_offer_card.dart`,
  test `test/instant_booking_models_test.dart`.
* Modified (additions): `maps/MapsViews.java` (`VehicleView`, `DriverCardView`, `driver` on
  search items, `vehicle` on tracking; old constructors kept), `controller/RideSearchController.java`,
  `controller/TripMapsController.java`, `controller/TripController.java` (one line),
  `dto/CreateTripRequest.java` (`leaveInMinutes`), `maps/TripGeoService.java`;
  `lib/services/api_service.dart` (`leaveInMinutes`), `lib/screens/home/home_screen.dart`,
  `lib/screens/commute/commute_screen.dart`, `lib/screens/maps/instant_ride_screen.dart`,
  `lib/screens/maps/live_tracking_screen.dart`, `lib/screens/trips/create_trip_screen.dart`
  (`initialRideType`), `lib/screens/trips/search_trips_screen.dart` (car next to the driver),
  `lib/models/maps_models.dart` (`VehicleInfo`, `DriverCard`).
* No database change.

**Checks run for update 2:** `javac -Xlint:all` of the backend files (0 errors); JUnit tests
including the 4 new `DriverCardServiceTest` tests, the instant departure test and the existing
commute tests: **41 / 41 passed**; Dart syntax of all 70 `lib/` files: 0 errors. As before, `flutter analyze` and a device
run could not be done on the build machine.

**To try it:** log in as a Birzeit student without a timetable -> choose *Ride now*. With a
second account (driver with approved documents) choose *Go online now* first. On the emulator set
a Birzeit location in *Extended controls -> Location* for both, otherwise the driver is
"too far away".
