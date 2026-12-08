# Map

`RemaplyMap` (Compose) and `RemaplyMapView` (SwiftUI) show the Remaply map: Remaply's map style and
vector tiles, built on MapLibre Native. They load the style by themselves; you pass in what to draw.

Both take the same things:

| Parameter | |
|---|---|
| `markers` | `MapMarker`s: pins, or rings for a route's start and stops |
| `routes` | `MapRoute`s: lines such as routes. The `active` one is blue, the others grey behind it |
| `areaOutlineId` | The id of an area to outline: a province or island (`Place.isArea`) |
| `puck` | `MapPuck`: the user's position, as a dot or (with a bearing) an arrow |
| `showUserLocation` / `showsUserLocation` | Draw the device's position as a dot, when the app has location permission |
| `focus` | `MapFocus`: move the camera |
| `follow` | Keep the camera on `puck`, rotated and tilted (navigation) |
| `navigating` | Navigation mode: 3D buildings and building numbers at the navigation camera's zoom (see [Navigation](navigation.md#the-navigation-camera)), no compass |
| `contentPadding` / `insets` | Space covered by your own panels |
| `onMapClick`/`onMapTap`, `onMapLongClick`/`onMapLongPress`, `onMarkerClick`/`onMarkerTap`, `onRouteClick`/`onRouteTap` | Taps |
| `onCameraIdle` | The camera stopped moving (also once after loading), with a `MapCamera` |
| `onUserGesture` | The user moved the map by hand |

## Markers

```kotlin
// Android
RemaplyMap(
    markers = places.map { MapMarker(id = it.id, location = it.location, label = it.name, active = it.id == selectedId) },
    onMarkerClick = { id -> selectedId = id },
)
```

```swift
// iOS
RemaplyMapView(
    markers: places.map { MapMarker(id: $0.id, coordinate: $0.location.coordinate, title: $0.name, active: $0.id == selectedId) },
    onMarkerTap: { id in selectedId = id }
)
```

`MarkerVariant.ORIGIN` / `.origin` and `STOP` / `.stop` draw rings instead of pins, for the start
and stops of a route.

## Routes

```kotlin
// Android
val routes = Remaply.directions.route(listOf(start, end), TravelProfile.CAR, alternatives = 2)
RemaplyMap(
    routes = routes.mapIndexed { i, route -> MapRoute(i.toString(), route.points, active = i == picked) },
    onRouteClick = { id -> picked = id.toInt() },
)
```

```swift
// iOS
RemaplyMapView(
    routes: routes.enumerated().map { MapRoute(id: String($0.offset), route: $0.element, active: $0.offset == picked) },
    onRouteTap: { id in picked = Int(id) ?? 0 }
)
```

Route lines are drawn under the map's labels, so street names stay readable.

## Area outlines

`areaOutlineId` draws the boundary of one area, such as a province or island the user searched for: a
light red fill and a dashed border, under the labels. It comes from the map's tiles, so the coast is
as detailed as the zoom. To also fit the area on screen, see
[Area outlines](search-and-directions.md#area-outlines) in Search.

On your own MapLibre map with the Remaply style, call `style.setAreaOutline(areaId)` (Android and iOS)
when the style has loaded and whenever the area changes.

## The camera

The map opens at `initialCamera` (Android) or Suva, Fiji, at zoom 15. To move it, pass a **new** `MapFocus`:

```kotlin
focus = MapFocus.Point(place.location, zoom = 16.0)        // fly to a point
focus = MapFocus.Area(MapGeometry.boundsOf(routes.map { it.points })!!)  // fit routes on screen
```

```swift
focus = MapFocus.Point(location: place.location, zoom: KotlinDouble(value: 16))
if let bounds = MapGeometry.shared.boundsOf(lines: routes.map(\.points)) { focus = MapFocus.Area(bounds: bounds) }
```

A new object moves the camera even to the same place again; the same object does nothing. A fitted
area is never closer than zoom 16, and is fitted again when `contentPadding`/`insets` change.

`onCameraIdle` gives the camera after each move, for example to search near the map's centre.

## Your panels

When your UI covers part of the map (a search bar at the top, a sheet at the bottom), pass its size
as `contentPadding` (Android, `PaddingValues`) or `insets` (iOS, `UIEdgeInsets`). Fitted areas,
flights to a point and the follow camera then centre in the visible part.

## The user's position

`showUserLocation = true` (Android) / `showsUserLocation: true` (iOS) draws a blue dot once the app
has location permission. The map does not ask for permission:

- Android: request `ACCESS_FINE_LOCATION` yourself (see
  [Getting started](getting-started-android.md#location-permission)). `rememberDeviceLocation()`
  gives you the position in Compose.
- iOS: call `RemaplySDK.requestLocationPermission()`, with `NSLocationWhenInUseUsageDescription` in
  Info.plist.

To draw a position you track yourself, pass `puck = MapPuck(location, bearing, accuracyM)`
(bearing `-1` for a dot).

The puck stands up from the map: a raised blue disc in a white rim, with a shadow, that faces the
screen when the map is tilted. With a bearing it carries an arrow, which turns with the map so it
points along the road. Between positions the puck glides instead of jumping: each new `puck` starts
a glide from where it is drawn to the new position, lasting as long as the time since the previous
one, so it arrives about when the next position comes. It jumps when the new position is more than
100 m away. See [How the puck moves](navigation.md#how-the-puck-moves).

## Buildings and building numbers

The map shows buildings and their numbers from zoom 15, so they are there when the map opens. The
tiles have them from zoom 15 only, so a lower zoom shows nothing more. To change it, before the map
loads its style:

```kotlin
Remaply.buildingMinZoom = 16.0        // buildings from zoom 16
Remaply.addressNumberMinZoom = 17.0   // numbers from zoom 17
Remaply.addressNumberMinZoom = null   // the tiles' own zooms (numbers from 18)
```

In Swift: `Remaply.shared.buildingMinZoom = KotlinDouble(value: 16)`.

Crowded numbers are thinned out by label collision. While navigating, both show one zoom level
earlier still (see [Navigation](navigation.md#the-navigation-camera)).

### 3D buildings while navigating

In navigation mode the buildings stand up in 3D under the tilted camera, in the style's building
colour, above the roads and under the labels and your route line. The height comes from the tiles:
the measured height (`height_m`), else the number of floors (`num_floors`) at 3 m a floor, else
6 m; buildings that start above the ground (`min_floors`) are raised off it. The map outside
navigation stays flat. To keep buildings flat while navigating too, before the map loads its style:

```kotlin
Remaply.navigationBuildings3D = false
```

In Swift: `Remaply.shared.navigationBuildings3D = false`.

## Another map style

To try a MapLibre style of your own, set it before the first map appears:

```kotlin
Remaply.mapStyleUrl = "https://example.com/my-style.json"     // Android
```

```swift
RemaplySDK.mapStyleURL = URL(string: "https://example.com/my-style.json")   // iOS
```

The style needs a vector source named `remaply`; the SDK points it at the Remaply tiles.

## Attribution

The map shows an ⓘ button with the data attribution (Remaply, Overture Maps Foundation,
OpenStreetMap contributors, ESA WorldCover). The data licences require it: do not hide it. See
[Licensing and attribution](licensing.md).

## MapLibre's network client

The SDK adds your API key to MapLibre's requests through MapLibre's single, process-wide HTTP hook
(`HttpRequestUtil.setOkHttpClient` on Android, `MLNNetworkConfiguration.sharedManager.delegate` on
iOS). If your app also sets that hook, the map can no longer load its tiles.
