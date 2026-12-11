# Hazards

Drivers report hazards on the road: police, speed cameras, accidents, flooding, traffic, road
closures, blocked lanes and road hazards (roadwork, potholes, fallen trees). They vote on whether
each one is still there. The SDK reads, reports and votes through the Remaply Platform API
(`/v1/hazards`), and warns about hazards on the route during navigation.

Your API key needs the **`hazards`** scope to read hazards, and **`hazards_write`** to report and
vote. Ask for them in Remaply Console. Without `hazards`, navigation and maps carry on without
hazards and show no error.

## On the map and in navigation (Android and iOS)

The navigation screen shows hazards by itself:
- pins for hazards on the route ahead, with Remaply's badge for each type;
- a warning card under the maneuver banner, with "Still there / Not there" buttons (not for speed
  cameras);
- a report button that opens the report picker. The picker shows big tiles, a subtype step for
  traffic and hazards, and a confirm step for speed cameras;
- a details card when a pin is tapped.

Turn parts off with `hazards = false` / `hazards: false`, or `hazardReporting = false`.
`onHazardReported` tells you when the user reported one.

```kotlin
// Android
RemaplyNavigationView(destination, onExit = { ... }, hazardReporting = true, onHazardReported = { hazard -> ... })

// A browse map with hazards: keep the controller to add or update hazards.
val hazards = rememberHazardMapController()
RemaplyMap(hazards = hazards, onHazardClick = { selected = it })
```

```swift
// iOS
RemaplyNavigationView(destination: destination, hazardReporting: true, onExit: { ... }, onHazardReported: { hazard in ... })

@StateObject private var hazards = HazardMapModel()
RemaplyMapView(hazards: hazards, onHazardTap: { selected = $0 })
```

To build your own screens, use these pieces:
- **`HazardReportPicker`:** the tiles and steps; you send the report.
- **`HazardDetailCard`:** what, when, how many confirmed, and the vote buttons.
- **The badges:** `hazardIconRes(type, subtype)` / `Hazard.iconRes` on Android, and
  `hazardIcon(type:subtype:)` / `Hazard.icon` on iOS.

Unconfirmed partner reports are drawn faded.

## Read, report, vote

```kotlin
val near = Remaply.hazards.nearby(LatLon(-18.1416, 178.4419), radiusKm = 5.0)

val pothole = Remaply.hazards.report(
    HazardType.HAZARD, HazardSubtype.POTHOLE,
    location = here, headingDeg = course,
)

val counts = Remaply.hazards.vote(pothole.id, HazardVote.STILL_THERE)
```

Swift: `Remaply.shared.hazards`, with the same calls as `async` functions.

- `HazardType.TRAFFIC` and `HazardType.HAZARD` need a subtype (`type.subtypes`); the other types
  take none.
- The server decides how long a report lasts: speed cameras are permanent, standstill traffic
  lasts an hour, everything else a day.
- Errors are `RemaplyApiException`. `hazardErrorMessage(error)` turns one into copy for the user,
  for example `too_many_reports`: a device can report 10 hazards an hour.

### Who reported it

By default requests are anonymous. The SDK keeps a random device ID across launches (stored in
`SharedPreferences` or `NSUserDefaults`) so a device keeps its votes. To keep votes made before,
with your own ID, set `Remaply.hazards.deviceId` (8 to 128 characters).

Apps with their own sign-in can tie reports to the user: set a `UserTokenProvider` that returns the
user's session token. The SDK asks for it before each hazards request, so return a fresh one. It is
sent in `X-Remaply-User-Token` with hazards requests only. Only sign-in services Remaply trusts are
accepted.

```kotlin
Remaply.hazards.userTokenProvider = UserTokenProvider { auth.currentSessionToken() }
```

### Partner reports

Reports made with your key are **partner** reports (`hazard.isFromPartner`). Other drivers only see
one once it's **confirmed**: a driver votes it is still there, or another source reports the same
type within about 150 m and 30 minutes. `nearby(includeUnconfirmed = true)` also returns unconfirmed
ones, with `confirmed == false`, so you can ask drivers passing by.

## During navigation

`Remaply.createNavigator()` looks for hazards by itself: 5 km around the driver, again after 300 m
of driving or every 2 minutes. A failed request keeps the hazards it already has.

```kotlin
navigator.state.value.hazardsAhead   // List<HazardAhead>: on the route ahead, nearest first
navigator.state.value.hazardAlert    // the last warning, until the driver passes the hazard
navigator.hazardListener = { alert -> showBanner(alert) }
```

- Hazards more than 75 m from the route are on another road and are left out. A hazard stays in
  `hazardsAhead` until the driver is 80 m past it.
- Warnings: speed cameras at 200, 100 and 50 m; other hazards once, at 500 m; traffic never (it
  shows on the map). Each is spoken through `speechListener`, for example "Speed camera in 200
  metres" or "Police reported ahead", unless `speaksHazards = false` or the navigator is muted.
- `showsHazards = false` turns hazards off for the session.
- After the user reports or votes, call `navigator.updateHazard(id, hazard)` to show it at once.

## On a browse map

`Remaply.createHazardMapController()` fetches hazards for what the map shows. Call
`onCameraIdle(center, zoom, visibleRadiusKm)` when the camera stops, call `start()` and `stop()`
when the map is shown and hidden, and draw `state.hazards` while `state.isVisible`.

It only asks the API when needed:
- nothing is fetched below zoom 12;
- each fetch covers 1.5× the screen, reused for a minute while the camera stays inside it;
- one request at a time;
- camera stops are debounced.

Traffic is left out, because it belongs on a route. `addOwn(hazard)` shows a hazard the user just
reported.

## Before picking a route

`RouteHazards.summary(route, hazards)` gives "Police reported on this route" for the most important
hazard within 30 m of a route, or null. `RouteHazards.onRoute(route, hazards)` gives them all, most
important first. Speed cameras are not counted.
