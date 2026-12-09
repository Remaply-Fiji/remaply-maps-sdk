# Search and directions

The SDK's core calls the Remaply Platform API for you. Every function below needs a configured
[API key](api-key.md). Errors are `RemaplyApiException`s with a stable `code` (see the end).

## Search places

```kotlin
// Android: suspend functions on Remaply.search
val places: List<Place> = Remaply.search.search("hospital", near = LatLon(-18.1416, 178.4419), limit = 10)
```

```swift
// iOS
let places = try await RemaplySDK.search("hospital", near: coordinate, limit: 10)
```

Results come nearest to `near` first when it is given; pass the user's position or the map centre.
A `Place` has `id`, `name`, `category`, `location`, `address`, `formattedAddress`,
`formattedCategory`, `distanceM` (from `near`), `phone`, `website`, `brand`, `isVerified` and
`virtualAddressCode`. `isArea` is true for a province, an island or a town (see
[Area outlines](#area-outlines)).

A `SearchFilter` narrows the search to an area, categories, a radius around `near` or a country:

```kotlin
Remaply.search.search("inn", near = null, SearchFilter(area = taveuni.id, categories = listOf("hotel")))
```

```swift
try await RemaplySDK.search("inn", filter: SearchFilter(area: taveuni.id, categories: ["hotel"], radiusM: nil, country: nil))
```

### Suggestions

Suggestions while the user types: categories to search ("Japanese restaurant", "Pharmacy in
Labasa"), then places. The key needs the `autocomplete` scope.

```kotlin
val suggestions = Remaply.search.autocomplete("pharmacy in lab", near = mapCenter)
```

```swift
let suggestions = try await RemaplySDK.autocomplete("pharmacy in lab", near: mapCenter)
```

Show `text`, or `parts` to put what matches in bold (`isMatch`). When one is tapped:

- `place` is set: show the place.
- `category` and `area` are set: search the category in that area, with `nearbyInArea` /
  `nearby(inArea:)`.
- only `category` is set: search it around the user or the map centre, with `nearby`.

Wait until typing pauses before each request. [`SearchController`](#a-search-box) does all of this.

### Nearby search

Places of some categories around a point (Overture category codes; a category also matches its
children, e.g. `hospital` matches clinics):

```kotlin
val fuel = Remaply.search.nearby(LatLon(-18.1416, 178.4419), listOf("gas_station"), radiusM = 2000, limit = 10)
```

```swift
let fuel = try await RemaplySDK.nearby(coordinate, categories: ["gas_station"], radiusMeters: 2000)
```

The radius is at most 150 km and the limit 50. In an area instead of around a point ("pharmacies in
Labasa"), with the `id` of a place that `isArea`:

```kotlin
val pharmacies = Remaply.search.nearbyInArea(labasa.id, listOf("pharmacy"))
```

```swift
let pharmacies = try await RemaplySDK.nearby(inArea: labasa.id, categories: ["pharmacy"])
```

`Remaply.search.categories()` / `RemaplySDK.categories()` gives every category code with its name and
number of places, and the other names the API takes (`fuel` for `fueling_station`).
`NearbyCategories.all` lists ready-made categories (restaurants, cafes, hotels, ATMs, gas stations,
pharmacies, health).

### A search box

`SearchController` holds a search box's state: debounced search as the user types, biased to the map
centre, and nearby search.

```kotlin
val search = remember { Remaply.createSearchController(limit = 8) }
DisposableEffect(search) { onDispose { search.close() } }
val state by search.state.collectAsState()

TextField(value = state.text, onValueChange = search::setText)
// state.results, state.isFetching, state.errorMessage (copy fit for users)

RemaplyMap(onCameraIdle = { search.setMapCenter(it.center) })
```

To show suggestions while the user types, create it with `suggestions = true` (scope
`autocomplete`):

```kotlin
val search = remember { Remaply.createSearchController(limit = 8, suggestions = true) }

// state.mode == SearchMode.SUGGEST: show state.suggestions. On a tap:
search.pick(suggestion)?.let { place -> show(place) }   // a category is searched by the controller
// The keyboard's search key searches the text itself:
search.submit()
// state.mode SEARCH or NEARBY: show state.results
```

In Swift, observe it with `controller.watch { state in ... }` and cancel the returned watcher when
done.

### Area outlines

When the user picks a province or an island, outline it on the map and fit it on screen. The map
draws the outline from its tiles, by the area's id; `areaOutline` gives the box of the whole area:

```kotlin
RemaplyMap(areaOutlineId = selected?.takeIf { it.isArea }?.id, focus = focus)

Remaply.search.areaOutline(place.id)?.bounds?.let { focus = MapFocus.Area(it) }
```

```swift
RemaplyMapView(focus: focus, areaOutlineId: selected.flatMap { $0.isArea ? $0.id : nil })

if let bounds = try await RemaplySDK.areaOutline(place.id)?.bounds { focus = MapFocus.Area(bounds: bounds) }
```

It is null for an area known only by a point, which is most towns and villages: show those as a pin.

## Routes

```kotlin
val routes: List<Route> = Remaply.directions.route(
    points = listOf(start, stop, destination),   // 2 to 10 points, in order
    profile = TravelProfile.CAR,                 // one of TravelProfile.options, or TRUCK
    alternatives = 0,                            // 0–2 other routes, only for 2 points
)
```

```swift
let routes = try await RemaplySDK.routes(from: start, to: destination, via: [stop], profile: .car)
```

The best route comes first. A `Route` has `distanceM`, `durationS`, `points` (its line, for
`MapRoute`), `mainRoad` (for "via Queens Road") and `legs`, one per pair of points, each with
turn-by-turn `steps`: `instruction` ("Turn right onto Rewa Street."), `type`, `maneuver` (for an
icon), `distanceM`, `durationS`, `roadNames` and `location`.

Instructions are in English. `Format.duration(seconds)` and `Format.distance(meters)` give
"1 h 2 min" and "1.2 km".

### Direction options

Every Remaply app offers the same four ways of travelling, in this order: **Drive** (`car`),
**Motorcycle** (`motorcycle`), **Walk** (`foot`) and **Cycle** (`bicycle`), with Drive chosen
first. The list lives in the SDK, so build your picker from it instead of keeping your own copy:

| Platform | The options | The default | A ready-made picker |
|---|---|---|---|
| Kotlin (core) | `TravelProfile.options`, each with `label` | `TravelProfile.DEFAULT` | |
| Android | as Kotlin, and `TravelProfile.icon` | | `TravelProfilePicker` (Compose) |
| iOS | `TravelProfile.options`, each with `label` and `systemImage` | `TravelProfile.default` | `TravelProfilePicker` (SwiftUI) |
| React Native | `TRAVEL_PROFILES`: `{profile, label, icon}` | `DEFAULT_TRAVEL_PROFILE` | |
| Web | `TRAVEL_PROFILES`: `{profile, label, icon}` | `DEFAULT_TRAVEL_PROFILE` | |

```kotlin
val directions by controller.state.collectAsState()
TravelProfilePicker(directions.profile, onSelect = controller::setProfile)
```

```swift
@State private var profile = TravelProfile.default
TravelProfilePicker(selection: $profile)
```

```tsx
{TRAVEL_PROFILES.map((o) => (
  <Pressable key={o.profile} onPress={() => setProfile(o.profile)}>
    <Text>{o.label}</Text>
  </Pressable>
))}
```

The JavaScript `icon` is a [Material Symbols](https://fonts.google.com/icons) name
(`directions_car`, `two_wheeler`, `directions_walk`, `directions_bike`), the icons Android draws.
Pass the chosen profile to `route` and to the navigation view: navigation then uses that profile's
arrival distance and voice-prompt timing (closer to the turn on foot and by bicycle). `truck` is
still routed by the API but is not one of the options.

### Turn-by-turn preview (web)

On the web, `map.previewSteps(route)` (or `StepPreview` on your own MapLibre map) steps through a
route's turns before setting off, as the Preview in the apps' route planner: the camera goes to
each turn, tilted and facing the way you will travel, with a panel for Back, Next and Exit
preview. It is a preview, not navigation. See "Turn-by-turn preview" in
[the web README](../web/README.md#turn-by-turn-preview).

### A directions panel

`DirectionsController` holds the state of a directions panel: start, stops and destination, the
travel profile (`setProfile`, `TravelProfile.DEFAULT` at first; see [Direction options](#direction-options)), the routes for them (fetched whenever the trip is complete), the picked route, and
filling a point from a map tap. Create it with `Remaply.createDirectionsController()`.

## Errors

| `code` | Meaning |
|---|---|
| `missing_api_key` | No key found, see [API key](api-key.md) |
| `invalid_api_key` | The key does not exist or was revoked |
| `api_key_restricted` | The key is restricted to other apps |
| `scope_not_allowed` | The key lacks the scope for this call |
| `area_not_found` | No area has this id (the search data was rebuilt) |
| `route_not_found` | No road connects the points for this profile |
| `point_not_on_road` | A point is too far from a road |
| `route_too_long` | Too long for this profile |
| `search_unavailable`, `routing_unavailable` | Try again later |

Android: `catch (e: RemaplyApiException)`, then `e.code` and `e.userMessage`. iOS:
`RemaplySDK.message(for: error)` gives copy fit for users. Network failures are thrown as the
platform's own errors.
