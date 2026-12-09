# React Native

The map, search, directions and navigation from `@remaply/maps-react-native`. To install it, see
[Getting started on React Native](getting-started-react-native.md).

Types follow the Remaply API's JSON (`distance_m`, `road_names`, `{lat, lon}`), as in the web package
`@remaply/maps`, so the same code and types work in both.

## Map

`RemaplyMapView` is the SDK's native map: Remaply's style and tiles, building numbers, the
attribution button, plus what you pass in.

```tsx
const map = useRef<RemaplyMapViewHandle>(null);

<RemaplyMapView
  ref={map}
  style={{ flex: 1 }}
  initialCamera={{ center: { lat: -17.7765, lon: 177.435 }, zoom: 12 }}
  markers={places.map((p) => ({ id: p.id, location: p.location, title: p.name, active: p.id === selected }))}
  routes={routes.map((r, i) => ({ id: `route-${i}`, points: routePoints(r), active: i === chosen }))}
  showsUserLocation
  contentInset={{ bottom: sheetHeight }}
  onPress={(location) => {}}
  onLongPress={(location) => {}}
  onMarkerPress={(id) => {}}
  onRoutePress={(id) => {}}
  onCameraIdle={(camera) => setCenter(camera.center)}
  onUserGesture={() => {}}
/>
```

