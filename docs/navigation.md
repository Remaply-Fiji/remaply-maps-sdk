# Navigation

## The navigation screen

`RemaplyNavigationView` is a complete turn-by-turn screen:

- a banner with the distance and road of the next turn, and the turn after it ("Then ↰ turn left in
  600 m");
- spoken instructions ("In 400 meters, turn right onto Milverton Road."), with a mute button;
- a camera that follows the user, tilted and turned along the road, with building numbers; moving the
  map shows a *Re-center* button;
- the current speed;
- automatic rerouting when the user leaves the route;
- stops on the way, and an arrival card;
- a sheet with the time left, distance and arrival time; its handle shows the list of turns ahead.

It keeps the screen on while shown.

### To a destination

```kotlin
// Android
RemaplyNavigationView(
    destination = Waypoint("CWM Hospital", LatLon(-18.1351, 178.4351)),
    profile = TravelProfile.CAR,
    onExit = { /* the user closed it */ },
    onArrive = { /* optional */ },
)
```

```swift
// iOS
RemaplyNavigationView(
    destination: Waypoint(name: "CWM Hospital", coordinate: hospital),
    profile: .car,
    onExit: { navigating = false },
    onArrive: { /* optional */ }
)
```

It asks for location permission if needed, waits for the first position, routes from there and
starts. If something fails (no permission, no route), it says so with *Try again* and *Close*.

### Along a route you picked

To navigate one of the alternatives you showed, pass it with its waypoints (the start, then the stops
and destination):

```kotlin
RemaplyNavigationView(route = routes[picked], waypoints = listOf(Waypoint("Start", start), destination), onExit = { ... })
```

```swift
RemaplyNavigationView(route: routes[picked], waypoints: [Waypoint(name: "Start", coordinate: start), destination], onExit: { ... })
```

### Simulation

`simulate = true` drives the route by itself, at the speeds the route expects, instead of following
GPS: for demos, screenshots and testing on emulators and simulators. With an `origin`, a simulated
drive needs no location permission at all:

```kotlin
RemaplyNavigationView(destination = destination, origin = LatLon(-18.1416, 178.4419), simulate = true, onExit = { ... })
```

The sheet shows *SIMULATED DRIVE* meanwhile.

### Presenting it

The view fills the space it gets. Show it full screen:

- Compose: a destination in your navigation graph, or in place of your screen's content.
- SwiftUI: `.fullScreenCover`.

Back (Android), the X button and *Done* after arriving all call `onExit`; remove the view then.

### Background

Guidance carries on while the app is in the background: the screen locked, another app open, an
incoming call. The voice keeps saying the turns, the route updates, and rerouting works. Location
permission *while using the app* is enough, as navigation starts in the foreground; the SDK never
asks for *Always*.

**Android.** A foreground service keeps the trip going, with a notification showing the next turn
and the time and distance left. Tapping it opens the app; *End* ends the trip and closes the screen
(as `onExit`). The SDK's manifest declares the service and its permissions
(`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS`), so there is nothing to
add. On Android 13 and later the screen asks to show notifications along with location; without it,
navigation still works and Android lists the trip in its task manager instead.

Google Play asks apps that use a `location` foreground service to declare it in Play Console
(*App content → Foreground service permissions*), with a short video of navigation. If your app
does not navigate in the background, remove them in your manifest:

```xml
<manifest xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION" tools:node="remove" />
    <application>
        <service android:name="com.remaply.maps.compose.NavigationService" tools:node="remove" />
    </application>
</manifest>
```

and pass `backgroundNavigation = false`.

**iOS.** Add `location` and `audio` to `UIBackgroundModes` in Info.plist (in Xcode: *Signing &
Capabilities → Background Modes → Location updates* and *Audio, AirPlay, and Picture in Picture*):

```xml
<key>UIBackgroundModes</key>
<array>
    <string>location</string>
    <string>audio</string>
</array>
```

iOS shows the blue location pill while the app follows the user in the background. Without these
modes, guidance pauses in the background and picks up again when the user comes back. App Review
expects apps with the `location` mode to use it for a visible feature such as navigation.

**Turning it off.** `backgroundNavigation = false` (Android) or `backgroundNavigation: false` (iOS):
guidance then pauses in the background, as in earlier versions.

**Ending.** The trip ends when the user leaves the screen (X, Back, *Done*), when your app removes
the screen, or with the notification's *End*. On Android it carries on when the activity is
recreated (rotation), as long as your app shows the navigation screen again; keep the screen's state
with `rememberSaveable` or a `ViewModel`. If the app is swiped away or the system ends it, the trip
is lost and the user starts again.

Simulated drives (`simulate = true`) run in the background too, once the app has location
permission.

## Your own navigation UI

The navigation engine works without the SDK's UI. `RemaplyNavigator` follows a route from location
fixes, works out the next turn and what is left, reroutes, and says when to speak:

```kotlin
val navigator = Remaply.createNavigator()
navigator.speechListener = { text -> textToSpeech.speak(text) }

navigator.start(route, waypoints, TravelProfile.CAR, simulate = false)
// For each GPS fix:
navigator.onLocation(LocationFix(lat, lon, accuracyM, courseDeg, speedMps, timestampMs))

navigator.state.collect { state ->
    state.status              // NAVIGATING, REROUTING, ARRIVED
    state.nextStep            // the next turn: instruction, maneuver, roadNames
    state.bannerTitle         // "Rewa Street", for a banner
    state.distanceToNextStepM
    state.thenStep            // the turn after it, and state.thenDistanceM
    state.distanceRemainingM; state.durationRemainingS
    state.puck                // where to draw the user (snapped to the road)
    state.remainingLine       // the route still to drive, for the map
    state.speedKmh; state.upcomingSteps; state.reachedStop; state.errorMessage
}

navigator.stop()      // end navigation
navigator.close()     // when done with the navigator
```

In Swift: `Remaply.shared.createNavigator()`, `navigator.watch { state in ... }`, and
`navigator.onLocation(fix:)`.

Feed it your best location source (fused location, a vehicle's GPS). `LocationFix` takes negative
values for unknown accuracy, course and speed. Draw with `RemaplyMap(puck = state.puck, follow =
true, navigating = true, routes = ...)`.

`RouteSimulator(route)` produces fixes along a route, if you want to simulate with your own UI.

### The navigation camera

Every app on the Remaply map should drive with the same camera, so buildings and their numbers are
visible on the way. `RemaplyMap` and `RemaplyMapView` use it with `follow = true`; if you drive
MapLibre yourself, use `NavigationCamera` and turn on the navigation labels:

| | |
|---|---|
| `NavigationCamera.zoom(speedMps)` | 17 below 60 km/h, 16 below 90 km/h, then 15.5 |
| `NavigationCamera.TILT` | 50° |
| `NavigationCamera.PUCK_OFFSET` | Share of the free map height above the puck (0.45): the puck sits low, the road ahead shows |

The style loader adds a hidden copy of the building and building-number layers that shows them one
zoom level earlier (useful when `Remaply.buildingMinZoom` or `addressNumberMinZoom` is raised, or set
to null for the tiles' own zooms of 17 and 18); navigation mode shows the copies instead of the
originals. The buildings' copy is 3D (see [3D buildings while navigating](map.md#3d-buildings-while-navigating)),
so `setNavigationLabels` is also what turns 3D buildings on for your own MapLibre map. Draw your own
route line under the first label layer, as the 3D buildings are, so it stays on top of them:

```kotlin
// Android, your own MapLibre map: when the style has loaded, and when navigation starts or ends
map.style?.setNavigationLabels(navigating = true)
map.easeCamera(
    CameraUpdateFactory.newCameraPosition(
        CameraPosition.Builder()
            .target(LatLng(puck.location.lat, puck.location.lon))
            .zoom(NavigationCamera.zoom(puck.speedMps))
            .tilt(NavigationCamera.TILT)
            .bearing(puck.bearing)
            .build(),
    ),
    1_000,
)
```

```swift
// iOS, your own MLNMapView
mapView.style?.setNavigationLabels(true)
let zoom = NavigationCamera.shared.zoom(speedMps: puck.speedMps)
```

`state.puck` from `RemaplyNavigator` carries the speed.

### How the puck moves

Location fixes come about once a second. `RemaplyMap` and `RemaplyMapView` do not move the puck
straight to each one: `PuckAnimator` glides it there, frame by frame, and the follow camera glides
linearly over the same time, so the puck stays still on screen while the map moves under it.

- A glide lasts as long as the time since the previous fix (between 0.25 and 1.5 seconds).
- A fix that arrives mid-glide starts the next glide from where the puck is drawn, so it never jumps.
- The arrow turns the short way round. A turn sharper than 150° (a U-turn) jumps to the new bearing.
- The first fix, and a fix more than 100 m from the puck (a reroute, a GPS jump), jump straight there.
- No frames are drawn while the puck is at rest or the map is not on screen.

If you drive MapLibre yourself, use it the same way:

```kotlin
// Android
val animator = PuckAnimator()
// For each new puck (state.puck):
val glideMs = animator.update(puck, SystemClock.uptimeMillis())
map.easeCamera(cameraUpdateFor(puck), glideMs.toInt().coerceAtLeast(1), false) // linear
// On each frame while animator.isAnimating(now): draw animator.puckAt(now)
```

```swift
// iOS: the defaults are not available from Swift, so pass them
let animator = PuckAnimator(
    minDurationMs: PuckAnimator.companion.MIN_DURATION_MS,
    maxDurationMs: PuckAnimator.companion.MAX_DURATION_MS,
    snapDistanceM: PuckAnimator.companion.SNAP_DISTANCE_M,
    snapTurnDeg: PuckAnimator.companion.SNAP_TURN_DEG
)
let glideMs = animator.update(puck: puck, nowMs: Int64(CACurrentMediaTime() * 1000))
// With a CADisplayLink while animator.isAnimating(nowMs:): draw animator.puckAt(nowMs:)
```

Draw the puck with `icon-rotation-alignment: map` and `icon-pitch-alignment: viewport`, so it points
along the road and stands up when the map is tilted. `PuckImages.arrow()` and `PuckImages.dot()` give
the SDK's own puck images (Android: `PuckImages.arrow(density)`), so your map looks like
`RemaplyMap`.

### How it works

- Each fix is matched to the route line, preferring the road ahead and the direction of travel, so a
  route that comes back along the same road does not jump.
- The user is off the route after three fixes, over at least two seconds, further from it than
  about 40 m (25 m walking or cycling) plus the fix's accuracy. A new route is then requested from the
  user's position, at most every 8 seconds.
- Instructions are said once early (400 m before a turn when driving, 150 m cycling, 80 m walking,
  when there is room) and once just before it (about five seconds ahead at the current speed).
- Time left is the route's own durations for the steps ahead, scaled for the current step.
