# Changelog

All notable changes to the Remaply Maps SDK. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the SDK uses
[semantic versioning](https://semver.org).

## [Unreleased]

### Added

- Hazards in the shared core (MAP-562). Drivers' reports of police, speed
  cameras, accidents, flooding, traffic, road closures, blocked lanes and road hazards, served by
  the Platform API's `/v1/hazards`. See [docs/hazards.md](docs/hazards.md).
  - `Remaply.hazards`: `nearby`, `report` and `vote`. The device ID is kept across launches, and
    `userTokenProvider` ties reports to your app's signed-in user.
  - The navigator fetches hazards around the driver and puts the ones on the route ahead in
    `NavigationState.hazardsAhead`. It warns about speed cameras at 200, 100 and 50 m and other
    hazards at 500 m, through `hazardListener` and speech (`speaksHazards`). `showsHazards`
    turns hazards off. Without the `hazards` scope, navigation carries on without them.
  - `Remaply.createHazardMapController()`: hazards for a browse map, fetched only when the
    camera needs them.
  - `RouteHazards.summary`: "Police reported on this route", for route pickers.
- `RemaplyClient` can POST JSON, and can send headers on a single request.
- Hazards on Android and iOS (MAP-563, MAP-564), with Remaply's badge for each type.
  - Navigation: pins for hazards ahead, a warning card with "Still there / Not there", a report
    button with the report picker (speed cameras ask to confirm), and a details card for a tapped
    pin. `hazards` and `hazardReporting` turn them off; `onHazardReported` reports back.
  - Browse map: `RemaplyMap(hazards = rememberHazardMapController(), onHazardClick = ...)` and
    `RemaplyMapView(hazards: HazardMapModel(), onHazardTap: ...)`.
  - Public building blocks: `HazardReportPicker`, `HazardDetailCard`, and the hazard badges.
  - Samples: hazards on the map with votes. The samples can now point at another API with
    `REMAPLY_API_BASE_URL` (`local.properties` / `Secrets.xcconfig`) for development; on Android a
    debug-only network config allows HTTP to `10.0.2.2` and `localhost`.

## [0.7.1] - 2026-12-10

### Fixed

- Android and iOS: turn-by-turn no longer jumps around with real, noisy GPS (MAP-555). The route
  tracker leaves out fixes that are out of order, rougher than 100 m, or further from the last good
  fix than a car could go. It moves progress to another part of the route only when 3 fixes in a
  row agree. While off the route, the step, distance and time left stay where the user left it.
  A GPS that keeps saying the same thing is still followed after 5 fixes. `RouteTracker` has a
  new `lastGoodFix`, and the navigator uses only accepted fixes for the puck, speed and reroutes.

## [web-0.6.1] - 2026-12-09

### Fixed

- Web: `RoutePreview` now draws the routes and their From and To even when `set()` is called while
  map tiles are loading, as just after the map moves. It used to wait for MapLibre's
  `isStyleLoaded()`, which is false while tiles load, and never tried again, so the routes often
  didn't appear. It now waits only while the style itself is loading, as `StepPreview` does.

## [0.7.0] - 2026-12-09

### Added

Android, iOS and React Native: the four direction options, the same on every platform (MAP-546).
Every Remaply app offers **Drive** (`car`), **Motorcycle** (`motorcycle`), **Walk** (`foot`) and
**Cycle** (`bicycle`), in that order, with Drive first; the list now lives in the SDK. See
[Direction options](docs/search-and-directions.md#direction-options).

- Kotlin core: `TravelProfile.options`, `TravelProfile.DEFAULT`, `TravelProfile.fromWire` and
  `isOption`.
- Android: `TravelProfilePicker`, a Compose row of the four options with icons and labels, and the
  public `TravelProfile.icon`.
- iOS: `TravelProfile.options`, `TravelProfile.default`, `systemImage` (an SF Symbol) and
  `TravelProfilePicker`, a SwiftUI segmented row.
- React Native: `TRAVEL_PROFILES`, `DEFAULT_TRAVEL_PROFILE` and `TravelOption`, as in the web
  package.

### Changed

- The navigation panel says "Simulated trip" instead of "Simulated drive", as a simulated trip can
  be a walk or a ride (Android and iOS).
- The samples pick the direction option before Navigate and Simulate.

### Deprecated

- `TravelProfile.shown` (Kotlin): use `TravelProfile.options`.

## [web-0.6.0] - 2026-12-09

### Added

The four direction options of every Remaply app (MAP-546): Drive, Motorcycle, Walk and Cycle, the same
list as the native SDKs and React Native. See
[Direction options](docs/search-and-directions.md#direction-options).

- Web: each `TRAVEL_PROFILES` entry has an `icon` (a Material Symbols name);
  `DEFAULT_TRAVEL_PROFILE` and `TravelOption`.

## [0.6.1] - 2026-12-08

### Changed

Android, iOS and React Native (MAP-538):

- **The puck glides** between location fixes instead of jumping once a second, and the follow camera
  glides with it, so while navigating the puck stays still on screen and the map moves smoothly under
  it. The same for the dot of `showUserLocation`. It still jumps to a fix more than 100 m away (a
  reroute). `PuckAnimator` does this, for apps that drive MapLibre themselves.
- **A 3D-looking puck.** The navigation arrow and the location dot look raised from the map, with a
  shadow, a shaded rim and a lit disc, and the arrow is a ridged chevron. At the navigation tilt the
  puck faces the screen instead of lying flat on the road (`icon-pitch-alignment: viewport`).

### Added

- `PuckAnimator` (core) and `PuckImages` (Android and iOS): the gliding and the puck images, for apps
  that draw the user on their own MapLibre map. See [How the puck moves](docs/navigation.md#how-the-puck-moves).

## [0.6.0] - 2026-12-07

### Added

Android, iOS and React Native (MAP-530); the web package has the same in web-0.5.0:

- **Area outlines.** Search a province or an island and show its boundary on the map, as in Remaply's
  web app: `areaOutlineId` on the map views, and `setAreaOutline` for your own MapLibre map.
  `areaOutline()` gives the box to fit the area on screen, in one piece across the antimeridian
  (Taveuni). `isArea` tells an area from a place.
- **Suggestions while typing**, from `/v1/autocomplete`: categories ("Pharmacy in Labasa") and places,
  with the matching text to show in bold. `autocomplete()`; `createSearchController(limit, suggestions =
  true)` with `pick()` and `submit()` on Android and iOS; `useAutocomplete()` in React Native. The API
  key needs the new **`autocomplete`** scope.
- **Search in an area**: `nearbyInArea()` (Swift: `nearby(inArea:categories:)`), and `area`,
  `categories`, `radiusM` and `country` filters for text search (`SearchFilter` on Android and iOS).
- `categories()`: every category code with its name, and the other names the API takes.

Fitting an area, search in an area and `categories()` need a Remaply API with `/v1/areas/{id}/outline`
and `/v1/categories`. On an older one `areaOutline()` gives null; the outline itself is still drawn.

### Changed

- Nearby search takes a radius of up to 150 km (was 5 km) and up to 50 results (was 20). The defaults
  are the same. `SearchController` looks for a category within 20 km of the map centre (was 5 km), as
  the web app.
- A missing API key scope is named in the message: `geocode` for nearby search, not `search`.

## [web-0.5.0] - 2026-12-07

### Added

- Web: **area outlines** (MAP-530). `RemaplyMap.setAreaOutline(id)`, or `setAreaOutline(map, id)` on your
  own MapLibre map, draws the boundary of a province or an island. `areaOutline()` and
  `outlineBounds()` give the box to fit it on screen; `isArea()` tells an area from a place.
- Web: **suggestions while typing**: `autocomplete()` and `splitHighlight()`. The API key needs the new
  **`autocomplete`** scope.
- Web: `nearbyInArea()`, `categories()`, and `area`, `categories`, `radiusM` and `country` for `search()`.

Fitting an area, search in an area and `categories()` need a Remaply API with `/v1/areas/{id}/outline`
and `/v1/categories`. On an older one `areaOutline()` gives null; the outline itself is still drawn.

### Changed

- Web: `nearby()` takes a radius of up to 150 km and up to 50 results. The defaults are the same.
- Web: `searchErrorMessage(error, scope)` names the missing API key scope.

## [web-0.4.0] - 2026-12-03

### Added

- Web: **3D buildings in the turn-by-turn preview** (MAP-523). While
  `StepPreview` / `RemaplyMap.previewSteps()` steps through a route, buildings stand up to their
  height under the tilted camera, as in the Android and iOS apps while driving; flat again on exit.
  `buildings3D: false` keeps the preview flat.
- Web: `loadStyle()` adds the style's hidden navigation layers, as the mobile style loader: buildings
  in 3D (`fill-extrusion` from `height_m`, `num_floors`, `min_floors`; the style's building colour at
  85% opacity, under the labels), and buildings and building numbers one zoom level earlier.
  `setNavigationMode(map, on)` switches them; `configure({ navigationBuildings3D: false })` keeps
  buildings flat in it.

## [web-0.3.0] - 2026-12-03

### Added

- Web: **turn-by-turn preview** (MAP-522). Step through a route's turns before setting off, as the
  Preview in the Android and iOS route planner. `RemaplyMap.previewSteps(route)`, or `StepPreview`
  on any MapLibre map, flies the camera to each turn (zoom 16.5, tilted 45°, facing the direction
  of travel), marks the turn on the route, and shows a panel with the turn's icon, instruction,
  length ("for 400 m"), progress (`n / total`), Back, Next (Arrived on the last step) and Exit
  preview, which returns the camera to where it was. Arrow keys and Escape work too. Light, dark
  or the system's theme. A ferry crossing is framed whole, flat and north up. `panel: false` and
  `onChange` for apps that draw their own panel.
- Web: `previewSteps()`, `bearingAlong()`, `bearingBetween()`, `maneuverIconSvg()`,
  `STEP_PREVIEW_ZOOM`, `STEP_PREVIEW_PITCH`, `STEP_PREVIEW_COLORS`.

It is a preview only: no location tracking, voice or re-routing on the web.

## [0.5.0] - 2026-12-02

### Added

- **Navigation in the background** (Android, iOS, React Native): `RemaplyNavigationView` keeps
  guiding while the app is in the background (screen locked, another app open), with voice and
  rerouting. On by default; `backgroundNavigation = false` turns it off. Location permission while
  using the app is enough.
  - Android: a `location` foreground service, declared in the SDK's manifest, with a notification
    showing the next turn and an *End* action. The screen also asks for the notification permission
    on Android 13+. A trip survives the activity being recreated (rotation) when the app shows the
    navigation screen again.
  - iOS: background location while a trip is on, when the app has `location` (and `audio`, for the
    voice while locked) in `UIBackgroundModes`. Without them, guidance pauses in the background as
    before.
  - React Native: the `backgroundNavigation` prop; the Expo plugin adds the iOS background modes
    (`backgroundNavigation: false` in its options to leave them out).
- Voice instructions lower other audio (music, podcasts) while they speak, and bring it back up
  after, on both platforms.

## [web-0.2.0] - 2026-12-01

### Added

- Web: **route preview** for planning routes. `RoutePreview` draws routes on any MapLibre map showing
  the Remaply style: the chosen route blue (`#1A73E8`, as in the Android and iOS SDKs),
  alternatives grey behind it, under the map's labels; the start and destination as labelled
  markers ("From: …", "To: …") with a dotted link to where the route meets the road. It survives
  style changes. `routePreviewGeoJson()` gives the same as GeoJSON; `ROUTE_COLORS` the colours.
- Web: `RemaplyMap.setRouteEnds(from, to)`; `RemaplyMap.setRoutes()` now draws through `RoutePreview`.

## [web-0.1.0] - 2026-12-01

### Added

- **Web package `@remaply/maps` 0.1.0** (in `web/`), for websites, on MapLibre GL JS 5 or 6: the
  Remaply map (`RemaplyMap`, or `loadStyle()` + `transformRequest` for your own MapLibre map) with
  markers, routes and camera control; `search()` and `nearby()`; `route()` with alternatives, stops
  and steps; `configure()` for the API key. Same API, style preparation and security rules as the
  Android and iOS SDKs: the key goes only to the API's exact origin over HTTPS, secret keys are never
  sent, responses over 8 MB are refused. Sample in `samples/web`.

## [0.4.0] - 2026-12-01

### Added

- **React Native package `@remaply/maps-react-native` 0.4.0** (in `react-native/`), for React Native
  0.76 and later on the New Architecture (Fabric, TurboModules) and the old one, and Expo through a
  config plugin: `RemaplyMapView` (the native map, with markers, routes, the user's position, camera
  commands and events), `search()`, `nearby()`, `reverseGeocode()`, `route()`, the hooks
  `useSearch()` and `useDirections()`, and `RemaplyNavigationView` (the native navigation screen) with
  progress, rerouting and arrival events. The iOS pod builds the SDK from source with the released
  `RemaplyCore.xcframework` (downloaded and checked against its SHA-256), so nothing is published to
  CocoaPods trunk. Sample in `samples/react-native`; guides in
  `docs/getting-started-react-native.md` and `docs/react-native.md`.
- `RemaplyNavigationView` (Android and iOS) takes `onStateChange`, called with each change of the
  navigation session (progress, rerouting, arrival), for apps that show or record it outside the
  screen.
- iOS: `RemaplyMapView(initialCamera:)`, where the map opens, as on Android.
- Android: `RemaplyMapAndroidView` and `RemaplyNavigationAndroidView`, the map and the navigation
  screen as classic Android views, for apps and frameworks that do not use Compose (XML layouts,
  Java, React Native).

## [0.3.0] - 2026-11-30

### Security

- The API key is sent only to the API's exact origin (scheme, host and port), never over plain
  `http://` or to another port of the same host. This applies to the SDK's own requests and to the
  map's tile, sprite and glyph requests on Android and iOS.
- `configure(apiKey, apiBaseUrl)` rejects any URL that is not `https://` (`http://` only on
  localhost, `127.0.0.1` and the Android emulator's `10.0.2.2`).
- Secret keys (`rmp_sk_...`) are never sent. Requests fail with the new error code
  `secret_api_key`, and `Remaply.isConfigured` is false.
- Responses larger than 8 MB are refused (`response_too_large`), so a broken or hostile
  `mapStyleUrl` cannot exhaust memory.
- iOS: the package ships a privacy manifest (`PrivacyInfo.xcprivacy`) declaring precise location and
  search history, used for app functionality only, never for tracking.

### Changed

- `Remaply.mapRequestHeaders` and `Remaply.mapRequestHost` are internal plumbing for the map views,
  now behind the `@InternalRemaplyApi` opt-in (Kotlin). `mapRequestHost` is deprecated in favour of
  `isMapRequestToApi(url)`, which also checks the scheme and port.

## [0.2.0] - 2026-11-28

### Added

- 3D buildings while navigating. Navigation mode (`RemaplyMap(navigating = true)`,
  `RemaplyMapView(navigating:)`, or `setNavigationLabels(true)` on your own MapLibre map) shows the
  buildings raised to their height under the tilted camera, in the style's building colour. Height
  from the tiles' `height_m`, else `num_floors` at 3 m a floor, else 6 m; `min_floors` raises the
  base. The map outside navigation stays flat.
- `Remaply.navigationBuildings3D` (default true): false keeps buildings flat while navigating.
- `MapSettings.BUILDING_FLOOR_HEIGHT_M`, `BUILDING_DEFAULT_HEIGHT_M`, `BUILDING_3D_COLOR` and
  `BUILDING_3D_OPACITY`.

### Changed

- The navigation copy of the building layer is a `fill-extrusion` placed under the first label
  layer (above the roads) instead of a flat copy next to the building layer. Apps that draw their
  own route line should put it under the first label layer too, so it stays on top of the buildings.

## [0.1.2] - 2026-11-27

### Added

- `Remaply.buildingMinZoom` and `Remaply.addressNumberMinZoom`: the zoom from which the map shows
  buildings and building numbers. Both default to 15, the first zoom the tiles have them in, so they
  show when the map opens. Null keeps the tiles' own zooms (17 and 18).

### Changed

- The map opens at zoom 15 over Suva (`MapSettings.initialCamera`), with buildings and numbers.

## [0.1.1] - 2026-11-27

### Added

- `NavigationCamera`: the standard navigation camera for every app on the Remaply map (zoom 17 in
  town, 16 from 60 km/h, 15.5 from 90 km/h; tilt 50°; puck low on the screen), with
  `visibleLayers` for navigation mode.
- `Style.setNavigationLabels` (Android) and `MLNStyle.setNavigationLabels` (iOS), for apps that
  drive MapLibre themselves: buildings and building numbers at the navigation camera's zoom.
- `MapPuck.speedMps`. `RemaplyNavigator` fills it, and the follow camera zooms out with it.

### Changed

- The style loader also adds a navigation copy of the building layers, so buildings stay visible
  when the navigation camera zooms out at speed.

### Fixed

- iOS: the map style never loaded when the style's host serves its own fonts. The font check read
  a binary glyph file as text, which throws on Kotlin/Native.

## [0.1.0] - 2026-11-26

First release, for Android (Jetpack Compose) and iOS (SwiftUI).

### Added

- `RemaplyMap` / `RemaplyMapView`: the Remaply map with markers, route lines, the user's position,
  camera focus and follow, and building numbers while navigating.
- `RemaplyNavigationView`: a complete turn-by-turn screen to a destination or along a route, with a
  maneuver banner and the turn after it, voice instructions, follow camera, speed, rerouting, stops,
  arrival, and simulated drives.
- Search (`Remaply.search`, `RemaplySDK.search`), nearby search, and a debounced `SearchController`.
- Directions (`Remaply.directions`, `RemaplySDK.routes`) with alternatives, stops and steps, and a
  `DirectionsController`.
- `RemaplyNavigator`: the navigation engine on its own, for custom UIs.
- The API key read from `REMAPLY_API_KEY` (Android manifest placeholder; iOS Info.plist or
  environment), and app identity headers for keys restricted to apps.