| Prop | |
|---|---|
| `initialCamera` | Where the map opens. Read once. Default: Suva. |
| `markers` | `{id, location, title?, active?, variant?}`. The `active` pin is drawn red, on top. `variant: 'origin' \| 'stop'` draws a ring, for the start and stops of a route. |
| `routes` | `{id, points, active?}`. The active line is blue, the others grey behind it. `routePoints(route)` turns a route into points. |
| `areaOutlineId` | The `id` of an area to outline: a province or island (`isArea(place)`). See [Area outlines](#area-outlines). |
| `showsUserLocation` | The blue dot, when the app has location permission. The map does not ask: call `requestLocationPermission()`. |
| `contentInset` | Space covered by your panels, in points: fitted areas keep clear of it. |
| `onCameraIdle` | The camera stopped moving (also once after loading), with `{center, zoom, bearing, pitch}`. |

Move the camera through the ref:

```ts
map.current?.flyTo(place.location);          // at least street level
map.current?.flyTo(place.location, 17);      // at zoom 17
map.current?.fitBounds([west, south, east, north]);
map.current?.fitPoints(routePoints(route));  // a route, or several places
```

Markers and routes are compared by value: passing a new array with the same content redraws
nothing. Pass a new `markers` or `routes` array to change what is drawn.

## Search

```ts
import { search, nearby, reverseGeocode } from '@remaply/maps-react-native';

const places = await search('hospital', { near: mapCenter, limit: 10 }); // key scope: search
const atms = await nearby(userLocation, { categories: ['atm'], radiusM: 2000 }); // scope: geocode
const here = await reverseGeocode(tappedPoint); // the nearest place within 100 m, or null
```

Each `Place` has `name`, `category`, `address`, `location` and, when you passed `near`, `distance_m`.
`formatAddress(place)` gives `12 Victoria Parade, Suva, Fiji`; `formatCategory('fast_food')` gives
`Fast food`.

As the user types, `useSearch` waits 250 ms after the last key, drops answers to older queries, and
clears with the text:

```tsx
const [query, setQuery] = useState('');
const { results, isLoading, error } = useSearch(query, { near: mapCenter });
```

`search` also takes `area`, `categories`, `radiusM` (with `near`) and `country`.

### Suggestions

`useAutocomplete` (or `autocomplete`) suggests categories and places while the user types. The key
needs the `autocomplete` scope.

```tsx
const { suggestions, isLoading, error } = useAutocomplete(query, { near: mapCenter });

async function onPick(s: Suggestion) {
  if (s.place) show(s.place);
  else if (s.category && s.area) setResults(await nearbyInArea(s.area, { categories: [s.category] }));
  else if (s.category) setResults(await nearby(mapCenter, { categories: [s.category], radiusM: 20_000 }));
}
```

`splitHighlight(suggestion)` cuts the text into parts, with `match` for the ones to show in bold.
`categories()` lists every category code with its name.

### Area outlines

Outline a province or an island on the map, and fit it on screen:

```tsx
<RemaplyMapView ref={map} areaOutlineId={selected && isArea(selected) ? selected.id : null} />;

const outline = await areaOutline(place.id); // null for most towns: known only by a point
const bounds = outline && outlineBounds(outline);
if (bounds) map.current?.fitBounds(bounds);
```

## Directions

```ts
import { route, routePoints, formatDistance, formatDuration } from '@remaply/maps-react-native';

const [best, ...alternatives] = await route([start, destination], { profile: 'car', alternatives: 2 });
const withStops = await route([start, stop1, stop2, destination], { profile: 'foot' });

`${formatDistance(best.distance_m)} · ${formatDuration(best.duration_s)}`; // "3.3 km · 8 min"
```

Profiles: `car`, `motorcycle`, `foot`, `bicycle`, `truck`. A route has 2 to 10 points; alternatives
(up to 2) only between two points. Each route has its `legs` (one per pair of points) with their
`steps`: `type` (`turn_left`, `roundabout_enter`...), `instruction`, `distance_m`, `road_names`.

`useDirections` fetches again whenever the points or options change:

```tsx
const { routes, isLoading, error, retry } = useDirections(start && place ? [start, place.location] : null, {
  profile,
  alternatives: 2,
});
```

## Navigation

`RemaplyNavigationView` is the SDK's complete navigation screen: the maneuver banner with the next
road and the turn after it, spoken instructions with a mute button, a camera that follows the user,
the speed, automatic rerouting, stops, and an arrival card. It asks for location permission when it
needs it and keeps the screen on.

```tsx
<RemaplyNavigationView
  style={StyleSheet.absoluteFill}
  destination={{ label: 'CWM Hospital', location: { lat: -18.1351, lon: 178.4351 } }}
  profile="car"
  onExit={() => navigation.goBack()}
  onArrive={() => {}}
  onProgress={(p) => setEta(p.duration_remaining_s)}
  onReroute={() => analytics.track('reroute')}
/>
```

Along a route the user picked (e.g. an alternative), with its waypoints (start, stops, destination):

```tsx
<RemaplyNavigationView
  route={routes[chosen]}
  waypoints={[{ label: 'Start', location: start }, { label: place.name, location: place.location }]}
  onExit={...}
/>
```

| Prop | |
|---|---|
| `destination`, `origin?` | Navigate to `destination` from the user's position, or from `origin`. |
| `route`, `waypoints` | Or navigate along a route you got from `route()`. |
| `profile` | One of `TRAVEL_PROFILES` (`car`, the default, `motorcycle`, `foot`, `bicycle`), or `truck`. See [Direction options](search-and-directions.md#direction-options). |
| `simulate` | Drive the route without GPS, for demos and testing. With an `origin`, no location permission is needed. |
| `onExit` | The user closed navigation (X button, Back on Android, Done after arriving). Remove the view then. |
| `onArrive` | The user reached the destination. |
| `onProgress` | Each change of the session, with a `NavigationProgress`: `status` (`navigating`, `rerouting`, `arrived`), `next_step`, `distance_to_next_step_m`, `distance_remaining_m`, `duration_remaining_s`, `speed_kmh`, `location`, `bearing`, `destinations`... |
| `onReroute` | The user left the route and a new one is being found. |

**Show it full screen**, as its own screen (React Navigation) or in a `Modal`, and remove it in
`onExit`. The trip is read when the view appears: to navigate somewhere else, show a new view (for
example with another `key`).

**Background.** Guidance carries on while the app is in the background (screen locked, another
app open), as in the native SDK: on Android with a notification showing the next turn, on iOS with
`location` and `audio` in `UIBackgroundModes`, which the Expo plugin adds (bare apps add them to
Info.plist). `backgroundNavigation={false}` turns it off. See
[Navigation → Background](navigation.md#background).

## Errors

Failed calls reject with a `RemaplyError`: `code` is the API's error code (`scope_not_allowed`,
`route_not_found`, `point_not_on_road`, `missing_api_key`, `invalid_api_key`...), `request_failed`
when the request did not get through (offline, timeout) or `invalid_request` for a mistake in the
call (a route with one point). `message` is copy you can show to users.

```ts
try {
  await route([start, destination]);
} catch (e) {
  if (e instanceof RemaplyError && e.code === 'route_not_found') showNoRoute();
  else showError((e as Error).message);
}
```

## Troubleshooting

**Android build: "requires a placeholder substitution but no value for <REMAPLY_API_KEY> is
provided".** Add `manifestPlaceholders = [REMAPLY_API_KEY: ...]` to `android/app/build.gradle` (see
[Getting started](getting-started-react-native.md#2-android)), or use the Expo plugin.

**Android build: "Could not find com.github.Remaply-Fiji.remaply-maps-sdk:remaply-maps-android".**
JitPack is not among your repositories: add `maven { url "https://jitpack.io" }`.

**Android build: "minSdkVersion 24 cannot be smaller than version 26".** Set `minSdkVersion = 26`.

**Android build: "Module was compiled with an incompatible version of Kotlin. The binary version of
its metadata is 2.3.0".** The app compiles with Kotlin older than 2.2 (React Native 0.76–0.81, Expo
SDK 52–54). See [Kotlin on React Native 0.76–0.81](getting-started-react-native.md#kotlin-on-react-native-076081).

**`pod install`: "Could not download ... RemaplyCore.xcframework.zip" or "has SHA-256 ...,
expected ...".** The core is downloaded from GitHub on the first `pod install`. Check the network
(and proxy); a checksum error means the file was not the released one, and the pod refuses it. Run
`pod install` again; delete `node_modules/@remaply/maps-react-native/vendor` to download afresh.

**`pod install`: "required a higher minimum deployment target".** Set `platform :ios, '16.0'` in the
Podfile.

**"RNRemaplyMaps could not be found" / "requireNativeComponent: RNRemaplyMapView was not found".**
The native code is not in the app: rebuild it (`npx react-native run-android`, `pod install` and run
again, or a new Expo development build). Expo Go cannot load it.

**The map is grey, or every request fails with `missing_api_key`.** No key reached the SDK: check the
manifest placeholder / Info.plist entry, or call `configure({ apiKey })`. `isConfigured()` tells you.

**The blue dot does not show.** The app has no location permission yet: call
`requestLocationPermission()`.

See also [Troubleshooting](troubleshooting.md) for the native SDK.
